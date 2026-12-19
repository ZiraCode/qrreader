package com.ziracode.qrreader

import java.net.IDN
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Safety checks for the links read from QR codes.
 *
 * A QR code can carry a URL crafted so the domain shown to the user is not
 * the one the browser actually opens. For example, `https://evil.com\@google.com`:
 * android.net.Uri would report "google.com", but Chrome treats the backslash
 * as "/" and opens evil.com. That is why "Open" is only offered for URLs with
 * no ambiguity at all, and the domain is always shown in ASCII (punycode), so
 * it cannot be imitated with letters from other alphabets.
 *
 * Pure Kotlin code (no Android classes) so it can be tested on the JVM.
 */
object LinkSafety {

    /** Invisible or direction-control (RTL) characters that can disguise a URL. */
    private val INVISIBLE_CHARACTERS = setOf(
        '\u200B', '\u200C', '\u200D', '\u200E', '\u200F', '\u2060', '\uFEFF',
        '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069'
    )

    /**
     * The link as it is opened: without whitespace at the ends (many QR
     * generators add a final line break) nor a leading byte order mark (left
     * by some generators that encode in UTF-8). Neither changes where the link
     * leads; whitespace and invisible characters inside it are still rejected
     * by [safeDomain].
     */
    fun trimEnds(text: String): String = text.trim().removePrefix("\uFEFF").trim()

    /** Does it look like a web link? Only decides the displayed type (link or text). */
    fun isLink(text: String): Boolean {
        val link = trimEnds(text)
        return link.startsWith("http://", ignoreCase = true) ||
            link.startsWith("https://", ignoreCase = true)
    }

    /**
     * Returns the domain in ASCII (punycode, lowercase) if the link is safe to
     * open, or null if it is not http(s) or something makes it ambiguous:
     * backslashes, whitespace, invisible or control characters, user@ in the
     * address, "%" in the domain or a malformed URL. Whitespace at the ends is
     * ignored (see [trimEnds]); the link to open is `trimEnds(text)`.
     */
    fun safeDomain(rawText: String): String? {
        val text = trimEnds(rawText)
        if (!isLink(text)) return null
        if (text.any { it == '\\' || it.isWhitespace() || Character.isISOControl(it) || it in INVISIBLE_CHARACTERS }) {
            return null
        }
        val uri = try {
            URI(text)
        } catch (_: URISyntaxException) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null

        // java.net.URI does not split the host when it contains non-ASCII
        // letters: it is extracted by hand from the authority, no user, no port.
        val authority = uri.rawAuthority ?: return null
        if ('@' in authority || '%' in authority) return null
        val domain = when {
            authority.startsWith("[") -> {
                // IPv6: [::1]:8080
                val end = authority.indexOf(']')
                if (end < 0) return null
                authority.substring(0, end + 1)
            }
            else -> authority.substringBefore(':')
        }
        if (domain.isEmpty() || domain.startsWith(".") || ".." in domain) return null
        if (domain.startsWith("[")) return domain.lowercase(Locale.ROOT)
        return try {
            IDN.toASCII(domain, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
                .takeIf { it.isNotEmpty() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Does the domain (already in ASCII) use letters from other alphabets? It may imitate another one. */
    fun isInternationalized(asciiDomain: String): Boolean =
        asciiDomain.split('.').any { it.startsWith("xn--") }
}
