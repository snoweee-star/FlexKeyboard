package com.flexkey.keyboard.model

data class Key(val label: String, val w: Float = 1f)

data class Layout(val name: String, val rows: List<List<Key>>)
