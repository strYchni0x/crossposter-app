package org.willnat.crossposter.core.storage

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import kotlinx.serialization.builtins.ListSerializer
import org.willnat.crossposter.core.Account
import org.willnat.crossposter.core.CrossposterJson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/** Speicherorte und Systemspeicher fuer Windows und Linux. */
object DesktopPlatform {
    private val os = System.getProperty("os.name").lowercase()
    val isWindows = os.startsWith("windows")
    val isLinux = os.startsWith("linux")

    fun configDir(): Path = when {
        isWindows -> Paths.get(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Crossposter")
        else -> {
            val xdg = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
            (if (xdg != null) Paths.get(xdg) else Paths.get(System.getProperty("user.home"), ".config")).resolve("crossposter")
        }
    }

    fun credentialStore(): CredentialStore = when {
        isWindows -> WindowsCredentialStore()
        isLinux -> SecretToolCredentialStore()
        else -> error("Kein Systemspeicher fuer ${System.getProperty("os.name")} umgesetzt.")
    }

    fun accountManager() = AccountManager(FileAccountRepository(configDir().resolve("accounts.json")), credentialStore())
}

class FileAccountRepository(private val file: Path) : AccountRepository {
    private val serializer = ListSerializer(Account.serializer())

    override fun load(): List<Account> =
        if (Files.exists(file)) CrossposterJson.decodeFromString(serializer, Files.readString(file)) else emptyList()

    override fun save(accounts: List<Account>) {
        Files.createDirectories(file.parent)
        val tmp = file.resolveSibling(file.fileName.toString() + ".tmp")
        Files.writeString(tmp, CrossposterJson.encodeToString(serializer, accounts))
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}

/** Windows-Anmeldeinformationsverwaltung (generische Anmeldeinformationen) ueber JNA. */
class WindowsCredentialStore : CredentialStore {

    @Structure.FieldOrder(
        "Flags", "Type", "TargetName", "Comment", "LastWrittenLow", "LastWrittenHigh",
        "CredentialBlobSize", "CredentialBlob", "Persist", "AttributeCount", "Attributes",
        "TargetAlias", "UserName",
    )
    class Credential : Structure {
        constructor() : super()
        constructor(p: Pointer) : super(p) { read() }

        @JvmField var Flags = 0
        @JvmField var Type = 0
        @JvmField var TargetName: WString? = null
        @JvmField var Comment: WString? = null
        @JvmField var LastWrittenLow = 0
        @JvmField var LastWrittenHigh = 0
        @JvmField var CredentialBlobSize = 0
        @JvmField var CredentialBlob: Pointer? = null
        @JvmField var Persist = 0
        @JvmField var AttributeCount = 0
        @JvmField var Attributes: Pointer? = null
        @JvmField var TargetAlias: WString? = null
        @JvmField var UserName: WString? = null
    }

    @Suppress("FunctionName")
    private interface Advapi32 : Library {
        fun CredWriteW(credential: Credential, flags: Int): Boolean
        fun CredReadW(target: WString, type: Int, flags: Int, credential: PointerByReference): Boolean
        fun CredDeleteW(target: WString, type: Int, flags: Int): Boolean
        fun CredFree(buffer: Pointer)
    }

    private val lib: Advapi32 = Native.load("Advapi32", Advapi32::class.java)

    override fun read(key: String): String? {
        val ref = PointerByReference()
        if (!lib.CredReadW(WString(key), CRED_TYPE_GENERIC, 0, ref)) {
            val err = Native.getLastError()
            if (err == ERROR_NOT_FOUND) return null
            error("CredRead fehlgeschlagen (Fehler $err)")
        }
        try {
            val cred = Credential(ref.value)
            return cred.CredentialBlob?.getByteArray(0, cred.CredentialBlobSize)?.decodeToString() ?: ""
        } finally {
            lib.CredFree(ref.value)
        }
    }

    override fun write(key: String, secret: String) {
        require(secret.isNotEmpty()) { "Leeres Geheimnis." }
        val bytes = secret.encodeToByteArray()
        val blob = Memory(bytes.size.toLong()).apply { write(0, bytes, 0, bytes.size) }
        val cred = Credential().apply {
            Type = CRED_TYPE_GENERIC
            TargetName = WString(key)
            CredentialBlobSize = bytes.size
            CredentialBlob = blob
            Persist = CRED_PERSIST_LOCAL_MACHINE
            UserName = WString("Crossposter")
        }
        try {
            if (!lib.CredWriteW(cred, 0)) error("CredWrite fehlgeschlagen (Fehler ${Native.getLastError()})")
        } finally {
            blob.clear()
        }
    }

    override fun delete(key: String) {
        if (!lib.CredDeleteW(WString(key), CRED_TYPE_GENERIC, 0)) {
            val err = Native.getLastError()
            if (err != ERROR_NOT_FOUND) error("CredDelete fehlgeschlagen (Fehler $err)")
        }
    }

    private companion object {
        const val CRED_TYPE_GENERIC = 1
        const val CRED_PERSIST_LOCAL_MACHINE = 2
        const val ERROR_NOT_FOUND = 1168
    }
}

/** Linux: Secret Service (GNOME Keyring, KWallet) ueber das Werkzeug secret-tool aus libsecret. */
class SecretToolCredentialStore : CredentialStore {

    override fun read(key: String): String? {
        val r = run(listOf("secret-tool", "lookup", "service", SERVICE, "key", key))
        return if (r.exit == 0 && r.out.isNotEmpty()) r.out else null
    }

    override fun write(key: String, secret: String) {
        val r = run(listOf("secret-tool", "store", "--label=Crossposter $key", "service", SERVICE, "key", key), stdin = secret)
        check(r.exit == 0) { "secret-tool store fehlgeschlagen: ${r.err}" }
    }

    override fun delete(key: String) {
        run(listOf("secret-tool", "clear", "service", SERVICE, "key", key))
    }

    private class Result(val exit: Int, val out: String, val err: String)

    private fun run(cmd: List<String>, stdin: String? = null): Result {
        val p = try {
            ProcessBuilder(cmd).start()
        } catch (e: java.io.IOException) {
            error("secret-tool nicht gefunden (Paket libsecret-tools installieren).")
        }
        p.outputStream.use { os -> stdin?.let { os.write(it.encodeToByteArray()) } }
        val out = p.inputStream.readBytes().decodeToString()
        val err = p.errorStream.readBytes().decodeToString()
        if (!p.waitFor(30, TimeUnit.SECONDS)) { p.destroy(); error("secret-tool antwortet nicht.") }
        return Result(p.exitValue(), out, err)
    }

    private companion object {
        const val SERVICE = "crossposter"
    }
}
