package com.ziracode.qrreader

import java.net.IDN
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Comprobaciones de seguridad de los enlaces leídos.
 *
 * Un QR puede contener una URL preparada para que el dominio que se le
 * muestra al usuario no sea el que abre el navegador. Por ejemplo,
 * `https://malo.com\@google.com`: android.net.Uri diría "google.com", pero
 * Chrome trata la barra invertida como "/" y abre malo.com. Por eso solo
 * se ofrece "Abrir" para URLs sin ninguna ambigüedad, y el dominio se
 * enseña siempre en ASCII (punycode), para que no se pueda imitar con
 * letras de otros alfabetos.
 *
 * Código Kotlin puro (sin clases de Android) para poder probarlo en la JVM.
 */
object Enlaces {

    /** Caracteres invisibles o de control de dirección (RTL) que pueden disfrazar una URL. */
    private val INVISIBLES = setOf(
        '\u200B', '\u200C', '\u200D', '\u200E', '\u200F', '\u2060', '\uFEFF',
        '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069'
    )

    /** ¿Parece un enlace web? Solo decide el tipo que se muestra (enlace o texto). */
    fun esEnlace(texto: String): Boolean =
        texto.startsWith("http://", ignoreCase = true) ||
            texto.startsWith("https://", ignoreCase = true)

    /**
     * Devuelve el dominio en ASCII (punycode y minúsculas) si el enlace es
     * seguro de abrir, o null si no es http(s) o tiene algo que lo haga
     * ambiguo: barras invertidas, espacios, caracteres invisibles o de
     * control, usuario@ en la dirección, "%" en el dominio o una URL mal formada.
     */
    fun dominioSeguro(texto: String): String? {
        if (!esEnlace(texto)) return null
        if (texto.any { it == '\\' || it.isWhitespace() || Character.isISOControl(it) || it in INVISIBLES }) {
            return null
        }
        val uri = try {
            URI(texto)
        } catch (_: URISyntaxException) {
            return null
        }
        val esquema = uri.scheme?.lowercase(Locale.ROOT)
        if (esquema != "http" && esquema != "https") return null

        // java.net.URI no separa el dominio cuando lleva letras no ASCII:
        // se extrae a mano de la autoridad, sin usuario ni puerto.
        val autoridad = uri.rawAuthority ?: return null
        if ('@' in autoridad || '%' in autoridad) return null
        val dominio = when {
            autoridad.startsWith("[") -> {
                // IPv6: [::1]:8080
                val fin = autoridad.indexOf(']')
                if (fin < 0) return null
                autoridad.substring(0, fin + 1)
            }
            else -> autoridad.substringBefore(':')
        }
        if (dominio.isEmpty() || dominio.startsWith(".") || ".." in dominio) return null
        if (dominio.startsWith("[")) return dominio.lowercase(Locale.ROOT)
        return try {
            IDN.toASCII(dominio, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
                .takeIf { it.isNotEmpty() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** ¿El dominio (ya en ASCII) usa letras de otros alfabetos? Puede imitar a otro. */
    fun esInternacional(dominioAscii: String): Boolean =
        dominioAscii.split('.').any { it.startsWith("xn--") }
}
