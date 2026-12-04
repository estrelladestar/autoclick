package com.estrella.giros

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar

/**
 * Recoge los enlaces de giros gratis de hoy y de los 3 días anteriores, los abre uno a uno
 * (Coin Master los canjea al abrirse) y al final abre el juego.
 */
class GirosService : Service() {
    private val ui = Handler(Looper.getMainLooper())
    private val ESPERA_MS = 7000L          // pausa entre enlaces para que el juego procese cada uno
    private val JUEGO = "com.moonactive.coinmaster"
    private val BASE = "https://rewards.coinmaster.com/rewards/rewards.html?c="

    // Enlaces conocidos del 1 al 3 de diciembre de 2026 por si no hay internet o la web cambia.
    private val respaldo = listOf(
        "pe_CHATByeTHoa_20261203", "pe_HELPDfWezc_20261203", "pe_WATSoiIsCf_20261203", "pe_FCBlYvXPZ_20261203",
        "pe_EMAILFkQUPd_20261202", "pe_FCBdxmvxu_20261203", "pe_CHATBoRHueV_20261202", "pe_WATSBTYIGh_20261202",
        "pe_FCBEpIygX_20261202", "pe_FCBQwUCEo_20261202", "pe_HELPkriWei_20261202", "pe_EMAILhzGCLZ_20261201",
        "pe_EMAILTSQpod_20261130", "pe_EMAILKxlJQP_20261130", "pe_FCBEyXwGF_20261201", "pe_WATSKpUBKL_20261201",
        "pe_CHATBBLwgGE_20261201", "pe_FCBYuIpvR_20261201", "pe_HELPdJMyfl_20261201"
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Estado.corriendo) return START_NOT_STICKY
        Estado.corriendo = true
        arrancarPrimerPlano("Buscando enlaces…")
        Thread { trabajar() }.start()
        return START_NOT_STICKY
    }

    private fun arrancarPrimerPlano(texto: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("giros", "Giros", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "giros")
            .setSmallIcon(android.R.drawable.star_on)
            .setContentTitle("Giros Coin Master")
            .setContentText(texto)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(1, n)
    }

    private fun decir(t: String) {
        Estado.texto = t
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(1, Notification.Builder(this, "giros").setSmallIcon(android.R.drawable.star_on)
            .setContentTitle("Giros Coin Master").setContentText(t).build())
    }

    private fun trabajar() {
        try {
            val prefs = getSharedPreferences("giros", MODE_PRIVATE)
            val hechos = prefs.getStringSet("hechos", emptySet())!!.toMutableSet()
            val codigos = LinkedHashSet<String>()
            codigos += buscarEnWeb()
            codigos += respaldo
            val pendientes = codigos.filter { it !in hechos && vigente(it) }
            if (pendientes.isEmpty()) {
                decir("No hay enlaces nuevos. Abriendo el juego…")
                Thread.sleep(1500)
            }
            pendientes.forEachIndexed { i, c ->
                decir("Canjeando ${i + 1} de ${pendientes.size}…")
                ui.post {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BASE + c)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {}
                }
                hechos += c
                prefs.edit().putStringSet("hechos", hechos).apply()
                Thread.sleep(ESPERA_MS)
            }
            ui.post {
                val j = packageManager.getLaunchIntentForPackage(JUEGO)
                if (j != null) {
                    j.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(j)
                    Estado.texto = "¡Hecho! Se han canjeado ${pendientes.size} enlaces."
                } else {
                    Estado.texto = "Canjeados ${pendientes.size} enlaces, pero no encuentro Coin Master instalado."
                }
            }
        } catch (e: Exception) {
            Estado.texto = "Algo falló: ${e.message}"
        } finally {
            Estado.corriendo = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** Un enlace vale 3 días: el sufijo _AAAAMMDD de su código dice cuándo se publicó. */
    private fun vigente(codigo: String): Boolean {
        val f = codigo.takeLast(8)
        if (f.length != 8 || !f.all { it.isDigit() }) return true
        val hoy = Calendar.getInstance()
        val c = Calendar.getInstance().apply {
            set(f.substring(0, 4).toInt(), f.substring(4, 6).toInt() - 1, f.substring(6, 8).toInt(), 0, 0, 0)
        }
        val dias = (hoy.timeInMillis - c.timeInMillis) / 86_400_000L
        return dias <= 3
    }

    /** Lee las páginas diarias de gamewave.fr de hoy y los 3 días anteriores. */
    private fun buscarEnWeb(): List<String> {
        val meses = listOf("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout",
            "septembre", "octobre", "novembre", "decembre")
        val salida = ArrayList<String>()
        val re = Regex("""[?&]c=(pe_[A-Za-z0-9_]+)""")
        for (atras in 0..3) {
            try {
                val d = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, -atras) }
                val dia = d.get(Calendar.DAY_OF_MONTH)
                val dTxt = if (dia == 1) "1er" else dia.toString()
                val url = "https://gamewave.fr/coin-master/tours-spins-gratuits-coin-master-" +
                    "$dTxt-${meses[d.get(Calendar.MONTH)]}-${d.get(Calendar.YEAR)}/"
                val con = URL(url).openConnection() as HttpURLConnection
                con.connectTimeout = 8000; con.readTimeout = 8000
                con.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
                if (con.responseCode == 200) {
                    val html = con.inputStream.bufferedReader().readText()
                    re.findAll(html).forEach { salida += it.groupValues[1] }
                }
                con.disconnect()
            } catch (_: Exception) {}
        }
        return salida.distinct()
    }
}
