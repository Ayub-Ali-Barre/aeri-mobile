package com.aeri.mobile.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.aeri.mobile.AeriApp
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val trackId = inputData.getString(KEY_TRACK_ID) ?: return Result.failure()
        val title = inputData.getString(KEY_TITLE) ?: "Låt"
        val app = applicationContext as AeriApp
        val repo = app.repository
        var track = repo.library.value.tracks.firstOrNull { it.id == trackId }
            ?: return Result.failure()

        runCatching { setForeground(createForegroundInfo(title, 0)) }

        var vid = track.videoId
        if (vid == null) {
            val q = if (track.artist.isNotBlank() && track.artist != "Okänd artist") {
                "${track.artist} ${track.title}"
            } else {
                track.title
            }
            val matched = app.youTube.searchFirst(q) ?: return Result.failure()
            track = repo.replaceTrack(track.id, matched)
            vid = track.videoId ?: return Result.failure()
        }
        val effectiveTrackId = track.id

        val quality = repo.settings.value.audioQuality
        val resolved = app.youTube.resolveAudioStream(vid, quality).getOrElse {
            return if (runAttemptCount < 2) Result.retry() else Result.failure()
        }

        val ext = resolved.ext.ifBlank { "m4a" }
        val tmpFile = File(repo.downloadsDir, "$vid.$ext.part")
        val finalFile = File(repo.downloadsDir, "$vid.$ext")

        return try {
            val req = Request.Builder()
                .url(resolved.url)
                .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .build()

            app.youTube.http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return if (runAttemptCount < 2) Result.retry() else Result.failure()
                }
                val body = resp.body ?: return Result.failure()
                val total = body.contentLength()
                var downloaded = 0L
                var lastPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            if (isStopped) {
                                tmpFile.delete()
                                return Result.failure()
                            }
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            if (total > 0) {
                                val pct = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct && pct % 5 == 0) {
                                    lastPct = pct
                                    setProgress(workDataOf(KEY_PROGRESS to pct, KEY_TRACK_ID to effectiveTrackId))
                                    runCatching { setForegroundAsync(createForegroundInfo(title, pct)) }
                                }
                            }
                        }
                    }
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            repo.markDownloaded(effectiveTrackId, finalFile.absolutePath)
            Result.success(workDataOf(KEY_TRACK_ID to effectiveTrackId))
        } catch (_: Exception) {
            tmpFile.delete()
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    private fun createForegroundInfo(title: String, progress: Int): ForegroundInfo {
        val channelId = "aeri_downloads"
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "Offline-nedladdningar",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        }
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Laddar ner: $title")
            .setProgress(100, progress, progress == 0)
            .setOngoing(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIF_ID, notification)
        }
    }

    companion object {
        const val KEY_TRACK_ID = "track_id"
        const val KEY_TITLE = "title"
        const val KEY_PROGRESS = "progress"
        private const val NOTIF_ID = 4042
    }
}
