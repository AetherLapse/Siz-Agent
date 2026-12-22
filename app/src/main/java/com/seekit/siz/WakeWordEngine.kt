package com.seekit.siz

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Always-on, offline wake-word detector. It reads raw PCM audio, so Android's
 * SpeechRecognizer (and its OEM start/stop tones) is never used while Siz sleeps.
 */
class WakeWordEngine(
    private val context: Context,
    private val onWake: () -> Unit,
    private val onError: (Throwable) -> Unit,
) {
    private val prefs = context.getSharedPreferences("siz", Context.MODE_PRIVATE)
    private val vocabulary by lazy {
        context.assets.open("kws/tokens.txt").bufferedReader().useLines { lines ->
            lines.map { it.substringBefore(' ') }.toSet()
        }
    }
    private fun phrase() = prefs.getString(WakePhrase.KEY, WakePhrase.DEFAULT) ?: WakePhrase.DEFAULT
    private fun streamFor(kws: KeywordSpotter, phrase: String): OnlineStream =
        if (phrase == WakePhrase.DEFAULT) kws.createStream()
        else runCatching {
            kws.createStream(WakePhrase.tokens(phrase, vocabulary) + " :2.0 #0.20 @CUSTOM")
        }.getOrElse { error ->
            // A phrase that cannot be segmented must not kill the worker:
            // fall back to the default keyword and surface the error.
            main.post { onError(error) }
            kws.createStream()
        }

    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var running = false
    @Volatile private var released = false
    private var worker: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var spotter: KeywordSpotter? = null

    fun start() = synchronized(lock) {
        if (released || running || worker != null) return@synchronized
        running = true
        worker = thread(name = "siz-wake-word", isDaemon = true) { detectLoop() }
    }

    fun stop() {
        val recorder = synchronized(lock) {
            running = false
            audioRecord
        }
        runCatching { recorder?.stop() }
        synchronized(lock) { worker }?.interrupt()
    }

    fun release() {
        synchronized(lock) { released = true }
        stop()
        synchronized(lock) {
            if (worker == null) {
                spotter?.release()
                spotter = null
            }
        }
    }

    @Suppress("MissingPermission")
    private fun detectLoop() {
        var stream: OnlineStream? = null
        var recorder: AudioRecord? = null
        var detected = false
        try {
            check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                "Microphone permission is required for wake detection"
            }

            val existingSpotter = synchronized(lock) { spotter }
            val createdSpotter = if (existingSpotter == null) {
                KeywordSpotter(
                    assetManager = context.assets,
                    config = KeywordSpotterConfig(
                        featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                        modelConfig = OnlineModelConfig(
                            transducer = OnlineTransducerModelConfig(
                                encoder = "$MODEL_DIR/encoder.int8.onnx",
                                decoder = "$MODEL_DIR/decoder.onnx",
                                joiner = "$MODEL_DIR/joiner.int8.onnx",
                            ),
                            tokens = "$MODEL_DIR/tokens.txt",
                            numThreads = 2,
                            modelType = "zipformer2",
                        ),
                        keywordsFile = "$MODEL_DIR/keywords.txt",
                        keywordsScore = 1.5f,
                        keywordsThreshold = 0.25f,
                        numTrailingBlanks = 1,
                    ),
                )
            } else {
                null
            }
            val kws = existingSpotter ?: createdSpotter!!
            synchronized(lock) {
                if (released) {
                    createdSpotter?.release()
                    return
                }
                if (spotter == null) spotter = kws
            }
            if (!running || released) return

            var activePhrase = phrase()
            stream = streamFor(kws, activePhrase)
            val minimum = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            check(minimum > 0) { "Could not determine microphone buffer size ($minimum)" }
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minimum * 2, SAMPLES_PER_READ * 2),
            )
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Could not initialize the wake-word microphone" }
            synchronized(lock) { audioRecord = recorder }
            if (!running || released) return

            recorder.startRecording()
            val pcm = ShortArray(SAMPLES_PER_READ)
            // Reused every 100ms read instead of allocating a FloatArray per
            // chunk for the whole time Siz sleeps. acceptWaveform copies
            // synchronously into the native feature extractor.
            val samples = FloatArray(SAMPLES_PER_READ)
            var readsSincePhraseCheck = PHRASE_CHECK_READS
            while (running && !released) {
                val count = recorder.read(pcm, 0, pcm.size)
                if (count <= 0) {
                    // Back off on device errors instead of busy-spinning.
                    if (running) runCatching { Thread.sleep(20) }
                    continue
                }
                // Prefs lookup 1x/s, not 10x/s: a phrase change taking up
                // to a second to apply is invisible next to saving it.
                if (++readsSincePhraseCheck >= PHRASE_CHECK_READS) {
                    readsSincePhraseCheck = 0
                    val requested = phrase()
                    if (requested != activePhrase) {
                        val replacement = streamFor(kws, requested)
                        stream?.release()
                        stream = replacement
                        activePhrase = requested
                    }
                }
                val active = checkNotNull(stream)
                for (i in 0 until count) samples[i] = pcm[i] / 32768.0f
                active.acceptWaveform(
                    if (count == samples.size) samples else samples.copyOf(count),
                    SAMPLE_RATE,
                )
                while (running && kws.isReady(active)) {
                    kws.decode(active)
                    val keyword = kws.getResult(active).keyword
                    if (keyword.isNotBlank()) {
                        running = false
                        detected = true
                        break
                    }
                }
            }
        } catch (error: Throwable) {
            if (running && !released) main.post { onError(error) }
        } finally {
            running = false
            stream?.release()
            runCatching { recorder?.stop() }
            recorder?.release()
            synchronized(lock) {
                if (audioRecord === recorder) audioRecord = null
                worker = null
                if (released) {
                    spotter?.release()
                    spotter = null
                }
            }
            // The microphone is fully released before Android STT is started.
            if (detected && !released) main.post { if (!released) onWake() }
        }
    }

    companion object {
        private const val MODEL_DIR = "kws"
        private const val SAMPLE_RATE = 16_000
        private const val SAMPLES_PER_READ = 1_600 // 100 ms
        private const val PHRASE_CHECK_READS = 10 // re-read wake phrase 1x/s
    }
}
