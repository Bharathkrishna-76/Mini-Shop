package com.example.update

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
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
 * Streams a release APK directly inside the app with live byte-level progress and triggers
 * installation using Android's modern [PackageInstaller] Session API (with an automatic
 * [FileProvider] fallback for older/custom OEM ROMs).
 */
object InAppUpdateInstaller {

    private const val UPDATE_DIR_NAME = "app_updates"
    private const val MAX_REDIRECTS = 6
    private const val PROGRESS_EMIT_INTERVAL_MS = 100L
    private const val STREAM_BUFFER_SIZE = 64 * 1024

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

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
            val activity = context.findActivity()
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                if (activity == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            (activity ?: context).startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Deletes previously downloaded update APKs from persistent/cache folders once the app starts
     * cleanly (e.g. right after an upgrade succeeds) so stale files never linger or loop.
     */
    fun cleanupDownloadedApks(context: Context) {
        val appCtx = context.applicationContext
        listOf(
            File(appCtx.filesDir, UPDATE_DIR_NAME),
            File(appCtx.cacheDir, UPDATE_DIR_NAME)
        ).forEach { dir ->
            dir.listFiles()?.forEach { file ->
                runCatching { file.delete() }
            }
        }
    }

    /**
     * Inspects a downloaded `.apk` using Android's [PackageManager] before invoking the installer
     * to verify it belongs to BillPulse and actually has a higher `versionCode` than the currently
     * installed build (preventing silent OS rejection or endless re-download loops).
     */
    fun validateDownloadedApkForUpgrade(context: Context, apkFile: File): Result<Unit> {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return Result.failure(IllegalStateException("Downloaded APK file is missing or empty."))
        }
        val pm = context.applicationContext.packageManager
        val archiveInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        } catch (_: Throwable) {
            null
        } ?: return Result.failure(
            IllegalStateException("Downloaded update package is invalid or corrupted. Tap Retry Update.")
        )

        if (archiveInfo.packageName != context.packageName) {
            runCatching { apkFile.delete() }
            return Result.failure(
                IllegalStateException("Downloaded APK does not match BillPulse's package ID.")
            )
        }

