package com.brickstudy.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.UUID

/** 错题照片：统一压缩到长边 2000px 的 JPEG，存在 App 私有目录里。 */
object ImageStore {
    private const val MAX_SIDE = 2000

    fun dir(ctx: Context): File = File(ctx.filesDir, "images").apply { mkdirs() }

    fun file(ctx: Context, name: String): File = File(dir(ctx), name)

    /** 给相机拍照用的临时文件 Uri */
    fun newCameraUri(ctx: Context): Pair<Uri, File> {
        val d = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val f = File(d, "shot_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        return uri to f
    }

    /** 把任意来源的图片导入到私有目录，返回文件名；失败返回 null */
    fun import(ctx: Context, uri: Uri): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        // 处理相机照片的旋转信息
        val rotation = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        val longSide = maxOf(bmp.width, bmp.height)
        if (longSide > MAX_SIDE || rotation != 0f) {
            val scale = if (longSide > MAX_SIDE) MAX_SIDE.toFloat() / longSide else 1f
            val m = Matrix().apply { postScale(scale, scale); postRotate(rotation) }
            val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (out != bmp) bmp.recycle()
            bmp = out
        }
        val name = "${UUID.randomUUID()}.jpg"
        file(ctx, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        bmp.recycle()
        name
    }.getOrNull()

    fun delete(ctx: Context, names: List<String>) {
        names.forEach { runCatching { file(ctx, it).delete() } }
    }

    /** 通知栏大图用的小尺寸位图 */
    fun thumbnail(ctx: Context, name: String, maxSide: Int = 720): Bitmap? = runCatching {
        val f = file(ctx, name)
        if (!f.exists()) return null
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, b)
        var s = 1
        while (maxOf(b.outWidth, b.outHeight) / s > maxSide * 2) s *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()
}
