package com.trailhead.core.catalog

import java.io.BufferedReader
import java.io.Reader

/**
 * A small streaming CSV reader: quoted fields, doubled quotes inside them, commas and line breaks inside quotes,
 * Windows line endings and a leading byte-order mark (which QGIS and Excel both like to add).
 */
object CsvParser {
    fun rows(reader: Reader): Sequence<List<String>> = sequence {
        val input = if (reader is BufferedReader) reader else BufferedReader(reader)
        val field = StringBuilder()
        val row = ArrayList<String>()
        var inQuotes = false
        var atStart = true

        while (true) {
            val c = input.read()
            if (c == -1) break
            val ch = c.toChar()
            if (atStart) {
                atStart = false
                if (ch == '\uFEFF') continue
            }
            if (inQuotes) {
                if (ch == '"') {
                    input.mark(1)
                    val next = input.read()
                    if (next == '"'.code) {
                        field.append('"') // a doubled quote is one literal quote
                    } else {
                        inQuotes = false
                        if (next != -1) input.reset() // the character after the closing quote is handled normally
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> Unit
                    '\n' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        if (!(row.size == 1 && row[0].isEmpty())) yield(ArrayList(row)) // blank lines are skipped
                        row.clear()
                    }
                    else -> field.append(ch)
                }
            }
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            yield(ArrayList(row))
        }
    }
}
