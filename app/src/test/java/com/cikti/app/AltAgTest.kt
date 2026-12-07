package com.cikti.app

import com.cikti.app.yazici.AltAg
import com.cikti.app.yazici.IppIstemci
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException

class AltAgTest {
    private fun ip(s: String) = AltAg.ipv4(s)!!

    @Test
    fun ipv4Cozulur() {
        assertEquals(listOf(192, 168, 2, 3), ip("192.168.2.3").map { it.toInt() and 0xFF })
        assertNull(AltAg.ipv4("192.168.2"))
        assertNull(AltAg.ipv4("192.168.2.300"))
        assertNull(AltAg.ipv4("EPSON123.local"))
        assertNull(AltAg.ipv4(""))
    }

    @Test
    fun ayniAltAg() {
        assertTrue(AltAg.ayni(ip("192.168.2.41"), 24, ip("192.168.2.3")))
        assertFalse(AltAg.ayni(ip("192.168.1.41"), 24, ip("192.168.2.3")))
        assertTrue(AltAg.ayni(ip("192.168.1.41"), 16, ip("192.168.2.3")))
        assertFalse(AltAg.ayni(ip("10.12.0.5"), 8, ip("192.168.2.3")))
        assertTrue(AltAg.ayni(ip("1.2.3.4"), 0, ip("192.168.2.3")))
    }

    @Test
    fun hataAciklamasi() {
        assertEquals("zaman aşımı", IppIstemci.hataAciklamasi(SocketTimeoutException()))
        assertTrue(IppIstemci.hataAciklamasi(ConnectException("failed to connect")).startsWith("bağlantı kurulamadı: "))
    }
}
