// MusicVideoDownloader.kt
// Downloads a song's music video (picture + sound) and saves it as one .mp4 in Movies/Mochy.
// Added as a fork feature; the rest of Mochy's download code is untouched.

package com.mochyy.mochymusic.playback

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.BackendVideoFormat
import com.mochyy.mochymusic.ui.player.lookUpVideo
import com.mochyy.mochymusic.utils.AppProxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

object MusicVideoDownloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = ConcurrentHashMap.newKeySet<String>()

    // tallest picture we will save; 1080p keeps files a sane size
    private const val MaxHeight = 1080
    private const val ChunkBytes = 8L * 1024 * 1024
    private val BadFileChars = Regex("""[\\/:*?"<>|]""")

    fun start(context: Context, songId: String, title: String, artist: String, isVideoSong: Boolean) {
        val app = context.applicationContext
        if (!running.add(songId)) {
            toast(app, "Đang tải MV bài này rồi")
            return
        }
        toast(app, "Bắt đầu tải MV: $title")
        scope.launch {
            val cache = File(app.cacheDir, "mv_download_$songId").apply { mkdirs() }
            try {
                val name = download(app, cache, songId, title, artist, isVideoSong)
                toast(app, "Đã lưu MV vào Movies/Mochy: $name", long = true)
            } catch (e: Exception) {
                toast(app, "Tải MV lỗi: ${e.message ?: e.javaClass.simpleName}", long = true)
            } finally {
                cache.deleteRecursively()
                running.remove(songId)
            }
        }
    }

    private suspend fun download(
        context: Context,
        cache: File,
        songId: String,
        title: String,
        artist: String,
        isVideoSong: Boolean,
    ): String {
        // finds the music video's own id (for a plain song it searches for the official video)
        val found = lookUpVideo(songId, title, artist, isVideoSong)
            ?: throw IOException("không tìm thấy MV của bài này")
        val raw = CatalogBackend.resolveVideoStreams(found.videoId).getOrThrow()

        val video = raw.formats
            .filter { !it.isAudioOnly && it.height in 1..MaxHeight && it.mimeType.startsWith("video/mp4") && it.mimeType.contains("avc1") }
            .maxWithOrNull(compareBy<BackendVideoFormat> { it.height }.thenBy { it.bitrate })
            ?: throw IOException("MV này không có bản H.264 (mp4) để tải")
        val audio = (listOfNotNull(raw.audioFormat) + raw.formats.filter { it.isAudioOnly })
            .filter { it.mimeType.startsWith("audio/mp4") }
            .maxByOrNull { it.bitrate }
            ?: throw IOException("MV này không có tiếng dạng m4a để ghép")

        val videoFile = File(cache, "video.mp4")
        val audioFile = File(cache, "audio.m4a")
        fetch(video, raw.headers, videoFile)
        fetch(audio, raw.headers, audioFile)

        val displayName = safeName("$artist - $title").ifBlank { songId } + " (MV ${video.height}p).mp4"
        save(context, videoFile, audioFile, displayName)
        return displayName
    }

    // YouTube throttles one big request, so the file is pulled in 8 MB ranges
    private fun fetch(format: BackendVideoFormat, headers: Map<String, String>, out: File) {
        val client = AppProxy.sharedClient
        var total = format.contentLength ?: -1L
        var start = 0L
        out.outputStream().buffered().use { sink ->
            while (total < 0 || start < total) {
                val end = start + ChunkBytes - 1
                val request = Request.Builder().url(format.url).apply {
                    headers.forEach { (k, v) -> header(k, v) }
                    header("Range", "bytes=$start-$end")
                }.build()
                client.newCall(request).execute().use { response ->
                    if (response.code == 416) { total = start; return@use }
                    if (!response.isSuccessful) throw IOException("máy chủ trả lỗi ${response.code}")
                    val body = response.body ?: throw IOException("không có dữ liệu")
                    val range = response.header("Content-Range")
                    if (total < 0) total = range?.substringAfter('/')?.toLongOrNull() ?: -1L
                    val written = body.byteStream().copyTo(sink)
                    start += written
                    // the server ignored Range and sent the whole file in one go
                    if (response.code == 200) total = start
                    if (written == 0L) total = start
                }
            }
        }
    }

    // glues the picture and the sound into one mp4 without re-encoding, so it is fast
    private fun save(context: Context, videoFile: File, audioFile: File, displayName: String) {
        val resolver = context.contentResolver
        var pendingUri: android.net.Uri? = null
        var legacyFile: File? = null
        var pfd: android.os.ParcelFileDescriptor? = null
        val muxer: MediaMuxer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Mochy")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("không tạo được file trong Movies")
            pendingUri = uri
            val opened = resolver.openFileDescriptor(uri, "rw") ?: throw IOException("không mở được file để ghi")
            pfd = opened
            MediaMuxer(opened.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Mochy").apply { mkdirs() }
            legacyFile = File(dir, displayName)
            MediaMuxer(legacyFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }

        val videoEx = MediaExtractor().apply { setDataSource(videoFile.path) }
        val audioEx = MediaExtractor().apply { setDataSource(audioFile.path) }
        var started = false
        try {
            val vIn = trackOf(videoEx, "video/")
            val aIn = trackOf(audioEx, "audio/")
            videoEx.selectTrack(vIn)
            audioEx.selectTrack(aIn)
            val vOut = muxer.addTrack(videoEx.getTrackFormat(vIn))
            val aOut = muxer.addTrack(audioEx.getTrackFormat(aIn))
            muxer.start()
            started = true
            copySamples(videoEx, muxer, vOut)
            copySamples(audioEx, muxer, aOut)
        } catch (e: Exception) {
            pendingUri?.let { runCatching { resolver.delete(it, null, null) } }
            legacyFile?.let { runCatching { it.delete() } }
            throw e
        } finally {
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
            videoEx.release()
            audioEx.release()
            runCatching { pfd?.close() }
        }

        pendingUri?.let {
            resolver.update(it, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        }
        legacyFile?.let { MediaScannerConnection.scanFile(context, arrayOf(it.path), arrayOf("video/mp4"), null) }
    }

    private fun trackOf(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            if (extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty().startsWith(mimePrefix)) return i
        }
        throw IOException("file tải về thiếu luồng $mimePrefix")
    }

    private fun copySamples(extractor: MediaExtractor, muxer: MediaMuxer, outTrack: Int) {
        val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.set(0, size, extractor.sampleTime, if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            muxer.writeSampleData(outTrack, buffer, info)
            extractor.advance()
        }
    }

    private fun safeName(raw: String): String = raw.replace(BadFileChars, " ").replace(Regex("\\s+"), " ").trim().take(120)

    private fun toast(context: Context, text: String, long: Boolean = false) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        }
    }
}
