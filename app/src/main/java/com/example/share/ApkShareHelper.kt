package com.example.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.update.AppUpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Admin-only helper to share the installed BillPulse APK file directly via FileProvider
 * and generate formatted team invitations for Workers and Admins.
 */
object ApkShareHelper {

    fun buildInviteMessage(
        businessName: String,
        inviteeName: String = "",
        inviteeEmail: String = "",
        roleLabel: String = "Worker",
        downloadUrl: String? = null,
        versionName: String = BuildConfig.VERSION_NAME,
        versionCode: Int = BuildConfig.VERSION_CODE
    ): String {
        val cleanBiz = businessName.trim().ifBlank { "BillPulse" }
        val cleanName = inviteeName.trim()
        val cleanEmail = inviteeEmail.trim().lowercase()
        val cleanUrl = downloadUrl?.trim()?.takeIf { AppUpdateChecker.isValidHttpsUrl(it) }

        return buildString {
            if (cleanName.isNotBlank()) {
                appendLine("Hi $cleanName,")
            } else {
                appendLine("Hello,")
            }
            appendLine("You have been invited to join $cleanBiz on BillPulse as a $roleLabel.")
            appendLine()
            appendLine("App Version: v$versionName (Build $versionCode)")
            if (cleanEmail.isNotBlank()) {
                appendLine("Authorized Gmail: $cleanEmail")
            }
            if (!cleanUrl.isNullOrBlank()) {
                appendLine("Download Latest APK: $cleanUrl")
            } else {
                appendLine("Install the attached BillPulse APK file on your Android phone.")
            }
            appendLine()
            append("Steps: 1) Install BillPulse APK  2) Sign in with your authorized Gmail  3) Start billing.")
        }
    }

    /**
     * Copies the currently installed base APK into the FileProvider-backed cache directory
     * so it can be shared over WhatsApp, Telegram, Nearby Share, Bluetooth, or Email.
     */
    suspend fun prepareShareableApkFile(context: Context): Result<File> = withContext(Dispatchers.IO) {
        try {
            val sourcePath = context.applicationInfo?.publicSourceDir
                ?.takeIf { it.isNotBlank() }
                ?: context.applicationInfo?.sourceDir
            if (sourcePath.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException("Unable to locate installed APK file."))
            }
            val sourceFile = File(sourcePath)
            if (!sourceFile.exists() || !sourceFile.canRead()) {
                return@withContext Result.failure(IllegalStateException("Installed APK is not readable on this device."))
            }

            val shareDir = File(context.cacheDir, "shared_apks").apply { mkdirs() }
            shareDir.listFiles()?.forEach { old ->
                runCatching { old.delete() }
            }
            val safeVer = BuildConfig.VERSION_NAME.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val destFile = File(shareDir, "BillPulse-v$safeVer.apk")
            sourceFile.inputStream().use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            Result.success(destFile)
        } catch (t: Throwable) {
            Result.failure(IllegalStateException(t.localizedMessage ?: "Failed to prepare APK for sharing.", t))
        }
    }

    suspend fun shareInstalledApk(
        context: Context,
        inviteMessage: String
    ): Result<String> {
        val apkResult = prepareShareableApkFile(context)
        val apkFile = apkResult.getOrElse { return Result.failure(it) }

        return withContext(Dispatchers.Main) {
            try {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    apkFile
                )
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.android.package-archive"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "BillPulse APK (v${BuildConfig.VERSION_NAME}) & Team Invite")
                    putExtra(Intent.EXTRA_TEXT, inviteMessage)
                    clipData = ClipData.newRawUri("BillPulse APK", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(sendIntent, "Share BillPulse APK").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(chooser)
                Result.success("Sharing ${apkFile.name}")
            } catch (t: Throwable) {
                Result.failure(IllegalStateException(t.localizedMessage ?: "No app available to share APK.", t))
            }
        }
    }

    fun shareInviteMessage(context: Context, inviteMessage: String): Boolean {
        return try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Join BillPulse (v${BuildConfig.VERSION_NAME})")
                putExtra(Intent.EXTRA_TEXT, inviteMessage)
            }
            val chooser = Intent.createChooser(sendIntent, "Send BillPulse Invite").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun copyInviteToClipboard(context: Context, inviteMessage: String): Boolean {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            clipboard.setPrimaryClip(ClipData.newPlainText("BillPulse Invite", inviteMessage))
            true
        } catch (_: Throwable) {
            false
        }
    }
}
