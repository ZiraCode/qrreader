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
 * La política de privacidad está publicada en GitHub Pages
 * ([BASE_URL_PRIVACIDAD]); la ficha de Play Store enlaza la misma página.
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
        // La política está publicada en español e inglés: se abre la versión del
        // idioma de la app (inglés como fallback, igual que los recursos).
        val pagina = if (resources.configuration.locales[0].language == "es") {
            "privacidad.html"
        } else {
            "privacy.html"
        }
        try {
            // BROWSABLE: solo apps preparadas para abrir enlaces de la web.
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("$BASE_URL_PRIVACIDAD/$pagina"))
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
        /** Base de la política de privacidad (ES y EN), publicada en GitHub Pages. */
        private const val BASE_URL_PRIVACIDAD = "https://ziracode.github.io/qrreader"
    }
}
