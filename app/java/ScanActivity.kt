package lucky

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import lucky.design.R
import kotlin.math.abs

/** 扫码页：Camera2 预览 + ZXing 解码，扫到内容 setResult 返回。 */
class ScanActivity : Activity() {
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var done = false
    private var previewSize = Size(1920, 1080)
    private var sensorOrientation = 90
    private lateinit var preview: TextureView

    private val zxing = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8"
            )
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preview = TextureView(this)
        val tip = TextView(this).apply {
            text = getString(R.string.scan_tip)
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 16f
            gravity = android.view.Gravity.CENTER
        }
        setContentView(FrameLayout(this).apply {
            addView(preview, FrameLayout.LayoutParams(-1, -1))
            addView(
                tip,
                FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM).apply {
                    bottomMargin = 120
                }
            )
        })

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        } else {
            startPreview()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startPreview()
        } else {
            Toast.makeText(this, R.string.scan_no_permission, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun startPreview() {
        if (preview.isAvailable) openCamera()
        else preview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) =
                openCamera()
            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) =
                configureTransform(w, h)
            override fun onSurfaceTextureDestroyed(s: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(s: SurfaceTexture) = Unit
        }
    }

    private fun openCamera() {
        thread = HandlerThread("scan").also { it.start() }
        handler = Handler(thread!!.looper)
        val manager = getSystemService<CameraManager>() ?: return finish()
        val cameraId = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it)
                .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: manager.cameraIdList.firstOrNull() ?: return finish()

        val characteristics = manager.getCameraCharacteristics(cameraId)
        sensorOrientation =
            characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        // 选设备支持的 YUV 尺寸里最接近 1920x1080 的：长链接二维码很密，
        // 1280x720 糊在一起解不出来；固定写死不支持的尺寸还会建会话失败
        val map: StreamConfigurationMap? =
            characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(ImageFormat.YUV_420_888)
        if (!sizes.isNullOrEmpty()) {
            previewSize = sizes.minByOrNull {
                abs(it.width * it.height - 1920 * 1080)
            } ?: previewSize
        }

        reader = ImageReader.newInstance(
            previewSize.width, previewSize.height, ImageFormat.YUV_420_888, 2
        )
        reader!!.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                if (!done) decode(image)
            } finally {
                image.close()
            }
        }, handler)

        try {
            @Suppress("MissingPermission")
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    camera = device
                    createSession()
                }

                override fun onDisconnected(device: CameraDevice) = device.close()
                override fun onError(device: CameraDevice, error: Int) {
                    device.close()
                    finish()
                }
            }, handler)
        } catch (e: Exception) {
            finish()
        }
    }

    private fun createSession() {
        val texture = preview.surfaceTexture ?: return
        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
        runOnUiThread { configureTransform(preview.width, preview.height) }
        val surface = Surface(texture)
        val targets = listOf(surface, reader!!.surface)
        @Suppress("DEPRECATION")
        camera?.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(s: CameraCaptureSession) {
                session = s
                val request = camera!!.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                request.addTarget(surface)
                request.addTarget(reader!!.surface)
                // 显式开连续对焦：近距离扫密集二维码没对焦就是糊的
                request.set(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
                request.set(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_ON
                )
                s.setRepeatingRequest(request.build(), null, handler)
            }

            override fun onConfigureFailed(s: CameraCaptureSession) = finish()
        }, handler)
    }

    /** 预览方向/比例修正：传感器是横向的，竖屏不修正画面会旋转拉伸，很难对准。 */
    private fun configureTransform(viewWidth: Int, viewHeight: Int) {
        if (viewWidth == 0 || viewHeight == 0) return
        val rotation = windowManager.defaultDisplay.rotation
        val matrix = Matrix()
        val viewRect = RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val bufferRect = RectF(
            0f, 0f, previewSize.height.toFloat(), previewSize.width.toFloat()
        )
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()
        if (Surface.ROTATION_90 == rotation || Surface.ROTATION_270 == rotation) {
            bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
            val scale = maxOf(
                viewHeight.toFloat() / previewSize.height,
                viewWidth.toFloat() / previewSize.width
            )
            matrix.postScale(scale, scale, centerX, centerY)
            matrix.postRotate((90 * (rotation - 2)).toFloat(), centerX, centerY)
        } else if (Surface.ROTATION_180 == rotation) {
            matrix.postRotate(180f, centerX, centerY)
        }
        preview.setTransform(matrix)
    }

    private fun decode(image: android.media.Image) {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val full = PlanarYUVLuminanceSource(
            bytes, plane.rowStride, image.height,
            0, 0, image.width, image.height, false
        )
        // 先解中心方形区域（二维码一般对准中间，快且少干扰），不行再全幅
        val side = (minOf(image.width, image.height) * 0.8).toInt()
        val center = PlanarYUVLuminanceSource(
            bytes, plane.rowStride, image.height,
            (image.width - side) / 2, (image.height - side) / 2,
            side, side, false
        )
        val result = tryDecode(center) ?: tryDecode(full) ?: return

        done = true
        runOnUiThread {
            setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, result))
            finish()
        }
    }

    private fun tryDecode(source: PlanarYUVLuminanceSource): String? {
        for (bitmap in listOf(
            BinaryBitmap(HybridBinarizer(source)),
            BinaryBitmap(GlobalHistogramBinarizer(source)),
            BinaryBitmap(HybridBinarizer(source.invert()))
        )) {
            try {
                return zxing.decodeWithState(bitmap).text
            } catch (e: Exception) {
                // 换下一种二值化继续试
            }
        }
        return null
    }

    override fun onDestroy() {
        session?.close()
        camera?.close()
        reader?.close()
        thread?.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT = "scan_result"
    }
}
