package org.willnat.crossposter.cli

import kotlinx.coroutines.runBlocking
import org.willnat.crossposter.core.APP_VERSION
import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.Crossposter
import org.willnat.crossposter.core.MastodonAccount
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostResult
import org.willnat.crossposter.core.bluesky.BlueskyClient
import org.willnat.crossposter.core.createHttpClient
import org.willnat.crossposter.core.mastodon.MastodonAuth
import org.willnat.crossposter.core.mastodon.MastodonClient
import org.willnat.crossposter.core.storage.AccountManager
import org.willnat.crossposter.core.storage.DesktopPlatform
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.system.exitProcess

private const val USAGE = """crossposter $APP_VERSION - Sofort-Posts an Bluesky und Mastodon

Befehle:
  accounts                                Konten anzeigen
  groups                                  Gruppen anzeigen (anlegen in der App)
  add-bluesky <handle> [--pds <url>]      Bluesky-Konto mit App-Passwort hinzufuegen
  add-mastodon <instanz> [--token]        Mastodon-Konto per Browser-Freigabe (oder Token) hinzufuegen
  remove <konto-id>                       Konto und Zugangsschluessel entfernen
  check  <text> [optionen]                Nur Zeichen zaehlen
  post   <text> [optionen]                An alle (oder die gewaehlten) Konten posten

Optionen fuer check/post:
  --to <konto-id>     nur dieses Konto (mehrfach moeglich)
  --group <name>      alle Konten dieser Gruppe (mehrfach moeglich)
  --lang <code>       Sprache, z. B. de
  --thread            zu lange Texte als nummerierten Thread posten
  --file <pfad>       Text aus UTF-8-Datei lesen
  -                   Text von der Standardeingabe lesen
  --yes               ohne Rueckfrage posten
"""

fun main(args: Array<String>) {
    val code = try {
        runBlocking { Cli(DesktopPlatform.accountManager()).run(args.toList()) }
    } catch (e: IllegalArgumentException) {
        System.err.println("Fehler: ${e.message}")
        2
    } catch (e: Exception) {
        System.err.println("Fehler: ${e.message ?: e}")
        1
    }
    exitProcess(code)
}

class Cli(private val accounts: AccountManager) {
    private val httpLazy = lazy { createHttpClient() }
    private val http by httpLazy

    suspend fun run(args: List<String>): Int = try {
        dispatch(args)
    } finally {
        if (httpLazy.isInitialized()) http.close()
    }

    private suspend fun dispatch(args: List<String>): Int {
        val cmd = args.firstOrNull() ?: return usage()
        val rest = args.drop(1)
        return when (cmd) {
            "accounts" -> listAccounts()
            "groups" -> listGroups()
            "add-bluesky" -> addBluesky(rest)
            "add-mastodon" -> addMastodon(rest)
            "remove" -> remove(rest)
            "check" -> post(rest, dryRun = true)
            "post" -> post(rest, dryRun = false)
            "-h", "--help", "help" -> usage(0)
            else -> usage()
        }
    }

    private fun usage(code: Int = 2): Int {
        println(USAGE.trimEnd())
        return code
    }

    private fun listAccounts(): Int {
        val all = accounts.accounts()
        if (all.isEmpty()) println("Noch keine Konten. Mit add-bluesky oder add-mastodon hinzufuegen.")
        all.forEach { println("${it.id.padEnd(40)} ${it.network.label}") }
        return 0
    }

    private fun listGroups(): Int {
        val groups = accounts.groups()
        if (groups.isEmpty()) println("Noch keine Gruppen. Gruppen werden in der App unter Konten angelegt.")
        groups.forEach { g -> println("${g.name.padEnd(24)} ${g.accountIds.joinToString().ifEmpty { "(leer)" }}") }
        return 0
    }

    private suspend fun addBluesky(args: List<String>): Int {
        val opts = Options.parse(args)
        val handle = opts.positional.singleOrNull()?.removePrefix("@")
            ?: throw IllegalArgumentException("Handle fehlt, z. B. add-bluesky name.bsky.social")
        val account = BlueskyAccount(handle, opts.value("pds")?.trimEnd('/') ?: BlueskyAccount.DEFAULT_PDS)
        println("App-Passwort anlegen unter: https://bsky.app/settings/app-passwords")
        val password = readSecret("App-Passwort fuer @$handle: ")
        val session = BlueskyClient(http, account, password).login()
        val stored = account.copy(handle = session.handle)
        accounts.add(stored, password)
        println("Gespeichert: ${stored.id} (${session.did})")
        return 0
    }

