package com.ziracode.qrreader

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.ziracode.qrreader.databinding.ActivitySettingsBinding

/**
 * App settings: vibration and sound when a code is detected, privacy policy
 * and "about".
 *
 * The privacy policy is published on GitHub Pages ([PRIVACY_BASE_URL]); the
 * Play Store listing links to the same page.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.buttonBack.setOnClickListener { finish() }

        // Initial state and changes. The settings are read every time the
        // camera detects a code, so they take effect immediately.
        binding.vibrationSwitch.isChecked = Settings.vibrationEnabled(this)
        binding.vibrationSwitch.setOnCheckedChangeListener { _, enabled ->
            Settings.setVibrationEnabled(this, enabled)
        }

        binding.soundSwitch.isChecked = Settings.soundEnabled(this)
        binding.soundSwitch.setOnCheckedChangeListener { _, enabled ->
            Settings.setSoundEnabled(this, enabled)
        }

        binding.privacyCard.setOnClickListener { openPrivacyPolicy() }
        binding.aboutCard.setOnClickListener { showAbout() }
    }

    private fun openPrivacyPolicy() {
        // The policy is published in Spanish and English: the version matching
        // the app language is opened (English as fallback, same as resources).
        val page = if (resources.configuration.locales[0].language == "es") {
            "privacidad.html"
        } else {
            "privacy.html"
        }
        try {
            // BROWSABLE: only apps prepared to open web links.
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("$PRIVACY_BASE_URL/$page"))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAbout() {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (_: Exception) {
            null
        }
        val message = getString(R.string.about_text) +
            (version?.let { "\n\n" + getString(R.string.version, it) } ?: "")
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    companion object {
        /** Base URL of the privacy policy (ES and EN), published on GitHub Pages. */
        private const val PRIVACY_BASE_URL = "https://ziracode.github.io/qrreader"
    }
}
