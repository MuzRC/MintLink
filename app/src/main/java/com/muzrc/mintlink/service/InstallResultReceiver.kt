package com.muzrc.mintlink.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import com.muzrc.mintlink.data.UpdateDownloadState
import com.muzrc.mintlink.network.AppUpdateManager

class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_RESULT) return

        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE
        )
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val apkPath = intent.getStringExtra(EXTRA_APK_PATH)
            ?: AppUpdateManager.lastPendingApkPath.orEmpty()
        val versionName = intent.getStringExtra(EXTRA_VERSION_NAME)
            ?: AppUpdateManager.lastPendingVersionName.orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java
                )
                AppUpdateManager.updateDownloadState(
                    UpdateDownloadState.WaitingUserAction(versionName, apkPath)
                )
                if (confirmIntent != null) {
                    runCatching {
                        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(confirmIntent)
                    }.onFailure {
                        AppUpdateManager.reopenInstallerFromStuckState(context, apkPath, versionName)
                    }
                } else {
                    AppUpdateManager.reopenInstallerFromStuckState(context, apkPath, versionName)
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                AppUpdateManager.updateDownloadState(UpdateDownloadState.Success(versionName))
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                AppUpdateManager.updateDownloadState(
                    UpdateDownloadState.ReadyToInstall(versionName, apkPath)
                )
            }

            else -> {
                val errMsg = statusMessage.ifBlank { "Pemasangan gagal (kod $status)" }
                AppUpdateManager.updateDownloadState(
                    UpdateDownloadState.Error(errMsg, apkPath.ifBlank { null })
                )
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.muzrc.mintlink.action.INSTALL_RESULT"
        const val EXTRA_APK_PATH = "extra_apk_path"
        const val EXTRA_VERSION_NAME = "extra_version_name"
    }
}
