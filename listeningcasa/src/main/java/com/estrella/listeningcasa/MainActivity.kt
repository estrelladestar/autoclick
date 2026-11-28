package com.estrella.listeningcasa

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.Locale

/** Muestra assets/index.html. La voz en inglés la pone el móvil a través de TextToSpeech. */
class MainActivity : Activity() {
    private var tts: TextToSpeech? = null
    @Volatile private var ttsListo = false

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { estado ->
            if (estado == TextToSpeech.SUCCESS) {
                tts?.language = Locale.UK
                ttsListo = true
            }
        }
        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webChromeClient = WebChromeClient()
        web.webViewClient = WebViewClient()
        web.addJavascriptInterface(Voz(), "AndroidTTS")
        val html = assets.open("index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        web.loadDataWithBaseURL("https://listening.local/", html, "text/html", "UTF-8", null)
        setContentView(web)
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
                tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "listening")
            }
        }
    }
}
