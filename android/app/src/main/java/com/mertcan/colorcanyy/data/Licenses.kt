package com.mertcan.colorcanyy.data

import android.content.res.Resources
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import com.mertcan.colorcanyy.R
import org.json.JSONObject

/** Whose licence it is, in the order of the screen. */
enum class LicenseGroup(@StringRes val label: Int) {
    App(R.string.licenses_app),
    Rust(R.string.licenses_rust),
    Android(R.string.licenses_android),
    Fonts(R.string.licenses_fonts),
}

class LicenseEntry(
    val group: LicenseGroup,
    val name: String,
    /** Empty where there is none to give. */
    val version: String,
    val license: String,
    val source: String,
    val texts: List<String>,
    /** What must be said besides the licence, in the words it was given in, so it is never translated. */
    val note: String? = null,
) {
    /** The same whenever the app is started, as long as the component is. */
    val id = "$group $name $version"
    val detail = listOf(version, license).filter(String::isNotEmpty).joinToString(" · ")

    fun matches(query: String) = listOfNotNull(name, detail, note).any { it.contains(query.trim(), ignoreCase = true) }
}

const val SOURCE_CODE = "https://github.com/canyy06/colorcanyy"
const val LIGHTCRAFT = "https://github.com/storytold/lightcraft"
private const val APACHE = "Apache-2.0"
private const val OURS = "MIT OR Apache-2.0"
private const val JNA = "net.java.dev.jna:jna"

/** Everything the app is made of. The Rust list is written by `./gradlew updateRustLicenses`, the Android one by every build. */
fun readLicenses(resources: Resources, appVersion: String, engineVersion: String): List<LicenseEntry> {
    fun text(@RawRes id: Int) = resources.openRawResource(id).bufferedReader().use { it.readText() }
    val apache = text(R.raw.license_apache)
    val mit = text(R.raw.license_mit)

    val rust = JSONObject(text(R.raw.rust_libraries))
    val rustTexts = rust.getJSONArray("texts").run { List(length(), ::getString) }
    val crates = rust.getJSONArray("crates").objects().map { crate ->
        val license = crate.getString("license")
        LicenseEntry(
            LicenseGroup.Rust, crate.getString("name"), crate.getString("version"), license, crate.getString("url"),
            crate.getJSONArray("texts").run { List(length()) { rustTexts[getInt(it)] } },
            note = "This software is based in part on the work of the Independent JPEG Group.".takeIf { "IJG" in license },
        )
    }
    val libraries = JSONObject(text(R.raw.aboutlibraries)).getJSONArray("libraries").objects().map { library ->
        val id = library.getString("uniqueId")
        val licenses = library.getJSONArray("licenses").run { List(length(), ::getString) }
        // the build lets no other one through (aboutLibraries in build.gradle.kts), so this text is the right one
        check(APACHE in licenses) { "$id: $licenses" }
        LicenseEntry(
            LicenseGroup.Android, library.getString("name"), id + " " + library.getString("artifactVersion"), APACHE,
            library.getJSONObject("scm").getString("url"), listOf(apache),
            note = "Dual-licensed: ${licenses.joinToString(" or ")}. Used under $APACHE.".takeIf { licenses.size > 1 },
        )
    }
    val others = listOf(
        LicenseEntry(LicenseGroup.App, "ColorCanyy: Photo Editor", appVersion, OURS, SOURCE_CODE, listOf(mit, apache)),
        LicenseEntry(LicenseGroup.App, "LightCraft", engineVersion, OURS, LIGHTCRAFT, listOf(text(R.raw.notice), mit, apache)),
        LicenseEntry(LicenseGroup.Rust, "Rust standard library", "", APACHE, "https://github.com/rust-lang/rust", listOf(apache)),
        LicenseEntry(LicenseGroup.Android, "Material Symbols", "", APACHE, "https://github.com/google/material-design-icons", listOf(apache)),
        // built into JNA, whose own entry does not say so
        LicenseEntry(
            LicenseGroup.Android, "libffi", libraries.map { it.version }.first { it.startsWith("$JNA ") }, "MIT",
            "https://github.com/libffi/libffi", listOf(text(R.raw.license_libffi)),
        ),
        LicenseEntry(LicenseGroup.Fonts, "Inter", "", "OFL-1.1", "https://github.com/rsms/inter", listOf(text(R.raw.license_inter))),
        // those of the date stamp, which are in the engine
        LicenseEntry(LicenseGroup.Fonts, "DSEG", "0.46", "OFL-1.1", "https://github.com/keshikan/DSEG", listOf(text(R.raw.license_dseg))),
        LicenseEntry(LicenseGroup.Fonts, "VT323", "", "OFL-1.1", "https://github.com/google/fonts/tree/main/ofl/vt323", listOf(text(R.raw.license_vt323))),
        LicenseEntry(LicenseGroup.Fonts, "Press Start 2P", "", "OFL-1.1", "https://github.com/google/fonts/tree/main/ofl/pressstart2p", listOf(text(R.raw.license_press_start))),
    )
    return (others + crates + libraries).sortedWith(compareBy<LicenseEntry> { it.group }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}
