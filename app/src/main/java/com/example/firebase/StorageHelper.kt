package com.example.firebase

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PhotoUploadResult(
    val photoUrl: String,
    val photoBase64: String,
    val uploadedToStorage: Boolean
)

object StorageHelper {
    private const val TAG = "StorageHelper"

    fun createTempCameraUri(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "worker_$stamp.jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    suspend fun compressAndUploadWorkerPhoto(
        context: Context,
        imageUri: Uri,
        workerId: String,
        storage: FirebaseStorage = FirebaseClient.getStorage()
    ): Result<PhotoUploadResult> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read captured photo."))

            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                ?: return@withContext Result.failure(IllegalStateException("Failed to decode captured photo."))

            val scaled = scaleBitmap(decoded, maxDimension = 480)
            val storageBytes = compressToMaxBytes(scaled, maxBytes = 85_000, startQuality = 80)
            val thumbBytes = compressToMaxBytes(scaled, maxBytes = 42_000, startQuality = 68)
            val base64Thumb = Base64.encodeToString(thumbBytes, Base64.NO_WRAP)

            if (scaled != decoded) {
                decoded.recycle()
            }
            scaled.recycle()

            var downloadUrl = ""
            var uploaded = false
            try {
                val ref = storage.reference.child("worker_photos/$workerId.jpg")
                ref.putBytes(storageBytes).await()
                downloadUrl = ref.downloadUrl.await().toString()
                uploaded = true
                Log.d(TAG, "Photo uploaded to Firebase Storage: $downloadUrl")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Storage bucket rules may not be configured on Spark Plan; keep compressed base64 fallback
                Log.w(TAG, "Firebase Storage upload skipped/failed, using compressed Firestore thumbnail: ${e.message}")
            }

            Result.success(
                PhotoUploadResult(
                    photoUrl = downloadUrl,
                    photoBase64 = base64Thumb,
                    uploadedToStorage = uploaded
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Photo compression failed", e)
            Result.failure(e)
        }
    }

    private fun scaleBitmap(source: Bitmap, maxDimension: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= maxDimension && height <= maxDimension) return source
        val ratio = width.toFloat() / height.toFloat()
        val (targetW, targetH) = if (width >= height) {
            maxDimension to (maxDimension / ratio).toInt().coerceAtLeast(1)
        } else {
            (maxDimension * ratio).toInt().coerceAtLeast(1) to maxDimension
        }
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun compressToMaxBytes(bitmap: Bitmap, maxBytes: Int, startQuality: Int): ByteArray {
        var quality = startQuality
        var bytes: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            bytes = baos.toByteArray()
            quality -= 10
        } while (bytes.size > maxBytes && quality >= 25)
        return bytes
    }
}
