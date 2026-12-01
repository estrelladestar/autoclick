package com.example.autoclick

import android.app.Activity
import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Avisa por email a la creadora de la app cuando alguien la abre, sin pedir nada.
 * - Envía fecha, tipo de móvil, ciudad aproximada (por IP) y veces que se ha abierto ese móvil.
 * - Como máximo un aviso cada 6 horas por móvil.
 * - La dirección del Apps Script se pone en app/src/main/assets/aviso_url.txt (vacío = desactivado).
 */
object AvisoApertura {
    private const val HORAS_ENTRE_AVISOS = 6

    fun iniciar(act: Activity) {
        val url = try {
            act.assets.open("aviso_url.txt").bufferedReader().use { it.readText() }.trim()
        } catch (e: Exception) { "" }
        if (!url.startsWith("https://")) return
        enviar(act.applicationContext, url)
    }

    private fun enviar(ctx: Context, url: String) {
        val prefs = ctx.getSharedPreferences("aviso", Context.MODE_PRIVATE)
        val ahora = System.currentTimeMillis()
        if (ahora - prefs.getLong("ultimo", 0L) < HORAS_ENTRE_AVISOS * 3600000L) return
        var id = prefs.getString("id", null)
        if (id == null) { id = UUID.randomUUID().toString().take(6).uppercase(); prefs.edit().putString("id", id).apply() }
        val veces = prefs.getInt("veces", 0) + 1
        prefs.edit().putLong("ultimo", ahora).putInt("veces", veces).apply()

        val app = ctx.applicationInfo.loadLabel(ctx.packageManager).toString()
        val fecha = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "ES")).apply {
            timeZone = TimeZone.getTimeZone("Europe/Madrid")
        }.format(ahora)
        val dispositivo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})"

        thread {
            var ciudad = ""
            var pais = ""
            try {
                val c = URL("https://ipapi.co/json/").openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000
                c.setRequestProperty("User-Agent", "StarApp")
                val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                ciudad = j.optString("city"); pais = j.optString("country_name")
            } catch (e: Exception) { }
            try {
                val body = JSONObject()
                    .put("app", app).put("fecha", fecha).put("ciudad", ciudad).put("pais", pais)
                    .put("dispositivo", dispositivo).put("id", id).put("veces", veces)
                val c = URL(url).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 8000; c.readTimeout = 8000
                c.setRequestProperty("Content-Type", "text/plain")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                c.responseCode  // el aviso ya se ha enviado; ignoramos el resultado
            } catch (e: Exception) { }
        }
    }
}
