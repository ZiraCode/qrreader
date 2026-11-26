package com.ziracode.qrreader

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.ziracode.qrreader.databinding.ActivityHistorialBinding

/**
 * Lista de los últimos códigos leídos (guardados solo en este móvil).
 *
 * La raíz del layout usa fitsSystemWindows: el sistema reserva el espacio
 * de la barra de estado y la de navegación, así que la barra superior queda
 * siempre visible y usable.
 *
 * Al pulsar una entrada, se devuelve a la pantalla principal para volver
 * a mostrarla con sus acciones.
 */
class HistorialActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHistorialBinding
    private lateinit var adaptador: HistorialAdapter
    private var entradas: MutableList<EntradaHistorial> = mutableListOf()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistorialBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.buttonBack.setOnClickListener { finish() }
        binding.buttonVaciar.setOnClickListener { confirmarVaciar() }
        binding.buttonEscanear.setOnClickListener { finish() }

        entradas = Historial.cargar(this)
        adaptador = HistorialAdapter(
            entradas,
            alPulsar = { entrada ->
                setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXTO, entrada.texto))
                finish()
            },
            alBorrar = { entrada ->
                val indice = entradas.indexOf(entrada)
                if (indice >= 0) {
                    entradas.removeAt(indice)
                    Historial.guardar(this, entradas)
                    // Toda la lista: cambian cabeceras de día y esquinas de los vecinos.
                    adaptador.notifyDataSetChanged()
                    refrescarVacio()
                }
            }
        )
        binding.lista.adapter = adaptador
        refrescarVacio()
    }

    private fun refrescarVacio() {
        binding.textoVacio.isVisible = entradas.isEmpty()
        binding.lista.isVisible = entradas.isNotEmpty()
        binding.contador.isVisible = entradas.isNotEmpty()
        binding.contador.text = resources.getQuantityString(
            R.plurals.historial_contador, entradas.size, entradas.size
        )
    }

    private fun confirmarVaciar() {
        if (entradas.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.vaciar_confirmar_titulo)
            .setMessage(getString(R.string.vaciar_confirmar_mensaje, entradas.size))
            .setPositiveButton(R.string.vaciar_aceptar) { _, _ ->
                entradas.clear()
                Historial.guardar(this, entradas)
                adaptador.notifyDataSetChanged()
                refrescarVacio()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_TEXTO = "texto"
    }
}
