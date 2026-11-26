package com.ziracode.qrreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnlacesTest {

    @Test
    fun enlacesNormales() {
        assertEquals("example.com", Enlaces.dominioSeguro("https://example.com"))
        assertEquals("example.com", Enlaces.dominioSeguro("HTTPS://Example.COM/ruta?a=1#x"))
        assertEquals("sub.example.com", Enlaces.dominioSeguro("http://sub.example.com:8080/"))
        assertEquals("[::1]", Enlaces.dominioSeguro("http://[::1]:8080/"))
    }

    @Test
    fun barraInvertidaNoSeAbre() {
        // android.net.Uri diría "google.com"; Chrome abriría malo.com.
        assertNull(Enlaces.dominioSeguro("https://malo.com\\@google.com"))
        assertNull(Enlaces.dominioSeguro("https://malo.com\\.google.com/"))
    }

    @Test
    fun usuarioEnLaDireccionNoSeAbre() {
        assertNull(Enlaces.dominioSeguro("https://google.com@malo.com/"))
        assertNull(Enlaces.dominioSeguro("https://user:pass@malo.com/"))
    }

    @Test
    fun caracteresOcultosNoSeAbren() {
        assertNull(Enlaces.dominioSeguro("https://example.com/\u202Efdp.exe"))
        assertNull(Enlaces.dominioSeguro("https://exa\u200Bmple.com"))
        assertNull(Enlaces.dominioSeguro("https://example.com/a b"))
        assertNull(Enlaces.dominioSeguro("https://example.com\n/"))
        assertNull(Enlaces.dominioSeguro(" https://example.com"))
    }

    @Test
    fun dominioCodificadoOMalFormadoNoSeAbre() {
        assertNull(Enlaces.dominioSeguro("https://%67oogle.com/"))
        assertNull(Enlaces.dominioSeguro("https://"))
        assertNull(Enlaces.dominioSeguro("https:///ruta"))
        assertNull(Enlaces.dominioSeguro("https://ex..com"))
        assertNull(Enlaces.dominioSeguro("https://exa_mple.com"))
    }

    @Test
    fun otrosEsquemasNoSeAbren() {
        assertNull(Enlaces.dominioSeguro("javascript:alert(1)"))
        assertNull(Enlaces.dominioSeguro("intent://x#Intent;scheme=http;end"))
        assertNull(Enlaces.dominioSeguro("file:///sdcard/a"))
        assertNull(Enlaces.dominioSeguro("WIFI:S:red;T:WPA;P:clave;;"))
        assertFalse(Enlaces.esEnlace("javascript:alert(1)"))
    }

    @Test
    fun dominiosInternacionalesSeMuestranEnPunycode() {
        // "apple.com" escrito con una "a" cirílica (U+0430).
        val dominio = Enlaces.dominioSeguro("https://\u0430pple.com/")
        assertEquals("xn--pple-43d.com", dominio)
        assertTrue(Enlaces.esInternacional(dominio!!))
        assertFalse(Enlaces.esInternacional("apple.com"))
    }
}
