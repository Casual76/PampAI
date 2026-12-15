package dev.pampa.pampai.core.assistant.assist.transcribe

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * F12.pampai.5a · Il codec vero della trascrizione lunga: `MediaExtractor` e `MediaCodec` decodificano l'audio dell'app,
 * lo si riduce a mono 16 kHz (media dei canali, ricampionamento lineare) e lo si ricodifica in AAC-LC 48 kbps dentro un
 * M4A (`MediaMuxer`). I silenzi (almeno [SILENCE_MILLIS] sotto [SILENCE_RMS]) si cercano solo nella finestra del taglio.
 *
 * L'engine non ne ha uno pubblico (`FluidAacWriter` di `engine-audio` e' interno e il modulo non e' in PampAI, PA-04): e'
 * scritto qui. Le prove sulla JVM usano un codec finto; questo si prova sul telefono.
 */
class AndroidTranscribeCodec : TranscribeAudioCodec {

  override fun durationMillis(source: TranscribeAudioSource): Long {
    val extractor = MediaExtractor()
    return try {
      extractor.setDataSource(source.fd, 0, source.length)
      val track = audioTrack(extractor) ?: return -1
      val format = extractor.getTrackFormat(track)
      if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1_000 else -1
    } catch (_: Exception) {
      -1
    } finally {
      extractor.release()
    }
  }

