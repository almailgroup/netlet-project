package com.netlet.marketplace.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.core.Language

/**
 * Reading an assistant's answer aloud — the web's `useReadAloud`, the
 * iPhone's `AnswerReader` — by the phone's own speech engine, and **only with
 * a voice installed on the phone** (`isNetworkConnectionRequired` false): an
 * engine's network voices send the words away to be spoken, and an answer
 * about somebody's order has no business there. With no such voice for the
 * page's language the button is not drawn. One answer speaks at a time:
 * starting one stops any other, and closing the chat stops it ([stop]).
 */
class AnswerReader private constructor(private val context: Context) {
    /** The message being read, by its id. */
    var speaking by mutableStateOf<Int?>(null)
        private set
    /** The engine has started; until then nothing is offered. */
    var ready by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    /** The utterance now playing: a stopped one's end arrives later and must not take the next answer's Stop away. */
    private var current: String? = null
    private var engine: TextToSpeech? = null
    /** The voice found for each language, asked of the engine once: composition asks on every draw. */
    private val voices = mutableMapOf<String, Voice?>()

    init {
        engine = runCatching {
            TextToSpeech(context.applicationContext) { status ->
                main.post {
                    ready = status == TextToSpeech.SUCCESS
                    engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) = ended(utteranceId)
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) = ended(utteranceId)
                        override fun onStop(utteranceId: String?, interrupted: Boolean) = ended(utteranceId)
                    })
                }
            }
        }.getOrNull()
    }

    private fun ended(utterance: String?) {
        main.post {
            if (utterance != null && utterance == current) {
                current = null
                speaking = null
            }
        }
    }

    /** The phone's own voice for [language], or null. */
    private fun voiceFor(language: Language): Voice? {
        if (!ready) return null
        return voices.getOrPut(language.code) {
            runCatching {
                engine?.voices?.filter {
                    it.locale.language == language.code && !it.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                }?.maxByOrNull { it.quality }
            }.getOrNull()
        }
    }

    fun available(language: Language): Boolean = ready && voiceFor(language) != null

    /** Reads [text] as message [id], or stops it when it is the one reading. */
    fun toggle(id: Int, text: String, language: Language) {
        if (speaking == id) {
            stop()
            return
        }
        val words = text.trim()
        val voice = voiceFor(language) ?: return
        val tts = engine ?: return
        if (words.isEmpty()) return
        tts.voice = voice
        val utterance = "answer-$id-${System.nanoTime()}"
        current = utterance
        speaking = id
        tts.speak(words, TextToSpeech.QUEUE_FLUSH, null, utterance)
    }

    fun stop() {
        current = null
        speaking = null
        runCatching { engine?.stop() }
    }

    companion object {
        @Volatile private var shared: AnswerReader? = null

        /** One reader for the application; a new application (each test's) gets its own. */
        fun of(context: Context): AnswerReader {
            val app = context.applicationContext
            shared?.takeIf { it.context === app }?.let { return it }
            return synchronized(this) {
                shared?.takeIf { it.context === app } ?: AnswerReader(app).also { fresh ->
                    shared?.let { old -> runCatching { old.engine?.shutdown() } }
                    shared = fresh
                }
            }
        }
    }
}
