package com.ziracode.qrreader

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.ziracode.qrreader.databinding.ActivityAjustesBinding

/**
 * Ajustes de la app: vibración y sonido al detectar un código, política de
 * privacidad y "acerca de".
 *
 * La política de privacidad vivirá en una página web (la ficha de Play Store
 * también la enlaza). Mientras la página no exista, se avisa al usuario en
 * lugar de abrir nada; cuando esté lista basta con poner su URL en
 * [URL_PRIVACIDAD].
 */
class AjustesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAjustesBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAjustesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.buttonBack.setOnClickListener { finish() }

        // Estado inicial y cambios. Los ajustes se consultan cada vez que la
        // cámara detecta un código, así que surten efecto al instante.
        binding.switchVibrar.isChecked = Ajustes.vibrar(this)
        binding.switchVibrar.setOnCheckedChangeListener { _, activado ->
            Ajustes.setVibrar(this, activado)
        }

        binding.switchSonido.isChecked = Ajustes.sonido(this)
        binding.switchSonido.setOnCheckedChangeListener { _, activado ->
            Ajustes.setSonido(this, activado)
        }

        binding.tarjetaPrivacidad.setOnClickListener { abrirPrivacidad() }
        binding.tarjetaAcerca.setOnClickListener { mostrarAcercaDe() }
    }

    private fun abrirPrivacidad() {
        if (URL_PRIVACIDAD.isEmpty()) {
            Toast.makeText(this, R.string.privacidad_pendiente, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            // BROWSABLE: solo apps preparadas para abrir enlaces de la web.
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(URL_PRIVACIDAD))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun mostrarAcercaDe() {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (_: Exception) {
            null
        }
        val mensaje = getString(R.string.acerca_texto) +
            (version?.let { "\n\n" + getString(R.string.version, it) } ?: "")
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setMessage(mensaje)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    companion object {
        /**
         * URL de la política de privacidad. TODO: publicar la página
         * (p. ej. GitHub Pages) y pegar aquí la dirección definitiva.
         */
        private const val URL_PRIVACIDAD = ""
    }
}