  override suspend fun encode(
    source: TranscribeAudioSource,
    startMillis: Long,
    windowStartMillis: Long,
    windowEndMillis: Long,
    cut: (silences: List<Long>) -> Long,
    out: File,
  ): Long {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    val writer = AacWriter(out)
    try {
      extractor.setDataSource(source.fd, 0, source.length)
      val track = audioTrack(extractor) ?: error("nessuna traccia audio")
      extractor.selectTrack(track)
      val format = extractor.getTrackFormat(track)
      extractor.seekTo(startMillis * 1_000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
      decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).apply {
        configure(format, null, null, 0)
        start()
      }
      val resampler = Resampler()
      // I campioni a 16 kHz gia' scritti (dall'inizio del pezzo) e quelli tenuti per la finestra del taglio.
      var written = 0L
      val window = ShortBuffer16()
      var windowStart = -1L
      var ended = false
      var inputDone = false
      val info = MediaCodec.BufferInfo()
      fun positionMillis(samples: Long) = startMillis + samples * 1_000 / RATE

      decode@ while (!ended) {
        currentCoroutineContext().ensureActive()
        if (!inputDone) {
          val index = decoder.dequeueInputBuffer(TIMEOUT_US)
          if (index >= 0) {
            val buffer = decoder.getInputBuffer(index)!!
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) {
              decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              inputDone = true
            } else {
              decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
              extractor.advance()
            }
          }
        }
        val outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
        if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          val f = decoder.outputFormat
          resampler.configure(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT), pcmFloat(f))
          continue
        }
        if (outIndex < 0) continue
        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
        if (info.size > 0 && info.presentationTimeUs + 1 >= 0) {
          if (!resampler.configured) {
            val f = decoder.outputFormat
            resampler.configure(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT), pcmFloat(f))
          }
          val buffer = decoder.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
          buffer.position(info.offset)
          buffer.limit(info.offset + info.size)
          val mono = resampler.process(buffer, info.presentationTimeUs, startMillis * 1_000)
          for (sample in mono) {
            val at = positionMillis(written + window.size)
            if (at < windowStartMillis && windowStart < 0) {
              writer.write(sample)
              written++
            } else {
              if (windowStart < 0) windowStart = at
              window.add(sample)
              if (at >= windowEndMillis) {
                ended = true
                break
              }
            }
          }
        }
        decoder.releaseOutputBuffer(outIndex, false)
        if (eos) ended = true
      }
      // La finestra: si sceglie il taglio sui silenzi trovati e si scrive fino li'.
      val silences = silences(window, windowStart.coerceAtLeast(startMillis))
      val end = cut(silences)
      val keep = ((end - startMillis) * RATE / 1_000 - written).coerceIn(0, window.size.toLong()).toInt()
      for (i in 0 until keep) writer.write(window[i])
      written += keep
      writer.finish()
      return positionMillis(written).coerceAtMost(end).coerceAtLeast(startMillis + 1)
    } catch (e: Exception) {
      writer.abort()
      throw e
    } finally {
      runCatching { decoder?.stop() }
      runCatching { decoder?.release() }
      extractor.release()
    }
  }

  private fun audioTrack(extractor: MediaExtractor): Int? =
    (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }

  private fun pcmFloat(format: MediaFormat): Boolean =
    format.containsKey(MediaFormat.KEY_PCM_ENCODING) && format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT

  /** I punti di silenzio (il centro di ogni tratto lungo almeno [SILENCE_MILLIS]) della finestra, in ms assoluti. */
  private fun silences(window: ShortBuffer16, startMillis: Long): List<Long> {
    val frame = RATE * FRAME_MILLIS / 1_000
    val out = mutableListOf<Long>()
    var runStart = -1
    var i = 0
    var frameIndex = 0
    while (i + frame <= window.size) {
      var sum = 0.0
      for (j in i until i + frame) sum += window[j].toDouble() * window[j]
      val quiet = sqrt(sum / frame) < SILENCE_RMS
      if (quiet && runStart < 0) runStart = frameIndex
      if ((!quiet || i + 2 * frame > window.size) && runStart >= 0) {
        val endFrame = if (quiet) frameIndex + 1 else frameIndex
        if ((endFrame - runStart) * FRAME_MILLIS >= SILENCE_MILLIS) out += startMillis + (runStart + endFrame) * FRAME_MILLIS / 2L
        runStart = -1
      }
      i += frame
      frameIndex++
    }
    return out
  }

  /** Mono 16 kHz da qualunque PCM del decoder (16 bit o float), coi campioni prima dell'inizio del pezzo scartati. */
  private class Resampler {
    var configured = false
    private var rate = RATE
    private var channels = 1
    private var float = false
    private var position = 0.0
    private var last = 0f

    fun configure(rate: Int, channels: Int, float: Boolean) {
      this.rate = rate
      this.channels = channels.coerceAtLeast(1)
      this.float = float
      configured = true
    }

    fun process(buffer: java.nio.ByteBuffer, ptsUs: Long, startUs: Long): ShortArray {
      val bytesPerSample = if (float) 4 else 2
      val frames = buffer.remaining() / (bytesPerSample * channels)
      val skip = if (ptsUs < startUs) (((startUs - ptsUs) * rate) / 1_000_000).toInt().coerceAtMost(frames) else 0
      val mono = FloatArray(frames)
      for (f in 0 until frames) {
        var sum = 0f
        for (c in 0 until channels) sum += if (float) buffer.float * 32767f else buffer.short.toFloat()
        mono[f] = sum / channels
      }
      val out = ArrayList<Short>(frames * RATE / rate + 2)
      val step = rate.toDouble() / RATE
      for (f in skip until frames) {
        val sample = mono[f]
        while (position <= 1.0) {
          val v = last + (sample - last) * position.toFloat()
          out += v.coerceIn(-32768f, 32767f).toInt().toShort()
          position += step
        }
        position -= 1.0
        last = sample
      }
      return out.toShortArray()
    }
  }

  /** Un buffer di campioni che cresce (la finestra del taglio: al piu' un minuto a 16 kHz). */
  private class ShortBuffer16 {
    private var data = ShortArray(RATE * 70)
    var size = 0
      private set

    fun add(v: Short) {
      if (size == data.size) data = data.copyOf(data.size * 2)
      data[size++] = v
    }

    operator fun get(i: Int): Short = data[i]
  }

  /** L'encoder AAC-LC mono 16 kHz 48 kbps e il muxer M4A, a blocchi di 1024 campioni. */
  private class AacWriter(private val out: File) {
    private val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
      val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, BLOCK * 2 * 4)
      }
      configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      start()
    }
    private val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private var track = -1
    private var started = false
    private val block = ShortArray(BLOCK)
    private var filled = 0
    private var samples = 0L
    private val info = MediaCodec.BufferInfo()

    fun write(sample: Short) {
      block[filled++] = sample
      if (filled == BLOCK) flush(false)
    }

    fun finish() {
      flush(true)
      drain(true)
      if (started) muxer.stop()
      release()
    }

    fun abort() {
      release()
      out.delete()
    }

    private fun release() {
      runCatching { encoder.stop() }
      runCatching { encoder.release() }
      runCatching { muxer.release() }
    }

    private fun flush(last: Boolean) {
      while (true) {
        val index = encoder.dequeueInputBuffer(TIMEOUT_US)
        if (index >= 0) {
          val buffer = encoder.getInputBuffer(index)!!.order(ByteOrder.nativeOrder())
          buffer.clear()
          for (i in 0 until filled) buffer.putShort(block[i])
          val pts = samples * 1_000_000 / RATE
          encoder.queueInputBuffer(index, 0, filled * 2, pts, if (last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
          samples += filled
          filled = 0
          break
        }
        drain(false)
      }
      drain(false)
    }

    private fun drain(untilEnd: Boolean) {
      while (true) {
        val index = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
        when {
          index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            track = muxer.addTrack(encoder.outputFormat)
            muxer.start()
            started = true
          }
          index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEnd) return
          index >= 0 -> {
            val buffer = encoder.getOutputBuffer(index)!!
            val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
            if (info.size > 0 && !config && started) muxer.writeSampleData(track, buffer, info)
            val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            encoder.releaseOutputBuffer(index, false)
            if (end) return
          }
        }
      }
    }
  }

  private companion object {
    const val RATE = 16_000
    const val BIT_RATE = 48_000
    const val BLOCK = 1_024
    const val TIMEOUT_US = 10_000L
    const val FRAME_MILLIS = 20
    const val SILENCE_MILLIS = 300
    const val SILENCE_RMS = 330.0
  }
}
