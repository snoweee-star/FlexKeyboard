package com.flexkey.keyboard.profile

import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout

/** How the keyboard behaves for an app (FR-40). */
enum class ProfileKind(val label: String) {
    DEFAULT("Default"),
    CODE("Code editor"),
    TERMINAL("Terminal"),
}

/** Which smart editing rules (TextOps) are active. Pair insertion by the `()` `[]` `{}` keys is always on. */
data class TextRules(
    val wrap: Boolean,
    val skipClose: Boolean,
    val pairDelete: Boolean,
    val autoIndent: Boolean,
    val smartBackspace: Boolean,
) {
    companion object {
        val ALL = TextRules(true, true, true, true, true)
        val NONE = TextRules(false, false, false, false, false)
    }
}

/** Picks a profile from the app's package name (`EditorInfo.packageName`). Pure Kotlin. */
object Profiles {
    /** Best-known apps; anything else is [ProfileKind.DEFAULT]. Users can override per package in Settings. */
    private val builtIn = mapOf(
        "com.termux" to ProfileKind.TERMINAL,
        "com.foxdebug.acode" to ProfileKind.CODE,
        "com.foxdebug.acodefree" to ProfileKind.CODE,
        "com.rhmsoft.code" to ProfileKind.CODE,
        "com.aor.droidedit" to ProfileKind.CODE,
    )

    /** Editors that auto-indent on their own, so our auto-indent would indent twice. */
    private val selfIndenting = setOf("com.foxdebug.acode", "com.foxdebug.acodefree")

    fun kindFor(packageName: String?, overrides: Map<String, ProfileKind> = emptyMap()): ProfileKind =
        packageName?.let { overrides[it] ?: builtIn[it] } ?: ProfileKind.DEFAULT

    /**
     * Default keeps every rule on (the behavior the user tested and sealed), terminals turn them all
     * off, code editors keep them on except auto-indent in editors that indent themselves.
     */
    fun rulesFor(kind: ProfileKind, packageName: String?): TextRules = when (kind) {
        ProfileKind.DEFAULT -> TextRules.ALL
        ProfileKind.TERMINAL -> TextRules.NONE
        ProfileKind.CODE -> if (packageName in selfIndenting) TextRules.ALL.copy(autoIndent = false) else TextRules.ALL
    }

    /** The terminal layout: the normal layout plus a row of `| ~ $`, the arrow keys, Home and End. */
    fun terminalLayout(base: Layout): Layout = base.copy(
        rows = base.rows + listOf(
            listOf(
                Key("|"), Key("~"), Key("$"),
                Key("←", action = "key.left"), Key("↓", action = "key.down"),
                Key("↑", action = "key.up"), Key("→", action = "key.right"),
                Key("home", action = "key.home"), Key("end", action = "key.end"),
            ),
        ),
    )

    // Overrides are stored as lines of "package=KIND".
    fun encode(overrides: Map<String, ProfileKind>): String =
        overrides.entries.joinToString("\n") { "${it.key}=${it.value.name}" }

    fun decode(text: String?): Map<String, ProfileKind> =
        text.orEmpty().lineSequence().mapNotNull { line ->
            val pkg = line.substringBefore('=', "").trim()
            val kind = ProfileKind.entries.firstOrNull { it.name == line.substringAfter('=', "").trim() }
            if (pkg.isNotEmpty() && kind != null) pkg to kind else null
        }.toMap()
}
