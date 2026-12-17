package com.caribbeanpr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ErrorLogTest {
    @Test
    fun redactsQueryCredentials() {
        val out = ErrorLog.redact("GET http://x.com/player_api.php?username=pepe&password=secreto&action=a")
        assertFalse(out.contains("pepe"))
        assertFalse(out.contains("secreto"))
        assertEquals("GET http://x.com/player_api.php?username=***&password=***&action=a", out)
    }

    @Test
    fun redactsBearerAndXtreamPaths() {
        assertEquals("Authorization: Bearer ***", ErrorLog.redact("Authorization: Bearer abc.DEF-123"))
        assertEquals("http://h:8080/live/***/***/123.ts", ErrorLog.redact("http://h:8080/live/user1/pass1/123.ts"))
    }

    @Test
    fun keepsNormalText() {
        assertEquals("Sin conexión", ErrorLog.redact("Sin conexión"))
    }
}
