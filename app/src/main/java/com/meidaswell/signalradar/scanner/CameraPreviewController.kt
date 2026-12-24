package com.meidaswell.signalradar.scanner

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView

/**
 * v1.7.0: rear-camera preview with optional torch and a contrast / bright-spot filter used by the
 * hidden-camera lens finder (retro-reflections from a lens look like bright dots when lit by the torch).
 *
 * Note: the S9+ camera has an IR-cut filter, so it cannot see most infrared LEDs reliably; the torch +
 * contrast view helps find lens reflections instead.
 */
class CameraPreviewController(private val context: Context) {
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSurface: Surface? = null
    @Volatile var torchEnabled = false
    @Volatile var analyzeFrames = false
    @Volatile var onBrightSpots: ((Int, Float) -> Unit)? = null
    @Volatile var onError: ((String) -> Unit)? = null
    private var lastAnalysis = 0L

    val view: TextureView = TextureView(context)

    fun attach() {
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = open(st)
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { close(); return true }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        if (view.isAvailable) view.surfaceTexture?.let { open(it) }
    }

    @SuppressLint("MissingPermission")
    private fun open(st: SurfaceTexture) {
        try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull() ?: run { onError?.invoke("No camera found"); return }
            thread = HandlerThread("sr-camera").also { it.start() }
            handler = Handler(thread!!.looper)
            st.setDefaultBufferSize(1280, 720)
            previewSurface = Surface(st)
            reader = ImageReader.newInstance(320, 240, ImageFormat.YUV_420_888, 2).also { r ->
                r.setOnImageAvailableListener({ rd ->
                    val img = rd.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val now = System.currentTimeMillis()
                        if (analyzeFrames && now - lastAnalysis > 200) {
                            lastAnalysis = now
                            val plane = img.planes[0]
                            val buf = plane.buffer
                            val rowStride = plane.rowStride
                            val w = img.width
                            val h = img.height
                            var bright = 0
                            var sum = 0L
                            var count = 0
                            val lum = IntArray(w * h)
                            var y = 0
                            while (y < h) {
                                var x = 0
                                while (x < w) {
                                    val v = buf.get(y * rowStride + x).toInt() and 0xFF
                                    lum[y * w + x] = v
                                    sum += v
                                    count++
                                    x += 2
                                }
                                y += 2
                            }
                            val mean = if (count > 0) sum.toDouble() / count else 0.0
                            val threshold = (mean + 70).coerceAtMost(245.0)
                            for (v in lum) if (v > threshold && v > 200) bright++
                            onBrightSpots?.invoke(bright / 4, mean.toFloat())
                        }
                    } catch (_: Exception) {
                    } finally {
                        img.close()
                    }
                }, handler)
            }
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    device = camera
                    startSession()
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); device = null }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close(); device = null
                    onError?.invoke("Camera error " + error)
                }
            }, handler)
        } catch (e: SecurityException) {
            onError?.invoke("Camera permission needed")
        } catch (e: Exception) {
            onError?.invoke("Camera unavailable: " + (e.message ?: ""))
        }
    }

    private fun startSession() {
        val cam = device ?: return
        val ps = previewSurface ?: return
        try {
            val surfaces = listOfNotNull(ps, reader?.surface)
            @Suppress("DEPRECATION")
            cam.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    updateRequest()
                }
                override fun onConfigureFailed(s: CameraCaptureSession) { onError?.invoke("Camera configuration failed") }
            }, handler)
        } catch (e: Exception) {
            onError?.invoke("Camera session failed")
        }
    }

    fun updateRequest() {
        val cam = device ?: return
        val s = session ?: return
        val ps = previewSurface ?: return
        try {
            val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            req.addTarget(ps)
            reader?.surface?.let { req.addTarget(it) }
            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            req.set(
                CaptureRequest.FLASH_MODE,
                if (torchEnabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            s.setRepeatingRequest(req.build(), null, handler)
        } catch (_: Exception) {}
    }

    fun setTorch(on: Boolean) { torchEnabled = on; updateRequest() }

    fun close() {
        try { session?.close() } catch (_: Exception) {}
        session = null
        try { device?.close() } catch (_: Exception) {}
        device = null
        try { reader?.close() } catch (_: Exception) {}
        reader = null
        previewSurface?.release()
        previewSurface = null
        thread?.quitSafely()
        thread = null
    }
}
