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
import org.json.JSONObject

object UpdateManager {
    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    interface Listener {
        fun onUpdateAvailable(versionName: String)
        fun onNoUpdate()
        fun onError(message: String)
        fun onDownloadProgress(percent: Int)
        fun onDownloadComplete()
    }

    private val executor = Executors.newSingleThreadExecutor()

    private fun isRemoteVersionNewer(remote: String, local: String): Boolean {
        if (remote.isBlank()) return false
        val remoteParts = remote.split('.').mapNotNull { it.toIntOrNull() }
        val localParts = local.split('.').mapNotNull { it.toIntOrNull() }
        if (remoteParts.isEmpty() || localParts.isEmpty()) return remote != local
        val length = maxOf(remoteParts.size, localParts.size)
        for (index in 0 until length) {
            val remotePart = remoteParts.getOrElse(index) { 0 }
            val localPart = localParts.getOrElse(index) { 0 }
            if (remotePart != localPart) return remotePart > localPart
        }
        return false
    }

    fun checkForUpdate(context: Context, listener: Listener? = null) {
        val url = Constants.UPDATE_APK_URL.trim()
        if (url.isEmpty()) {
            listener?.onError("رابط التحديث غير مضبوط")
            return
        }

        executor.execute {
            try {
                val connection = (URL(Constants.UPDATE_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    connection.disconnect()
                    Handler(Looper.getMainLooper()).post { listener?.onError("تعذر فحص التحديث") }
                    return@execute
                }

                val json = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()
                val tag = JSONObject(json).optString("tag_name", "")

                val remoteVersion = tag.trim().removePrefix("v").removePrefix("V")
                val localVersion = context.packageManager
                    .getPackageInfo(context.packageName, 0).versionName ?: ""
                    .removePrefix("PRO-")
                val available = isRemoteVersionNewer(remoteVersion, localVersion)
                Constants.getPrefs(context).edit()
                    .putBoolean("update_available", available)
                    .putString("update_latest_tag", tag)
                    .apply()

                Handler(Looper.getMainLooper()).post {
                    if (available) listener?.onUpdateAvailable(tag) else listener?.onNoUpdate()
                }
            } catch (_: Exception) {
                Handler(Looper.getMainLooper()).post { listener?.onError("تعذر فحص التحديث") }
            }
        }
    }

    fun checkAndOfferUpdate(context: Context) {
        checkForUpdate(context, object : Listener {
            override fun onUpdateAvailable(versionName: String) = showUpdateDialog(context)
            override fun onNoUpdate() {
                android.widget.Toast.makeText(context, "إنت على أحدث نسخة", android.widget.Toast.LENGTH_SHORT).show()
            }
            override fun onError(message: String) {
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            }
            override fun onDownloadProgress(percent: Int) {}
            override fun onDownloadComplete() {}
        })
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

    fun downloadAndInstall(context: Context, listener: Listener? = null) {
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

            val progressBar = android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = false
                max = 100
                progress = 0
                layoutParams = android.widget.LinearLayout.LayoutParams(-1, dp(context, 8)).apply {
                    setMargins(dp(context, 8), dp(context, 16), dp(context, 8), dp(context, 8))
                }
            }
            val progressLabel = android.widget.TextView(context).apply {
                text = "جارى التحميل… 0%"
                textSize = 14f
                setTextColor(0xFFFFFFFF.toInt())
                gravity = android.view.Gravity.CENTER
            }
            val progressRoot = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(dp(context, 24), dp(context, 16), dp(context, 24), dp(context, 16))
                addView(progressLabel)
                addView(progressBar)
            }
            val progressDialog = android.app.AlertDialog.Builder(context)
                .setTitle("تحديث Battery Lock PRO")
                .setView(progressRoot)
                .setCancelable(false)
                .create()
            progressDialog.show()

            val progressHandler = Handler(Looper.getMainLooper())
            val progressRunnable = object : Runnable {
                override fun run() {
                    val query = DownloadManager.Query().setFilterById(downloadId)
                    val cursor = manager.query(query)
                    cursor.use {
                        if (it.moveToFirst()) {
                            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                            if (status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PAUSED) {
                                val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                                val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                                val percent = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
                                progressBar.progress = percent
                                progressLabel.text = "جارى التحميل… $percent%"
                                listener?.onDownloadProgress(percent)
                                progressHandler.postDelayed(this, 300)
                            }
                        }
                    }
                }
            }
            progressHandler.post(progressRunnable)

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
                    progressHandler.removeCallbacks(progressRunnable)
                    if (failed) {
                        progressDialog.dismiss()
                        listener?.onError("فشل تحميل التحديث")
                        android.widget.Toast.makeText(ctx, "فشل تحميل التحديث", android.widget.Toast.LENGTH_LONG).show()
                        return
                    }

                    progressBar.progress = 100
                    progressLabel.text = "تم التحميل"
                    listener?.onDownloadComplete()
                    android.widget.Toast.makeText(ctx, "تم التحميل", android.widget.Toast.LENGTH_SHORT).show()
                    progressDialog.dismiss()
                    Constants.getPrefs(ctx).edit()
                        .putBoolean("update_available", false)
                        .apply()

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
