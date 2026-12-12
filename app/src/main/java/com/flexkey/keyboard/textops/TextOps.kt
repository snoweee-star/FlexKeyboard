package com.flexkey.keyboard.textops

sealed interface Edit {
    data class Replace(val text: String) : Edit
    data object SkipOver : Edit
    data object DeletePair : Edit
    data object None : Edit
}

class TextOps {
    private val pairs = mapOf('(' to ')', '[' to ']', '{' to '}')

    fun wrap(open: Char, close: Char, selected: String?): Edit =
        if (selected.isNullOrEmpty())
            Edit.None
        else
            Edit.Replace("$open$selected$close")
}
