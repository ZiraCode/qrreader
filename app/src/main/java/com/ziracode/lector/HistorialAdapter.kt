package com.ziracode.lector

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.shape.ShapeAppearanceModel
import com.ziracode.lector.databinding.ItemHistorialBinding
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/**
 * Adaptador de la lista del historial.
 *
 * Agrupa las entradas por día ("Hoy", "Ayer", fecha) al estilo Material 3
 * Expressive: cada grupo es un bloque con las esquinas exteriores redondeadas
 * y las interiores casi rectas. Simple a propósito: como máximo 50 entradas,
 * así que la agrupación se calcula al vuelo.
 */
class HistorialAdapter(
    private val entradas: List<EntradaHistorial>,
    private val alPulsar: (EntradaHistorial) -> Unit,
    private val alBorrar: (EntradaHistorial) -> Unit
) : RecyclerView.Adapter<HistorialAdapter.EntradaViewHolder>() {

    private val formatoHora = DateFormat.getTimeInstance(DateFormat.SHORT)
    private val formatoDia = DateFormat.getDateInstance(DateFormat.LONG)

    class EntradaViewHolder(val binding: ItemHistorialBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntradaViewHolder {
        val binding =
            ItemHistorialBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return EntradaViewHolder(binding)
    }

    override fun getItemCount() = entradas.size

    override fun onBindViewHolder(holder: EntradaViewHolder, position: Int) {
        val b = holder.binding
        val contexto = b.root.context
        val entrada = entradas[position]
        val esEnlace = esEnlace(entrada.texto)

        // Cabecera del día: solo en la primera entrada de cada día.
        val dia = claveDia(entrada.fecha)
        val primeraDelDia = position == 0 || claveDia(entradas[position - 1].fecha) != dia
        val ultimaDelDia =
            position == entradas.size - 1 || claveDia(entradas[position + 1].fecha) != dia
        b.cabecera.isVisible = primeraDelDia
        if (primeraDelDia) b.cabecera.text = nombreDia(contexto, entrada.fecha)

        b.texto.text = entrada.texto
        val tipo = contexto.getString(if (esEnlace) R.string.type_link else R.string.type_text)
        b.fecha.text = contexto.getString(
            R.string.historial_tipo_hora, tipo, formatoHora.format(Date(entrada.fecha))
        )
        b.icono.setImageResource(if (esEnlace) R.drawable.ic_enlace else R.drawable.ic_texto)

        // Esquinas: 20dp en los bordes del grupo, 4dp entre entradas del mismo día.
        val densidad = contexto.resources.displayMetrics.density
        val grande = 20 * densidad
        val pequena = 4 * densidad
        val arriba = if (primeraDelDia) grande else pequena
        val abajo = if (ultimaDelDia) grande else pequena
        b.tarjeta.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setTopLeftCornerSize(arriba)
            .setTopRightCornerSize(arriba)
            .setBottomLeftCornerSize(abajo)
            .setBottomRightCornerSize(abajo)
            .build()

        b.tarjeta.setOnClickListener { alPulsar(entrada) }
        b.botonBorrar.setOnClickListener { alBorrar(entrada) }
    }

    private fun esEnlace(texto: String) =
        texto.startsWith("http://", ignoreCase = true) ||
            texto.startsWith("https://", ignoreCase = true)

    /** Año*1000 + día del año: identifica el día local de una fecha. */
    private fun claveDia(milis: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = milis }
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }

    private fun nombreDia(contexto: android.content.Context, milis: Long): String {
        val hoy = claveDia(System.currentTimeMillis())
        val ayer = claveDia(System.currentTimeMillis() - 24L * 60 * 60 * 1000)
        return when (claveDia(milis)) {
            hoy -> contexto.getString(R.string.hoy)
            ayer -> contexto.getString(R.string.ayer)
            else -> formatoDia.format(Date(milis))
        }
    }
}
