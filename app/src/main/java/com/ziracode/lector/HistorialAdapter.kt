package com.ziracode.lector

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ziracode.lector.databinding.ItemHistorialBinding
import java.text.DateFormat
import java.util.Date

/**
 * Adaptador de la lista del historial.
 * Simple a propósito: listas de como máximo 50 entradas.
 */
class HistorialAdapter(
    private val entradas: List<EntradaHistorial>,
    private val alPulsar: (EntradaHistorial) -> Unit,
    private val alBorrar: (EntradaHistorial) -> Unit
) : RecyclerView.Adapter<HistorialAdapter.EntradaViewHolder>() {

    private val formatoFecha =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)

    class EntradaViewHolder(val binding: ItemHistorialBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EntradaViewHolder {
        val binding =
            ItemHistorialBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return EntradaViewHolder(binding)
    }

    override fun getItemCount() = entradas.size

    override fun onBindViewHolder(holder: EntradaViewHolder, position: Int) {
        val entrada = entradas[position]
        holder.binding.texto.text = entrada.texto
        holder.binding.fecha.text = formatoFecha.format(Date(entrada.fecha))
        holder.binding.root.setOnClickListener { alPulsar(entrada) }
        holder.binding.botonBorrar.setOnClickListener { alBorrar(entrada) }
    }
}
