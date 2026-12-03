package com.example.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.MainActivity
import com.example.R

/**
 * Posts real Android system notifications when a newer BillPulse APK release is available.
 * Compatible with Android 7 (API 24) through Android 16 (API 36), handling Android 8+
 * NotificationChannels and Android 13+ POST_NOTIFICATIONS runtime permission safely.
 */
object AppUpdateNotificationHelper {

    const val CHANNEL_ID = "billpulse_app_updates"
    private const val CHANNEL_NAME = "App Updates"
    private const val CHANNEL_DESC = "Notifications when a newer version of BillPulse is available"
    private const val NOTIFICATION_ID = 4102
    private const val PREFS_NAME = "billpulse_update_notifications"
    private const val KEY_LAST_NOTIFIED_VERSION = "last_notified_version_key"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                val existing = manager.getNotificationChannel(CHANNEL_ID)
                if (existing == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = CHANNEL_DESC
                        enableVibration(true)
                    }
                    manager.createNotificationChannel(channel)
                }
            } catch (_: Throwable) {
                // Safe no-op on restricted environments
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return try {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun versionKey(report: AppUpdateReport): String =
        "${report.severity.name}:${report.latestVersionCode ?: 0}:${report.latestVersionName.orEmpty()}"

    fun buildNotificationContent(report: AppUpdateReport): Pair<String, String> {
        val targetVersion = report.latestVersionLabel()
        val title = if (report.severity == AppUpdateSeverity.REQUIRED_UPDATE) {
            "Mandatory BillPulse Update: $targetVersion"
        } else {
            "BillPulse Update Available: $targetVersion"
        }
        val baseLine = "Installed v${report.installedVersionName} (Build ${report.installedVersionCode}) → New $targetVersion"
        val notes = report.releaseNotes.trim()
        val body = if (notes.isNotBlank()) "$baseLine\n$notes" else "$baseLine. Tap to download the latest APK."
        return title to body
    }

    /**
     * Shows a system notification for an available/required update.
     * Returns true if a notification was posted.
     */
    fun notifyUpdateIfNeeded(
        context: Context,
        report: AppUpdateReport,
        forceNotify: Boolean = false
    ): Boolean {
        val isUpdate = report.severity == AppUpdateSeverity.UPDATE_AVAILABLE ||
            report.severity == AppUpdateSeverity.REQUIRED_UPDATE
        if (!isUpdate) return false
        if (!hasNotificationPermission(context)) return false

        val appCtx = context.applicationContext
        val key = versionKey(report)
        val prefs = try {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            null
        }
        if (!forceNotify && prefs?.getString(KEY_LAST_NOTIFIED_VERSION, null) == key) {
            return false
        }

        ensureChannel(appCtx)

        val (title, body) = buildNotificationContent(report)
        val targetIntent = if (!report.downloadUrl.isNullOrBlank() && AppUpdateChecker.isValidHttpsUrl(report.downloadUrl)) {
            Intent(Intent.ACTION_VIEW, report.downloadUrl.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(appCtx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }

        val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(appCtx, NOTIFICATION_ID, targetIntent, pendingFlags)

        return try {
            val builder = NotificationCompat.Builder(appCtx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_update)
                .setContentTitle(title)
                .setContentText("Installed v${report.installedVersionName} → New ${report.latestVersionLabel()}")
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)

            if (!report.downloadUrl.isNullOrBlank() && AppUpdateChecker.isValidHttpsUrl(report.downloadUrl)) {
                builder.addAction(
                    R.drawable.ic_stat_update,
                    "Download APK",
                    pendingIntent
                )
            }

            NotificationManagerCompat.from(appCtx).notify(NOTIFICATION_ID, builder.build())
            prefs?.edit()?.putString(KEY_LAST_NOTIFIED_VERSION, key)?.apply()
            true
        } catch (_: Throwable) {
            false
        }
    }
}
