package com.he.ffheadshot

import android.app.*
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.io.File

class ScreenCaptureService : Service() {
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var templateMat: Mat? = null
    private lateinit var wm: WindowManager
    private var screenWidth = 0
    private var screenHeight = 0
    private var isProcessing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(1, buildNotification())
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        
        val metrics = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels

        if (OpenCVLoader.initLocal()) {
            loadTemplate()
        }
    }

    private fun loadTemplate() {
        val file = File(getExternalFilesDir(null), "head.png")
        if (file.exists()) {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            templateMat = Mat()
            Utils.bitmapToMat(bitmap, templateMat)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START) {
            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
            val data = intent.getParcelableExtra<Intent>(EXTRA_DATA)
            startProjection(resultCode, data)
        }
        return START_STICKY
    }

    private fun startProjection(resultCode: Int, data: Intent?) {
        val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = projectionManager.getMediaProjection(resultCode, data!!)
        imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "ScreenCapture", screenWidth, screenHeight, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader?.surface, null, null
        )

        imageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            if (isProcessing) { image.close(); return@setOnImageAvailableListener }
            isProcessing = true
            
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * screenWidth
            
            val bitmap = Bitmap.createBitmap(screenWidth + rowPadding / pixelStride, screenHeight, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(buffer)
            image.close()

            processImage(bitmap)
        }, Handler(Looper.getMainLooper()))
    }

    private fun processImage(bitmap: Bitmap) {
        val cropW = 600
        val cropH = 600
        val cx = screenWidth / 2
        val cy = screenHeight / 2
        val cropped = Bitmap.createBitmap(bitmap, cx - cropW/2, cy - cropH/2, cropW, cropH)

        val matScreen = Mat()
        Utils.bitmapToMat(cropped, matScreen)

        templateMat?.let { tpl ->
            val result = Mat()
            Imgproc.matchTemplate(matScreen, tpl, result, Imgproc.TM_CCOEFF_NORMED)
            val mmr = Core.minMaxLoc(result)
            
            if (mmr.maxVal > 0.70) {
                val targetX = cx - cropW/2 + mmr.maxLoc.x + tpl.width()/2
                val targetY = cy - cropH/2 + mmr.maxLoc.y + tpl.height()/2
                
                val dx = targetX - cx
                val dy = targetY - cy

                if (Math.abs(dx) > 5 || Math.abs(dy) > 5) {
                    AimAccessibilityService.instance?.swipe(dx.toFloat(), dy.toFloat())
                }
            }
        }
        matScreen.release()
        isProcessing = false
    }

    private fun buildNotification(): Notification {
        val ch = "capture"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(ch, "Aim", NotificationManager.IMPORTANCE_LOW))
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, ch).setContentTitle("ff headshot").setSmallIcon(android.R.drawable.ic_menu_view).build()
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this).setContentTitle("ff headshot").setSmallIcon(android.R.drawable.ic_menu_view).build()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        virtualDisplay?.release()
        mediaProjection?.stop()
        imageReader?.close()
    }

    companion object {
        const val ACTION_START = "start"
        const val EXTRA_RESULT_CODE = "code"
        const val EXTRA_DATA = "data"
    }
}