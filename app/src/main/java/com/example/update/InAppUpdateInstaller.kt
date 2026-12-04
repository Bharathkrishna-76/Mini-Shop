package com.example.update

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

sealed interface InAppUpdateInstallState {
    data object Idle : InAppUpdateInstallState
    data class Preparing(val message: String = "Resolving update package...") : InAppUpdateInstallState
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progressFraction: Float?
    ) : InAppUpdateInstallState {
        val percentInt: Int?
            get() = progressFraction?.let { (it.coerceIn(0f, 1f) * 100f).toInt() }
    }

    data class ReadyToInstall(
        val apkFile: File,
        val totalBytes: Long
    ) : InAppUpdateInstallState

    data class PermissionRequired(
        val apkFile: File,
        val message: String = "Allow BillPulse to install app updates in Android Settings. Installation will start automatically when you return."
    ) : InAppUpdateInstallState

    data class LaunchingInstaller(val apkFile: File) : InAppUpdateInstallState

    data class Error(
        val message: String,
        val canRetry: Boolean = true
    ) : InAppUpdateInstallState
}

/**
 * Streams a GitHub Release APK directly inside the app with live byte-level progress and triggers
 * the native Android Package Installer via [FileProvider] with zero browser redirects.
 */
object InAppUpdateInstaller {

    private const val UPDATE_DIR_NAME = "app_updates"
    private const val MAX_REDIRECTS = 6
    private const val PROGRESS_EMIT_INTERVAL_MS = 100L
    private const val STREAM_BUFFER_SIZE = 16 * 1024

    fun isApkZipMagicHeader(bytes: ByteArray, length: Int = bytes.size): Boolean {
        if (length < 4) return false
        return bytes[0] == 0x50.toByte() && // 'P'
            bytes[1] == 0x4B.toByte() && // 'K'
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun openUnknownSourcesSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchApkInstall(context: Context, apkFile: File): Result<Unit> {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return Result.failure(IllegalStateException("Downloaded APK file is missing or empty."))
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("BillPulse Update APK", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(installIntent)
            } catch (_: ActivityNotFoundException) {
                @Suppress("DEPRECATION")
                val fallbackIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = uri
                    clipData = ClipData.newRawUri("BillPulse Update APK", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Unable to launch Android installer (${e.localizedMessage ?: "error"}).",
                    e
                )
            )
        }
    }

    internal fun isValidDownloadHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true) && trimmed.length <= 4096
    }

    private fun openConnectionFollowingHttpsRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl.trim()
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            require(isValidDownloadHttpsUrl(currentUrl)) {
                if (!currentUrl.startsWith("https://", ignoreCase = true)) {
                    "Blocked non-HTTPS update URL."
                } else {
                    "Update download URL exceeded safe length limit."
                }
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "*/*")
                setRequestProperty("User-Agent", "BillPulse-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")?.trim().orEmpty()
                conn.disconnect()
                if (location.isBlank()) {
                    throw IllegalStateException("Update server returned redirect without target URL.")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects++
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many redirects while downloading update APK.")
    }

    /**
     * Resolves the direct `.apk` asset URL and downloads it straight into app cache with live
     * progress callbacks. Verifies HTTPS and APK ZIP magic bytes so HTML pages are never installed.
     */
    suspend fun downloadApkLive(
        context: Context,
        report: AppUpdateReport,
        onState: (InAppUpdateInstallState) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var partFile: File? = null
        var conn: HttpURLConnection? = null
        try {
            onState(InAppUpdateInstallState.Preparing("Finding latest APK package..."))
            val directApkUrl = AppUpdateChecker.resolveDirectApkUrl(report)
            if (directApkUrl.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Direct APK file was not found in this release yet. Wait a moment for the GitHub release build to attach the APK, then retry."
                    )
                )
            }

            currentCoroutineContext().ensureActive()
            onState(InAppUpdateInstallState.Preparing("Connecting to release server..."))

            val updatesDir = File(context.cacheDir, UPDATE_DIR_NAME).apply { mkdirs() }
            // Clean previous cached update APKs before writing the new one
            updatesDir.listFiles()?.forEach { old ->
                runCatching { old.delete() }
            }

            val safeTag = (report.latestVersionName ?: "latest")
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .take(40)
            val targetApk = File(updatesDir, "BillPulse-$safeTag.apk")
            val tempPart = File(updatesDir, "BillPulse-$safeTag.apk.part")
            partFile = tempPart

            conn = openConnectionFollowingHttpsRedirects(directApkUrl)
            val responseCode = conn.responseCode
            if (responseCode !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("Update download failed with HTTP $responseCode.")
                )
            }

            val contentType = conn.contentType?.lowercase(Locale.US).orEmpty()
            if (contentType.contains("text/html")) {
                return@withContext Result.failure(
                    IllegalStateException("Release link returned a web page instead of an APK file.")
                )
            }

            val totalBytes = conn.contentLengthLong
            var downloadedBytes = 0L
            var verifiedHeader = false
            var lastEmitMs = 0L

            onState(
                InAppUpdateInstallState.Downloading(
                    downloadedBytes = 0L,
                    totalBytes = totalBytes,
                    progressFraction = if (totalBytes > 0L) 0f else null
                )
            )

            conn.inputStream.use { input ->
                FileOutputStream(tempPart).use { output ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    val headerBuf = ByteArray(4)
                    var headerRead = 0

                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (read <= 0) continue

                        if (!verifiedHeader) {
                            val toCopy = minOf(4 - headerRead, read)
                            System.arraycopy(buffer, 0, headerBuf, headerRead, toCopy)
                            headerRead += toCopy
                            if (headerRead >= 4) {
                                if (!isApkZipMagicHeader(headerBuf, headerRead)) {
                                    throw IllegalStateException("Downloaded file is not a valid Android APK package.")
                                }
                                verifiedHeader = true
                            }
                        }

                        output.write(buffer, 0, read)
                        downloadedBytes += read

                        val nowMs = System.currentTimeMillis()
                        if (nowMs - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                            lastEmitMs = nowMs
                            val fraction = if (totalBytes > 0L) {
                                (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else null
                            onState(
                                InAppUpdateInstallState.Downloading(
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes,
                                    progressFraction = fraction
                                )
                            )
                        }
                    }
                    output.flush()
                }
            }

            if (!verifiedHeader || downloadedBytes <= 0L) {
                runCatching { tempPart.delete() }
                return@withContext Result.failure(
                    IllegalStateException("Downloaded update package was incomplete or invalid.")
                )
            }

            if (targetApk.exists()) {
                targetApk.delete()
            }
            if (!tempPart.renameTo(targetApk)) {
                tempPart.copyTo(targetApk, overwrite = true)
                tempPart.delete()
            }

            onState(
                InAppUpdateInstallState.ReadyToInstall(
                    apkFile = targetApk,
                    totalBytes = downloadedBytes
                )
            )
            Result.success(targetApk)
        } catch (e: CancellationException) {
            runCatching { partFile?.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { partFile?.delete() }
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
