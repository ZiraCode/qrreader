package com.ziracode.qrreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrContentTest {

    private inline fun <reified T : QrContent> parse(text: String): T {
        val content = QrContent.parse(text)
        assertTrue("$text -> $content", content is T)
        return content as T
    }

    @Test
    fun linksWithScheme() {
        val link = parse<QrContent.Link>("https://example.com/menu\n")
        assertEquals("https://example.com/menu", link.url)
        assertEquals("example.com", link.domain)
    }

    @Test
    fun linksWithoutSchemeGetHttps() {
        val www = parse<QrContent.Link>("www.example.com")
        assertEquals("https://www.example.com", www.url)
        assertEquals("www.example.com", www.domain)
        assertEquals("https://example.com/menu?x=1", parse<QrContent.Link>("example.com/menu?x=1").url)
        assertEquals("https://WWW.EXAMPLE.ES", parse<QrContent.Link>("WWW.EXAMPLE.ES").url)
        assertEquals("example.com", parse<QrContent.Link>("example.com:8080/a").domain)
    }

    @Test
    fun textThatIsNotALink() {
        parse<QrContent.Text>("Hello world")
        parse<QrContent.Text>("version 1.2")
        parse<QrContent.Text>("www.example.com and more")
        parse<QrContent.Text>("1.5")
        parse<QrContent.Text>("intent://x#Intent;scheme=http;end")
        parse<QrContent.Text>("market://details?id=com.example")
    }

    @Test
    fun suspiciousLinkWithoutSchemeIsNotOpened() {
        // Backslash: the domain shown would not be the one opened.
        assertNull(parse<QrContent.Link>("www.example.com/\\@evil.com").domain)
    }

    @Test
    fun wifi() {
        val wifi = parse<QrContent.Wifi>("WIFI:S:Home;T:WPA;P:secret123;;")
        assertEquals("Home", wifi.ssid)
        assertEquals("secret123", wifi.password)
        assertEquals(WifiSecurity.WPA, wifi.security)
        assertFalse(wifi.hidden)
        assertEquals("Home", wifi.summary)
    }

    @Test
    fun wifiVariants() {
        val open = parse<QrContent.Wifi>("WIFI:T:nopass;S:Cafe;;")
        assertEquals(WifiSecurity.OPEN, open.security)
        assertNull(open.password)
        assertTrue(parse<QrContent.Wifi>("WIFI:S:Lab;T:WPA;P:abcdefgh;H:true;;").hidden)
        assertEquals(WifiSecurity.WPA3, parse<QrContent.Wifi>("WIFI:S:New;T:SAE;P:abcdefgh;;").security)
        assertEquals(WifiSecurity.WEP, parse<QrContent.Wifi>("WIFI:S:Old;T:WEP;P:abcde;;").security)
        assertEquals(WifiSecurity.WPA, parse<QrContent.Wifi>("WIFI:S:NoType;P:abcdefgh;;").security)
        assertEquals(
            WifiSecurity.ENTERPRISE,
            parse<QrContent.Wifi>("WIFI:S:Corp;T:WPA2-EAP;E:PEAP;I:ana;P:abcdefgh;;").security
        )
        // Escaped special characters in the name and password.
        val escaped = parse<QrContent.Wifi>("WIFI:S:My\\;Net;T:WPA;P:pa\\:ss\\;word;;")
        assertEquals("My;Net", escaped.ssid)
        assertEquals("pa:ss;word", escaped.password)
    }

    @Test
    fun mecardContact() {
        val c = parse<QrContent.Contact>(
            "MECARD:N:Garcia,Ana;TEL:+12025550100;EMAIL:ana@example.com;ADR:Calle Mayor 1, Madrid;;"
        )
        assertEquals("Ana Garcia", c.name)
        assertEquals(listOf("+12025550100"), c.phones)
        assertEquals(listOf("ana@example.com"), c.emails)
        assertEquals(1, c.addresses.size)
        assertEquals("Ana Garcia", c.summary)
    }

    @Test
    fun vcardContact() {
        val c = parse<QrContent.Contact>(
            "BEGIN:VCARD\nVERSION:3.0\nFN:Ana García\nORG:ZiraCode\nTITLE:Developer\n" +
                "TEL;TYPE=CELL:+12025550100\nTEL;TYPE=WORK:+12025550101\n" +
                "EMAIL:ana@example.com\nURL:https://example.com\nEND:VCARD"
        )
        assertEquals("Ana García", c.name)
        assertEquals("ZiraCode", c.organization)
        assertEquals("Developer", c.jobTitle)
        assertEquals(2, c.phones.size)
        assertEquals(listOf("https://example.com"), c.websites)
    }

    @Test
    fun phone() {
        val phone = parse<QrContent.Phone>("tel:+1 202 555 0100")
        assertEquals("+1 202 555 0100", phone.number)
        assertTrue(phone.dialable)
    }

    @Test
    fun serviceCodesAreNotDialable() {
        // Call forwarding (USSD): must never be offered for dialing.
        assertFalse(parse<QrContent.Phone>("tel:**21*2025550100#").dialable)
        assertFalse(parse<QrContent.Phone>("tel:*#06#").dialable)
    }

    @Test
    fun email() {
        val mailto = parse<QrContent.Email>("mailto:ana@example.com?subject=Hello&body=How%20are%20you")
        assertEquals(listOf("ana@example.com"), mailto.to)
        assertEquals("Hello", mailto.subject)
        assertEquals("How are you", mailto.body)

        val matmsg = parse<QrContent.Email>("MATMSG:TO:ana@example.com;SUB:Hi;BODY:Text;;")
        assertEquals("Hi", matmsg.subject)
        assertEquals("Text", matmsg.body)

        assertEquals(listOf("ana@example.com"), parse<QrContent.Email>("ana@example.com").to)
    }

    @Test
    fun sms() {
        val smsto = parse<QrContent.Sms>("SMSTO:+12025550100:Hello there")
        assertEquals(listOf("+12025550100"), smsto.numbers)
        assertEquals("Hello there", smsto.body)

        val sms = parse<QrContent.Sms>("sms:+12025550100?body=Hi")
        assertEquals("Hi", sms.body)
    }

    @Test
    fun location() {
        val geo = parse<QrContent.Location>("geo:40.4168,-3.7038")
        assertTrue(geo.hasCoordinates)
        assertEquals("40.416800, -3.703800", geo.coordinates)
        assertNull(geo.label)
        assertEquals("geo:40.4168,-3.7038", geo.geoUri)

        val named = parse<QrContent.Location>("GEO:40.4168,-3.7038?q=40.4168,-3.7038(Puerta+del+Sol)")
        assertEquals("Puerta del Sol", named.label)
        assertTrue(named.geoUri.startsWith("geo:"))

        val address = parse<QrContent.Location>("geo:0,0?q=Calle%20Mayor%201,%20Madrid")
        assertFalse(address.hasCoordinates)
        assertEquals("Calle Mayor 1, Madrid", address.label)
    }

    @Test
    fun bookmarkWithWebLink() {
        val link = parse<QrContent.Link>("MEBKM:TITLE:Example;URL:https\\://example.com;;")
        assertEquals("example.com", link.domain)
    }

    @Test
    fun malformedFormatsFallBackToText() {
        parse<QrContent.Text>("WIFI:;;")
        parse<QrContent.Text>("MECARD:;;")
        parse<QrContent.Text>("BEGIN:VEVENT\nSUMMARY:Party\nEND:VEVENT")
    }
}
