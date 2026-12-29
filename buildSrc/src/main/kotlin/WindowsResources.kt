import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Writes the resources of a Windows program as a compiled resource file (.res), which the linker puts into the program:
 * its [icon], every file under [carried] by its path, and every file under [runtime], which has to be on disk as the
 * program runs. `RUNTIME` lists the latter: a line with a hash of them all, then their paths.
 */
@CacheableTask
abstract class WindowsResources : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val icon: RegularFileProperty

    /** Directories whose files the program reads from itself. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val carried: ConfigurableFileCollection

    /** Directories whose files the program unpacks before it uses them. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val runtime: ConfigurableFileCollection

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        val out = ByteArrayOutputStream()
        // An empty resource first: it marks the file as one of 32-bit resources.
        out.resource(id(0), id(0), ByteArray(0), flags = 0, language = 0)
        icon(out, icon.get().asFile.readBytes())
        for ((path, file) in files(carried)) out.data(path, file.readBytes())
        val unpacked = files(runtime)
        val hash = MessageDigest.getInstance("SHA-256")
        for ((path, file) in unpacked) {
            val bytes = file.readBytes()
            hash.update(path.toByteArray())
            hash.update(bytes)
            out.data(path, bytes)
        }
        val name = hash.digest().joinToString("") { "%02x".format(it) }.take(16)
        out.data("RUNTIME", (listOf(name) + unpacked.keys).joinToString("\n").toByteArray())
        output.get().asFile.writeBytes(out.toByteArray())
    }

    private fun files(directories: ConfigurableFileCollection): Map<String, File> = directories.files.flatMap { directory ->
        directory.walkTopDown().filter { it.isFile }.map { it.relativeTo(directory).invariantSeparatorsPath to it }
    }.sortedBy { it.first }.toMap()

    /** Each picture of [ico] as a resource of its own, and the group that names them, the file's icon. */
    private fun icon(out: ByteArrayOutputStream, ico: ByteArray) {
        val file = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN)
        val count = file.getShort(4).toInt()
        val group = ByteBuffer.allocate(6 + 14 * count).order(ByteOrder.LITTLE_ENDIAN)
        group.put(ico, 0, 6)
        for (picture in 0 until count) {
            val entry = 6 + 16 * picture
            val size = file.getInt(entry + 8)
            val at = file.getInt(entry + 12)
            out.resource(id(RT_ICON), id(picture + 1), ico.copyOfRange(at, at + size))
            group.put(ico, entry, 12).putShort((picture + 1).toShort())
        }
        out.resource(id(RT_GROUP_ICON), id(1), group.array())
    }

    private fun ByteArrayOutputStream.data(path: String, bytes: ByteArray) = resource(id(RT_RCDATA), name(path), bytes)

    private fun ByteArrayOutputStream.resource(type: ByteArray, name: ByteArray, data: ByteArray, flags: Int = 0x1030, language: Int = 0x0409) {
        val names = padded(type + name)
        val head = ByteBuffer.allocate(8 + names.size + 16).order(ByteOrder.LITTLE_ENDIAN)
        head.putInt(data.size).putInt(head.capacity()).put(names).putInt(0).putShort(flags.toShort()).putShort(language.toShort()).putInt(0).putInt(0)
        write(head.array())
        write(padded(data))
    }

    private fun padded(bytes: ByteArray) = bytes.copyOf((bytes.size + 3) / 4 * 4)

    private fun id(id: Int): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putShort(-1).putShort(id.toShort()).array()

    /** Windows looks a resource up by its name in capitals. */
    private fun name(name: String): ByteArray = (name.uppercase() + "\u0000").toByteArray(Charsets.UTF_16LE)

    companion object {
        const val RT_ICON = 3
        const val RT_RCDATA = 10
        const val RT_GROUP_ICON = 14
    }
}
