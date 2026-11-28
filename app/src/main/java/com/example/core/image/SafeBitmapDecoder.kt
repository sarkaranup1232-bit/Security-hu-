package com.example.core.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Memory-safe Bitmap decoding helpers for 4GB-8GB RAM devices:
 * - Two-pass inJustDecodeBounds + power-of-2 inSampleSize downsampling
 * - OutOfMemoryError guard with automatic 2x subsample retry
 * - Safe bounding-box downscale before encoding or model upload
 */
object SafeBitmapDecoder {

  fun computeInSampleSize(
    rawWidth: Int,
    rawHeight: Int,
    maxDimensionPx: Int,
  ): Int {
    if (rawWidth <= 0 || rawHeight <= 0 || maxDimensionPx <= 0) return 1
    var inSampleSize = 1
    while ((rawWidth / inSampleSize) > maxDimensionPx ||
      (rawHeight / inSampleSize) > maxDimensionPx
    ) {
      inSampleSize *= 2
    }
    return inSampleSize.coerceAtLeast(1)
  }

  fun decodeFileSafely(
    filePath: String,
    maxDimensionPx: Int = 1536,
    preferredConfig: Bitmap.Config = Bitmap.Config.ARGB_8888,
  ): Bitmap? {
    if (filePath.isBlank()) return null
    val file = File(filePath)
    if (!file.exists() || file.length() <= 0L) return null

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val baseSample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
    for (multiplier in intArrayOf(1, 2, 4)) {
      val opts =
        BitmapFactory.Options().apply {
          inSampleSize = baseSample * multiplier
          inPreferredConfig = preferredConfig
        }
      try {
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
        if (decoded != null) return decoded
      } catch (_: OutOfMemoryError) {
        System.gc()
      } catch (_: Throwable) {
        return null
      }
    }
    return null
  }

  fun decodeByteArraySafely(
    bytes: ByteArray,
    maxDimensionPx: Int = 1536,
    preferredConfig: Bitmap.Config = Bitmap.Config.ARGB_8888,
  ): Bitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val baseSample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
    for (multiplier in intArrayOf(1, 2, 4)) {
      val opts =
        BitmapFactory.Options().apply {
          inSampleSize = baseSample * multiplier
          inPreferredConfig = preferredConfig
        }
      try {
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (decoded != null) return decoded
      } catch (_: OutOfMemoryError) {
        System.gc()
      } catch (_: Throwable) {
        return null
      }
    }
    return null
  }

  fun decodeBase64Safely(
    base64Data: String,
    maxDimensionPx: Int = 1536,
  ): Bitmap? {
    if (base64Data.isBlank()) return null
    val clean = base64Data.substringAfter("base64,", base64Data).trim()
    val raw =
      try {
        Base64.decode(clean, Base64.DEFAULT)
      } catch (_: IllegalArgumentException) {
        return null
      } catch (_: OutOfMemoryError) {
        return null
      }
    return decodeByteArraySafely(raw, maxDimensionPx = maxDimensionPx)
  }

  fun scaleDownIfExceeds(bitmap: Bitmap, maxDimensionPx: Int = 1536): Bitmap {
    val maxSide = max(bitmap.width, bitmap.height)
    if (maxSide <= maxDimensionPx || maxSide <= 0) return bitmap
    val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
    val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(2)
    val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(2)
    return try {
      Bitmap.createScaledBitmap(bitmap, w, h, true)
    } catch (_: OutOfMemoryError) {
      bitmap
    }
  }
}
