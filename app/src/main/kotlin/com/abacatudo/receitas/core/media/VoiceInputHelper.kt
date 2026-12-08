package com.abacatudo.receitas.core.media

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent

/** Auxiliar para entrada por voz em pt-BR via reconhecedor nativo do Android. */
object VoiceInputHelper {

    fun isAvailable(context: Context): Boolean =
        buildPtBrSpeechIntent().resolveActivity(context.packageManager) != null

    fun buildPtBrSpeechIntent(prompt: String = "Fale o que você comeu"): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        }
}
