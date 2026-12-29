import com.android.build.api.artifact.SingleArtifact
import com.mikepenz.aboutlibraries.plugin.StrictMode
import javax.inject.Inject
import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.process.ExecOperations

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.aboutlibraries.android)
}

val appId = "com.mertcan.colorcanyy"
val minSdkVersion = 26

// arm64 is for phones, x86_64 for the emulator. For a faster build: -Pcolorcanyy.abis=arm64-v8a
val enabledAbis = providers.gradleProperty("colorcanyy.abis").orElse("arm64-v8a,x86_64").get().split(",")
// Release builds ship only arm64-v8a; x86_64 is only needed for emulator debug runs
val releaseAbis = listOf("arm64-v8a")

android {
    namespace = appId
    // Compose 1.13 needs the 37.1 APIs
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    buildToolsVersion = "37.0.0"
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = appId
        minSdk = minSdkVersion
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug { ndk { abiFilters += enabledAbis } }
        release { ndk { abiFilters += releaseAbis } }
    }

    buildFeatures { compose = true }

    // Play would deliver only the phone's languages, and the app can be set to another one
    bundle { language { enableSplit = false } }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.appcompat)
    implementation(libs.navigation.compose)
    implementation(variantOf(libs.jna) { artifactType("aar") })

    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.junit)
}

// The Kotlin libraries of the licences screen. A licence that is not named here stops the build: check it against
// COLORCANYY.md section 5, and give the screen its text (Licenses.kt).
aboutLibraries {
    offlineMode = true
    collect { includePlatform = false }
    export { excludeFields = setOf("description", "developers", "funding", "organization", "tag") }
    library { requireLicense = true }
    license {
        strictMode = StrictMode.FAIL
        allowedLicenses = setOf("Apache-2.0")
        // JNA may be used under either of its two licences; the app uses it under Apache-2.0
        allowedLicensesMap = mapOf("LGPL-2.1-or-later" to listOf("net.java.dev.jna:jna"))
    }
}

// ... and its Rust crates
apply(from = "../licenses/rust.gradle.kts")

/** The licence files of this repository, for the licences screen. */
abstract class LicenseTextsTask @Inject constructor(private val files: FileSystemOperations) : DefaultTask() {
    /** Resource name to file. */
    @get:Internal abstract val texts: MapProperty<String, File>
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE) val sources get() = texts.map { it.values }
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        files.delete { delete(outputDir) }
        val raw = outputDir.get().dir("raw").asFile.apply { mkdirs() }
        texts.get().forEach { (name, file) -> file.copyTo(raw.resolve("$name.txt")) }
    }
}

/** Builds the Rust engine bridge, one `libcolorcanyy.so` per ABI. */
abstract class CargoNdkTask @Inject constructor(private val exec: ExecOperations, private val files: FileSystemOperations) : DefaultTask() {
    @get:Input abstract val abis: ListProperty<String>
    @get:Input abstract val minSdk: Property<Int>
    @get:Input abstract val cargoArgs: ListProperty<String>
    @get:Internal abstract val repository: DirectoryProperty
    @get:Internal abstract val ndk: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    init {
        // cargo knows best what changed, and is quick when nothing did
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun build() {
        files.delete { delete(outputDir) }
        exec.exec {
            workingDir(repository)
            environment("ANDROID_NDK_HOME", ndk.get().asFile.path)
            commandLine(listOf("cargo", "ndk"))
            args(abis.get().flatMap { listOf("-t", it) })
            args("-P", minSdk.get(), "-o", outputDir.get().asFile.path)
            args("build", "--locked", "-p", "colorcanyy-ffi")
            args(cargoArgs.get())
        }
    }
}

/** Generates the Kotlin side of the bridge from the library just built, so the two always match. */
abstract class UniffiBindingsTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val libraries: DirectoryProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val config: RegularFileProperty
    @get:Internal abstract val repository: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val library = libraries.get().asFile.walk().first { it.name == "libcolorcanyy.so" }
        exec.exec {
            workingDir(repository)
            commandLine("cargo", "run", "--locked", "-p", "colorcanyy-bindgen", "--", "generate", library.path)
            args("--language", "kotlin", "--no-format", "--out-dir", outputDir.get().asFile.path)
        }
    }
}

