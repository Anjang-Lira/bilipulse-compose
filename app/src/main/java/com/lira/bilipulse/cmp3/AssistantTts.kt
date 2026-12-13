package com.lira.bilipulse.cmp3

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * 助理结果的系统 TTS 朗读。
 * 只负责把文本丢给系统引擎，不关心 UI；在 Activity 销毁时 shutdown。
 */
internal class AssistantTts(context: Context) {

    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val e = engine ?: return@TextToSpeech
                val r = e.setLanguage(Locale.SIMPLIFIED_CHINESE)
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    e.setLanguage(Locale.CHINA)
                }
                e.setSpeechRate(1.0f)
                e.setPitch(1.0f)
                e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) = Unit
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = Unit
                })
                ready = true
                pending?.let {
                    pending = null
                    speak(it)
                }
            }
        }
    }

    /** 按句切，逐句入队，长文本听起来像在说话而不是一口气念完。 */
    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (!ready) {
            pending = clean
            return
        }
        val e = engine ?: return
        e.stop()
        clean.split(Regex("(?<=[。！？；!?;\\n])"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEachIndexed { i, sentence ->
                e.speak(sentence, TextToSpeech.QUEUE_ADD, null, "bp-$i")
            }
    }

    fun stop() {
        pending = null
        engine?.stop()
    }

    fun shutdown() {
        pending = null
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
    }
}
