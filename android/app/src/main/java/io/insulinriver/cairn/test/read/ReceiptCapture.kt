package io.insulinriver.cairn.test.read

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Live back-camera preview. The still frame stays in memory and is never written to a file.
 */
class ReceiptCaptureActivity : Activity() {
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private lateinit var preview: TextureView
    private lateinit var denied: TextView
    private var sensorOrientation = 90

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        io.insulinriver.cairn.test.SecureWindow.apply(window)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val page = if (night) 0xFF1C1951.toInt() else 0xFFFCF6DE.toInt()
        val ink = if (night) 0xFFF8EAB0.toInt() else 0xFF1C1951.toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(page)
        }
        denied = TextView(this).apply {
            text = "Camera permission is denied. Longboard can't photograph a receipt."
            setTextColor(ink)
            visibility = android.view.View.GONE
        }
        preview = TextureView(this)
        root.addView(denied)
        root.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(Button(this).apply {
            text = "Capture"
            setTextColor(if (night) 0xFF1C1951.toInt() else 0xFFF8EAB0.toInt())
            setBackgroundColor(if (night) 0xFFF8EAB0.toInt() else 0xFF1C1951.toInt())
            setOnClickListener { captureStill() }
        })
        setContentView(root)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        preview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                if (hasCamera()) open() else ask()
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }
    }

    private fun hasCamera() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun ask() {
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 7) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) open()
        else denied.visibility = android.view.View.VISIBLE
    }

    private fun backCamera(manager: CameraManager): String? {
        val ids = manager.cameraIdList
        return ids.firstOrNull { id ->
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: ids.firstOrNull()
    }

    private fun jpegSize(manager: CameraManager, id: String): Size {
        val map = manager.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(ImageFormat.JPEG).orEmpty()
        return sizes.filter { it.width <= 2560 && it.height <= 2560 }.maxByOrNull { it.width.toLong() * it.height }
            ?: sizes.maxByOrNull { it.width.toLong() * it.height }
            ?: Size(1280, 720)
    }

    private fun open() {
        if (!hasCamera()) {
            denied.visibility = android.view.View.VISIBLE
            return
        }
        denied.visibility = android.view.View.GONE
        thread = HandlerThread("cairn-camera").also { it.start() }
        handler = Handler(thread!!.looper)
        val manager = getSystemService(CameraManager::class.java)
        val id = backCamera(manager) ?: return
        sensorOrientation = manager.getCameraCharacteristics(id).get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val size = jpegSize(manager, id)
        reader = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 2)
        manager.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                device = camera
                startPreview(camera)
            }
            override fun onDisconnected(camera: CameraDevice) { camera.close() }
            override fun onError(camera: CameraDevice, error: Int) { camera.close() }
        }, handler)
    }

    private fun startPreview(camera: CameraDevice) {
        val texture = preview.surfaceTexture ?: return
        texture.setDefaultBufferSize(1280, 720)
        val previewSurface = Surface(texture)
        val still = reader?.surface ?: return
        val bg = handler ?: return
        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(previewSurface)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        }
        camera.createCaptureSession(listOf(previewSurface, still), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(capture: CameraCaptureSession) {
                session = capture
                capture.setRepeatingRequest(request.build(), null, bg)
            }
            override fun onConfigureFailed(capture: CameraCaptureSession) {}
        }, bg)
    }

    private fun captureStill() {
        val camera = device ?: return
        val imageReader = reader ?: return
        val bg = handler ?: return
        val captureSession = session ?: return
        imageReader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            val bytes = image.planes[0].buffer.let { buf -> ByteArray(buf.remaining()).also { buf.get(it) } }
            image.close()
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            val text = if (bitmap != null) readBitmap(bitmap) else ""
            if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
            runOnUiThread {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXT, persistedReceipt(text)))
                finish()
            }
        }, bg)
        val still = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(imageReader.surface)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation)
        }
        captureSession.capture(still.build(), null, bg)
    }

    override fun onDestroy() {
        session?.close()
        device?.close()
        reader?.close()
        thread?.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TEXT = "redacted_text"
    }
}
