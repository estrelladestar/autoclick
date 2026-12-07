package com.estrella.juegosletras

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONArray
import java.util.Locale

/**
 * Juegos de Letras: muchos juegos de letras donde el niño elige con qué letras quiere jugar (assets/juegos.html).
 * Incluye «Leer en voz alta»: el móvil escucha al niño (reconocimiento de voz) y corrige.
 * Para escuchar NO pide permiso de micrófono: usa la ventana de voz de Google (RecognizerIntent).
 * Solo si el micrófono ya está permitido escucha dentro de la app, y solo si el móvil no tiene esa ventana pide el permiso.
 */
class MainActivity : Activity() {
    private lateinit var web: WebView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var pendingLang = "es-ES"
    private val listenCode = 78      // petición del permiso del micrófono (último recurso)
    private val voiceCode = 79       // ventana de voz de Google
    private var voiceOpen = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.let { t ->
                    val r = t.setLanguage(Locale("es", "ES"))
                    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) t.setLanguage(Locale("es"))
                    t.setSpeechRate(0.85f)
                    ttsReady = true
                }
            }
        }
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.setBackgroundColor(Color.TRANSPARENT)
        web.addJavascriptInterface(Bridge(), "JuegosLetras")
        val html = assets.open("juegos.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        web.loadDataWithBaseURL("https://juegosletras.local/", html, "text/html", "UTF-8", null)
        setContentView(web)
    }

    inner class Bridge {
        private val main = Handler(Looper.getMainLooper())
        private val prefs = getSharedPreferences("juegosletras", Context.MODE_PRIVATE)

        @JavascriptInterface fun load(): String = prefs.getString("state", "") ?: ""
        @JavascriptInterface fun save(json: String) { prefs.edit().putString("state", json).apply() }
        @JavascriptInterface fun speak(text: String, rate: Float) {
            main.post {
                if (ttsReady) {
                    tts?.setSpeechRate(rate.coerceIn(0.4f, 1.5f))
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "letras")
                }
            }
        }
        @JavascriptInterface fun stopSpeak() { main.post { tts?.stop() } }
        @JavascriptInterface fun canListen(): Boolean = SpeechRecognizer.isRecognitionAvailable(this@MainActivity) || voiceWindowAvailable()
        @JavascriptInterface fun listen(lang: String) { main.post { startListening(lang) } }
        @JavascriptInterface fun stopListen() { main.post { recognizer?.stopListening(); if (voiceOpen) finishActivity(voiceCode) } }
        @JavascriptInterface fun vibrate(ms: Int) {
            try {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(VibrationEffect.createOneShot(ms.toLong().coerceIn(10L, 500L), VibrationEffect.DEFAULT_AMPLITUDE))
            } catch (e: Exception) {
            }
        }
    }

    /* ---------- leer en voz alta: escuchar al niño ---------- */
    private fun heard(json: String) { web.evaluateJavascript("window.onHeard&&onHeard($json)", null) }

    /** ¿Hay en el móvil una ventana de voz (la de Google) que escuche sin pedir permiso a la app? */
    private fun voiceWindowAvailable(): Boolean =
        try { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(packageManager) != null } catch (e: Exception) { false }

    private fun startListening(lang: String) {
        pendingLang = lang
        tts?.stop()
        val conPermiso = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        // 1) Si el micrófono ya está permitido, escucha dentro de la propia app (más fluido)
        if (conPermiso && SpeechRecognizer.isRecognitionAvailable(this)) { listenInApp(); return }
        // 2) Si no, la ventana de voz de Google: esa NO pide ningún permiso a la app
        if (listenWithVoiceWindow()) return
        // 3) Último recurso (móvil sin esa ventana): pedir el permiso del micrófono
        if (!conPermiso && SpeechRecognizer.isRecognitionAvailable(this)) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), listenCode)
        } else heard("{\"error\":\"noservice\"}")
    }

    private fun listenWithVoiceWindow(): Boolean {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, pendingLang)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, pendingLang)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "¡Habla ahora!")
        // los niños leen despacio: esperar más antes de cortar
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        try {
            voiceOpen = true
            startActivityForResult(i, voiceCode)
        } catch (e: Exception) {
            voiceOpen = false
            return false
        }
        heard("{\"ready\":true}")
        return true
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != voiceCode) return
        voiceOpen = false
        val list = if (resultCode == Activity.RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) else null
        if (list != null && list.isNotEmpty()) heard("{\"text\":" + JSONArray(list).toString() + "}")
        else heard("{\"error\":\"7\"}")
    }

    /** Escucha dentro de la app (solo con el permiso del micrófono ya concedido). */
    private fun listenInApp() {
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { heard("{\"ready\":true}") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { heard("{\"error\":\"" + error + "\"}") }
            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf()
                heard("{\"text\":" + JSONArray(list).toString() + "}")
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, pendingLang)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, pendingLang)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        // los niños leen despacio: esperar más antes de cortar
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        r.startListening(i)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == listenCode) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startListening(pendingLang)
            else heard("{\"error\":\"permission\"}")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // El botón atrás del móvil vuelve a la pantalla anterior de la app; desde el menú, sale.
        web.evaluateJavascript("window.atras?atras():0") { r ->
            if (r != "1") runOnUiThread { super.onBackPressed() }
        }
    }

    override fun onPause() {
        super.onPause()
        tts?.stop()
        web.evaluateJavascript("window.pausarTodo&&pausarTodo()", null)
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.shutdown()
        web.destroy()
        super.onDestroy()
    }
}
