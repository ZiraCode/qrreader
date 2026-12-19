package com.ziracode.qrreader

import com.google.zxing.BarcodeFormat
import com.google.zxing.Result
import com.google.zxing.client.result.AddressBookParsedResult
import com.google.zxing.client.result.EmailAddressParsedResult
import com.google.zxing.client.result.GeoParsedResult
import com.google.zxing.client.result.ResultParser
import com.google.zxing.client.result.SMSParsedResult
import com.google.zxing.client.result.TelParsedResult
import com.google.zxing.client.result.URIParsedResult
import com.google.zxing.client.result.WifiParsedResult
import java.net.URLDecoder
import java.util.Locale

/**
 * What a QR code holds, classified so the result screen can offer the right
 * action: open a link, save a Wi-Fi network, add a contact, dial, write an
 * email or a message, or show a place on the map.
 *
 * Links follow [LinkSafety]; the other formats (WIFI:, MECARD:, vCard, tel:,
 * mailto:, MATMSG:, sms:, smsto:, geo:) are parsed by ZXing's own parsers,
 * already included in the decoding library. Everything is pure Kotlin so it
 * can be tested on the JVM; no Android classes here.
 *
 * [raw] is always the text exactly as read: it is what the history stores.
 */
sealed class QrContent {
    abstract val raw: String

    /** Web link. [domain] is null when the link is ambiguous and must not be opened. */
    data class Link(override val raw: String, val url: String, val domain: String?) : QrContent()

    data class Wifi(
        override val raw: String,
        val ssid: String,
        val password: String?,
        val security: WifiSecurity,
        val hidden: Boolean
    ) : QrContent()

    data class Contact(
        override val raw: String,
        val name: String?,
        val organization: String?,
        val jobTitle: String?,
        val phones: List<String>,
        val emails: List<String>,
        val addresses: List<String>,
        val websites: List<String>,
        val note: String?
    ) : QrContent()

    data class Phone(override val raw: String, val number: String) : QrContent() {
        /**
         * Only plain numbers are offered for dialing. Service codes (USSD,
         * with * or #) can change phone settings, such as forwarding calls
         * to someone else, so they are only shown and copied.
         */
        val dialable: Boolean get() = DIALABLE.matches(number)
    }

    data class Email(
        override val raw: String,
        val to: List<String>,
        val subject: String?,
        val body: String?
    ) : QrContent()

    data class Sms(override val raw: String, val numbers: List<String>, val body: String?) : QrContent()

    /**
     * Place. [geoUri] is the code's own geo: URI (scheme in lowercase), handed
     * as is to the maps app. [hasCoordinates] is false for geo:0,0?q=address.
     */
    data class Location(
        override val raw: String,
        val latitude: Double,
        val longitude: Double,
        val label: String?,
        val geoUri: String
    ) : QrContent() {
        val hasCoordinates: Boolean get() = latitude != 0.0 || longitude != 0.0

        /** "40.416800, -3.703800" with a dot as decimal separator in every language. */
        val coordinates: String
            get() = String.format(Locale.ROOT, "%.6f, %.6f", latitude, longitude)
    }

    data class Text(override val raw: String) : QrContent()

    /** Short line for the history list: the most recognizable field. */
    val summary: String
        get() = when (this) {
            is Link, is Text -> raw
            is Wifi -> ssid
            is Contact -> name ?: organization ?: phones.firstOrNull() ?: emails.firstOrNull() ?: raw
            is Phone -> number
            is Email -> to.firstOrNull() ?: subject ?: raw
            is Sms -> numbers.firstOrNull() ?: raw
            is Location -> label ?: coordinates
        }

