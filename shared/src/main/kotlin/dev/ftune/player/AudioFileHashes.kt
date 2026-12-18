package dev.ftune.player

import java.io.File
import java.security.MessageDigest

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().toHex()
}

fun existingAudioHashes(directory: File, extensions: Set<String>): MutableSet<String> =
    existingAudioFilesByHash(directory, extensions).keys.toMutableSet()

fun existingAudioFilesByHash(directory: File, extensions: Set<String>): Map<String, File> =
    (directory.listFiles() ?: emptyArray())
        .asSequence()
        .filter { it.isFile && it.extension.lowercase() in extensions }
        .mapNotNull { file ->
            try {
                sha256(file) to file
            } catch (error: Exception) {
                AppLog.error("Unable to hash existing audio file ${file.name}", error)
                null
            }
        }
        .toMap()

private fun ByteArray.toHex(): String =
    joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
