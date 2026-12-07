import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

abstract class PatchDebDesktopEntry : Action<Task> {

    @get:Inject
    abstract val exec: ExecOperations

    override fun execute(task: Task) {
        val mainClass = task.inputs.properties.getValue("launcherMainClass") as String
        val packages = task.outputs.files.asFileTree.matching { include("*.deb") }

        for (deb in packages)
            patch(deb, mainClass.replace('.', '-'))
    }

    private fun patch(deb: File, wmClass: String) {
        val work = Files.createTempDirectory(deb.parentFile.toPath(), ".desktop-entry-").toFile()

        try {
            val root = work.resolve("root")
            exec.exec { commandLine("dpkg-deb", "--raw-extract", deb, root) }

            var changed = false
            for (entry in root.walkTopDown().filter { it.isFile && it.extension == "desktop" }) {
                val lines = entry.readLines().toMutableList()
                val header = lines.indexOf("[Desktop Entry]")

                if (header < 0 || lines.any { it.startsWith("StartupWMClass=") })
                    continue

                lines.add(header + 1, "StartupWMClass=$wmClass")
                entry.writeText(lines.joinToString("\n", postfix = "\n"))

                changed = true
            }

            if (changed) {
                val rebuilt = work.resolve(deb.name)

                exec.exec { commandLine("dpkg-deb", "--build", "--root-owner-group", root, rebuilt) }
                Files.move(rebuilt.toPath(), deb.toPath(), REPLACE_EXISTING)
            }
        } finally {
            work.deleteRecursively()
        }
    }
}

tasks.matching { it.name == "packageDeb" || it.name == "packageReleaseDeb" }.configureEach {
    doLast(objects.newInstance<PatchDebDesktopEntry>())
}