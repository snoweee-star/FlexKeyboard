package com.flexkey.keyboard.layout

import android.content.Context
import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout
import com.flexkey.keyboard.model.PopupItem
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A layout file is invalid. [message] says where and why, and is shown to the user. */
class LayoutException(message: String) : Exception(message)

object LayoutLoader {
    private const val MAX_ROWS = 12
    private const val MAX_KEYS_PER_ROW = 20
    private const val MAX_LABEL = 12
    private const val MAX_POPUP = 8
    private const val MAX_WIDTH = 8.0
    private const val MAX_TEXT = 200
    private const val MAX_ACTION = 40

    /** The built-in layout from assets. */
    fun load(context: Context, name: String = "main"): Layout =
        parse(context.assets.open("layouts/$name.json").bufferedReader().use { it.readText() })

    /** Parses and validates a layout. Throws [LayoutException] with a readable reason; nothing else escapes. */
    fun parse(text: String): Layout {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw LayoutException("Not valid JSON: ${e.message?.lineSequence()?.firstOrNull() ?: "parse error"}")
        }
        val name = root.optString("name", "").ifBlank { throw LayoutException("Missing \"name\"") }
        val rowsJson = root.optJSONArray("rows") ?: throw LayoutException("Missing \"rows\" array")
        if (rowsJson.length() == 0) throw LayoutException("\"rows\" is empty")
        if (rowsJson.length() > MAX_ROWS) throw LayoutException("Too many rows (max $MAX_ROWS)")
        val rows = (0 until rowsJson.length()).map { r ->
            val keysJson = rowsJson.optJSONArray(r) ?: throw LayoutException("Row ${r + 1} is not an array")
            if (keysJson.length() == 0) throw LayoutException("Row ${r + 1} is empty")
            if (keysJson.length() > MAX_KEYS_PER_ROW) throw LayoutException("Row ${r + 1} has too many keys (max $MAX_KEYS_PER_ROW)")
            (0 until keysJson.length()).map { k -> parseKey(keysJson.optJSONObject(k), r + 1, k + 1) }
        }
        return Layout(name, rows)
    }

    /** Layout as pretty JSON that [parse] reads back to an equal layout. */
    fun toJson(layout: Layout): String {
        val rows = JSONArray()
        for (row in layout.rows) {
            val keys = JSONArray()
            for (k in row) keys.put(keyJson(k))
            rows.put(keys)
        }
        return JSONObject().put("name", layout.name).put("rows", rows).toString(2)
    }

    private fun keyJson(k: Key): JSONObject {
        val o = JSONObject().put("label", k.label)
        if (k.w != 1f) o.put("w", k.w.toDouble())
        k.text?.let { o.put("text", it) }
        k.action?.let { o.put("action", it) }
        if (k.snippets) o.put("snippets", true)
        if (k.popup.isNotEmpty()) {
            val items = JSONArray()
            for (p in k.popup) {
                if (p.action == null && p.text == p.label) {
                    items.put(p.label) // plain "type this" entries stay a bare string
                } else {
                    val po = JSONObject().put("label", p.label)
                    p.text?.let { po.put("text", it) }
                    p.action?.let { po.put("action", it) }
                    items.put(po)
                }
            }
            o.put("popup", items)
        }
        return o
    }

    private fun parseKey(o: JSONObject?, row: Int, col: Int): Key {
        val where = "Row $row, key $col"
        o ?: throw LayoutException("$where is not an object")
        val label = o.optString("label", "")
        if (label.isEmpty()) throw LayoutException("$where has no \"label\"")
        if (label.length > MAX_LABEL) throw LayoutException("$where: label \"$label\" is longer than $MAX_LABEL characters")
        val w = o.optDouble("w", 1.0)
        if (w.isNaN() || w <= 0.0 || w > MAX_WIDTH) throw LayoutException("$where (\"$label\"): \"w\" must be between 0 and $MAX_WIDTH")
        val popup = o.optJSONArray("popup")?.let { parsePopup(it, where) } ?: emptyList()
        val text = if (o.has("text")) o.getString("text") else null
        val action = if (o.has("action")) o.getString("action") else null
        if (text != null && text.length > MAX_TEXT) throw LayoutException("$where (\"$label\"): \"text\" is longer than $MAX_TEXT characters")
        if (action != null && action.length > MAX_ACTION) throw LayoutException("$where (\"$label\"): \"action\" is too long")
        return Key(label, w.toFloat(), popup, o.optBoolean("snippets", false), text, action)
    }

    private fun parsePopup(a: JSONArray, where: String): List<PopupItem> {
        if (a.length() > MAX_POPUP) throw LayoutException("$where: popup has more than $MAX_POPUP items")
        return (0 until a.length()).map { i ->
            when (val v = a.get(i)) {
                is JSONObject -> {
                    val label = v.optString("label", "")
                    if (label.isEmpty()) throw LayoutException("$where: popup item ${i + 1} has no \"label\"")
                    val text = if (v.has("text")) v.getString("text") else null
                    val action = if (v.has("action")) v.getString("action") else null
                    if (text == null && action == null) {
                        throw LayoutException("$where: popup item \"$label\" needs \"text\" or \"action\"")
                    }
                    PopupItem(label, text, action)
                }
                is String -> if (v.isEmpty()) throw LayoutException("$where: popup item ${i + 1} is empty") else PopupItem(v, v)
                else -> throw LayoutException("$where: popup item ${i + 1} must be a string or an object")
            }
        }
    }
}
