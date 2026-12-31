package com.aeri.mobile.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.aeri.mobile.data.LibraryRepository
import com.aeri.mobile.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DownloadQueueManager(
    context: Context,
    private val repo: LibraryRepository
) {
    private val workManager = WorkManager.getInstance(context)

    val activeTrackIds: Flow<Set<String>> =
        workManager.getWorkInfosByTagFlow(TAG_DOWNLOAD).map { list ->
            list.filter { !it.state.isFinished }
                .mapNotNull { info ->
                    info.tags.firstOrNull { it.startsWith("track:") }?.removePrefix("track:")
                }
                .toSet()
        }

    fun enqueueTrack(track: Track) {
        val saved = repo.upsertTrack(track)
        if (saved.downloaded || saved.videoId == null) return

        val netType = if (repo.settings.value.wifiOnlyDownloads) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }

        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(netType).build())
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_TRACK_ID to saved.id,
                    DownloadWorker.KEY_TITLE to saved.title
                )
            )
            .addTag(TAG_DOWNLOAD)
            .addTag("track:${saved.id}")
            .build()

        workManager.enqueueUniqueWork(
            "dl_${saved.id}",
            ExistingWorkPolicy.KEEP,
            req
        )
    }

    fun enqueuePlaylist(tracks: List<Track>) {
        for (t in tracks) {
            enqueueTrack(t)
        }
    }

    fun cancelAll() {
        workManager.cancelAllWorkByTag(TAG_DOWNLOAD)
    }

    companion object {
        private const val TAG_DOWNLOAD = "aeri_download"
    }
}
