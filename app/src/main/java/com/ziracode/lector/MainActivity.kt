package com.ziracode.lector

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Size
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.ziracode.lector.databinding.ActivityMainBinding
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Pantalla única: cámara en directo + lectura de códigos QR con ZXing.
 *
 * Sin Internet, sin anuncios: el único permiso que pide es la cámara
 * (y la vibración, para avisar cuando lee un código).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var cameraExecutor: ExecutorService

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var currentResult: String? = null
    private var torchOn = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else showPermissionPanel()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Mientras se escanea, la pantalla no se apaga.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        cameraExecutor = Executors.newSingleThreadExecutor()

        binding.buttonGrantPermission.setOnClickListener { askPermission() }
        binding.buttonOpenSettings.setOnClickListener { openAppSettings() }
        binding.buttonCopy.setOnClickListener { copyResult() }
        binding.buttonOpen.setOnClickListener { confirmOpenUrl() }
        binding.buttonShare.setOnClickListener { shareResult() }
        binding.buttonScanAnother.setOnClickListener { resumeScanning() }
        binding.buttonTorch.setOnClickListener { toggleTorch() }

        if (hasCameraPermission()) startCamera() else askPermission()
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }

    // ----- Permisos -----

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun askPermission() {
        if (hasCameraPermission()) {
            startCamera()
        } else {
            showPermissionPanel()
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun showPermissionPanel() {
        binding.permissionPanel.isVisible = true
        binding.hintText.isVisible = false
        binding.buttonTorch.isVisible = false
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        )
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }

    // ----- Cámara -----

    private fun startCamera() {
        binding.permissionPanel.isVisible = false
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                cameraProvider = providerFuture.get()
                bindCamera()
            } catch (_: Exception) {
                // Sin cámara disponible o error del proveedor.
                showPermissionPanel()
                Toast.makeText(this, R.string.camera_error, Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(binding.previewView.surfaceProvider)
        }
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(1280, 720),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(cameraExecutor, QrCodeAnalyzer(::onCodeRead)) }

        provider.unbindAll()
        camera = provider.bindToLifecycle(
            this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
        )
        torchOn = false
        binding.buttonTorch.contentDescription = getString(R.string.torch_on)
        binding.buttonTorch.isVisible = camera?.cameraInfo?.hasFlashUnit() == true
        binding.hintText.isVisible = true
    }

    // ----- Resultado -----

    /**
     * Llega desde el hilo del analizador: pasamos al hilo principal.
     */
    private fun onCodeRead(text: String) {
        runOnUiThread {
            if (text == currentResult) return@runOnUiThread
            currentResult = text
            vibrate()
            // Paramos la cámara mientras se muestra el resultado: ahorra batería
            // y garantiza que no se graba nada.
            cameraProvider?.unbindAll()
            showResult(text)
        }
    }

    private fun showResult(text: String) {
        binding.resultText.text = text
        val isUrl = text.startsWith("http://", ignoreCase = true) ||
            text.startsWith("https://", ignoreCase = true)
        binding.buttonOpen.isVisible = isUrl
        binding.hintText.isVisible = false
        binding.buttonTorch.isVisible = false
        binding.resultPanel.isVisible = true
        // Avisa a TalkBack de que hay un resultado nuevo.
        // (API marcada como obsoleta desde la 33, pero sigue siendo la forma
        // fiable de hacer el anuncio en todas las versiones soportadas.)
        @Suppress("DEPRECATION")
        binding.resultText.announceForAccessibility(text)
    }

    private fun resumeScanning() {
        currentResult = null
        binding.resultPanel.isVisible = false
        bindCamera()
    }

    // ----- Acciones sobre el resultado -----

    private fun copyResult() {
        val text = currentResult ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.clipboard_label), text))
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun confirmOpenUrl() {
        val text = currentResult ?: return
        val host = Uri.parse(text).host ?: text
        AlertDialog.Builder(this)
            .setTitle(R.string.open_dialog_title)
            .setMessage(getString(R.string.open_dialog_message, host))
            .setPositiveButton(R.string.open) { _, _ -> openUrl(text) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareResult() {
        val text = currentResult ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.share)))
        } catch (_: Exception) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleTorch() {
        val cam = camera ?: return
        torchOn = !torchOn
        cam.cameraControl.enableTorch(torchOn)
        binding.buttonTorch.contentDescription =
            getString(if (torchOn) R.string.torch_off else R.string.torch_on)
    }

    // ----- Vibración (aviso al leer un código) -----

    private fun vibrate() {
        try {
            val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                manager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(80)
            }
        } catch (_: Exception) {
            // Si el móvil no tiene vibrador, no pasa nada.
        }
    }
}
