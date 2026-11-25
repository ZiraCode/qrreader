package com.ziracode.lector

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.ziracode.lector.databinding.ActivityHistorialBinding

/**
 * Lista de los últimos códigos leídos (guardados solo en este móvil).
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

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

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

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_historial, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.accionVaciar -> {
                confirmarVaciar()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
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
