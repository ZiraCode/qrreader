package com.ziracode.qrreader

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.util.Size
import android.view.ScaleGestureDetector
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.ziracode.qrreader.databinding.ActivityMainBinding
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private const val TAG = "LectorPrincipal"

/**
 * Pantalla única: cámara en directo + lectura de códigos QR con ZXing.
 *
 * Sin Internet, sin anuncios: los únicos permisos son la cámara y la
 * vibración. El historial se guarda solo en el móvil.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var detectorZoom: ScaleGestureDetector

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var currentResult: String? = null
    private var torchOn = false
    private var zoomLineal = 0f
    private var toneGenerator: ToneGenerator? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else showPermissionPanel()
        }

    /** Vuelve de HistorialActivity con una entrada elegida. */
    private val selectorHistorial =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
            val texto = resultado.data?.getStringExtra(HistorialActivity.EXTRA_TEXTO)
            if (resultado.resultCode == RESULT_OK && texto != null) {
                mostrarDesdeHistorial(texto)
            }
        }

    /** Selector de imágenes del sistema (no requiere permisos de almacenamiento). */
    private val selectorImagen =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) decodificarImagen(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Mientras se escanea, la pantalla no se apaga.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        cameraExecutor = Executors.newSingleThreadExecutor()

        // Vista previa en modo "textura": permite capturar el fotograma
        // visible para el escaneo manual (botón central). En una vista de
        // cámara simple el coste es imperceptible.
        binding.previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE

        // Con pantallas "de borde a borde", los controles no deben caer bajo las
        // barras del sistema (estado, navegación, gestos). Se ajustan aquí.
        val densidad = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.contenedorInferior) { v, insets ->
            val barras = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(0, 0, 0, barras.bottom + (10 * densidad).toInt())
            insets
        }
        // La hoja de resultado llega hasta el borde inferior; su contenido
        // se separa de la barra de navegación con relleno.
        ViewCompat.setOnApplyWindowInsetsListener(binding.resultPanel) { _, insets ->
            val barras = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val c = binding.resultContenido
            c.setPadding(
                c.paddingLeft, c.paddingTop, c.paddingRight,
                barras.bottom + (24 * densidad).toInt()
            )
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.permisoContenido) { v, insets ->
            val barras = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val base = (24 * densidad).toInt()
            v.setPadding(base, base + barras.top, base, base + barras.bottom)
            insets
        }

        // Zoom con gesto de pellizco: zoom lineal (0..1) y amortiguado,
        // mucho más suave que aplicar el factor del pellizco directamente.
        detectorZoom = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val camara = camera ?: return false
                    zoomLineal =
                        (zoomLineal + (detector.scaleFactor - 1f) * 0.7f).coerceIn(0f, 1f)
                    camara.cameraControl.setLinearZoom(zoomLineal)
                    return true
                }
            }
        )
        binding.previewView.setOnTouchListener { _, evento ->
            detectorZoom.onTouchEvent(evento)
            true
        }

        binding.buttonGrantPermission.setOnClickListener { askPermission() }
        binding.buttonOpenSettings.setOnClickListener { openAppSettings() }
        binding.buttonCopy.setOnClickListener { copyResult() }
        binding.buttonShare.setOnClickListener { shareResult() }
        binding.buttonScanAnother.setOnClickListener { resumeScanning() }
        binding.velo.setOnClickListener { resumeScanning() }
        binding.buttonTorch.setOnClickListener { toggleTorch() }
        binding.buttonHistory.setOnClickListener {
            selectorHistorial.launch(Intent(this, HistorialActivity::class.java))
        }
        binding.buttonGallery.setOnClickListener {
            selectorImagen.launch(
                PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    .build()
            )
        }
        binding.buttonAjustes.setOnClickListener {
            startActivity(Intent(this, AjustesActivity::class.java))
        }
        binding.buttonScan.setOnClickListener { capturarYAnalizar() }

        // Si la pantalla se ha recreado (giro, modo oscuro, idioma...) con un
        // resultado a la vista, se vuelve a mostrar sin reactivar la cámara:
        // así no se pierde ni se vuelve a leer (ni a guardar) el mismo código.
        savedInstanceState?.getString(ESTADO_RESULTADO)?.let { mostrarDesdeHistorial(it) }

        if (hasCameraPermission()) startCamera() else askPermission()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (binding.resultPanel.isVisible) {
            currentResult?.let { outState.putString(ESTADO_RESULTADO, it) }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        toneGenerator?.release()
        toneGenerator = null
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
        binding.contenedorInferior.isVisible = false
        binding.visor.isVisible = false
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
                // Con un resultado en pantalla, la cámara espera a "Escanear otro".
                if (!binding.resultPanel.isVisible) bindCamera()
            } catch (e: Exception) {
                // Error del proveedor de cámara.
                Log.w(TAG, "No se pudo obtener el proveedor de cámara", e)
                mostrarErrorCamara()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun mostrarErrorCamara() {
        showPermissionPanel()
        Toast.makeText(this, R.string.camera_error, Toast.LENGTH_LONG).show()
    }

    /**
     * Cámara trasera o, si el equipo no tiene (algunas tablets y Chromebooks),
     * la frontal. Null si no hay ninguna.
     */
    private fun elegirCamara(provider: ProcessCameraProvider): CameraSelector? = try {
        when {
            provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
            else -> null
        }
    } catch (e: Exception) {
        Log.w(TAG, "No se pudo consultar las cámaras", e)
        null
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        val selector = elegirCamara(provider)
        if (selector == null) {
            mostrarErrorCamara()
            return
        }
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
        // Relación de aspecto de la vista: delimita la franja que se analiza.
        val aspectoVista = if (binding.previewView.width > 0 && binding.previewView.height > 0) {
            binding.previewView.width.toFloat() / binding.previewView.height
        } else {
            9f / 19.5f
        }
        Log.d(TAG, "análisis limitado a la franja visible (aspecto $aspectoVista)")
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(cameraExecutor, QrCodeAnalyzer(::onCodeRead, aspectoVista)) }

        provider.unbindAll()
        camera = try {
            provider.bindToLifecycle(this, selector, preview, analysis)
        } catch (e: Exception) {
            // Cámara ocupada por otra app, desconectada o no compatible.
            Log.w(TAG, "No se pudo activar la cámara", e)
            camera = null
            mostrarErrorCamara()
            return
        }
        torchOn = false
        zoomLineal = 0f
        camera?.cameraControl?.setLinearZoom(0f)
        binding.contenedorInferior.isVisible = true
        binding.visor.isVisible = true
        pintarLinterna()
        binding.buttonTorch.isVisible = camera?.cameraInfo?.hasFlashUnit() == true
        binding.hintText.isVisible = true
    }

    // ----- Resultado -----

    /**
     * Llega desde el hilo del analizador: pasamos al hilo principal.
     */
    private fun onCodeRead(text: String) {
        runOnUiThread { procesarResultado(text) }
    }

    private fun procesarResultado(texto: String) {
        if (texto == currentResult) return
        currentResult = texto
        Historial.anadir(this, texto)
        // Los avisos se pueden desactivar en Ajustes.
        if (Ajustes.vibrar(this)) vibrate()
        if (Ajustes.sonido(this)) beep()
        // Paramos la cámara mientras se muestra el resultado: ahorra batería
        // y garantiza que no se graba nada.
        cameraProvider?.unbindAll()
        showResult(texto)
    }

    private fun mostrarDesdeHistorial(texto: String) {
        currentResult = texto
        cameraProvider?.unbindAll()
        showResult(texto)
    }

    private fun showResult(text: String) {
        binding.resultText.text = text
        binding.resultText.scrollTo(0, 0)
        val pareceEnlace = Enlaces.esEnlace(text)
        // Solo se puede abrir un enlace sin ambigüedades (ver Enlaces); el
        // dominio se muestra en ASCII para que no se pueda imitar otro.
        val dominio = Enlaces.dominioSeguro(text)
        val isUrl = dominio != null

        // Cabecera: tipo de código y, si es un enlace, su dominio.
        binding.resultTitle.setText(if (pareceEnlace) R.string.type_link else R.string.type_text)
        binding.resultIcono.setImageResource(
            if (pareceEnlace) R.drawable.ic_enlace else R.drawable.ic_texto
        )
        val subtitulo = when {
            dominio != null -> dominio
            pareceEnlace -> getString(R.string.enlace_sospechoso)
            else -> null
        }
        binding.resultSubtitulo.text = subtitulo ?: ""
        binding.resultSubtitulo.isVisible = subtitulo != null

        // Acción principal (botón grande): "Abrir" si es un enlace seguro;
        // si no, "Copiar". Con "Copiar" como principal, el icono de copiar sobra.
        binding.buttonCopy.isVisible = isUrl
        if (isUrl) {
            binding.buttonOpen.setText(R.string.open)
            binding.buttonOpen.setIconResource(R.drawable.ic_abrir)
            binding.buttonOpen.setOnClickListener { confirmOpenUrl() }
        } else {
            binding.buttonOpen.setText(R.string.copy)
            binding.buttonOpen.setIconResource(R.drawable.ic_copiar)
            binding.buttonOpen.setOnClickListener { copyResult() }
        }

        binding.contenedorInferior.isVisible = false
        binding.velo.isVisible = true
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
        binding.velo.isVisible = false
        if (!hasCameraPermission()) {
            askPermission()
        } else if (cameraProvider == null) {
            startCamera()
        } else {
            bindCamera()
        }
    }

    // ----- Escaneo manual (botón central de la isla) -----

    /**
     * Captura el fotograma actual de la vista previa a resolución completa y
     * busca un código QR en él. Pensado para códigos pequeños o lejanos:
     * se amplía con los dedos y se "dispara".
     */
    private fun capturarYAnalizar() {
        val captura = try {
            binding.previewView.bitmap
        } catch (_: Exception) {
            null
        }
        Log.d(
            TAG,
            "captura manual: bitmap=" + (captura != null) +
                (captura?.let { " ${it.width}x${it.height}" } ?: "")
        )
        if (captura == null) {
            Toast.makeText(this, R.string.camera_error, Toast.LENGTH_SHORT).show()
            return
        }
        cameraExecutor.execute {
            val texto = try {
                decodificar(captura)
            } catch (_: Exception) {
                null
            }
            Log.d(TAG, "captura manual: decodificado=" + (texto != null))
            runOnUiThread {
                if (texto != null) {
                    procesarResultado(texto)
                } else {
                    Toast.makeText(this, R.string.captura_sin_codigo, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ----- Escanear una imagen de la galería -----

    /**
     * Decodifica un QR de una imagen elegida de la galería (por ejemplo,
     * una foto o captura que alguien le ha mandado).
     */
    private fun decodificarImagen(uri: Uri) {
        cameraExecutor.execute {
            val texto = try {
                decodificarBitmap(uri)
            } catch (e: Exception) {
                Log.w(TAG, "Error al leer la imagen de la galería", e)
                null
            }
            Log.d(TAG, "imagen de galería: decodificado=" + (texto != null))
            runOnUiThread {
                if (texto != null) {
                    procesarResultado(texto)
                } else {
                    Toast.makeText(this, R.string.imagen_sin_codigo, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun decodificarBitmap(uri: Uri): String? {
        // Primera pasada: solo para conocer el tamaño y muestrear si es enorme.
        val soloTamano = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val primerFlujo = contentResolver.openInputStream(uri)
        if (primerFlujo == null) {
            Log.w(TAG, "no se pudo abrir la imagen (permiso o flujo)")
            return null
        }
        primerFlujo.use { BitmapFactory.decodeStream(it, null, soloTamano) }
        Log.d(TAG, "imagen: ${soloTamano.outWidth}x${soloTamano.outHeight}")
        if (soloTamano.outWidth <= 0 || soloTamano.outHeight <= 0) return null

        var muestra = 1
        while (maxOf(soloTamano.outWidth, soloTamano.outHeight) / muestra > 2048) muestra *= 2

        val opciones = BitmapFactory.Options().apply { inSampleSize = muestra }
        val segundoFlujo = contentResolver.openInputStream(uri)
        if (segundoFlujo == null) {
            Log.w(TAG, "no se pudo reabrir la imagen (permiso o flujo)")
            return null
        }
        val bitmap = segundoFlujo.use {
            BitmapFactory.decodeStream(it, null, opciones)
        }
        if (bitmap == null) {
            Log.w(TAG, "el mapa de bits no se pudo decodificar")
            return null
        }
        Log.d(TAG, "mapa de bits: ${bitmap.width}x${bitmap.height}")

        return decodificar(bitmap)
    }

    /** Busca un código QR en un mapa de bits (cámara manual o galería). */
    private fun decodificar(bitmap: Bitmap): String? {
        val ancho = bitmap.width
        val alto = bitmap.height
        val pixeles = IntArray(ancho * alto)
        bitmap.getPixels(pixeles, 0, ancho, 0, 0, ancho, alto)
        bitmap.recycle()

        val lector = MultiFormatReader().apply { setHints(PISTAS_DECODIFICACION) }
        return try {
            lector.decodeWithState(
                BinaryBitmap(HybridBinarizer(RGBLuminanceSource(ancho, alto, pixeles)))
            ).text
        } catch (_: NotFoundException) {
            null
        }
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
        val dominio = Enlaces.dominioSeguro(text) ?: return
        var mensaje = getString(R.string.open_dialog_message, dominio)
        if (Enlaces.esInternacional(dominio)) {
            mensaje += "\n\n" + getString(R.string.aviso_dominio_internacional)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.open_dialog_title)
            .setMessage(mensaje)
            .setPositiveButton(R.string.open) { _, _ -> openUrl(text) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openUrl(url: String) {
        if (Enlaces.dominioSeguro(url) == null) return
        try {
            // BROWSABLE: solo apps preparadas para abrir enlaces de la web.
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
            )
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
        pintarLinterna()
    }

    /** Linterna encendida: botón relleno en amarillo; apagada: icono blanco sin fondo. */
    private fun pintarLinterna() {
        val boton = binding.buttonTorch
        val texto = getString(if (torchOn) R.string.torch_off else R.string.torch_on)
        boton.contentDescription = texto
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) boton.tooltipText = texto
        val fondo = if (torchOn) ContextCompat.getColor(this, R.color.linterna_encendida) else 0
        val icono = ContextCompat.getColor(
            this, if (torchOn) R.color.on_linterna_encendida else R.color.camara_icono
        )
        boton.backgroundTintList = ColorStateList.valueOf(fondo)
        boton.iconTint = ColorStateList.valueOf(icono)
    }

    private companion object {
        const val ESTADO_RESULTADO = "resultado"
    }

    // ----- Avisos al detectar un código -----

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

    /**
     * Pitido corto con el tono del sistema (no añade ningún recurso ni permiso).
     * Respeta el modo silencio y el de vibración.
     */
    private fun beep() {
        try {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            }
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
        } catch (_: Exception) {
            // Sin sonido: no pasa nada, queda la vibración.
        }
    }
}