    companion object {
        private val DIALABLE = Regex("""^\+?[0-9 ().\-/]+$""")

        fun parse(text: String): QrContent {
            LinkSafety.linkUrl(text)?.let { url ->
                return Link(text, url, LinkSafety.safeDomain(text))
            }
            val parsed = try {
                ResultParser.parseResult(Result(LinkSafety.trimEnds(text), null, null, BarcodeFormat.QR_CODE))
            } catch (_: RuntimeException) {
                // A malformed code must never break the result screen.
                null
            }
            return when (parsed) {
                is WifiParsedResult -> wifi(text, parsed)
                is AddressBookParsedResult -> contact(text, parsed)
                is TelParsedResult -> parsed.number.clean()?.let { Phone(text, it) }
                is EmailAddressParsedResult -> email(text, parsed)
                is SMSParsedResult -> sms(text, parsed)
                is GeoParsedResult -> location(text, parsed)
                // Bookmark formats (MEBKM:, URL:): only if they hold a web link.
                is URIParsedResult -> LinkSafety.linkUrl(parsed.uri)?.let {
                    Link(text, it, LinkSafety.safeDomain(parsed.uri))
                }
                else -> null
            } ?: Text(text)
        }

        private fun wifi(raw: String, r: WifiParsedResult): Wifi? {
            val ssid = r.ssid.clean() ?: return null
            val password = r.password.clean()
            return Wifi(raw, ssid, password, WifiSecurity.of(r, password), r.isHidden)
        }

        private fun contact(raw: String, r: AddressBookParsedResult): Contact? {
            val contact = Contact(
                raw = raw,
                name = r.names.list().firstOrNull(),
                organization = r.org.clean(),
                jobTitle = r.title.clean(),
                phones = r.phoneNumbers.list(),
                emails = r.emails.list(),
                addresses = r.addresses.list(),
                websites = r.urLs.list(),
                note = r.note.clean()
            )
            val empty = contact.name == null && contact.organization == null &&
                contact.phones.isEmpty() && contact.emails.isEmpty()
            return if (empty) null else contact
        }

        private fun email(raw: String, r: EmailAddressParsedResult): Email? {
            val to = r.tos.list()
            if (to.isEmpty()) return null
            return Email(raw, to, r.subject.clean(), r.body.clean())
        }

        private fun sms(raw: String, r: SMSParsedResult): Sms? {
            val numbers = r.numbers.list()
            if (numbers.isEmpty()) return null
            return Sms(raw, numbers, r.body.clean())
        }

        private fun location(raw: String, r: GeoParsedResult): Location {
            val uri = LinkSafety.trimEnds(raw)
            val geoUri = "geo:" + uri.substring(uri.indexOf(':') + 1)
            return Location(raw, r.latitude, r.longitude, label(r.query), geoUri)
        }

        /**
         * Readable place name from the query of a geo: URI: "q=Puerta+del+Sol"
         * or "q=40.4,-3.7(Puerta del Sol)" give "Puerta del Sol".
         */
        private fun label(query: String?): String? {
            val q = query?.split('&')
                ?.firstOrNull { it.startsWith("q=", ignoreCase = true) }
                ?.substring(2) ?: return null
            val decoded = try {
                URLDecoder.decode(q, "UTF-8")
            } catch (_: IllegalArgumentException) {
                q
            }
            val inParentheses = Regex("""\((.+)\)\s*$""").find(decoded)?.groupValues?.get(1)
            return (inParentheses ?: decoded).clean()
                // Bare coordinates are not a name: they are already shown.
                ?.takeUnless { Regex("""^[-+0-9., ]+$""").matches(it) }
        }

        private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

        private fun Array<String>?.list(): List<String> =
            this?.mapNotNull { it.clean() }.orEmpty()
    }
}

/** Wi-Fi security, as far as the result screen needs to know it. */
enum class WifiSecurity {
    /** No password. */
    OPEN,

    /** WPA/WPA2 (and WPA2/WPA3 transition networks) with a passphrase. */
    WPA,

    /** WPA3 only (SAE). */
    WPA3,

    /** Obsolete; Android cannot save it from an app. */
    WEP,

    /** Corporate networks (EAP): user, certificate... set up by hand. */
    ENTERPRISE,

    UNKNOWN;

    companion object {
        fun of(r: WifiParsedResult, password: String?): WifiSecurity {
            val type = r.networkEncryption?.trim()?.uppercase(Locale.ROOT).orEmpty()
            return when {
                type.contains("EAP") || !r.identity.isNullOrBlank() -> ENTERPRISE
                type == "WEP" -> WEP
                type == "SAE" || type == "WPA3" -> WPA3
                type.startsWith("WPA") -> WPA
                // Some generators leave out T (ZXing then reports "nopass"):
                // a password means WPA nowadays.
                type.isEmpty() || type == "NOPASS" -> if (password == null) OPEN else WPA
                else -> UNKNOWN
            }
        }
    }
}
