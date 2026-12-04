package com.titan.ide.vision

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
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
import android.util.Log
import android.view.Surface
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * TitanLiveCameraVisionEngine v27.0 — Zero-Bloat Native Camera2 Live Vision + Screen Share State
 * Streams live preview to HUD TextureView AND keeps a fresh low-latency JPEG frame ready
 * so Titan can literally SEE the user, objects, clothing, or environment during Live Voice!
 */
object TitanLiveCameraVisionEngine {

    private const val TAG = "TitanLiveCamera"

    private val _isCameraActive = MutableStateFlow(false)
    val isCameraActive: StateFlow<Boolean> = _isCameraActive.asStateFlow()

    private val _isFrontCamera = MutableStateFlow(true)
    val isFrontCamera: StateFlow<Boolean> = _isFrontCamera.asStateFlow()

    private val _isScreenShareActive = MutableStateFlow(false)
    val isScreenShareActive: StateFlow<Boolean> = _isScreenShareActive.asStateFlow()

    @Volatile
    private var latestJpegBytes: ByteArray? = null
    @Volatile
    private var lastFrameAtMs: Long = 0L

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var appCtx: Context? = null

    fun toggleScreenShare(): Boolean {
        val next = !_isScreenShareActive.value
        _isScreenShareActive.value = next
        return next
    }

    fun setScreenShareActive(active: Boolean) {
        _isScreenShareActive.value = active
    }

    fun getLatestFrameBytes(): ByteArray? = latestJpegBytes

    fun hasCameraPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    fun attachPreviewTexture(context: Context, surfaceTexture: SurfaceTexture) {
        appCtx = context.applicationContext
        try {
            surfaceTexture.setDefaultBufferSize(640, 480)
            previewSurface = Surface(surfaceTexture)
            if (_isCameraActive.value) {
                openCameraInternal(context.applicationContext, _isFrontCamera.value)
            }
        } catch (e: Exception) {
            Log.w(TAG, "attachPreviewTexture notice: ${e.message}")
        }
    }

    fun detachPreviewSurface() {
        try {
            captureSession?.close()
            captureSession = null
            previewSurface?.release()
            previewSurface = null
        } catch (_: Exception) {}
    }

    fun startLiveCamera(context: Context, front: Boolean = _isFrontCamera.value): Boolean {
        if (!hasCameraPermission(context)) {
            Log.w(TAG, "CAMERA permission not granted")
            return false
        }
        appCtx = context.applicationContext
        _isFrontCamera.value = front
        _isCameraActive.value = true
        openCameraInternal(context.applicationContext, front)
        return true
    }

    fun switchCamera(context: Context) {
        val nextFront = !_isFrontCamera.value
        _isFrontCamera.value = nextFront
        if (_isCameraActive.value) {
            openCameraInternal(context.applicationContext, nextFront)
        }
    }

    fun stopLiveCamera() {
        _isCameraActive.value = false
        latestJpegBytes = null
        closeCameraHardware()
    }

    private fun closeCameraHardware() {
        try { captureSession?.close() } catch (_: Exception) {}
        captureSession = null
        try { cameraDevice?.close() } catch (_: Exception) {}
        cameraDevice = null
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        try {
            cameraThread?.quitSafely()
            cameraThread = null
            cameraHandler = null
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    private fun openCameraInternal(context: Context, useFront: Boolean) {
        closeCameraHardware()
        try {
            val thread = HandlerThread("TitanLiveCamThread").apply { start() }
            cameraThread = thread
            val handler = Handler(thread.looper)
            cameraHandler = handler

            val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val desiredFacing = if (useFront) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
            val camId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == desiredFacing
            } ?: manager.cameraIdList.firstOrNull() ?: return

            val reader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 2)
            reader.setOnImageAvailableListener({ r ->
                val img = try { r.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
                try {
                    val now = System.currentTimeMillis()
                    if (now - lastFrameAtMs >= 1600L || latestJpegBytes == null) {
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        if (bytes.size > 1500) {
                            latestJpegBytes = bytes
                            lastFrameAtMs = now
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    try { img.close() } catch (_: Exception) {}
                }
            }, handler)
            imageReader = reader

            manager.openCamera(camId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    cameraDevice = device
                    startCaptureSession(device, reader, handler)
                }

                override fun onDisconnected(device: CameraDevice) {
                    try { device.close() } catch (_: Exception) {}
                    cameraDevice = null
                }

                override fun onError(device: CameraDevice, error: Int) {
                    Log.w(TAG, "Camera2 error=$error")
                    try { device.close() } catch (_: Exception) {}
                    cameraDevice = null
                }
            }, handler)
        } catch (e: Exception) {
            Log.w(TAG, "openCameraInternal notice: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun startCaptureSession(device: CameraDevice, reader: ImageReader, handler: Handler) {
        try {
            val targets = mutableListOf<Surface>()
            previewSurface?.takeIf { it.isValid }?.let { targets.add(it) }
            targets.add(reader.surface)

            device.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice == null || !_isCameraActive.value) return
                    captureSession = session
                    try {
                        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            targets.forEach { addTarget(it) }
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                        }.build()
                        session.setRepeatingRequest(req, null, handler)
                    } catch (e: Exception) {
                        Log.w(TAG, "Repeating request error: ${e.message}")
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    Log.w(TAG, "Camera capture session config failed")
                }
            }, handler)
        } catch (e: Exception) {
            Log.w(TAG, "startCaptureSession error: ${e.message}")
        }
    }
}
