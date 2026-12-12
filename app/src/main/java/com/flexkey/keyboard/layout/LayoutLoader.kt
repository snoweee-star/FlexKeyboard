package com.flexkey.keyboard.layout

import android.content.Context
import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout
import org.json.JSONObject

object LayoutLoader {
    fun load(context: Context, name: String = "main"): Layout {
        val text = context.assets.open("layouts/$name.json").bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        val rowsJson = root.getJSONArray("rows")
        val rows = (0 until rowsJson.length()).map { r ->
            val keysJson = rowsJson.getJSONArray(r)
            (0 until keysJson.length()).map { k ->
                val o = keysJson.getJSONObject(k)
                Key(o.getString("label"), o.optDouble("w", 1.0).toFloat())
            }
        }
        return Layout(root.getString("name"), rows)
    }
}
