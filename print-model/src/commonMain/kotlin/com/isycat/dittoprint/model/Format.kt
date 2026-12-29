package com.isycat.dittoprint.model

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import kotlinx.serialization.Serializable

/** A dittoPRINT file: YAML, with the version of the format first. */
object PrintFormat {
    const val EXTENSION = "dittoprint"
    const val VERSION = 1

    @Serializable
    private data class File(val dittoprint: Int, val document: PrintDocument)

    @Serializable
    private data class Header(val dittoprint: Int)

    private val yaml = Yaml(configuration = YamlConfiguration(encodeDefaults = false, strictMode = false))

    fun write(document: PrintDocument): String = yaml.encodeToString(File.serializer(), File(VERSION, document)) + "\n"

    /** The document in [text]. Throws IllegalArgumentException, saying why, where it does not read. */
    fun read(text: String): PrintDocument {
        val version = try {
            yaml.decodeFromString(Header.serializer(), text).dittoprint
        } catch (e: Exception) {
            throw IllegalArgumentException("it is not a dittoPRINT document", e)
        }
        require(version <= VERSION) { "it was saved by a newer dittoPRINT (format $version, this one reads $VERSION)" }
        return try {
            yaml.decodeFromString(File.serializer(), text).document
        } catch (e: Exception) {
            throw IllegalArgumentException("the document does not read: ${e.message}", e)
        }
    }
}
