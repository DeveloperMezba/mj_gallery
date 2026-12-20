package com.mudlej.mjgallery.media

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

internal fun encodeBlackThenPattern(file: File, edge: Int = 128) {
    val codec = MediaCodec.createEncoderByType("video/avc")
    val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var started = false
    try {
        codec.configure(MediaFormat.createVideoFormat("video/avc", edge, edge).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 400_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        var frame = 0
        var ended = false
        var track = -1
        val info = MediaCodec.BufferInfo()
        val deadline = android.os.SystemClock.elapsedRealtime() + 20_000
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            if (!ended) {
                val input = codec.dequeueInputBuffer(10_000)
                if (input >= 0) {
                    if (frame == 360) {
                        codec.queueInputBuffer(input, 0, 0, 12_000_000, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        ended = true
                    } else {
                        val bytes = ByteArray(edge * edge * 3 / 2) { index ->
                            if (index >= edge * edge) 128.toByte()
                            else if (frame < 45) 16.toByte()
                            else if ((index % edge / 8 + index / edge / 8) % 2 == 0) 40.toByte() else 220.toByte()
                        }
                        requireNotNull(codec.getInputBuffer(input)).apply { clear(); put(bytes) }
                        codec.queueInputBuffer(input, 0, bytes.size, frame * 1_000_000L / 30, 0)
                        frame++
                    }
                }
            }
            val output = codec.dequeueOutputBuffer(info, 10_000)
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.outputFormat)
                muxer.start()
                started = true
            } else if (output >= 0) {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    check(started)
                    muxer.writeSampleData(track, requireNotNull(codec.getOutputBuffer(output)), info)
                }
                codec.releaseOutputBuffer(output, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
        error("Video fixture encoder timed out")
    } finally {
        codec.release()
        if (started) muxer.stop()
        muxer.release()
    }
}
