package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.StringReader

class CsvParserTest {
    private fun parse(text: String) = CsvParser.rows(StringReader(text)).toList()

    @Test
    fun plainRows() {
        assertEquals(listOf(listOf("a", "b", "c"), listOf("1", "2", "3")), parse("a,b,c\n1,2,3\n"))
    }

    @Test
    fun quotedFieldsKeepCommasAndDoubledQuotes() {
        val rows = parse("name,note\n\"Kamp, K.O.B.\",\"He said \"\"hi\"\"\"\n")
        assertEquals(listOf("Kamp, K.O.B.", "He said \"hi\""), rows[1])
    }

    @Test
    fun aQuotedFieldMayContainALineBreak() {
        val rows = parse("a,b\n\"line one\nline two\",x\n")
        assertEquals(2, rows.size)
        assertEquals("line one\nline two", rows[1][0])
    }

    @Test
    fun windowsLineEndingsAndABomAreHandled() {
        val rows = parse("\uFEFFname,lat\r\nDog,45.6\r\n")
        assertEquals(listOf("name", "lat"), rows[0])
        assertEquals(listOf("Dog", "45.6"), rows[1])
    }

    @Test
    fun blankLinesAreSkippedAndAFinalRowNeedsNoNewline() {
        assertEquals(listOf(listOf("a"), listOf("b")), parse("a\n\n\nb"))
    }

    @Test
    fun emptyFieldsAreKept() {
        assertEquals(listOf("", "x", ""), parse("\"\",x,\n")[0])
    }

    @Test
    fun aQuoteRightBeforeTheEndOfTheFileIsFine() {
        assertEquals(listOf(listOf("a", "b")), parse("a,\"b\""))
    }
}
