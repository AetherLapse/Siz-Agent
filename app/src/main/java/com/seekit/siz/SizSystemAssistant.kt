package com.seekit.siz

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

class SizInteractionService : VoiceInteractionService()

class SizInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = SizInteractionSession(this)
}

private class SizInteractionSession(private val appContext: Context) : VoiceInteractionSession(appContext) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        ContextCompat.startForegroundService(
            appContext,
            Intent(appContext, SizVoiceService::class.java).setAction(SizVoiceService.ACTION_SYSTEM_ASSIST),
        )
        finish()
    }
}

object PlatformSpeechRecognizer {
    fun externalService(context: Context): ComponentName? {
        val services = context.packageManager.queryIntentServices(
            Intent(RecognitionService.SERVICE_INTERFACE),
            0,
        ).mapNotNull { result ->
            result.serviceInfo?.takeIf { it.packageName != context.packageName }?.let {
                ComponentName(it.packageName, it.name)
            }
        }
        return services.minByOrNull { component ->
            when {
                component.packageName.contains("google", true) -> 0
                component.packageName.contains("vivo", true) -> 1
                component.packageName.contains("android", true) -> 2
                else -> 3
            }
        }
    }
}

/**
 * Required by Android's VoiceInteractionService registration contract. Siz's
 * own command listener explicitly targets the phone's external recognizer, so
 * selecting Siz as assistant cannot recursively bind speech recognition here.
 */
class SizRecognitionService : RecognitionService(), RecognitionListener {
    private val main = Handler(Looper.getMainLooper())
    private var callback: Callback? = null
    private var recognizer: SpeechRecognizer? = null

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        callback = listener
        main.post {
            val component = PlatformSpeechRecognizer.externalService(this)
            if (component == null) {
                callback?.error(SpeechRecognizer.ERROR_CLIENT)
                callback = null
                return@post
            }
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this, component).also {
                it.setRecognitionListener(this)
                it.startListening(recognizerIntent ?: Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH))
            }
        }
    }

    override fun onStopListening(listener: Callback?) {
        main.post { recognizer?.stopListening() }
    }

    override fun onCancel(listener: Callback?) {
        main.post {
            recognizer?.cancel()
            callback = null
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        callback = null
        super.onDestroy()
    }

    override fun onReadyForSpeech(params: Bundle?) { callback?.readyForSpeech(params) }
    override fun onBeginningOfSpeech() { callback?.beginningOfSpeech() }
    override fun onRmsChanged(rmsdB: Float) { callback?.rmsChanged(rmsdB) }
    override fun onBufferReceived(buffer: ByteArray?) { callback?.bufferReceived(buffer) }
    override fun onEndOfSpeech() { callback?.endOfSpeech() }
    override fun onError(error: Int) { callback?.error(error); callback = null }
    override fun onResults(results: Bundle?) { callback?.results(results); callback = null }
    override fun onPartialResults(partialResults: Bundle?) { callback?.partialResults(partialResults) }
    override fun onEvent(eventType: Int, params: Bundle?) { }
}
