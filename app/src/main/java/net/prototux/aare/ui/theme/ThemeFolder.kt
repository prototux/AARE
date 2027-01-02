package net.prototux.aare.ui.theme

import java.io.File
import java.util.UUID

/** One of people's own themes: a copy made on the phone, or a file they opened. */
internal class OwnTheme(val id: String, val file: ThemeFile, val hasPicture: Boolean = false) {
    /** As it is drawn, but for the phone's colours ([CarThemes.drawn] has those). */
    val spec: CarThemeSpec by lazy { file.spec(id) }
}

/** An own theme whose file can't be read any more, and why. */
internal class BrokenTheme(val id: String, val name: String, val reason: String)

/** The folder own themes are kept in: a file each, its pictures beside it. */
internal class ThemeFolder(private val dir: File) {
    class Content(val themes: List<OwnTheme>, val broken: List<BrokenTheme>)

    /** Every theme in it, oldest first. */
    fun read(): Content {
        val themes = ArrayList<OwnTheme>()
        val broken = ArrayList<BrokenTheme>()
        for (f in dir.listFiles { f -> f.name.endsWith(JSON) }.orEmpty().sortedBy { it.name }) {
            val id = f.name.removeSuffix(JSON)
            var name = ""
            try {
                val json = FieldReader.parse(f.readText())
                name = json.optString("name")
                themes += OwnTheme(id, ReadTheme.parse(json).file, hasPicture = picture(id, night = true).exists() || picture(id, night = false).exists())
            } catch (e: Exception) {
                broken += BrokenTheme(id, name, e.message ?: e.javaClass.simpleName)
            }
        }
        return Content(themes, broken)
    }

    fun write(theme: OwnTheme) = replace(File(dir, theme.id + JSON)) { it.writeText(theme.file.toJson().toString(2)) }

    fun writePictures(id: String, pictures: ThemePictures) {
        for ((night, bytes) in listOf(true to pictures.night, false to pictures.day)) {
            if (bytes == null) picture(id, night).delete() else replace(picture(id, night)) { it.writeBytes(bytes) }
        }
    }

    fun pictures(id: String) = ThemePictures(picture(id, night = true).bytes(), picture(id, night = false).bytes())

    fun picture(id: String, night: Boolean) = File(dir, "$id-${if (night) "night" else "day"}.picture")

    fun delete(id: String) {
        File(dir, id + JSON).delete()
        picture(id, night = true).delete()
        picture(id, night = false).delete()
    }

    private fun File.bytes(): ByteArray? = if (exists()) readBytes() else null

    /** To a temporary file first: a full disk doesn't leave half a theme. */
    private fun replace(file: File, write: (File) -> Unit) {
        dir.mkdirs()
        val tmp = File(dir, "${file.name}.tmp")
        try {
            write(tmp)
            check(tmp.renameTo(file)) { "can't write ${file.name}" }
        } finally {
            tmp.delete()
        }
    }

    companion object {
        private const val JSON = ".json"
        const val PREFIX = "own-"

        /** A file name of letters and digits, in order of creation. */
        fun newId() = PREFIX + System.currentTimeMillis().toString(36) + UUID.randomUUID().toString().take(4)

        /** Whether [id] can be one of these: it becomes a file name, and a backup file could say anything. */
        fun isId(id: String) = ID.matches(id)
        private val ID = Regex("$PREFIX[a-z0-9]{1,40}")
    }
}
