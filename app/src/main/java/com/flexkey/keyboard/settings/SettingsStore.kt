package com.flexkey.keyboard.settings

import android.content.Context
import android.content.SharedPreferences
import com.flexkey.keyboard.profile.Presets
import com.flexkey.keyboard.profile.Profiles

/** Persists [FlexSettings] in SharedPreferences (read synchronously by the IME, live via a listener). */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): FlexSettings {
        val d = FlexSettings()
        return FlexSettings(
            slop = prefs.getFloat(SLOP, d.slop).coerceIn(SettingsRange.slop),
            stepDp = prefs.getFloat(STEP, d.stepDp).coerceIn(SettingsRange.stepDp),
            haptic = prefs.getBoolean(HAPTIC, d.haptic),
            heightPercent = prefs.getInt(HEIGHT, d.heightPercent).coerceIn(SettingsRange.heightPercent),
            sidePaddingDp = prefs.getFloat(SIDE_PAD, d.sidePaddingDp).coerceIn(SettingsRange.sidePaddingDp),
            bottomPaddingDp = prefs.getFloat(BOTTOM_PAD, d.bottomPaddingDp).coerceIn(SettingsRange.bottomPaddingDp),
            indent = enumOr(prefs.getString(INDENT, null), d.indent),
            theme = enumOr(prefs.getString(THEME, null), d.theme),
            snippetPack = enumOr(prefs.getString(SNIPPETS, null), d.snippetPack),
            recordOtherApps = prefs.getBoolean(RECORD_OTHER, d.recordOtherApps),
            profileOverrides = Profiles.decode(prefs.getString(PROFILES, null)),
            layoutName = prefs.getString(LAYOUT_NAME, d.layoutName)?.takeIf { it in Presets.names } ?: d.layoutName,
            compact = prefs.getBoolean(COMPACT, d.compact),
        )
    }

    fun save(s: FlexSettings) {
        prefs.edit()
            .putFloat(SLOP, s.slop)
            .putFloat(STEP, s.stepDp)
            .putBoolean(HAPTIC, s.haptic)
            .putInt(HEIGHT, s.heightPercent)
            .putFloat(SIDE_PAD, s.sidePaddingDp)
            .putFloat(BOTTOM_PAD, s.bottomPaddingDp)
            .putString(INDENT, s.indent.name)
            .putString(THEME, s.theme.name)
            .putString(SNIPPETS, s.snippetPack.name)
            .putBoolean(RECORD_OTHER, s.recordOtherApps)
            .putString(PROFILES, Profiles.encode(s.profileOverrides))
            .putString(LAYOUT_NAME, s.layoutName)
            .putBoolean(COMPACT, s.compact)
            .apply()
    }

    /** Bumped when the layout file changes, so the running keyboard reloads it. */
    fun layoutRevision(): Int = prefs.getInt(LAYOUT_REV, 0)

    fun bumpLayoutRevision() = prefs.edit().putInt(LAYOUT_REV, layoutRevision() + 1).apply()

    /** Keep a strong reference to [listener]: SharedPreferences only holds it weakly. */
    fun register(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregister(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default

    private companion object {
        const val FILE = "flexkey_settings"
        const val SLOP = "slop"
        const val STEP = "step_dp"
        const val HAPTIC = "haptic"
        const val HEIGHT = "height_percent"
        const val SIDE_PAD = "side_padding_dp"
        const val BOTTOM_PAD = "bottom_padding_dp"
        const val INDENT = "indent"
        const val THEME = "theme"
        const val SNIPPETS = "snippet_pack"
        const val LAYOUT_REV = "layout_revision"
        const val RECORD_OTHER = "record_other_apps"
        const val PROFILES = "profile_overrides"
        const val LAYOUT_NAME = "layout_name"
        const val COMPACT = "compact"
    }
}
