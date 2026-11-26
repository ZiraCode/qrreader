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
import android.provider.Settings as SystemSettings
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

private const val TAG = "MainActivity"

/**
 * Single screen: live camera + QR code reading with ZXing.
 *
 * No Internet, no ads: the only permissions are camera and vibration.
 * The history is stored on the phone only.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var zoomDetector: ScaleGestureDetector

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var currentResult: String? = null
    private var torchOn = false
    private var linearZoom = 0f
    private var toneGenerator: ToneGenerator? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else showPermissionPanel()
        }

    /** Comes back from HistoryActivity with a chosen entry. */
    private val historyLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val text = result.data?.getStringExtra(HistoryActivity.EXTRA_TEXT)
            if (result.resultCode == RESULT_OK && text != null) {
                showFromHistory(text)
            }
        }

    /** System image picker (requires no storage permissions). */
    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) decodeImage(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Keep the screen on while scanning.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        cameraExecutor = Executors.newSingleThreadExecutor()

        // Preview in "texture" mode: allows capturing the visible frame for
        // the manual capture (center button). On a plain camera view the cost
        // is imperceptible.
        binding.previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE

        // On edge-to-edge screens, controls must not fall under the system
        // bars (status, navigation, gestures). Adjusted here.
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomContainer) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(0, 0, 0, bars.bottom + (10 * density).toInt())
            insets
        }
        // The result sheet reaches the bottom edge; its content is kept away
        // from the navigation bar with padding.
        ViewCompat.setOnApplyWindowInsetsListener(binding.resultPanel) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val c = binding.resultContent
            c.setPadding(
                c.paddingLeft, c.paddingTop, c.paddingRight,
                bars.bottom + (24 * density).toInt()
            )
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.permissionContent) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val base = (24 * density).toInt()
            v.setPadding(base, base + bars.top, base, base + bars.bottom)
            insets
        }

        // Pinch-to-zoom: linear (0..1) and damped zoom, much smoother than
        // applying the pinch factor directly.
        zoomDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val cam = camera ?: return false
                    linearZoom =
                        (linearZoom + (detector.scaleFactor - 1f) * 0.7f).coerceIn(0f, 1f)
                    cam.cameraControl.setLinearZoom(linearZoom)
                    return true
                }
            }
        )
        binding.previewView.setOnTouchListener { _, event ->
            zoomDetector.onTouchEvent(event)
            true
        }

        binding.buttonGrantPermission.setOnClickListener { askPermission() }
        binding.buttonOpenSettings.setOnClickListener { openAppSettings() }
        binding.buttonCopy.setOnClickListener { copyResult() }
        binding.buttonShare.setOnClickListener { shareResult() }
        binding.buttonScanAnother.setOnClickListener { resumeScanning() }
        binding.scrim.setOnClickListener { resumeScanning() }
        binding.buttonTorch.setOnClickListener { toggleTorch() }
        binding.buttonHistory.setOnClickListener {
            historyLauncher.launch(Intent(this, HistoryActivity::class.java))
        }
        binding.buttonGallery.setOnClickListener {
            galleryLauncher.launch(
                PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    .build()
            )
        }
        binding.buttonSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.buttonScan.setOnClickListener { captureAndAnalyze() }

        // If the screen has been recreated (rotation, dark mode, language...)
        // with a result on display, show it again without restarting the
        // camera: the same code is neither lost nor re-read (nor re-saved).
        savedInstanceState?.getString(KEY_RESULT)?.let { showFromHistory(it) }

        if (hasCameraPermission()) startCamera() else askPermission()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (binding.resultPanel.isVisible) {
            currentResult?.let { outState.putString(KEY_RESULT, it) }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        toneGenerator?.release()
        toneGenerator = null
    }

    // ----- Permissions -----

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
        binding.bottomContainer.isVisible = false
        binding.scanFrame.isVisible = false
    }

    private fun openAppSettings() {
        val intent = Intent(
            SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        )
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }

    // ----- Camera -----

    private fun startCamera() {
        binding.permissionPanel.isVisible = false
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                cameraProvider = providerFuture.get()
                // With a result on screen, the camera waits for "Scan another".
                if (!binding.resultPanel.isVisible) bindCamera()
            } catch (e: Exception) {
                // Camera provider error.
                Log.w(TAG, "Could not get the camera provider", e)
                showCameraError()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun showCameraError() {
        showPermissionPanel()
        Toast.makeText(this, R.string.camera_error, Toast.LENGTH_LONG).show()
    }

    /**
     * Back camera or, if the device has none (some tablets and Chromebooks),
     * the front one. Null if there is no camera at all.
     */
    private fun chooseCamera(provider: ProcessCameraProvider): CameraSelector? = try {
        when {
            provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
            else -> null
        }
    } catch (e: Exception) {
        Log.w(TAG, "Could not query the cameras", e)
        null
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        val selector = chooseCamera(provider)
        if (selector == null) {
            showCameraError()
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
        // View aspect ratio: bounds the strip that gets analyzed.
        val viewAspect = if (binding.previewView.width > 0 && binding.previewView.height > 0) {
            binding.previewView.width.toFloat() / binding.previewView.height
        } else {
            9f / 19.5f
        }
        Log.d(TAG, "analysis limited to the visible strip (aspect $viewAspect)")
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(cameraExecutor, QrCodeAnalyzer(::onCodeRead, viewAspect)) }

        provider.unbindAll()
        camera = try {
            provider.bindToLifecycle(this, selector, preview, analysis)
        } catch (e: Exception) {
            // Camera busy in another app, disconnected or unsupported.
            Log.w(TAG, "Could not enable the camera", e)
            camera = null
            showCameraError()
            return
        }
        torchOn = false
        linearZoom = 0f
        camera?.cameraControl?.setLinearZoom(0f)
        binding.bottomContainer.isVisible = true
        binding.scanFrame.isVisible = true
        updateTorchButton()
        binding.buttonTorch.isVisible = camera?.cameraInfo?.hasFlashUnit() == true
        binding.hintText.isVisible = true
    }

    // ----- Result -----

    /**
     * Arrives on the analyzer thread: move to the main thread.
     */
    private fun onCodeRead(text: String) {
        runOnUiThread { processResult(text) }
    }

    private fun processResult(text: String) {
        if (text == currentResult) return
        currentResult = text
        History.add(this, text)
        // Vibration and sound can be turned off in Settings.
        if (Settings.vibrationEnabled(this)) vibrate()
        if (Settings.soundEnabled(this)) beep()
        // The camera is stopped while the result is shown: it saves battery
        // and guarantees nothing gets recorded.
        cameraProvider?.unbindAll()
        showResult(text)
    }

    private fun showFromHistory(text: String) {
        currentResult = text
        cameraProvider?.unbindAll()
        showResult(text)
    }

    private fun showResult(text: String) {
        binding.resultText.text = text
        binding.resultText.scrollTo(0, 0)
        val isLink = LinkSafety.isLink(text)
        // Only a link with no ambiguities can be opened (see LinkSafety); the
        // domain is shown in ASCII so it cannot impersonate another one.
        val domain = LinkSafety.safeDomain(text)
        val isUrl = domain != null

        // Header: code type and, if it is a link, its domain.
        binding.resultTitle.setText(if (isLink) R.string.type_link else R.string.type_text)
        binding.resultIcon.setImageResource(
            if (isLink) R.drawable.ic_link else R.drawable.ic_text
        )
        val subtitle = when {
            domain != null -> domain
            isLink -> getString(R.string.suspicious_link)
            else -> null
        }
        binding.resultSubtitle.text = subtitle ?: ""
        binding.resultSubtitle.isVisible = subtitle != null

        // Main action (large button): "Open" if it is a safe link; otherwise
        // "Copy". With "Copy" as the main action, the copy icon is redundant.
        binding.buttonCopy.isVisible = isUrl
        if (isUrl) {
            binding.buttonOpen.setText(R.string.open)
            binding.buttonOpen.setIconResource(R.drawable.ic_open)
            binding.buttonOpen.setOnClickListener { confirmOpenUrl() }
        } else {
            binding.buttonOpen.setText(R.string.copy)
            binding.buttonOpen.setIconResource(R.drawable.ic_copy)
            binding.buttonOpen.setOnClickListener { copyResult() }
        }

        binding.bottomContainer.isVisible = false
        binding.scrim.isVisible = true
        binding.resultPanel.isVisible = true
        // Tell TalkBack there is a new result.
        // (API marked as deprecated since 33, but still the reliable way to
        // make the announcement on every supported version.)
        @Suppress("DEPRECATION")
        binding.resultText.announceForAccessibility(text)
    }

    private fun resumeScanning() {
        currentResult = null
        binding.resultPanel.isVisible = false
        binding.scrim.isVisible = false
        if (!hasCameraPermission()) {
            askPermission()
        } else if (cameraProvider == null) {
            startCamera()
        } else {
            bindCamera()
        }
    }

    // ----- Manual capture (center button of the action island) -----

    /**
     * Captures the current preview frame at full resolution and looks for a
     * QR code in it. Meant for small or far-away codes: zoom in with your
     * fingers and fire.
     */
    private fun captureAndAnalyze() {
        val capture = try {
            binding.previewView.bitmap
        } catch (_: Exception) {
            null
        }
        Log.d(
            TAG,
            "manual capture: bitmap=" + (capture != null) +
                (capture?.let { " ${it.width}x${it.height}" } ?: "")
        )
        if (capture == null) {
            Toast.makeText(this, R.string.camera_error, Toast.LENGTH_SHORT).show()
            return
        }
        cameraExecutor.execute {
            val text = try {
                decode(capture)
            } catch (_: Exception) {
                null
            }
            Log.d(TAG, "manual capture: decoded=" + (text != null))
            runOnUiThread {
                if (text != null) {
                    processResult(text)
                } else {
                    Toast.makeText(this, R.string.capture_no_code, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ----- Scan an image from the gallery -----

    /**
     * Decodes a QR from an image picked from the gallery (for example, a
     * photo or screenshot someone has sent).
     */
    private fun decodeImage(uri: Uri) {
        cameraExecutor.execute {
            val text = try {
                decodeBitmap(uri)
            } catch (e: Exception) {
                Log.w(TAG, "Error reading the gallery image", e)
                null
            }
            Log.d(TAG, "gallery image: decoded=" + (text != null))
            runOnUiThread {
                if (text != null) {
                    processResult(text)
                } else {
                    Toast.makeText(this, R.string.image_no_code, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun decodeBitmap(uri: Uri): String? {
        // First pass: only to learn the size and downsample if it is huge.
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val firstStream = contentResolver.openInputStream(uri)
        if (firstStream == null) {
            Log.w(TAG, "could not open the image (permission or stream)")
            return null
        }
        firstStream.use { BitmapFactory.decodeStream(it, null, boundsOptions) }
        Log.d(TAG, "image: ${boundsOptions.outWidth}x${boundsOptions.outHeight}")
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

        var sampleSize = 1
        while (maxOf(boundsOptions.outWidth, boundsOptions.outHeight) / sampleSize > 2048) sampleSize *= 2

        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val secondStream = contentResolver.openInputStream(uri)
        if (secondStream == null) {
            Log.w(TAG, "could not reopen the image (permission or stream)")
            return null
        }
        val bitmap = secondStream.use {
            BitmapFactory.decodeStream(it, null, options)
        }
        if (bitmap == null) {
            Log.w(TAG, "the bitmap could not be decoded")
            return null
        }
        Log.d(TAG, "bitmap: ${bitmap.width}x${bitmap.height}")

        return decode(bitmap)
    }

    /** Looks for a QR code in a bitmap (manual capture or gallery). */
    private fun decode(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        bitmap.recycle()

        val reader = MultiFormatReader().apply { setHints(DECODE_HINTS) }
        return try {
            reader.decodeWithState(
                BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
            ).text
        } catch (_: NotFoundException) {
            null
        }
    }

    // ----- Actions on the result -----

    private fun copyResult() {
        val text = currentResult ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.clipboard_label), text))
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun confirmOpenUrl() {
        val text = currentResult ?: return
        val domain = LinkSafety.safeDomain(text) ?: return
        var message = getString(R.string.open_dialog_message, domain)
        if (LinkSafety.isInternationalized(domain)) {
            message += "\n\n" + getString(R.string.internationalized_domain_warning)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.open_dialog_title)
            .setMessage(message)
            .setPositiveButton(R.string.open) { _, _ -> openUrl(text) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openUrl(url: String) {
        if (LinkSafety.safeDomain(url) == null) return
        try {
            // BROWSABLE: only apps prepared to open web links.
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
        updateTorchButton()
    }

    /** Torch on: filled button in yellow; off: plain white icon. */
    private fun updateTorchButton() {
        val button = binding.buttonTorch
        val label = getString(if (torchOn) R.string.torch_off else R.string.torch_on)
        button.contentDescription = label
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) button.tooltipText = label
        val background = if (torchOn) ContextCompat.getColor(this, R.color.torch_lit) else 0
        val icon = ContextCompat.getColor(
            this, if (torchOn) R.color.on_torch_lit else R.color.camera_icon
        )
        button.backgroundTintList = ColorStateList.valueOf(background)
        button.iconTint = ColorStateList.valueOf(icon)
    }

    private companion object {
        const val KEY_RESULT = "result"
    }

    // ----- Feedback when a code is detected -----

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
            // If the phone has no vibrator, nothing happens.
        }
    }

    /**
     * Short beep with the system tone (adds no resource or permission).
     * Respects silent and vibrate modes.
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
            // No sound: nothing happens, vibration remains.
        }
    }
}