    private suspend fun addMastodon(args: List<String>): Int {
        val opts = Options.parse(args)
        val instance = MastodonAuth.normalizeInstanceUrl(
            opts.positional.singleOrNull() ?: throw IllegalArgumentException("Instanz fehlt, z. B. add-mastodon mastodon.social"),
        )
        val token = if (opts.flag("token")) {
            println("Token anlegen unter: $instance/settings/applications (Rechte: write:statuses, read:accounts)")
            readSecret("Access-Token: ")
        } else {
            val app = MastodonAuth.registerApp(http, instance)
            println("Bitte im Browser freigeben und den angezeigten Code hier einfuegen:")
            println(MastodonAuth.authorizationUrl(instance, app))
            val code = readLine("Code: ")
            MastodonAuth.exchangeCode(http, instance, app, code)
        }
        val me = MastodonAuth.verifyCredentials(http, instance, token)
        val account = MastodonAccount(instance, me.username)
        accounts.add(account, token)
        println("Gespeichert: ${account.id}")
        return 0
    }

    private fun remove(args: List<String>): Int {
        val id = args.singleOrNull() ?: throw IllegalArgumentException("Konto-ID fehlt (siehe accounts).")
        return if (accounts.remove(id)) { println("Entfernt: $id"); 0 } else { System.err.println("Nicht gefunden: $id"); 1 }
    }

    private suspend fun post(args: List<String>, dryRun: Boolean): Int {
        val opts = Options.parse(args)
        val text = when {
            opts.value("file") != null -> Files.readString(Paths.get(opts.value("file")!!))
            opts.positional == listOf("-") -> System.`in`.readBytes().decodeToString()
            else -> opts.positional.joinToString(" ")
        }.trim()
        require(text.isNotEmpty()) { "Kein Text angegeben." }

        val groupIds = opts.values("group").flatMap { accounts.groupAccountIds(it) }
        require(opts.values("group").isEmpty() || groupIds.isNotEmpty()) { "Die Gruppe enthaelt keine Konten." }
        val ids = (opts.values("to") + groupIds).distinct().ifEmpty { null }
        val targets = accounts.targets(http, ids)
        require(targets.isNotEmpty()) { "Keine Konten eingerichtet." }
        val crossposter = Crossposter(targets)

        val thread = opts.flag("thread")
        val checks = crossposter.checkLength(text)
        var allOk = true
        checks.forEach { (account, check) ->
            val target = targets.first { it.account == account }
            val parts = if (!check.ok && thread) runCatching { Crossposter.splitForThread(target, text).size }.getOrNull() else null
            val mark = when {
                check.ok -> "ok     "
                parts != null -> "THREAD "
                else -> "ZU LANG"
            }
            if (!check.ok && parts == null) allOk = false
            println("$mark ${account.id.padEnd(40)} ${check.count}/${check.limit}" + (parts?.let { "  -> $it Beitraege" } ?: ""))
        }
        if (dryRun) return if (allOk) 0 else 1

        if (!opts.flag("yes")) {
            val answer = readLine("An ${targets.size} Konto/Konten posten? [j/N] ")
            if (answer.lowercase() !in setOf("j", "ja", "y", "yes")) { println("Abgebrochen."); return 1 }
        }

        val results = crossposter.post(Post(text, language = opts.value("lang"), splitIntoThread = thread))
        results.forEach { r ->
            when (r) {
                is PostResult.Success -> println("OK     ${r.account.id}  ${r.url}" + (if (r.parts > 1) "  (Thread, ${r.parts} Beitraege)" else ""))
                is PostResult.Failure -> println("FEHLER ${r.account.id}  ${r.message}" + (r.url?.let { "  $it" } ?: ""))
            }
        }
        return if (results.all { it is PostResult.Success }) 0 else 1
    }

    private fun readLine(prompt: String): String {
        print(prompt)
        System.out.flush()
        return readlnOrNull()?.trim() ?: throw IllegalArgumentException("Keine Eingabe.")
    }

    private fun readSecret(prompt: String): String {
        val console = System.console()
        val secret = if (console != null) console.readPassword(prompt)?.concatToString() else readLine(prompt)
        require(!secret.isNullOrBlank()) { "Keine Eingabe." }
        return secret.trim()
    }
}

/** Einfacher Parser: --name wert, --flag, Rest positional. */
class Options private constructor(
    val positional: List<String>,
    private val named: Map<String, List<String>>,
    private val flags: Set<String>,
) {
    fun value(name: String) = named[name]?.lastOrNull()
    fun values(name: String) = named[name].orEmpty()
    fun flag(name: String) = name in flags

    companion object {
        private val FLAGS = setOf("yes", "token", "thread")

        fun parse(args: List<String>): Options {
            val positional = mutableListOf<String>()
            val named = mutableMapOf<String, MutableList<String>>()
            val flags = mutableSetOf<String>()
            var i = 0
            while (i < args.size) {
                val a = args[i]
                if (a.startsWith("--") && a.length > 2) {
                    val name = a.drop(2)
                    if (name in FLAGS) flags += name
                    else {
                        val v = args.getOrNull(i + 1) ?: throw IllegalArgumentException("Wert fuer $a fehlt.")
                        named.getOrPut(name) { mutableListOf() } += v
                        i++
                    }
                } else positional += a
                i++
            }
            return Options(positional, named, flags)
        }
    }
}
