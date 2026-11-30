package com.crazyboss.fastlens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * FastLens v1.1 — pure image-upload visual search.
 *
 * No object detection, no labeling, no OCR, no text search, no API keys.
 * Camera preview runs continuously and is NEVER stopped by a search.
 * Volume up / volume down (or the on-screen button) = capture the latest
 * frame, show it as a thumbnail, upload it to Lens, show Lens results.
 * Old searches are cancelled, never queued. Every failure updates the
 * visible status text and offers a Retry button for the same bitmap.
 * Nothing is ever silently swallowed.
 */
class MainActivity : AppCompatActivity() {

    // ---------- Views ----------
    private lateinit var previewView: PreviewView
    private lateinit var liveBadge: TextView
    private lateinit var fabSearch: ImageButton
    private lateinit var permissionView: View
    private lateinit var permissionStatus: TextView
    private lateinit var permissionButton: Button
    private lateinit var panel: LinearLayout
    private lateinit var dragHandle: View
    private lateinit var panelThumbnail: ImageView
    private lateinit var panelStatus: TextView
    private lateinit var retryButton: Button
    private lateinit var webView: WebView
    private lateinit var closeButton: Button

    // ---------- Threading ----------
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val networkExecutor = Executors.newSingleThreadExecutor()

    // ---------- Latest-frame state (cross-thread, volatile for visibility) ----------
    @Volatile private var latestBitmap: Bitmap? = null
    @Volatile private var capturedBitmap: Bitmap? = null

    // ---------- Search state ----------
    @Volatile private var searchGen = 0
    @Volatile private var lensCall: Call? = null

    private var frameCounter = 0
    private var cameraStarted = false
    private var panelHeightPx = 0

