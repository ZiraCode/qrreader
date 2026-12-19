package com.ziracode.qrreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkSafetyTest {

    @Test
    fun normalLinks() {
        assertEquals("example.com", LinkSafety.safeDomain("https://example.com"))
        assertEquals("example.com", LinkSafety.safeDomain("HTTPS://Example.COM/path?a=1#x"))
        assertEquals("sub.example.com", LinkSafety.safeDomain("http://sub.example.com:8080/"))
        assertEquals("[::1]", LinkSafety.safeDomain("http://[::1]:8080/"))
    }

    @Test
    fun backslashNotOpened() {
        // android.net.Uri would report "google.com"; Chrome would open evil.com.
        assertNull(LinkSafety.safeDomain("https://evil.com\\@google.com"))
        assertNull(LinkSafety.safeDomain("https://evil.com\\.google.com/"))
    }

    @Test
    fun userInAddressNotOpened() {
        assertNull(LinkSafety.safeDomain("https://google.com@evil.com/"))
        assertNull(LinkSafety.safeDomain("https://user:pass@evil.com/"))
    }

    @Test
    fun hiddenCharactersNotOpened() {
        assertNull(LinkSafety.safeDomain("https://example.com/\u202Efdp.exe"))
        assertNull(LinkSafety.safeDomain("https://exa\u200Bmple.com"))
        assertNull(LinkSafety.safeDomain("https://example.com/a b"))
        assertNull(LinkSafety.safeDomain("https://example.com\n/"))
        assertNull(LinkSafety.safeDomain("https://example.com\nhttps://evil.com"))
        assertNull(LinkSafety.safeDomain("https://example.com/\u200B"))
    }

    @Test
    fun linksWithoutSchemeOpenWithHttps() {
        assertEquals("https://www.example.com", LinkSafety.linkUrl("www.example.com"))
        assertEquals("https://example.com/menu", LinkSafety.linkUrl("example.com/menu\n"))
        assertEquals("www.example.com", LinkSafety.safeDomain("www.example.com"))
        assertEquals("xn--espaa-rta.es", LinkSafety.safeDomain("españa.es"))
        assertEquals("http://example.com", LinkSafety.linkUrl("http://example.com"))
        // Not addresses: emails, other schemes, sentences, numbers.
        assertNull(LinkSafety.linkUrl("ana@example.com"))
        assertNull(LinkSafety.linkUrl("mailto:ana@example.com"))
        assertNull(LinkSafety.linkUrl("geo:40.4,-3.7"))
        assertNull(LinkSafety.linkUrl("see www.example.com"))
        assertNull(LinkSafety.linkUrl("3.14"))
        assertNull(LinkSafety.linkUrl("example"))
        // Without a scheme the same safety rules apply.
        assertNull(LinkSafety.safeDomain("www.example.com/\u202Efdp.exe"))
        assertNull(LinkSafety.safeDomain("www.example.com\\@evil.com"))
    }

    @Test
    fun whitespaceAtTheEndsIgnored() {
        // Many generators add a final line break; it does not change the link.
        assertEquals("example.com", LinkSafety.safeDomain("https://example.com/menu\n"))
        assertEquals("example.com", LinkSafety.safeDomain("https://example.com/menu\r\n"))
        assertEquals("example.com", LinkSafety.safeDomain(" https://example.com "))
        assertEquals("example.com", LinkSafety.safeDomain("\uFEFFhttps://example.com"))
        assertTrue(LinkSafety.isLink("\nhttps://example.com"))
        assertEquals("https://example.com/menu", LinkSafety.trimEnds("  https://example.com/menu\n"))
    }

    @Test
    fun encodedOrMalformedDomainNotOpened() {
        assertNull(LinkSafety.safeDomain("https://%67oogle.com/"))
        assertNull(LinkSafety.safeDomain("https://"))
        assertNull(LinkSafety.safeDomain("https:///path"))
        assertNull(LinkSafety.safeDomain("https://ex..com"))
        assertNull(LinkSafety.safeDomain("https://exa_mple.com"))
    }

    @Test
    fun otherSchemesNotOpened() {
        assertNull(LinkSafety.safeDomain("javascript:alert(1)"))
        assertNull(LinkSafety.safeDomain("intent://x#Intent;scheme=http;end"))
        assertNull(LinkSafety.safeDomain("file:///sdcard/a"))
        assertNull(LinkSafety.safeDomain("WIFI:S:home;T:WPA;P:secret;;"))
        assertFalse(LinkSafety.isLink("javascript:alert(1)"))
    }

    @Test
    fun internationalDomainsShownInPunycode() {
        // "apple.com" written with a Cyrillic "a" (U+0430).
        val domain = LinkSafety.safeDomain("https://\u0430pple.com/")
        assertEquals("xn--pple-43d.com", domain)
        assertTrue(LinkSafety.isInternationalized(domain!!))
        assertFalse(LinkSafety.isInternationalized("apple.com"))
    }
}
