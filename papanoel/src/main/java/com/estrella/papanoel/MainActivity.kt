package com.estrella.papanoel

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.JavascriptInterface
import android.webkit.WebView
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale

/** Hablar con Papá Noel y buzón de cartas (assets/noel.html). Todo se queda en el móvil. */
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
                t.setPitch(0.65f)      // voz grave
                t.setSpeechRate(0.92f)
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = js("talking(true)")
                    override fun onDone(id: String?) = js("talking(false)")
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) = js("talking(false)")
                })
                ready = true
                pending?.let { speak(it) }
                pending = null
            }
        }
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.addJavascriptInterface(Bridge(), "Noel")
        web.loadUrl("file:///android_asset/noel.html")
        setContentView(web)
    }

    private fun js(code: String) = runOnUiThread { web.evaluateJavascript("window.$code", null) }

    private fun speak(text: String) {
        if (!ready) { pending = text; return }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "noel")
    }

    inner class Bridge {
        private val prefs = getSharedPreferences("noel", Context.MODE_PRIVATE)
        @JavascriptInterface fun load(): String = prefs.getString("state", "") ?: ""
        @JavascriptInterface fun save(json: String) { prefs.edit().putString("state", json).apply() }
        @JavascriptInterface fun speak(text: String) { runOnUiThread { this@MainActivity.speak(text) } }
        @JavascriptInterface fun hush() { runOnUiThread { tts?.stop(); js("talking(false)") } }

        /** Abre el micrófono de Google para que el niño hable. */
        @JavascriptInterface fun listen() {
            runOnUiThread {
                tts?.stop()
                js("talking(false)")
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con Papá Noel")
                try { startActivityForResult(i, 5) } catch (e: Exception) { js("noMic()") }
            }
        }

        @JavascriptInterface fun photo(): String = prefs.getString("photo", "") ?: ""
        @JavascriptInterface fun removePhoto() { prefs.edit().remove("photo").apply() }
        /** Para los padres: elegir la foto de Papá Noel. Se queda solo en este móvil. */
        @JavascriptInterface fun pickPhoto() {
            runOnUiThread {
                val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                try { startActivityForResult(i, 6) } catch (e: Exception) { js("photoError()") }
            }
        }

        /** Para los padres: enviar la carta por WhatsApp, correo... */
        @JavascriptInterface fun share(text: String) {
            runOnUiThread {
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                startActivity(Intent.createChooser(i, "Enviar la carta"))
            }
        }
    }

    /** Reduce la foto y la guarda dentro de la app. */
    private fun savePhoto(uri: Uri) {
        try {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, size) }
            var n = 1
            while (maxOf(size.outWidth, size.outHeight) / n > 1400) n *= 2
            val small = BitmapFactory.Options().apply { inSampleSize = n }
            val bmp = contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, small) }
                ?: return js("photoError()")
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            val url = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            getSharedPreferences("noel", Context.MODE_PRIVATE).edit().putString("photo", url).apply()
            js("photoReady()")
        } catch (e: Exception) {
            js("photoError()")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 6) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) savePhoto(uri)
            return
        }
        if (requestCode != 5 || resultCode != RESULT_OK) return
        val said = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        js("heard(${JSONObject.quote(said)})")
    }

    override fun onPause() { super.onPause(); tts?.stop(); js("talking(false)") }
    override fun onDestroy() { tts?.shutdown(); web.destroy(); super.onDestroy() }
}
