package com.flexkey.keyboard.settings

import com.flexkey.keyboard.profile.ProfileKind

/** Indent unit for auto-indent / smart backspace. */
enum class IndentUnit(val text: String, val label: String) {
    TWO_SPACES("  ", "2 spaces"),
    FOUR_SPACES("    ", "4 spaces"),
    TAB("\t", "Tab"),
}

enum class KeyboardTheme(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    AMOLED("Black"),
    SOLARIZED("Solarized"),
}

/** Which built-in snippet pack the `tab` hold-popup offers (FR-32). */
enum class SnippetPack(val label: String) {
    JS_TS("JS/TS"),
    JAVA("Java"),
    KOTLIN("Kotlin"),
    PYTHON("Python"),
}

/** Allowed ranges, shared by the store (clamping) and the settings UI (sliders). */
object SettingsRange {
    val slop = 0.2f..1.0f // x pressed key width
    val stepDp = 10f..40f
    val heightPercent = 60..140
    val sidePaddingDp = 0f..30f
    val bottomPaddingDp = 0f..64f
}

/**
 * User settings. **The defaults are the sealed behavior in AGENTS.md** (slop 0.5, step 18dp,
 * 100% height, 10dp side margin, 2-space indent). Pure Kotlin: no android imports.
 */
data class FlexSettings(
    val slop: Float = 0.5f,
    val stepDp: Float = 18f,
    val haptic: Boolean = true,
    val heightPercent: Int = 100,
    val sidePaddingDp: Float = 10f,
    /** Empty strip under the keys, for ROMs (e.g. LineageOS) whose navigation bar overlaps the keyboard. 0 = none. */
    val bottomPaddingDp: Float = 0f,
    val indent: IndentUnit = IndentUnit.TWO_SPACES,
    val theme: KeyboardTheme = KeyboardTheme.DARK,
    val snippetPack: SnippetPack = SnippetPack.KOTLIN,
    /** Also record copies made in other apps. Off by default: reading the clipboard makes Android show a toast on every copy. */
    val recordOtherApps: Boolean = false,
    /** Per-app profile choices by package name; apps not listed use the built-in rules (FR-40). */
    val profileOverrides: Map<String, ProfileKind> = emptyMap(),
    /** Active layout preset (`main`, `dev`, `terminal`, `vim`, `markdown`); changed from the top bar or Settings. */
    val layoutName: String = "main",
    /** Compact mode hides the symbol row (R1) and the action row (R7). */
    val compact: Boolean = false,
)
