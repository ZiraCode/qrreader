package com.ziracode.qrreader

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/** How each kind of content is presented, shared by the result screen and the history. */

@get:StringRes
val QrContent.titleRes: Int
    get() = when (this) {
        is QrContent.Link -> R.string.type_link
        is QrContent.Wifi -> R.string.type_wifi
        is QrContent.Contact -> R.string.type_contact
        is QrContent.Phone -> R.string.type_phone
        is QrContent.Email -> R.string.type_email
        is QrContent.Sms -> R.string.type_sms
        is QrContent.Location -> R.string.type_location
        is QrContent.Text -> R.string.type_text
    }

@get:DrawableRes
val QrContent.iconRes: Int
    get() = when (this) {
        is QrContent.Link -> R.drawable.ic_link
        is QrContent.Wifi -> R.drawable.ic_wifi
        is QrContent.Contact -> R.drawable.ic_contact
        is QrContent.Phone -> R.drawable.ic_phone
        is QrContent.Email -> R.drawable.ic_email
        is QrContent.Sms -> R.drawable.ic_sms
        is QrContent.Location -> R.drawable.ic_location
        is QrContent.Text -> R.drawable.ic_text
    }

/**
 * Text for the result box: the fields one per line instead of the raw
 * format (WIFI:S:...;). It is also what "Copy" and "Share" hand over.
 */
fun QrContent.details(context: Context): String {
    val lines: List<String?> = when (this) {
        is QrContent.Link, is QrContent.Text -> listOf(raw)
        is QrContent.Wifi -> listOf(
            ssid,
            when {
                password != null -> context.getString(R.string.wifi_password, password)
                security == WifiSecurity.OPEN -> context.getString(R.string.wifi_open_network)
                else -> null
            },
            if (hidden) context.getString(R.string.wifi_hidden_network) else null
        )
        is QrContent.Contact ->
            listOf(name, listOfNotNull(jobTitle, organization).joinToString(" · ")) +
                phones + emails + addresses + websites + note
        is QrContent.Phone -> listOf(number)
        is QrContent.Email -> listOf(
            to.joinToString(", "),
            subject?.let { context.getString(R.string.email_subject, it) },
            body?.let { "\n" + it }
        )
        is QrContent.Sms -> listOf(numbers.joinToString(", "), body?.let { "\n" + it })
        is QrContent.Location -> listOf(label, if (hasCoordinates) coordinates else null)
    }
    return lines.filterNot { it.isNullOrEmpty() }.joinToString("\n").ifEmpty { raw }
}
