package com.example.batterylockpro

import android.app.AlertDialog
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object UpdateManager {
    private val executor = Executors.newSingleThreadExecutor()

    fun checkForUpdate(context: Context) {
        val url = Constants.UPDATE_APK_URL.trim()
        if (url.isEmpty()) return

        executor.execute {
            try {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    instanceFollowRedirects = true
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    connection.disconnect()
                    return@execute
                }

                val signature = listOf(
                    connection.getHeaderField("ETag") ?: "",
                    connection.lastModified.toString(),
                    connection.getHeaderField("Content-Length") ?: ""
                ).joinToString("|")
                connection.disconnect()

                val prefs = Constants.getPrefs(context)
                val previous = prefs.getString("update_remote_signature", "") ?: ""
                if (signature.isNotEmpty() && previous.isNotEmpty() && signature != previous) {
                    prefs.edit().putString("update_pending_signature", signature).apply()
                    Handler(Looper.getMainLooper()).post { showUpdateDialog(context) }
                } else if (previous.isEmpty()) {
                    prefs.edit().putString("update_remote_signature", signature).apply()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun checkAndOfferUpdate(context: Context) {
        val url = Constants.UPDATE_APK_URL.trim()
        if (url.isEmpty()) {
            android.widget.Toast.makeText(context, "رابط التحديث غير مضبوط بعد", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        showUpdateDialog(context)
    }

    private fun showUpdateDialog(context: Context) {
        if (context is android.app.Activity && context.isFinishing) return
        AlertDialog.Builder(context)
            .setTitle("تحديث جديد")
            .setMessage("فيه نسخة أحدث من Battery Lock PRO متاحة. عايز تحملها وتثبتها؟")
            .setPositiveButton("تحديث") { _, _ -> downloadAndInstall(context) }
            .setNegativeButton("لاحقًا", null)
            .show()
    }

    fun downloadAndInstall(context: Context) {
        val url = Constants.UPDATE_APK_URL.trim()
        if (url.isEmpty()) {
            android.widget.Toast.makeText(context, "رابط التحديث غير مضبوط بعد", android.widget.Toast.LENGTH_LONG).show()
            return
        }

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"))
                context.startActivity(intent)
                android.widget.Toast.makeText(context, "فعّل السماح بالتثبيت ثم اضغط تحديث مرة ثانية", android.widget.Toast.LENGTH_LONG).show()
            } catch (_: Exception) {}
            return
        }

        try {
            val downloadDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: context.cacheDir
            val apk = File(downloadDir, "BatteryLockPro-update.apk")
            if (apk.exists()) apk.delete()

            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle("تحديث Battery Lock PRO")
                setDescription("جارى تحميل النسخة الجديدة")
                setMimeType("application/vnd.android.package-archive")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationUri(Uri.fromFile(apk))
            }

            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val downloadId = manager.enqueue(request)

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
                    if (completedId != downloadId) return
                    ctx.unregisterReceiver(this)

                    val query = DownloadManager.Query().setFilterById(downloadId)
                    val cursor = manager.query(query)
                    val failed = cursor.use {
                        if (!it.moveToFirst()) true
                        else it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) != DownloadManager.STATUS_SUCCESSFUL
                    }
                    if (failed) {
                        android.widget.Toast.makeText(ctx, "فشل تحميل التحديث", android.widget.Toast.LENGTH_LONG).show()
                        return
                    }

                    val pendingSignature = Constants.getPrefs(ctx)
                        .getString("update_pending_signature", null)
                    if (!pendingSignature.isNullOrEmpty()) {
                        Constants.getPrefs(ctx).edit()
                            .putString("update_remote_signature", pendingSignature)
                            .remove("update_pending_signature")
                            .apply()
                    }

                    val uri = FileProvider.getUriForFile(
                        ctx,
                        "${ctx.packageName}.fileprovider",
                        apk
                    )
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    ctx.startActivity(installIntent)
                }
            }

            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (_: Exception) {
            android.widget.Toast.makeText(context, "تعذر بدء التحديث", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
