package lucky.design.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import java.io.File

/**
 * 用户自定义背景图（JPG/PNG），存在应用内部存储，全部页面共用一张。
 * 解码时采样到长边约 1600px，避免大图吃内存；JPG 按 EXIF 方向摆正。
 */
object BackgroundImage {
    private const val FILE_NAME = "custom_background.img"
    private const val MAX_DIMENSION = 1600

    private var cachedBitmap: Bitmap? = null
    private var cachedStamp: String = ""

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun exists(context: Context): Boolean {
        val file = file(context)
        return file.isFile && file.length() > 0
    }

    fun clear(context: Context) {
        file(context).delete()
        cachedBitmap = null
        cachedStamp = ""
    }

    /** 换图后调用，丢弃旧缓存，下次 load 重新解码。 */
    fun invalidate() {
        cachedBitmap = null
        cachedStamp = ""
    }

    fun load(context: Context): Bitmap? {
        val file = file(context)
        if (!file.isFile || file.length() == 0L) return null

        val stamp = "${file.lastModified()}:${file.length()}"
        cachedBitmap?.let {
            if (stamp == cachedStamp && !it.isRecycled) return it
        }

        val bitmap = decode(file) ?: return null
        cachedBitmap = bitmap
        cachedStamp = stamp
        return bitmap
    }

    private fun decode(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_DIMENSION ||
            bounds.outHeight / (sample * 2) >= MAX_DIMENSION
        ) {
            sample *= 2
        }

        val bitmap = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null

        return rotateByExif(file, bitmap)
    }

    private fun rotateByExif(file: File, bitmap: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return bitmap

        val orientation = try {
            ExifInterface(file.absolutePath)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (e: Exception) {
            return bitmap
        }

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }

        val matrix = Matrix().apply { postRotate(degrees) }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: Exception) {
            bitmap
        }
    }
}
