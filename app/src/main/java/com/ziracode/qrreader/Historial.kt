package com.ziracode.qrreader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Un código leído, guardado solo en este móvil. */
data class EntradaHistorial(val texto: String, val fecha: Long)

/**
 * Historial de los últimos códigos leídos.
 *
 * Se guarda en las preferencias de la app (privadas del móvil):
 * ningún dato sale del teléfono.
 */
object Historial {

    private const val PREFS = "historial"
    private const val CLAVE = "entradas"
    private const val MAXIMO = 50

    fun cargar(context: Context): MutableList<EntradaHistorial> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = prefs.getString(CLAVE, null) ?: return mutableListOf()
        return try {
            val arreglo = JSONArray(json)
            val lista = ArrayList<EntradaHistorial>(arreglo.length())
            for (i in 0 until arreglo.length()) {
                val objeto = arreglo.getJSONObject(i)
                lista.add(EntradaHistorial(objeto.getString("t"), objeto.getLong("f")))
            }
            lista
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun guardar(context: Context, entradas: List<EntradaHistorial>) {
        val arreglo = JSONArray()
        for (e in entradas.take(MAXIMO)) {
            arreglo.put(JSONObject().put("t", e.texto).put("f", e.fecha))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(CLAVE, arreglo.toString())
            .apply()
    }

    /** Añade una entrada arriba del todo; si repite la última, refresca su fecha. */
    fun anadir(context: Context, texto: String) {
        val lista = cargar(context)
        if (lista.isNotEmpty() && lista[0].texto == texto) {
            lista[0] = EntradaHistorial(texto, System.currentTimeMillis())
        } else {
            lista.add(0, EntradaHistorial(texto, System.currentTimeMillis()))
        }
        while (lista.size > MAXIMO) lista.removeAt(lista.size - 1)
        guardar(context, lista)
    }
}
