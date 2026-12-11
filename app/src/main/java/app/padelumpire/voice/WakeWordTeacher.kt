package app.padelumpire.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import app.padelumpire.engine.CommandParser

/**
 * "Teach my wake word": listens once and returns how this phone's recognizer writes what was said,
 * so those spellings can be saved as extra wake words. Main thread only.
 */
class WakeWordTeacher(private val ctx: Context) {
    private var rec: SpeechRecognizer? = null

    fun listen(languageTag: String, onDone: (spellings: List<String>, error: String?) -> Unit) {
        cancel()
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onDone(emptyList(), "no speech recognizer"); return }
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                cancel()
                onDone(spellings(alts), if (alts.isEmpty()) "nothing heard" else null)
            }
            override fun onError(error: Int) { cancel(); onDone(emptyList(), "nothing heard (error $error)") }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        })
    }

    fun cancel() {
        rec?.destroy()
        rec = null
    }

    companion object {
        /** Short readings only (the wake word is one or two words); already-known spellings are skipped. */
        fun spellings(alternatives: List<String>): List<String> = alternatives
            .map { CommandParser.normalize(it) }
            .filter { it.isNotBlank() && it.split(' ').size <= 2 && it !in CommandParser.DEFAULT_WAKE }
            .distinct()

        /** Adds [new] to the comma-separated list, without duplicates. */
        fun merge(existing: String, new: List<String>): String =
            (existing.split(',').map { it.trim() }.filter { it.isNotEmpty() } + new).distinct().joinToString(", ")
    }
}
