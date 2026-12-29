import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fails where the Windows program's [directory] holds anything but [program] and `plugins`, where the program has no
 * icon, or where Windows would look for a library beside it as it starts.
 */
@DisableCachingByDefault(because = "It is quicker than its cache")
abstract class WindowsProgramCheck : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val directory: DirectoryProperty

    @get:Input
    abstract val program: Property<String>

    @TaskAction
    fun check() {
        val files = directory.get().asFile.listFiles().orEmpty()
        val loose = files.map { it.name }.filter { it != program.get() && it != "plugins" }
        check(loose.isEmpty()) { "Loose files beside ${program.get()}: ${loose.sorted().joinToString()}" }
        val image = WindowsImage(files.single { it.name == program.get() })
        val types = image.resourceTypes()
        check(WindowsResources.RT_ICON in types && WindowsResources.RT_GROUP_ICON in types) { "${program.get()} has no icon" }
        val carried = image.imports().filter { it.startsWith("skiko", ignoreCase = true) }
        check(carried.isEmpty()) { "${program.get()} needs ${carried.joinToString()} beside it to start" }
    }
}

/** What the check reads of a 64-bit Windows program. */
private class WindowsImage(file: File) {
    private val bytes: ByteBuffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    private val header = bytes.getInt(0x3c)
    private val optional = header + 24
    private val sections = optional + bytes.getShort(header + 20)

    /** The ids of the types of resources it has. */
    fun resourceTypes(): Set<Int> {
        val root = directory(2) ?: return emptySet()
        val named = bytes.getShort(root + 12)
        val numbered = bytes.getShort(root + 14)
        return (0 until numbered).map { bytes.getInt(root + 16 + 8 * (named + it)) }.toSet()
    }

    /** The libraries Windows loads before the program starts. */
    fun imports(): List<String> {
        val table = directory(1) ?: return emptyList()
        return generateSequence(table) { it + 20 }.map { bytes.getInt(it + 12) }.takeWhile { it != 0 }.map { text(place(it)) }.toList()
    }

    /** Where data directory [index] is in the file; null where the program has none. */
    private fun directory(index: Int): Int? = bytes.getInt(optional + 112 + 8 * index).takeIf { it != 0 }?.let(::place)

    /** Where [address], as the program is loaded, is in the file. */
    private fun place(address: Int): Int {
        for (section in 0 until bytes.getShort(header + 6)) {
            val at = sections + 40 * section
            val start = bytes.getInt(at + 12)
            if (address in start until start + maxOf(bytes.getInt(at + 8), bytes.getInt(at + 16))) return address - start + bytes.getInt(at + 20)
        }
        error("No section holds address $address")
    }

    private fun text(at: Int): String = buildString {
        var next = at
        while (bytes.get(next) != 0.toByte()) append(bytes.get(next++).toInt().toChar())
    }
}