/** Fails when the app would ask for a permission that is not listed here, whichever library added it. */
abstract class VerifyPermissionsTask : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val mergedManifest: RegularFileProperty
    @get:Input abstract val allowed: SetProperty<String>

    @TaskAction
    fun verify() {
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(mergedManifest.get().asFile)
        val asked = listOf("uses-permission", "uses-permission-sdk-23").flatMap { tag ->
            val nodes = manifest.getElementsByTagName(tag)
            (0 until nodes.length).map { nodes.item(it).attributes }.map { attributes ->
                val upTo = attributes.getNamedItem("android:maxSdkVersion")?.let { " up to API ${it.nodeValue}" }.orEmpty()
                attributes.getNamedItem("android:name").nodeValue + upTo
            }
        }
        val extra = asked - allowed.get()
        if (extra.isNotEmpty()) throw GradleException("The merged manifest asks for permissions the app must not have: $extra")
    }
}

androidComponents {
    onVariants { variant ->
        val suffix = variant.name.replaceFirstChar(Char::uppercase)
        val repositoryDir = rootProject.layout.projectDirectory.dir("..")

        val cargoNdk = tasks.register<CargoNdkTask>("cargoNdk$suffix") {
            abis = if (variant.buildType == "release") releaseAbis else enabledAbis
            minSdk = minSdkVersion
            // `dist` adds link-time optimisation; `bench` is the transfer measurement, never in a release
            cargoArgs = if (variant.buildType == "release") listOf("--profile", "dist") else listOf("--release", "--features", "bench")
            repository = repositoryDir
            ndk = sdkComponents.ndkDirectory
        }
        variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoNdk, CargoNdkTask::outputDir)

        val bindings = tasks.register<UniffiBindingsTask>("uniffiBindings$suffix") {
            libraries = cargoNdk.flatMap { it.outputDir }
            config = repositoryDir.file("apps/colorcanyy-ffi/uniffi.toml")
            repository = repositoryDir
        }
        variant.sources.kotlin?.addGeneratedSourceDirectory(bindings, UniffiBindingsTask::outputDir)

        val verifyPermissions = tasks.register<VerifyPermissionsTask>("verify${suffix}Permissions") {
            mergedManifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
            // androidx.core declares this one for the app itself; it gives access to nothing outside it
            // saving to the gallery needs the other one before Android 10
            allowed = setOf("$appId.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", "android.permission.WRITE_EXTERNAL_STORAGE up to API 28")
        }
        val licenseTexts = tasks.register<LicenseTextsTask>("licenseTexts$suffix") {
            texts = mapOf(
                "license_apache" to "LICENSE-APACHE", "license_mit" to "LICENSE-MIT", "notice" to "NOTICE",
                "license_inter" to "assets/fonts/OFL-Inter.txt", "license_libffi" to "android/licenses/libffi.txt",
                "license_dseg" to "apps/colorcanyy-ffi/fonts/OFL-DSEG.txt", "license_vt323" to "apps/colorcanyy-ffi/fonts/OFL-VT323.txt",
                "license_press_start" to "apps/colorcanyy-ffi/fonts/OFL-PressStart2P.txt",
            ).mapValues { repositoryDir.file(it.value).asFile }
        }
        variant.sources.res?.addGeneratedSourceDirectory(licenseTexts, LicenseTextsTask::outputDir)

        // every APK and AAB goes through a package task, however it is asked for
        tasks.matching { it.name == "check" || it.name == "package$suffix" || it.name == "package${suffix}Bundle" }
            .configureEach { dependsOn(verifyPermissions, "verifyRustLicenses") }
    }
}
