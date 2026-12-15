package dev.pampa.pampai.core.assistant.assist.transcribe

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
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

  override fun compatible(source: TranscribeAudioSource, mime: String): Boolean {
    val header = ByteBuffer.allocate(32)
    FileInputStream(source.fd).channel.read(header, 0)
    return matchesContainer(header.array(), mime)
  }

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
    last: Boolean,
  ): Long {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    val context = currentCoroutineContext()
    val guard = CodecDeadline({ context.ensureActive() })
    var pending: AacWriter? = null
    try {
      val writer = AacWriter(out, guard)
      pending = writer
      extractor.setDataSource(source.fd, 0, source.length)
      val track = audioTrack(extractor) ?: error("nessuna traccia audio")
      extractor.selectTrack(track)
      val format = extractor.getTrackFormat(track)
      extractor.seekTo(startMillis * 1_000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
      decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
      decoder.apply {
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
        guard.checkTime()
        var fed = false
        if (!inputDone) {
          val index = decoder.dequeueInputBuffer(TIMEOUT_US)
          if (index >= 0) {
            guard.progress()
            fed = true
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
        val outIndex = decoder.dequeueOutputBuffer(info, if (fed) 0L else TIMEOUT_US)
        if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          val f = decoder.outputFormat
          resampler.configure(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT), pcmFloat(f))
          continue
        }
        if (outIndex < 0) continue
        guard.progress()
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
              if (at >= windowEndMillis + (if (last) PampaiTranscribeTemps.END_TOLERANCE + 1 else 0)) {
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
      val desired = cut(silences)
      val measured = positionMillis(written + window.size)
      val end = if (last) measured else minOf(desired, measured)
      check(end > startMillis) { "audio senza campioni" }
      val keep = ((end - startMillis) * RATE / 1_000 - written).coerceIn(0, window.size.toLong()).toInt()
      for (i in 0 until keep) writer.write(window[i])
      written += keep
      writer.finish()
      return positionMillis(written).coerceAtMost(end)
    } catch (e: Exception) {
      pending?.abort()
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
  internal class Resampler {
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
      val out = ShortArray(((frames - skip).toLong() * RATE / rate + 2).toInt())
      var count = 0
      val step = rate.toDouble() / RATE
      for (f in skip until frames) {
        val sample = mono[f]
        while (position <= 1.0) {
          val v = last + (sample - last) * position.toFloat()
          out[count++] = v.coerceIn(-32768f, 32767f).toInt().toShort()
          position += step
        }
        position -= 1.0
        last = sample
      }
      return out.copyOf(count)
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
  private class AacWriter(private val out: File, private val guard: CodecDeadline) {
    private val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val muxer: MediaMuxer
    init {
      try {
        muxer = configureWriter()
      } catch (e: Exception) {
        encoder.release()
        throw e
      }
    }

    private fun configureWriter(): MediaMuxer {
      val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, BLOCK * 2 * 4)
      }
      encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoder.start()
      return MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }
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
      guard.finish { drainOne(TIMEOUT_US) }
      check(started && samples > 0)
      muxer.stop()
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
        guard.checkTime()
        val index = encoder.dequeueInputBuffer(TIMEOUT_US)
        if (index >= 0) {
          val buffer = encoder.getInputBuffer(index)!!.order(ByteOrder.nativeOrder())
          buffer.clear()
          for (i in 0 until filled) buffer.putShort(block[i])
          val pts = samples * 1_000_000 / RATE
          encoder.queueInputBuffer(index, 0, filled * 2, pts, if (last) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
          guard.progress()
          samples += filled
          filled = 0
          break
        }
        drainReady()
      }
      if (!last) drainReady()
    }

    private fun drainReady() {
      while (true) {
        guard.checkTime()
        // Nessuna attesa per blocco mentre il codec accetta input (quasi 10.000 blocchi per pezzo).
        when (drainOne(0L)) {
          Output.WAIT -> return
          Output.DATA -> guard.progress()
          Output.END -> error("fine AAC prima dell’ultimo campione")
        }
      }
    }

    private fun drainOne(waitUs: Long): Output {
      val index = encoder.dequeueOutputBuffer(info, waitUs)
      if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        track = muxer.addTrack(encoder.outputFormat)
        muxer.start()
        started = true
        return Output.DATA
      }
      if (index < 0) return Output.WAIT
      try {
        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
          check(started)
          muxer.writeSampleData(track, encoder.getOutputBuffer(index)!!, info)
        }
        return if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) Output.END else Output.DATA
      } finally {
        encoder.releaseOutputBuffer(index, false)
      }
    }
  }

  internal enum class Output { WAIT, DATA, END }

  /** Limite anche nello split sincrono. Un solo lettore consuma l'EOS. */
  internal class CodecDeadline(
    private val active: () -> Unit,
    private val now: () -> Long = { System.nanoTime() / 1_000_000L },
  ) {
    private val start = now()
    // La finestra di stallo decorre dal primo giro del decoder, dopo il seek.
    // Il limite complessivo include anche l'apertura (R38 ferma prepare a 120 s).
    private var last = Long.MIN_VALUE
    private var done = false
    fun progress() { last = now() }
    fun checkTime() {
      active()
      val t = now()
      if (last == Long.MIN_VALUE) last = t
      if (t - last >= 5_000 || t - start >= 110_000) throw IOException("tempo del codec esaurito")
    }

    fun finish(read: () -> Output) {
      val deadline = now() + 5_000
      while (!done) {
        checkTime()
        if (now() >= deadline) throw IOException("fine AAC assente")
        done = read() == Output.END
      }
    }
  }

  internal companion object {
    fun matchesContainer(header: ByteArray, mime: String): Boolean {
      val h = header.toString(Charsets.ISO_8859_1)
      val sync = header.size >= 2 && header[0] == (-1).toByte()
      return when (mime) {
        "audio/mp4", "audio/3gpp" -> h.startsWith("ftyp", 4)
        "audio/aac" -> sync && (header[1].toInt() and 0xf6) == 0xf0 || h.startsWith("ID3")
        "audio/mpeg" -> h.startsWith("ID3") || sync && (header[1].toInt() and 0xe0) == 0xe0 && (header[1].toInt() and 6) != 0
        "audio/ogg" -> h.startsWith("OggS")
        "audio/flac" -> h.startsWith("fLaC")
        "audio/wav" -> h.startsWith("RIFF") && h.startsWith("WAVE", 8)
        "audio/amr-wb" -> h.startsWith("#!AMR-WB")
        "audio/webm" -> h.startsWith("\u001a\u0045\u00df\u00a3")
        else -> false
      }
    }

    const val RATE = 16_000
    const val BIT_RATE = 48_000
    const val BLOCK = 1_024
    const val TIMEOUT_US = 10_000L
    const val FRAME_MILLIS = 20
    const val SILENCE_MILLIS = 300
    const val SILENCE_RMS = 330.0
  }
}
