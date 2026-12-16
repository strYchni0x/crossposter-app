package org.willnat.crossposter.core.storage

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import org.willnat.crossposter.core.Account
import org.willnat.crossposter.core.AccountGroup
import org.willnat.crossposter.core.CrossposterJson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

internal fun writeAtomically(file: Path, text: String) {
    Files.createDirectories(file.parent)
    val tmp = file.resolveSibling(file.fileName.toString() + ".tmp")
    Files.write(tmp, text.encodeToByteArray())
    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/** JSON-Liste in einer Datei, atomar geschrieben. */
internal class JsonListFile<T>(private val file: Path, item: KSerializer<T>) {
    private val serializer = ListSerializer(item)

    fun load(): List<T> =
        if (Files.exists(file)) CrossposterJson.decodeFromString(serializer, Files.readAllBytes(file).decodeToString()) else emptyList()

    fun save(items: List<T>) = writeAtomically(file, CrossposterJson.encodeToString(serializer, items))
}

/** Kontenliste als JSON-Datei (Desktop und Android). */
class FileAccountRepository(file: Path) : AccountRepository {
    private val json = JsonListFile(file, Account.serializer())
    override fun load(): List<Account> = json.load()
    override fun save(accounts: List<Account>) = json.save(accounts)
}

/** Gruppen als JSON-Datei (Desktop und Android). */
class FileGroupRepository(file: Path) : GroupRepository {
    private val json = JsonListFile(file, AccountGroup.serializer())
    override fun load(): List<AccountGroup> = json.load()
    override fun save(groups: List<AccountGroup>) = json.save(groups)
}
