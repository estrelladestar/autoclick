package com.estrella.listeningcasa

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.util.Locale

/** Muestra assets/index.html. La voz la pone el móvil (TextToSpeech) y el micrófono el reconocimiento de voz. */
class MainActivity : Activity() {
    private var tts: TextToSpeech? = null
    @Volatile private var ttsListo = false
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { estado ->
            if (estado == TextToSpeech.SUCCESS) {
                tts?.language = Locale.UK
                tts?.setSpeechRate(0.7f)
                ttsListo = true
            }
        }
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webChromeClient = WebChromeClient()
        web.webViewClient = WebViewClient()
        web.addJavascriptInterface(Voz(), "AndroidTTS")
        val html = assets.open("index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        web.loadDataWithBaseURL("https://listening.local/", html, "text/html", "UTF-8", null)
        setContentView(web)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CODIGO_VOZ) {
            val texto = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            val js = if (texto == null) "onVoz(null)" else "onVoz(" + JSONObject.quote(texto) + ")"
            web.post { web.evaluateJavascript(js, null) }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    inner class Voz {
        @JavascriptInterface
        fun speak(texto: String) {
            if (ttsListo) {
                tts?.setSpeechRate(0.7f)
                tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "listening")
            }
        }

        @JavascriptInterface
        fun speakRate(texto: String, velocidad: Double) {
            if (ttsListo) {
                tts?.setSpeechRate(velocidad.toFloat())
                tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "listening")
            }
        }

        @JavascriptInterface
        fun listen() {
            runOnUiThread {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Di la frase en inglés")
                }
                try {
                    startActivityForResult(intent, CODIGO_VOZ)
                } catch (e: Exception) {
                    web.evaluateJavascript("onVoz(null)", null)
                }
            }
        }
    }

    companion object {
        private const val CODIGO_VOZ = 91
    }
}