    private val lensClient: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val desktopUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36"

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                permissionView.visibility = View.GONE
                startCamera()
            } else {
                permissionStatus.text =
                    "FastLens needs the camera — the camera is the whole app. " +
                        "Tap below to try again."
                permissionView.visibility = View.VISIBLE
            }
        }

    // ============================== Lifecycle ==============================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        previewView = findViewById(R.id.previewView)
        liveBadge = findViewById(R.id.liveBadge)
        fabSearch = findViewById(R.id.fabSearch)
        permissionView = findViewById(R.id.permissionView)
        permissionStatus = findViewById(R.id.permissionStatus)
        permissionButton = findViewById(R.id.permissionButton)
        panel = findViewById(R.id.resultsPanel)
        dragHandle = findViewById(R.id.dragHandle)
        panelThumbnail = findViewById(R.id.panelThumbnail)
        panelStatus = findViewById(R.id.panelStatus)
        retryButton = findViewById(R.id.retryButton)
        webView = findViewById(R.id.resultsWebView)
        closeButton = findViewById(R.id.closeButton)

        // Results panel height: 62% of the screen, fixed so the WebView
        // (weight=1) gets a real height inside it.
        panelHeightPx = (resources.displayMetrics.heightPixels * 0.62).toInt()
        panel.layoutParams = panel.layoutParams.apply { height = panelHeightPx }

        // Pre-warm the WebView at startup so the first search load is fast.
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.webViewClient = WebViewClient()
        webView.loadUrl("about:blank")

        fabSearch.setOnClickListener { triggerSearch() }
        closeButton.setOnClickListener { hidePanel() }
        retryButton.setOnClickListener {
            // Retry re-uploads the SAME captured bitmap — no new capture.
            val bmp = capturedBitmap
            if (bmp != null) {
                startUpload(bmp)
            } else {
                panelStatus.text = "No captured image — press volume to capture one"
            }
        }
        permissionButton.setOnClickListener {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }

        // Swipe down on the drag handle dismisses the panel.
        var downY = 0f
        dragHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (event.rawY - downY > 100) hidePanel()
                    true
                }
                else -> false
            }
        }

        // Back hides the panel first, exits only when it is already hidden.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (panel.visibility == View.VISIBLE) {
                    hidePanel()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        // Permission: explain, then request. The explanation view stays
        // visible behind the system dialog and on denial, with a retry button.
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionView.visibility = View.VISIBLE
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        lensCall?.cancel()
        analysisExecutor.shutdown()
        networkExecutor.shutdown()
    }

    // ============================== Volume trigger ==============================
    // Intercepts BOTH volume keys at the Activity level (so it works even
    // when the WebView has focus) and consumes them, so the system volume
    // UI never pops up. Every press = fresh search of the current frame.

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                triggerSearch()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    // ============================== Camera (never stopped) ==============================

    private fun startCamera() {
        if (cameraStarted) return
        cameraStarted = true
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(android.util.Size(960, 540))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(
                    analysisExecutor,
                    ImageAnalysis.Analyzer { imageProxy -> cacheFrame(imageProxy) }
                )
                provider.unbindAll()
                // Bound once, never unbound by any search action: the
                // preview keeps running under the results overlay forever.
                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                liveBadge.visibility = View.VISIBLE
            } catch (e: Exception) {
                permissionStatus.text = "Camera could not start: ${e.message}"
                permissionView.visibility = View.VISIBLE
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // ============================== Frame grabber (no ML) ==============================
    // Every 3rd frame, downscaled, cached in memory only. This is the whole
    // reason capture is instant: there is no shutter, just the latest frame.
    // Frames are never saved anywhere.

    private fun cacheFrame(imageProxy: ImageProxy) {
        try {
            frameCounter++
            if (frameCounter % 3 == 0) {
                val mediaImage = imageProxy.image
                if (mediaImage != null) {
                    try {
                        yuvToBitmap(mediaImage, imageProxy.imageInfo.rotationDegrees)
                            ?.let { latestBitmap = it }
                    } catch (ignored: Exception) {
                        // A bad frame is skipped; the previous frame stays cached.
                    }
                }
            }
        } finally {
            imageProxy.close()
        }
    }

    // YUV_420_888 -> upright Bitmap, downscaled to max 800px.
    private fun yuvToBitmap(image: Image, rotationDegrees: Int): Bitmap? {
        if (image.format != ImageFormat.YUV_420_888) return null
        val w = image.width
        val h = image.height
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val ySize = w * h
        val nv21 = ByteArray(ySize + w * h / 2)
        val yBuffer = yPlane.buffer
        if (yPlane.rowStride == w) {
            yBuffer.get(nv21, 0, ySize)
        } else {
            var pos = 0
            for (row in 0 until h) {
                yBuffer.position(row * yPlane.rowStride)
                yBuffer.get(nv21, pos, w)
                pos += w
            }
        }
        val uvRowStride = uPlane.rowStride
        val uvPixelStride = uPlane.pixelStride
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer
        var pos = ySize
        val uvH = h / 2
        val uvW = w / 2
        for (row in 0 until uvH) {
            for (col in 0 until uvW) {
                val idx = row * uvRowStride + col * uvPixelStride
                nv21[pos++] = vBuffer.get(idx) // V first: NV21 order
                nv21[pos++] = uBuffer.get(idx)
            }
        }
        val yuvImage = YuvImage(nv21, ImageFormat.NV21, w, h, null)
        val out = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, w, h), 80, out)
        val bytes = out.toByteArray()
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val maxDim = 800
        val scale = maxDim / maxOf(bmp.width, bmp.height).toFloat()
        if (scale < 1f) {
            bmp = Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).toInt(),
                (bmp.height * scale).toInt(),
                true
            )
        }
        if (rotationDegrees != 0) {
            val m = Matrix()
            m.postRotate(rotationDegrees.toFloat())
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        return bmp
    }

    // ============================== Search: pure image upload ==============================

    private fun triggerSearch() {
        // Cancel any in-flight search first: latest-only, never queued.
        lensCall?.cancel()
        lensCall = null
        webView.stopLoading()

        val bitmap = latestBitmap
        if (bitmap == null) {
            // Never silently do nothing: say why, visibly.
            searchGen++
            panelThumbnail.visibility = View.GONE
            panelStatus.text = "Camera warming up — press again in a second"
            retryButton.visibility = View.GONE
            showPanel()
            return
        }

        capturedBitmap = bitmap
        panelThumbnail.setImageBitmap(bitmap)
        panelThumbnail.visibility = View.VISIBLE

        if (!isOnline()) {
            // Still show the captured thumbnail, plus a plain note.
            searchGen++
            panelStatus.text = "No internet — connect and press volume again"
            retryButton.visibility = View.VISIBLE
            showPanel()
            return
        }

        startUpload(bitmap)
    }

    private fun startUpload(bitmap: Bitmap) {
        searchGen++
        val gen = searchGen
        lensCall?.cancel()
        lensCall = null
        webView.stopLoading()
        panelThumbnail.setImageBitmap(bitmap)
        panelThumbnail.visibility = View.VISIBLE
        panelStatus.text = "Uploading image…"
        retryButton.visibility = View.GONE
        showPanel()
        uploadToLens(bitmap, gen)
    }

    private fun uploadToLens(bitmap: Bitmap, gen: Int) {
        networkExecutor.execute {
            if (!isOnline()) {
                // Checked again on the worker thread: the network may have
                // dropped between the button press and the upload.
                if (gen == searchGen) {
                    runOnUiThread {
                        if (gen == searchGen) {
                            panelStatus.text =
                                "No internet — connect and press volume again"
                            retryButton.visibility = View.VISIBLE
                        }
                    }
                }
                return@execute
            }
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
            val bytes = stream.toByteArray()

            // Try Lens first, then the Google search-by-image endpoint.
            // Each attempt is rebuilt fresh (a request body is single-use).
            val endpoints = listOf(
                "https://lens.google.com/upload" to "https://lens.google.com",
                "https://www.google.com/searchbyimage/upload" to "https://www.google.com"
            )
            var lastReason = "no response"
            for ((endpoint, origin) in endpoints) {
                if (gen != searchGen) return@execute // superseded: stay silent
                try {
                    val body = MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart(
                            "encoded_image",
                            "frame.jpg",
                            bytes.toRequestBody("image/jpeg".toMediaType())
                        )
                        .build()
                    val request = Request.Builder()
                        .url(endpoint)
                        .header("User-Agent", desktopUa)
                        .post(body)
                        .build()
                    val call = lensClient.newCall(request)
                    lensCall = call
                    val response = call.execute()
                    val location = response.header("Location")
                    val code = response.code
                    response.close()
                    if (gen != searchGen) return@execute // superseded
                    if (!location.isNullOrEmpty()) {
                        val full = if (location.startsWith("http")) {
                            location
                        } else {
                            origin + location
                        }
                        runOnUiThread {
                            if (gen == searchGen) {
                                panelStatus.text = "Lens results"
                                retryButton.visibility = View.GONE
                                webView.loadUrl(full)
                            }
                        }
                        return@execute // success: do not try the other endpoint
                    }
                    // No Location header: this endpoint did not give a
                    // results URL (consent page, 200 page, endpoint change).
                    // Record it and fall through to the next endpoint.
                    lastReason = "HTTP $code, no results link from $endpoint"
                } catch (e: Exception) {
                    if (gen != searchGen) return@execute // superseded
                    // Cancelled by a newer press also lands here; gen check
                    // above already handled it, so this is a real failure.
                    lastReason = e.message?.take(120) ?: e.javaClass.simpleName
                }
            }
            // Both endpoints failed: say so, visibly, with a Retry button
            // that re-uploads the SAME captured bitmap.
            if (gen == searchGen) {
                val reason = lastReason
                runOnUiThread {
                    if (gen == searchGen) {
                        panelStatus.text = "Lens didn't respond ($reason)"
                        retryButton.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ============================== Panel ==============================

    private fun showPanel() {
        if (panel.visibility == View.VISIBLE) return
        panel.visibility = View.VISIBLE
        panel.translationY = panelHeightPx.toFloat()
        panel.animate().translationY(0f).setDuration(200).start()
        fabSearch.visibility = View.GONE
    }

    private fun hidePanel() {
        if (panel.visibility != View.VISIBLE) return
        panel.animate()
            .translationY(panelHeightPx.toFloat())
            .setDuration(200)
            .withEndAction { panel.visibility = View.GONE }
            .start()
        fabSearch.visibility = View.VISIBLE
    }
}