        val apkVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        val installedCode = BuildConfig.VERSION_CODE.toLong()
        if (apkVersionCode <= installedCode) {
            runCatching { apkFile.delete() }
            val apkVerName = archiveInfo.versionName?.takeIf { it.isNotBlank() } ?: "?"
            return Result.failure(
                IllegalStateException(
                    "Downloaded update (v$apkVerName Build $apkVersionCode) is not newer than installed v${BuildConfig.VERSION_NAME} (Build $installedCode)."
                )
            )
        }
        return Result.success(Unit)
    }

    /**
     * Stages the downloaded APK directly into Android's native [PackageInstaller.Session] on a
     * background thread and commits it to [UpdateInstallResultReceiver]. Uses explicit
     * [PackageInstaller.SessionParams.USER_ACTION_REQUIRED] so Android 12–16 and MIUI/HyperOS
     * immediately show the native Update confirmation dialog instead of stalling silently.
     */
    suspend fun installViaPackageInstallerSession(
        context: Context,
        apkFile: File
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val validation = validateDownloadedApkForUpgrade(context, apkFile)
        if (validation.isFailure) {
            return@withContext validation
        }
        val appContext = context.applicationContext
        val packageInstaller = appContext.packageManager.packageInstaller
        var session: PackageInstaller.Session? = null
        var sessionId = -1
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setSize(apkFile.length())
                setAppPackageName(appContext.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }
            sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            FileInputStream(apkFile).use { input ->
                session.openWrite("billpulse_update.apk", 0, apkFile.length()).use { output ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (read > 0) {
                            output.write(buffer, 0, read)
                        }
                    }
                    session.fsync(output)
                }
            }

            val callbackIntent = Intent(appContext, UpdateInstallResultReceiver::class.java)
            val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                sessionId,
                callbackIntent,
                pendingFlags
            )
            session.commit(pendingIntent.intentSender)
            session.close()
            session = null
            Result.success(Unit)
        } catch (e: CancellationException) {
            runCatching { session?.abandon() }
            runCatching { session?.close() }
            if (sessionId >= 0) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            throw e
        } catch (e: Exception) {
            runCatching { session?.abandon() }
            runCatching { session?.close() }
            if (sessionId >= 0) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            Result.failure(e)
        }
    }

    /**
     * Fallback native APK installer via [FileProvider] + explicit URI permission grant to resolved
     * package installer activities, launched from the foreground [Activity] context when available.
     */
    fun launchApkInstall(context: Context, apkFile: File): Result<Unit> {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return Result.failure(IllegalStateException("Downloaded APK file is missing or empty."))
        }
        return try {
            val activity = context.findActivity()
            val launchContext = activity ?: context
            val uri = FileProvider.getUriForFile(
                context.applicationContext,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("BillPulse Update APK", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (activity == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            // Explicitly grant URI read permission to every matching installer package (required on MIUI/HyperOS)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentActivities(
                    installIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(installIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved.forEach { info ->
                runCatching {
                    context.grantUriPermission(
                        info.activityInfo.packageName,
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            try {
                launchContext.startActivity(installIntent)
            } catch (_: ActivityNotFoundException) {
                @Suppress("DEPRECATION")
                val fallbackIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = uri
                    clipData = ClipData.newRawUri("BillPulse Update APK", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if (activity == null) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                launchContext.startActivity(fallbackIntent)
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
                connectTimeout = 12_000
                readTimeout = 25_000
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
     * Resolves the direct `.apk` asset URL and downloads it straight into persistent internal app
     * files (`filesDir/app_updates`) with live progress callbacks dispatched safely on Main thread.
     * Verifies HTTPS and APK ZIP magic bytes so HTML pages are never installed.
     */
    suspend fun downloadApkLive(
        context: Context,
        report: AppUpdateReport,
        onState: (InAppUpdateInstallState) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        suspend fun emitState(state: InAppUpdateInstallState) {
            withContext(Dispatchers.Main.immediate) {
                onState(state)
            }
        }

        var partFile: File? = null
        var conn: HttpURLConnection? = null
        try {
            emitState(InAppUpdateInstallState.Preparing("Finding latest APK package..."))
            val directApkUrl = AppUpdateChecker.resolveDirectApkUrl(report)
            if (directApkUrl.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalStateException(
                        "Update package is not ready yet. Please wait a moment and retry."
                    )
                )
            }

            currentCoroutineContext().ensureActive()
            emitState(InAppUpdateInstallState.Preparing("Connecting to release server..."))

            // Store in persistent filesDir so Android/MIUI cache cleaners cannot delete APK mid-install
            val updatesDir = File(context.applicationContext.filesDir, UPDATE_DIR_NAME).apply { mkdirs() }
            updatesDir.listFiles()?.forEach { old ->
                runCatching { old.delete() }
            }
            // Also clean any legacy cacheDir update files
            File(context.applicationContext.cacheDir, UPDATE_DIR_NAME).listFiles()?.forEach { old ->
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

            emitState(
                InAppUpdateInstallState.Downloading(
                    downloadedBytes = 0L,
                    totalBytes = totalBytes,
                    progressFraction = if (totalBytes > 0L) 0f else null
                )
            )

            conn.inputStream.use { input ->
                BufferedOutputStream(FileOutputStream(tempPart), STREAM_BUFFER_SIZE).use { output ->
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
                            emitState(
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

            val apkValidation = validateDownloadedApkForUpgrade(context, targetApk)
            if (apkValidation.isFailure) {
                return@withContext Result.failure(
                    apkValidation.exceptionOrNull()
                        ?: IllegalStateException("Downloaded APK could not be verified.")
                )
            }

            emitState(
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
