package com.seekit.siz

import android.content.Context
import android.content.SharedPreferences
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/**
 * Selectable speech output: any voice the phone's TTS engine offers (Google
 * TTS ships several en-IN/en-US/hi-IN voices), plus rate and pitch. Stored in
 * the "siz" prefs and re-applied before every utterance, so a change in
 * Settings takes effect on the next reply without restarting the service.
 * Pure choice logic lives in [SizSettings]; this file is the Android glue.
 */
internal object VoiceOutput {

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("siz", Context.MODE_PRIVATE)

    /** Voices worth offering: installed, same language family first, de-duplicated by name. */
    fun availableVoices(tts: TextToSpeech): List<Voice> {
        val voices = runCatching { tts.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val language = Locale.getDefault().language
        return voices
            .filter { !it.isNetworkConnectionRequired || TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS in it.features }
            .distinctBy { it.name }
            .sortedWith(compareByDescending<Voice> { it.locale.language == language }
                .thenBy { it.locale.toLanguageTag() }.thenBy { it.name })
    }

    /** Human label for a voice, e.g. "English (India) · en-in-x-ene-local". */
    fun label(voice: Voice): String =
        "${voice.locale.getDisplayLanguage(Locale.ENGLISH)} (${voice.locale.getDisplayCountry(Locale.ENGLISH)}) · ${voice.name}"

    fun selectedVoiceName(prefs: SharedPreferences): String =
        prefs.getString(SizSettings.TTS_VOICE, "").orEmpty()

    /** Applies stored voice/rate/pitch. Safe before init completes (no-ops via runCatching). */
    fun apply(tts: TextToSpeech, prefs: SharedPreferences) {
        runCatching {
            val name = selectedVoiceName(prefs)
            if (name.isNotBlank()) {
                tts.voices?.firstOrNull { it.name == name }?.let { tts.voice = it }
            }
            tts.setSpeechRate(SizSettings.ttsRate(prefs.getInt(SizSettings.TTS_RATE, SizSettings.DEFAULT_TTS_RATE)))
            tts.setPitch(SizSettings.ttsPitch(prefs.getInt(SizSettings.TTS_PITCH, SizSettings.DEFAULT_TTS_PITCH)))
        }
    }

    fun speak(tts: TextToSpeech, prefs: SharedPreferences, text: String, utteranceId: String): Int {
        apply(tts, prefs)
        return tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }
}
