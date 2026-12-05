package com.example.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface PackageInstallEvent {
    data class ConfirmNeeded(val confirmIntent: Intent) : PackageInstallEvent
    data object Success : PackageInstallEvent
    data class Aborted(val message: String) : PackageInstallEvent
    data class Failed(val message: String) : PackageInstallEvent
}

/**
 * Receives Android [PackageInstaller] session commit callbacks so BillPulse can immediately
 * launch the native OS install confirmation dialog and surface concrete installation errors
 * (e.g. signature mismatch or low storage) instead of silently hanging.
 */
class UpdateInstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE
        )
        val rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java
                )
                if (confirmIntent == null) {
                    _events.tryEmit(
                        PackageInstallEvent.Failed(
                            "Android installer did not provide a confirmation prompt. Tap Install Now to retry."
                        )
                    )
                    return
                }
                if (_events.subscriptionCount.value > 0) {
                    _events.tryEmit(PackageInstallEvent.ConfirmNeeded(confirmIntent))
                } else {
                    try {
                        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(confirmIntent)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to launch PackageInstaller confirmation intent", e)
                        _events.tryEmit(
                            PackageInstallEvent.Failed(
                                "Unable to open install confirmation (${e.localizedMessage ?: "error"})."
                            )
                        )
                    }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                _events.tryEmit(PackageInstallEvent.Success)
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                _events.tryEmit(
                    PackageInstallEvent.Aborted("Installation was cancelled. Tap Install Now to try again.")
                )
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                _events.tryEmit(
                    PackageInstallEvent.Failed(
                        "Update could not replace the installed app due to a signing or version conflict. Uninstall the old version once or ensure the same keystore signed the release."
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                _events.tryEmit(
                    PackageInstallEvent.Failed(
                        "Not enough free storage on this phone to install the update."
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                _events.tryEmit(
                    PackageInstallEvent.Failed(
                        "This update package is incompatible with this Android device."
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_INVALID -> {
                _events.tryEmit(
                    PackageInstallEvent.Failed(
                        "The downloaded APK package is invalid or corrupted. Tap Retry Update."
                    )
                )
            }

            else -> {
                val detail = rawMessage.takeIf { it.isNotBlank() }
                    ?: "Android installer reported error code $status."
                _events.tryEmit(PackageInstallEvent.Failed("Install failed: $detail"))
            }
        }
    }

    companion object {
        private const val TAG = "UpdateInstallReceiver"
        private val _events = MutableSharedFlow<PackageInstallEvent>(extraBufferCapacity = 4)
        val events: SharedFlow<PackageInstallEvent> = _events.asSharedFlow()
    }
}
