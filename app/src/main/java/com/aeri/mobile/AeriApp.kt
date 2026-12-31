package com.aeri.mobile

import android.app.Application
import com.aeri.mobile.data.LibraryRepository
import com.aeri.mobile.data.LyricsClient
import com.aeri.mobile.data.NewPipeDownloader
import com.aeri.mobile.data.SpotifyImporter
import com.aeri.mobile.data.YouTubeClient
import com.aeri.mobile.download.DownloadQueueManager
import org.schabi.newpipe.extractor.NewPipe

class AeriApp : Application() {
    lateinit var repository: LibraryRepository
        private set
    lateinit var youTube: YouTubeClient
        private set
    lateinit var spotify: SpotifyImporter
        private set
    lateinit var lyrics: LyricsClient
        private set
    lateinit var downloader: DownloadQueueManager
        private set

    override fun onCreate() {
        super.onCreate()
        val yt = YouTubeClient()
        NewPipe.init(NewPipeDownloader(yt.http))
        youTube = yt
        repository = LibraryRepository(this)
        spotify = SpotifyImporter(yt)
        lyrics = LyricsClient()
        downloader = DownloadQueueManager(this, repository)
    }
}
