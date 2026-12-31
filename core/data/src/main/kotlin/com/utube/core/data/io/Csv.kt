package com.utube.core.data.io

internal object Csv {
    /** Rows with "quoted, fields", doubled "" quotes and line breaks within quotes. Empty lines are left out. */
    fun rows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var fields = mutableListOf<String>()
        val current = StringBuilder()
        var quoted = false

        fun endField() {
            fields += current.toString()
            current.clear()
        }

        fun endRow() {
            endField()
            if (fields.any { it.isNotBlank() }) rows += fields
            fields = mutableListOf()
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> endField()
                c == '\n' && !quoted -> endRow()
                c == '\r' && !quoted -> Unit
                else -> current.append(c)
            }
            i++
        }
        endRow()
        return rows
    }
}
