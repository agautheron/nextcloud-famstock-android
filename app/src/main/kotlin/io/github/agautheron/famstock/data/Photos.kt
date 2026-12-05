package io.github.agautheron.famstock.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Copies a picture into [dir] as a JPEG of at most [maxSize] px, upright
 * (EXIF orientation applied) and with transparency flattened on white.
 */
fun importPhoto(context: Context, uri: Uri, dir: File, maxSize: Int = 1600): File? = runCatching {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
    val decoded = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val orientation = resolver.openInputStream(uri)?.use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL

    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
    }
    val scale = min(1f, maxSize.toFloat() / max(decoded.width, decoded.height))
    matrix.postScale(scale, scale)
    val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    val flat = Bitmap.createBitmap(transformed.width, transformed.height, Bitmap.Config.ARGB_8888)
    Canvas(flat).apply {
        drawColor(Color.WHITE)
        drawBitmap(transformed, 0f, 0f, null)
    }
    dir.mkdirs()
    val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
    file.outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    file
}.getOrNull()

fun qrBitmap(text: String, size: Int = 600): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(size * size) { i -> if (matrix.get(i % size, i / size)) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

/** Printable label: QR code with the item name and details underneath. */
fun labelBitmap(link: String, title: String, subtitle: String): Bitmap {
    val qr = qrBitmap(link)
    val width = qr.width
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 44f; typeface = Typeface.DEFAULT_BOLD }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 34f }
    val label = Bitmap.createBitmap(width, qr.height + 130, Bitmap.Config.ARGB_8888)
    Canvas(label).apply {
        drawColor(Color.WHITE)
        drawBitmap(qr, 0f, 0f, null)
        fun line(text: String, paint: Paint, y: Float) {
            var t = text
            while (t.length > 1 && paint.measureText(t) > width - 24) t = t.dropLast(2) + "…"
            drawText(t, (width - paint.measureText(t)) / 2, y, paint)
        }
        line(title, titlePaint, qr.height + 50f)
        if (subtitle.isNotBlank()) line(subtitle, subPaint, qr.height + 100f)
    }
    return label
}
