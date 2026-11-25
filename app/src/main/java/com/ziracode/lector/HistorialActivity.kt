package com.ziracode.lector

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.ziracode.lector.databinding.ActivityHistorialBinding

/**
 * Lista de los últimos códigos leídos (guardados solo en este móvil).
 *
 * Controles en "isla" inferior, como en la pantalla principal: nada bajo las
 * barras del sistema. Al pulsar una entrada, se devuelve a la pantalla
 * principal para volver a mostrarla con sus acciones.
 */
class HistorialActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHistorialBinding
    private lateinit var adaptador: HistorialAdapter
    private var entradas: MutableList<EntradaHistorial> = mutableListOf()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistorialBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Pantalla completa: la lista no queda bajo la barra de estado y la
        // isla respeta la barra de navegación.
        val densidad = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.lista) { v, insets ->
            val barras = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                0,
                barras.top + (8 * densidad).toInt(),
                0,
                (140 * densidad).toInt() // hueco para que la isla no tape la última entrada
            )
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.contenedorIsla) { v, insets ->
            val barras = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(0, 0, 0, barras.bottom + (10 * densidad).toInt())
            insets
        }

        binding.buttonBack.setOnClickListener { finish() }
        binding.buttonVaciar.setOnClickListener { confirmarVaciar() }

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
                    adaptador.notifyItemRemoved(indice)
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
