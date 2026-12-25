// SPDX-License-Identifier: MIT OR Apache-2.0
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import org.gradle.process.ExecOperations

/**
 * Writes the Rust list of the licences screen with cargo-about, without network. The list is kept in the repository, so
 * that a build needs no cargo-about; [VerifyRustLicensesTask] says when it has to be written again.
 */
@Suppress("UNCHECKED_CAST")
abstract class UpdateRustLicensesTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Internal abstract val repository: DirectoryProperty
    @get:Internal abstract val list: RegularFileProperty

    private class Crate(val name: String, val version: String, val url: String) {
        val licenses = sortedSetOf<String>()
        val texts = linkedSetOf<String>()
    }

    @TaskAction
    fun update() {
        val report = temporaryDir.resolve("cargo-about.json")
        exec.exec {
            workingDir(repository)
            commandLine("cargo", "about", "generate", "--locked", "--offline", "--fail", "--format", "json")
            args("-c", "android/licenses/about.toml", "-m", "apps/colorcanyy-ffi/Cargo.toml", "-o", report.path)
        }
        val crates = sortedMapOf<String, Crate>()
        for (license in (JsonSlurper().parse(report, "UTF-8") as Map<String, Any>)["licenses"] as List<Map<String, Any?>>) {
            for (user in license["used_by"] as List<Map<String, Any?>>) {
                val crate = user["crate"] as Map<String, Any?>
                // without a source it is one of this repository, which the screen lists as LightCraft
                val source = crate["source"] as String? ?: continue
                val name = crate["name"] as String
                val version = crate["version"] as String
                val url = crate["repository"] as String? ?: "https://crates.io/crates/$name/$version"
                val listed = crates.getOrPut("$name $version") { Crate(name, version, url) }
                val id = license["id"] as String
                listed.licenses += id
                val directory = File(crate["manifest_path"] as String).parentFile
                if (license["source_path"] != null) listed.texts += clean(license["text"] as String)
                else listed.texts += ownTexts(id, directory, inRepository = source.startsWith("git+")).ifEmpty {
                    // the general text of the licence; one with a gap for the owner cannot say whose work it is
                    val text = clean(license["text"] as String)
                    val authors = (crate["authors"] as List<String>).joinToString { it.substringBefore(" <") }
                    if ("<year>" in text && authors.isNotEmpty()) listOf("Authors: $authors", text) else listOf(text)
                }
            }
        }
        // the same text often differs only in how its lines are broken
        val texts = linkedMapOf<String, String>()
        fun number(text: String): Int {
            val words = text.replace(Regex("\\s+"), " ")
            texts.putIfAbsent(words, text)
            return texts.keys.indexOf(words)
        }
        val rows = crates.values.map {
            linkedMapOf(
                "name" to it.name, "version" to it.version, "license" to it.licenses.joinToString(" AND "), "url" to it.url,
                "texts" to it.texts.map(::number).distinct(),
            )
        }
        fun lines(values: Collection<Any>) = values.joinToString(",\n", "[\n", "\n]") { JsonOutput.toJson(it) }
        list.get().asFile.apply { parentFile.mkdirs() }.writeText("{\"crates\":${lines(rows)},\n\"texts\":${lines(texts.values)}}\n")
        logger.lifecycle("${rows.size} crates, ${texts.size} texts")
    }

    /** What cargo-about did not find or recognise: the files of the package, or of the repository it was taken from. */
    private fun ownTexts(id: String, directory: File, inRepository: Boolean): List<String> {
        if (inRepository) {
            val root = generateSequence(directory) { it.parentFile }.first { File(it, "LICENSE-MIT").exists() }
            val license = File(root, if (id == "MIT") "LICENSE-MIT" else "LICENSE-APACHE")
            return (listOf(license) + listOf(directory, root).map { File(it, "NOTICE") }).filter(File::exists).distinct().map { clean(it.readText()) }
        }
        if (id == "Apache-2.0") return emptyList()
        return directory.listFiles().orEmpty().filter { it.name in setOf("LICENSE", "LICENSE.txt", "LICENSE.md") }.map { clean(it.readText()) }
    }

    private fun clean(text: String) = text.lines().joinToString("\n", transform = String::trimEnd).trim('\n')
}

/** Fails when the committed Rust list is not of the crates that are built into the app. */
@Suppress("UNCHECKED_CAST")
abstract class VerifyRustLicensesTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Internal abstract val repository: DirectoryProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val list: RegularFileProperty

    @TaskAction
    fun verify() {
        // macros run on the computer that builds, so what they need differs between computers and is not in the app
        val built = tree("normal,no-proc-macro")
        val all = tree("normal")
        val crates = (JsonSlurper().parse(list.get().asFile, "UTF-8") as Map<String, Any>)["crates"] as List<Map<String, String>>
        val listed = crates.map { it["name"] + " " + it["version"] }.toSet()
        val missing = built - listed
        val gone = listed - all
        if (missing.isNotEmpty() || gone.isNotEmpty()) throw GradleException(
            "The licences screen does not list the Rust crates of the app. Missing: $missing, gone: $gone. " +
                "Install cargo-about (docs/android.md, section 7), run ./gradlew updateRustLicenses and commit the result.",
        )
    }

    private fun tree(edges: String): Set<String> {
        val tree = ByteArrayOutputStream()
        exec.exec {
            workingDir(repository)
            commandLine("cargo", "tree", "--locked", "-p", "colorcanyy-ffi", "--target", "aarch64-linux-android")
            args("-e", edges, "--prefix", "none", "-f", "{p}")
            standardOutput = tree
        }
        // "name v1.0", then where it is from: nothing for crates.io, an address, or a folder of this repository
        val line = Regex("""(\S+) v(\S+)(?: \((?:https://.*|proc-macro|\*)\))*""")
        return tree.toString(Charsets.UTF_8).lines().mapNotNull(line::matchEntire).map { it.groupValues[1] + " " + it.groupValues[2] }.toSet()
    }
}

val root = rootProject.layout.projectDirectory.dir("..")
val rustList = layout.projectDirectory.file("src/main/res/raw/rust_libraries.json")

tasks.register<UpdateRustLicensesTask>("updateRustLicenses") {
    group = "licences"
    description = "Writes the list of Rust crates and their licences again (needs cargo-about)."
    repository = root
    list = rustList
}
tasks.register<VerifyRustLicensesTask>("verifyRustLicenses") {
    repository = root
    list = rustList
}
