package com.estrella.superpoderes

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.WebView
import java.util.Locale

/** Juegos de assets/juego.html con voz. Todo se queda en el móvil. */
class MainActivity : Activity() {
    private lateinit var web: WebView
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            val t = tts
            if (status == TextToSpeech.SUCCESS && t != null) {
                t.setLanguage(Locale("es", "ES"))
                t.setSpeechRate(0.85f)
                ready = true
                pending?.let { speak(it) }
                pending = null
            }
        }
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.addJavascriptInterface(Bridge(), "App")
        web.loadUrl("file:///android_asset/juego.html")
        setContentView(web)
    }

    private fun speak(text: String) {
        if (!ready) { pending = text; return }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "voz")
    }

    inner class Bridge {
        private val prefs = getSharedPreferences("juego", Context.MODE_PRIVATE)
        @JavascriptInterface fun bricks(): Int = prefs.getInt("bricks", 0)
        @JavascriptInterface fun saveBricks(n: Int) { prefs.edit().putInt("bricks", n).apply() }
        @JavascriptInterface fun speak(text: String) { runOnUiThread { this@MainActivity.speak(text) } }
        @JavascriptInterface fun hush() { runOnUiThread { pending = null; tts?.stop() } }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("window.back()") { if (it != "true") finish() }
    }

    override fun onPause() { super.onPause(); tts?.stop() }
    override fun onDestroy() { tts?.shutdown(); web.destroy(); super.onDestroy() }
}
