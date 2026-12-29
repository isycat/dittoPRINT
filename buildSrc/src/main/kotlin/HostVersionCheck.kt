import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Fails where the card kit (isycat/card-studio) was built with another editor host than [host], this program's. A card plugin
 * has the kit's host, so the two would look and act differently, and its Skia would not be the program's.
 */
@DisableCachingByDefault(because = "it only compares versions")
abstract class HostVersionCheck : DefaultTask() {
    @get:Input
    abstract val host: Property<String>

    /** What the program is built with. */
    @get:Internal
    abstract val libraries: Property<ResolvedComponentResult>

    @TaskAction
    fun check() {
        val seen = LinkedHashSet<ResolvedComponentResult>()
        val next = ArrayDeque(listOf(libraries.get()))
        val asked = LinkedHashMap<String, String>()
        while (next.isNotEmpty()) {
            val component = next.removeFirst()
            if (!seen.add(component)) continue
            for (dependency in component.dependencies.filterIsInstance<ResolvedDependencyResult>()) {
                next += dependency.selected
                val wanted = dependency.requested as? ModuleComponentSelector ?: continue
                if (component.isOfTheKit() && wanted.group == "com.isycat" && wanted.module.startsWith("editor-module-")) {
                    asked["${component.id.displayName} -> ${wanted.module}"] = wanted.version
                }
            }
        }
        if (asked.isEmpty()) throw GradleException("no library of the card kit asks for the editor host: the check finds nothing")
        val other = asked.filterValues { it != host.get() }
        if (other.isNotEmpty()) {
            throw GradleException(
                "dittoPRINT has editor host ${host.get()}, the card kit another. Raise editorHost in card-studio's " +
                    "gradle/host.gradle.kts:\n" + other.entries.joinToString("\n") { (what, version) -> "  $what $version" },
            )
        }
    }

    private fun ResolvedComponentResult.isOfTheKit() = when (val id = id) {
        is ModuleComponentIdentifier -> id.group == "com.isycat.cardstudio"
        is ProjectComponentIdentifier -> moduleVersion?.group == "com.isycat.cardstudio"
        else -> false
    }
}
