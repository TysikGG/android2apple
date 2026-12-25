package com.poco.core.root

import org.junit.Assert.assertEquals
import org.junit.Test

class RootShellTest {
    @Test
    fun shellQuoteHandlesSimpleAndSpecialStrings() {
        assertEquals("''", RootShell.shellQuote(""))
        assertEquals("'hello'", RootShell.shellQuote("hello"))
        assertEquals("'hello world'", RootShell.shellQuote("hello world"))
        assertEquals("'POCO-X3-NFC'", RootShell.shellQuote("POCO-X3-NFC"))
    }

    @Test
    fun shellQuoteEscapesSingleQuotesProperly() {
        assertEquals("''\\'''", RootShell.shellQuote("'"))
        assertEquals("'it'\\''s'", RootShell.shellQuote("it's"))
        assertEquals("'a'\\'''\\''b'", RootShell.shellQuote("a''b"))
    }

    @Test
    fun shellQuoteNeutralizesShellMetacharacters() {
        val payloads = listOf(
            "\$(rm -rf /)",
            "`id`",
            "a; b && c || d | e",
            "\"double quotes\"",
            "line1\nline2",
            "'; echo pwned; '",
            "Привет мир 🎉",
        )
        for (p in payloads) {
            val quoted = RootShell.shellQuote(p)
            assertEquals("must start with single quote", '\'', quoted.first())
            assertEquals("must end with single quote", '\'', quoted.last())
            val expected = "'" + p.replace("'", "'\\''") + "'"
            assertEquals(expected, quoted)
        }
    }

    @Test
    fun execResultDataClassPropertiesWork() {
        val r = ExecResult(code = 0, stdout = "ok", stderr = "")
        assertEquals(0, r.code)
        assertEquals("ok", r.stdout)
        assertEquals("", r.stderr)
        assertEquals(r.copy(code = 1), ExecResult(1, "ok", ""))
    }
}
