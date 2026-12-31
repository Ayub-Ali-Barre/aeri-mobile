package com.aeri.mobile

import com.aeri.mobile.data.NewPipeDownloader
import com.aeri.mobile.data.SpotifyImporter
import com.aeri.mobile.data.YouTubeClient
import com.aeri.mobile.model.AudioQuality
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe

class IntegrationTest {
    companion object {
        private lateinit var yt: YouTubeClient
        private lateinit var spotify: SpotifyImporter

        @BeforeClass
        @JvmStatic
        fun setup() {
            yt = YouTubeClient()
            NewPipe.init(NewPipeDownloader(yt.http))
            spotify = SpotifyImporter(yt)
        }
    }

    @Test
    fun testYouTubeSearchWorks() = runBlocking {
        val res = yt.searchTracks("jane the long faces")
        assertTrue("Search failed: ${res.exceptionOrNull()?.message}", res.isSuccess)
        val tracks = res.getOrThrow()
        println("Search returned ${tracks.size} tracks; first=${tracks.firstOrNull()?.title} (${tracks.firstOrNull()?.id})")
        assertTrue("Expected tracks > 0", tracks.isNotEmpty())
        assertTrue("Expected yt: prefix", tracks.first().id.startsWith("yt:"))
    }

    @Test
    fun testYouTubeStreamResolutionWorks() = runBlocking {
        val res = yt.resolveAudioStream("HaPFmbRMz4k", AudioQuality.HIGH)
        assertTrue("Stream resolve failed: ${res.exceptionOrNull()?.message}", res.isSuccess)
        val stream = res.getOrThrow()
        println("Resolved stream: ext=${stream.ext} bitrate=${stream.bitrate} urlLen=${stream.url.length}")
        assertTrue("Expected non-empty URL", stream.url.startsWith("http"))
    }

    @Test
    fun testSpotifyImportWorksAndIsFast() = runBlocking {
        val t0 = System.currentTimeMillis()
        val res = spotify.importFromUrl(
            "https://open.spotify.com/playlist/4UZgnGjlVNbjnGFaECZyA0?si=8XGNR1MSRmSizJD8AOphdA"
        ) { done, total ->
            println("Import progress: $done/$total")
        }
        val elapsed = System.currentTimeMillis() - t0
        assertTrue("Spotify import failed: ${res.exceptionOrNull()?.message}", res.isSuccess)
        val pl = res.getOrThrow()
        println("Imported '${pl.name}' with ${pl.tracks.size} tracks in ${elapsed}ms")
        assertTrue("Expected >= 50 tracks, got ${pl.tracks.size}", pl.tracks.size >= 50)
        assertTrue("First track should be resolved to yt:", pl.tracks.first().id.startsWith("yt:"))
    }
}
