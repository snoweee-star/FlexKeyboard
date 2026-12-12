package com.flexkey.keyboard.snippets

import com.flexkey.keyboard.settings.SnippetPack

/**
 * [template] uses `$|` for where the cursor goes, `\t` for one indent level and `\n` for a new
 * line (the current line's indent is added after every `\n`).
 */
data class Snippet(val label: String, val template: String)

/** Built-in snippet packs (FR-32). Pure Kotlin: no android imports. */
object Snippets {
    private const val C = "\$|" // cursor marker

    const val CURSOR = C

    private val jsTs = listOf(
        Snippet("for", "for (let i = 0; i < $C; i++) {\n\t\n}"),
        Snippet("if", "if ($C) {\n\t\n}"),
        Snippet("fn", "function $C() {\n\t\n}"),
        Snippet("=>", "const $C = () => {\n\t\n}"),
        Snippet("log", "console.log($C);"),
        Snippet("try", "try {\n\t$C\n} catch (e) {\n\t\n}"),
    )

    private val java = listOf(
        Snippet("for", "for (int i = 0; i < $C; i++) {\n\t\n}"),
        Snippet("if", "if ($C) {\n\t\n}"),
        Snippet("main", "public static void main(String[] args) {\n\t$C\n}"),
        Snippet("sout", "System.out.println($C);"),
        Snippet("cls", "public class $C {\n\t\n}"),
        Snippet("try", "try {\n\t$C\n} catch (Exception e) {\n\t\n}"),
    )

    private val kotlin = listOf(
        Snippet("for", "for (i in 0 until $C) {\n\t\n}"),
        Snippet("if", "if ($C) {\n\t\n}"),
        Snippet("fun", "fun $C() {\n\t\n}"),
        Snippet("when", "when ($C) {\n\telse -> {}\n}"),
        Snippet("pr", "println($C)"),
        Snippet("cls", "class $C {\n\t\n}"),
    )

    private val python = listOf(
        Snippet("for", "for i in range($C):\n\t"),
        Snippet("if", "if $C:\n\t"),
        Snippet("def", "def $C():\n\t"),
        Snippet("cls", "class $C:\n\tdef __init__(self):\n\t\t"),
        Snippet("pr", "print($C)"),
        Snippet("try", "try:\n\t$C\nexcept Exception as e:\n\t"),
    )

    fun pack(pack: SnippetPack): List<Snippet> = when (pack) {
        SnippetPack.JS_TS -> jsTs
        SnippetPack.JAVA -> java
        SnippetPack.KOTLIN -> kotlin
        SnippetPack.PYTHON -> python
    }

    /**
     * Turns a template into (text before the cursor, text after the cursor). `\t` becomes
     * [indentUnit]; every new line starts with [baseIndent] (the line the snippet is inserted on).
     * A template without a cursor marker puts the cursor at the end.
     */
    fun expand(template: String, baseIndent: String, indentUnit: String): Pair<String, String> {
        val text = template.replace("\t", indentUnit).replace("\n", "\n" + baseIndent)
        val i = text.indexOf(C)
        return if (i < 0) text to "" else text.substring(0, i) to text.substring(i + C.length)
    }
}
