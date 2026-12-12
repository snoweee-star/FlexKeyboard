package com.flexkey.keyboard.layout

import android.content.Context
import com.flexkey.keyboard.model.Layout
import java.io.File

/**
 * Where the active layout comes from: an imported custom file if there is one and it is valid,
 * otherwise the built-in `assets/layouts/main.json`. [load] never throws (NFR-07).
 */
class LayoutRepository(private val context: Context) {
    class Loaded(val layout: Layout, /** Why a custom layout was ignored, or null. */ val customError: String?)

    private val customFile get() = File(context.filesDir, "custom_layout.json")

    fun hasCustom() = customFile.exists()

    fun builtinText(): String =
        context.assets.open("layouts/main.json").bufferedReader().use { it.readText() }

    fun load(): Loaded {
        if (hasCustom()) {
            try {
                return Loaded(LayoutLoader.parse(customFile.readText()), null)
            } catch (e: LayoutException) {
                return Loaded(LayoutLoader.load(context), "Custom layout ignored: ${e.message}")
            } catch (e: java.io.IOException) {
                return Loaded(LayoutLoader.load(context), "Custom layout ignored: could not read the file")
            }
        }
        return Loaded(LayoutLoader.load(context), null)
    }

    /** The JSON text of the layout the keyboard is using now (for export). */
    fun activeText(): String =
        if (hasCustom() && load().customError == null) customFile.readText() else builtinText()

    /** Validates [text] and, only if it is a good layout, makes it the active one. Throws [LayoutException]. */
    fun import(text: String) {
        LayoutLoader.parse(text) // throws if invalid; the current layout stays untouched
        customFile.writeText(text)
    }

    /** Saves an edited [layout] as the active one. It goes through the same validation as an import. */
    fun save(layout: Layout) = import(LayoutLoader.toJson(layout))

    /** Goes back to the built-in layout. */
    fun reset() {
        customFile.delete()
    }
}
