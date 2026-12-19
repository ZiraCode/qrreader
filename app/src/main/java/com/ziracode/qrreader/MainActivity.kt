package com.ziracode.qrreader

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.ContactsContract
import android.provider.Settings as SystemSettings
import android.util.Log
import android.util.Size
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.TooltipCompat
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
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
import com.google.zxing.RGBLuminanceSource
import com.ziracode.qrreader.databinding.ActivityMainBinding
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private const val TAG = "MainActivity"

/** Main button of the result sheet: text, icon and what it does. */
private class MainAction(
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    val run: () -> Unit
)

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
    private var currentContent: QrContent? = null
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

    /** System "Save network?" dialog (Android 11+): answers whether it was saved. */
    private val wifiLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                Toast.makeText(this, R.string.wifi_saved, Toast.LENGTH_SHORT).show()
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
        // Tap to focus (and expose) on that point. A pinch is not a tap.
        var multiTouch = false
        val tapDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    if (!multiTouch) focusAt(e.x, e.y)
                    return true
                }
            }
        )
        binding.previewView.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> multiTouch = false
                MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true
                MotionEvent.ACTION_UP -> if (!multiTouch) view.performClick()
            }
            zoomDetector.onTouchEvent(event)
            tapDetector.onTouchEvent(event)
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
        val content = QrContent.parse(text)
        currentContent = content
        binding.resultText.text = content.details(this)
        binding.resultText.scrollTo(0, 0)

        // Header: code type and, for links, the domain. Only a link with no
        // ambiguities can be opened (see LinkSafety); the domain is shown in
        // ASCII so it cannot impersonate another one.
        binding.resultTitle.setText(content.titleRes)
        binding.resultIcon.setImageResource(content.iconRes)
        val subtitle = when {
            content is QrContent.Link -> content.domain ?: getString(R.string.suspicious_link)
            content is QrContent.Phone && !content.dialable -> getString(R.string.phone_service_code)
            else -> null
        }
        binding.resultSubtitle.text = subtitle ?: ""
        binding.resultSubtitle.isVisible = subtitle != null

        // Main action (large button), depending on the content; "Copy" when
        // there is nothing else to do. With "Copy" as the main action, the
        // copy icon is redundant.
        val main: MainAction? = when (content) {
            is QrContent.Link -> if (content.domain == null) null else
                MainAction(R.string.open, R.drawable.ic_open) { confirmOpenUrl(content) }
            is QrContent.Wifi ->
                MainAction(R.string.action_connect, R.drawable.ic_wifi) { connectWifi(content) }
            is QrContent.Contact ->
                MainAction(R.string.action_add_contact, R.drawable.ic_contact) { addContact(content) }
            is QrContent.Phone -> if (!content.dialable) null else
                MainAction(R.string.action_call, R.drawable.ic_phone) { dial(content) }
            is QrContent.Email ->
                MainAction(R.string.action_write_email, R.drawable.ic_email) { writeEmail(content) }
            is QrContent.Sms ->
                MainAction(R.string.action_write_sms, R.drawable.ic_sms) { writeSms(content) }
            is QrContent.Location ->
                MainAction(R.string.action_open_map, R.drawable.ic_location) { openMap(content) }
            is QrContent.Text -> null
        }
        val action = main ?: MainAction(R.string.copy, R.drawable.ic_copy) { copyResult() }
        binding.buttonOpen.setText(action.label)
        binding.buttonOpen.setIconResource(action.icon)
        binding.buttonOpen.setOnClickListener { action.run() }
        binding.buttonCopy.isVisible = main != null
        // For a Wi-Fi network, the useful thing to copy is the password.
        val copyLabel = getString(
            if (content is QrContent.Wifi && content.password != null) R.string.copy_password else R.string.copy
        )
        binding.buttonCopy.contentDescription = copyLabel
        TooltipCompat.setTooltipText(binding.buttonCopy, copyLabel)

        binding.bottomContainer.isVisible = false
        binding.scrim.isVisible = true
        binding.resultPanel.isVisible = true
        // Tell TalkBack there is a new result.
        // (API marked as deprecated since 33, but still the reliable way to
        // make the announcement on every supported version.)
        @Suppress("DEPRECATION")
        binding.resultText.announceForAccessibility(binding.resultText.text)
    }

    private fun resumeScanning() {
        currentResult = null
        currentContent = null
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

        return decodeStill(RGBLuminanceSource(width, height, pixels))
    }

    // ----- Actions on the result -----

    /** Copies what is shown; for a Wi-Fi network, its password. */
    private fun copyResult() {
        val content = currentContent ?: return
        val password = (content as? QrContent.Wifi)?.password
        if (password != null) {
            copyToClipboard(password, sensitive = true)
            Toast.makeText(this, R.string.password_copied, Toast.LENGTH_SHORT).show()
        } else {
            copyToClipboard(content.details(this))
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * [sensitive] hides the text from the clipboard preview that Android 13+
     * shows on screen (passwords).
     */
    private fun copyToClipboard(text: String, sensitive: Boolean = false) {
        val clip = ClipData.newPlainText(getString(R.string.clipboard_label), text)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply {
                // ClipDescription.EXTRA_IS_SENSITIVE (API 33); older versions ignore it.
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(clip)
    }

    private fun confirmOpenUrl(link: QrContent.Link) {
        val domain = link.domain ?: return
        var message = getString(R.string.open_dialog_message, domain)
        if (LinkSafety.isInternationalized(domain)) {
            message += "\n\n" + getString(R.string.internationalized_domain_warning)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.open_dialog_title)
            .setMessage(message)
            .setPositiveButton(R.string.open) { _, _ -> openUrl(link.url) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // ----- Actions for each kind of content -----
    // They only hand the data to another app (dialer, mail, messages, maps,
    // contacts, Wi-Fi settings), where the user confirms: this app needs no
    // extra permissions and sends nothing by itself.

    /**
     * Android 11+: the system "Save network?" dialog, which needs no
     * permission. Older versions, or networks an app cannot save (WEP,
     * corporate): the password is copied and the Wi-Fi settings opened.
     */
    private fun connectWifi(wifi: QrContent.Wifi) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val suggestion = wifiSuggestion(wifi)
            if (suggestion != null) {
                try {
                    wifiLauncher.launch(
                        Intent(SystemSettings.ACTION_WIFI_ADD_NETWORKS)
                            .putParcelableArrayListExtra(
                                SystemSettings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(suggestion)
                            )
                    )
                    return
                } catch (e: ActivityNotFoundException) {
                    Log.w(TAG, "No screen to add Wi-Fi networks", e)
                }
            }
        }
        if (wifi.password != null) {
            copyToClipboard(wifi.password, sensitive = true)
            Toast.makeText(
                this, getString(R.string.wifi_paste_password, wifi.ssid), Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(
                this, getString(R.string.wifi_choose_network, wifi.ssid), Toast.LENGTH_LONG
            ).show()
        }
        launch(Intent(SystemSettings.ACTION_WIFI_SETTINGS))
    }

    /** The network for the system dialog, or null if it cannot be described there. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun wifiSuggestion(wifi: QrContent.Wifi): WifiNetworkSuggestion? {
        val builder = WifiNetworkSuggestion.Builder().setSsid(wifi.ssid)
        return try {
            when (wifi.security) {
                WifiSecurity.OPEN -> Unit
                WifiSecurity.WPA -> builder.setWpa2Passphrase(wifi.password ?: return null)
                WifiSecurity.WPA3 -> builder.setWpa3Passphrase(wifi.password ?: return null)
                else -> return null
            }
            if (wifi.hidden) builder.setIsHiddenSsid(true)
            builder.build()
        } catch (e: IllegalArgumentException) {
            // Name or password Android does not accept (length, characters).
            Log.w(TAG, "Wi-Fi network not valid for the system dialog", e)
            null
        }
    }

    /** Opens the contacts app with the form filled in; the user saves it. */
    private fun addContact(contact: QrContent.Contact) {
        val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            contact.name?.let { putExtra(ContactsContract.Intents.Insert.NAME, it) }
            contact.organization?.let { putExtra(ContactsContract.Intents.Insert.COMPANY, it) }
            contact.jobTitle?.let { putExtra(ContactsContract.Intents.Insert.JOB_TITLE, it) }
            contact.note?.let { putExtra(ContactsContract.Intents.Insert.NOTES, it) }
            contact.addresses.firstOrNull()?.let { putExtra(ContactsContract.Intents.Insert.POSTAL, it) }
            val phoneKeys = listOf(
                ContactsContract.Intents.Insert.PHONE,
                ContactsContract.Intents.Insert.SECONDARY_PHONE,
                ContactsContract.Intents.Insert.TERTIARY_PHONE
            )
            contact.phones.zip(phoneKeys).forEach { (phone, key) -> putExtra(key, phone) }
            val emailKeys = listOf(
                ContactsContract.Intents.Insert.EMAIL,
                ContactsContract.Intents.Insert.SECONDARY_EMAIL,
                ContactsContract.Intents.Insert.TERTIARY_EMAIL
            )
            contact.emails.zip(emailKeys).forEach { (email, key) -> putExtra(key, email) }
            if (contact.websites.isNotEmpty()) {
                val websites = ArrayList(contact.websites.map { url ->
                    ContentValues().apply {
                        put(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE
                        )
                        put(ContactsContract.CommonDataKinds.Website.URL, url)
                    }
                })
                putParcelableArrayListExtra(ContactsContract.Intents.Insert.DATA, websites)
            }
        }
        launch(intent)
    }

    /** Dialer with the number typed in: the user presses call (no permission needed). */
    private fun dial(phone: QrContent.Phone) {
        launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone.number, null)))
    }

    private fun writeEmail(email: QrContent.Email) {
        launch(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, email.to.toTypedArray())
            email.subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
            email.body?.let { putExtra(Intent.EXTRA_TEXT, it) }
        })
    }

    /** Messages app with the text written: the user presses send. */
    private fun writeSms(sms: QrContent.Sms) {
        launch(
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", sms.numbers.joinToString(";"), null))
                .apply { sms.body?.let { putExtra("sms_body", it) } }
        )
    }

    private fun openMap(location: QrContent.Location) {
        launch(Intent(Intent.ACTION_VIEW, Uri.parse(location.geoUri)))
    }

    /** Opens another app, or says there is none for it. */
    private fun launch(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUrl(url: String) {
        if (LinkSafety.safeDomain(url) == null) return
        try {
            // BROWSABLE: only apps prepared to open web links.
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(LinkSafety.linkUrl(url)))
                    .addCategory(Intent.CATEGORY_BROWSABLE)
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareResult() {
        val text = currentContent?.details(this) ?: return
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

    /**
     * Focuses and sets the exposure on the tapped point; after a few seconds
     * CameraX returns to continuous autofocus. Fixed-focus cameras (some old
     * or cheap phones) do not support it: then nothing happens.
     */
    private fun focusAt(x: Float, y: Float) {
        val cam = camera ?: return
        val point = binding.previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        ).build()
        if (!cam.cameraInfo.isFocusMeteringSupported(action)) return
        cam.cameraControl.startFocusAndMetering(action)
        showFocusRing(x, y)
    }

    /** Brief ring on the tapped point, so the user knows the tap was noticed. */
    private fun showFocusRing(x: Float, y: Float) {
        val ring = binding.focusRing
        val half = 32 * resources.displayMetrics.density
        ring.animate().cancel()
        ring.translationX = x - half
        ring.translationY = y - half
        ring.alpha = 1f
        ring.scaleX = 1.3f
        ring.scaleY = 1.3f
        ring.isVisible = true
        ring.animate().scaleX(1f).scaleY(1f).setDuration(200).withEndAction {
            ring.animate().alpha(0f).setStartDelay(700).setDuration(300)
                .withEndAction { ring.isVisible = false }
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
