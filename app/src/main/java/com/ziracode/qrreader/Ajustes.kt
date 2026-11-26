package com.ziracode.qrreader

import android.content.Context

/**
 * Preferencias del usuario: vibración y sonido al detectar un código.
 *
 * Se guardan en las preferencias de la app (privadas del móvil), como el
 * historial: ningún dato sale del teléfono.
 */
object Ajustes {

    private const val PREFS = "ajustes"
    private const val CLAVE_VIBRAR = "vibrar"
    private const val CLAVE_SONIDO = "sonido"

    /** Vibración al detectar un código. Activada por defecto. */
    fun vibrar(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(CLAVE_VIBRAR, true)

    /** Pitido al detectar un código. Activado por defecto. */
    fun sonido(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(CLAVE_SONIDO, true)

    fun setVibrar(context: Context, activado: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(CLAVE_VIBRAR, activado)
            .apply()
    }

    fun setSonido(context: Context, activado: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(CLAVE_SONIDO, activado)
            .apply()
    }
}
