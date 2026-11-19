package org.willnat.crossposter.core.storage

import kotlinx.serialization.builtins.ListSerializer
import org.willnat.crossposter.core.Account
import org.willnat.crossposter.core.CrossposterJson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Kontenliste als JSON-Datei (Desktop und Android). */
class FileAccountRepository(private val file: Path) : AccountRepository {
    private val serializer = ListSerializer(Account.serializer())

    override fun load(): List<Account> =
        if (Files.exists(file)) CrossposterJson.decodeFromString(serializer, Files.readAllBytes(file).decodeToString()) else emptyList()

    override fun save(accounts: List<Account>) {
        Files.createDirectories(file.parent)
        val tmp = file.resolveSibling(file.fileName.toString() + ".tmp")
        Files.write(tmp, CrossposterJson.encodeToString(serializer, accounts).encodeToByteArray())
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
