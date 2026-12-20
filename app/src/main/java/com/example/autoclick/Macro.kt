package com.example.autoclick

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

/**
 * Ejecuta el guion de la pantalla "Comentarios automáticos".
 *
 * Instrucciones (una por línea):
 *   esperar 5          espera 5 segundos
 *   tocar Texto        toca el botón o texto que diga así
 *   tocar 500,1200     toca esa posición de la pantalla
 *   escribir lista     escribe el siguiente comentario de la lista
 *   escribir azar      escribe un comentario de la lista elegido al azar
 *   escribir menciones     escribe @amigos al azar de tu cuadro de menciones (cuántos: el selector 1 a 5)
 *   escribir menciones 3   igual, pero con 3 menciones (de 1 a 5)
 *   escribir copiados menciones 2   un comentario copiado al azar + 2 menciones (de 1 a 5)
 *   enlace 2           abre el enlace 2 de la app (sin número: abre el siguiente enlace guardado)
 *   imagen 1           busca en pantalla la imagen 1 de la lista de pasos y la pulsa
 *   escribir Hola      escribe ese texto fijo
 *   repetir 10         repite todo el guion 10 veces
 *   # nota             se ignora
 * Al final de cualquier línea, "| 30" añade 30 segundos de espera, y "| 30-60" añade un tiempo
 * al azar entre 30 y 60 segundos (también vale "esperar 5-10").
 * Si sale un aviso de bloqueo de Instagram, suena, cierra el aviso y cambia de cuenta (se para si pasa en 3 cuentas seguidas).
 *
 * Límite: al menos 10 segundos entre un comentario y el siguiente.
 */
object Macro {
    @Volatile
    var running = false

    private val main = Handler(Looper.getMainLooper())
    private var token = 0
    private var svc: ClickService? = null
    /** El guion en marcha (para el botón ⏭ del botón flotante). */
    private var runner: Runner? = null

    /** Botón ⏭: se salta el paso en el que va y sigue con el siguiente. */
    fun skip() {
        val r = runner
        if (!running || r == null) return
        main.post { r.skipStep() }
    }

    private const val MIN_GAP_MS = 10_000L
    private const val MAX_TRIES = 25
    private const val INSTAGRAM = "com.instagram.android"
    private const val NEXT_ACCOUNT = "\u0001siguiente"
    /** Textos que solo salen en la lista de cuentas de Instagram (para saber que está abierta). */
    private val LIST_MARKS = listOf("usar otro perfil", "crear cuenta nueva", "añadir cuenta", "agregar cuenta",
        "centro de cuentas", "cambiar de cuenta", "iniciar sesión en una cuenta existente",
        "use another profile", "create new account", "add account", "add instagram account", "accounts center",
        "switch account", "log into an existing account")

    class Cmd(val op: String, val arg: String, val extraMs: Long, val extraMaxMs: Long = extraMs, val label: String = "") {
        /** Espera extra de la línea; si es un rango («30-60»), un valor al azar dentro del rango. */
        fun extra(): Long =
            if (extraMaxMs > extraMs) extraMs + (Math.random() * (extraMaxMs - extraMs)).toLong() else extraMs
    }

    /** «30» → (30000, 30000); «30-60» → (30000, 60000). Devuelve milisegundos. */
    fun parseSecs(text: String): Pair<Long, Long> {
        val t = text.trim().replace(',', '.').replace('–', '-')
        val parts = t.split("-").map { it.trim() }
        val a = parts.getOrNull(0)?.toDoubleOrNull() ?: 0.0
        val b = if (parts.size > 1) (parts[1].toDoubleOrNull() ?: a) else a
        val lo = (minOf(a, b) * 1000).toLong()
        val hi = (maxOf(a, b) * 1000).toLong()
        return Pair(lo, hi)
    }

    // ---------- Informe de lo que va haciendo el guion (para poder encontrar fallos) ----------
    private val traceLines = ArrayDeque<String>()
    private var traceCtx: Context? = null

    /** Apunta una línea en el informe del guion (se guardan las últimas 400). */
    fun trace(msg: String) {
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        synchronized(traceLines) {
            traceLines.addLast("$t $msg")
            while (traceLines.size > 400) traceLines.removeFirst()
        }
    }

    /**
     * Apunta al momento (en disco) cuándo arranca, se para o carga algo el servicio de accesibilidad.
     * Así, si la app se cierra de golpe (por ejemplo al cargar una librería), se sabe qué estaba haciendo.
     */
    fun mark(ctx: Context, msg: String) {
        trace(msg)
        try {
            val p = ctx.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE)
            val t = java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            val old = (p.getString("servicio_eventos", "") ?: "").lines().filter { it.isNotBlank() }
            p.edit().putString("servicio_eventos", (old + "$t $msg").takeLast(15).joinToString("\n")).commit()
        } catch (e: Exception) {
        }
    }

    /** Los últimos arranques y paradas del servicio (lo que apuntó mark). */
    fun marks(ctx: Context): String =
        ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE).getString("servicio_eventos", "") ?: ""

    /** Lo importante del informe (fallo de la app y arranques del servicio), que va siempre arriba. */
    fun reportHead(ctx: Context): String {
        val p = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
        val crash = p.getString("ultimo_fallo", "") ?: ""
        val ev = marks(ctx)
        val sb = StringBuilder()
        if (crash.isNotEmpty()) sb.append("⚠ ÚLTIMO FALLO DE LA APP:\n").append(crash).append("\n\n")
        sb.append("SERVICIO (arranques y paradas):\n")
            .append(if (ev.isBlank()) "nunca ha arrancado en este móvil" else ev).append("\n\n")
        return sb.toString()
    }

    /** El informe del último guion (o del que está en marcha), para copiarlo y enviarlo. */
    fun traceText(ctx: Context): String {
        val p = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
        val live = synchronized(traceLines) { traceLines.joinToString("\n") }
        val body = if (live.isNotEmpty()) live else (p.getString("informe", "") ?: "")
        return reportHead(ctx) + body
    }

    /** Guarda el motivo si la app (o su servicio) se cierra por un fallo, para verlo en el informe. */
    fun installCrashLogger(ctx: Context) {
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        if (prev is CrashLogger) return
        Thread.setDefaultUncaughtExceptionHandler(CrashLogger(app, prev))
    }

    private class CrashLogger(val app: Context, val prev: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            try {
                val sw = java.io.StringWriter()
                e.printStackTrace(java.io.PrintWriter(sw))
                val when_ = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())
                val ver = try { app.packageManager.getPackageInfo(app.packageName, 0).versionName } catch (x: Exception) { "?" }
                app.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit()
                    .putString("ultimo_fallo", "$when_ (versión $ver)\n" + sw.toString().take(3000)).commit()
            } catch (x: Throwable) {
            }
            prev?.uncaughtException(t, e)
        }
    }

    private fun saveTrace() {
        val c = traceCtx ?: return
        val txt = synchronized(traceLines) { traceLines.joinToString("\n") }
        c.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit().putString("informe", txt).apply()
    }

    private val BLOCK_TEXTS = listOf(
        "Acción bloqueada", "Action Blocked", "Limitamos la frecuencia",
        "We limit how often", "Inténtalo de nuevo más tarde", "Try again later",
        "Hemos restringido", "restringir determinadas", "We restrict certain", "restricted certain activity",
        "Tu cuenta tiene restricciones", "Your account has been restricted",
        "Algo salió mal", "Something went wrong", "Ha ocurrido un error", "Se ha producido un error",
        "Ha ocurrido un problema", "Se ha alcanzado el límite", "You've reached the limit",
        "No puedes realizar esta acción", "You can't do this right now", "Esta acción no está disponible",
        "This action isn't available", "Demasiadas solicitudes", "Too many requests"
    )

    /** Avisos (en rojo) de Instagram cuando un comentario no se publica. En minúsculas. */
    private val NOT_POSTED_TEXTS = listOf(
        "no se ha podido publicar", "no se pudo publicar", "no se ha publicado", "no se publicó",
        "toca para reintentar", "no se puede comentar", "no se le puede", "no puedes comentar",
        "no se puede mencionar", "no puedes mencionar", "no permite", "no se ha podido compartir",
        "couldn't post", "could not post", "tap to retry", "can't comment", "can't be mentioned",
        "can't mention", "doesn't allow", "does not allow", "not posted"
    )
    /** De esos, los que dicen que es por una persona mencionada. */
    private val MENTION_ERROR_HINTS = listOf("mencion", "mention", "no permite", "no se le puede", "allow")

    fun start(service: ClickService, script: String, comments: List<String>) {
        if (running) {
            toast(service, "Ya hay un guion en marcha")
            return
        }
        // En las Sencilla, la pantalla no se apaga mientras funciona
        if (BuildConfig.FLAVOR.startsWith("sencilla")) {
            service.mantenerPantalla(true)
            // Se apunta el guion para poder reanudarlo solo si la app o el móvil se cierran
            service.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit()
                .putString("reanudar_script", script).putBoolean("reanudar_on", true).putLong("reanudar_latido", System.currentTimeMillis()).apply()
        }
        val cmds = ArrayList<Cmd>()
        var repeats = 1
        var dailyLimit = 0
        val accounts = ArrayList<String>()
        for (raw in script.lines()) {
            var line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            var extra = 0L
            var extraMax = 0L
            val bar = line.lastIndexOf('|')
            if (bar >= 0) {
                val r = parseSecs(line.substring(bar + 1))
                extra = r.first
                extraMax = r.second
                line = line.substring(0, bar).trim()
            }
            val sp = line.indexOf(' ')
            val op = (if (sp < 0) line else line.substring(0, sp)).lowercase()
            val arg = if (sp < 0) "" else line.substring(sp + 1).trim()
            when (op) {
                "repetir" -> repeats = (arg.toIntOrNull() ?: 1).coerceIn(1, 1000)
                "limite", "límite" -> dailyLimit = arg.filter { it.isDigit() }.toIntOrNull() ?: 0
                "descanso" -> {
                    // «descanso 10-20» = pausa al azar entre 10 y 20 minutos (sin número: 10-20)
                    val r = parseSecs(if (arg.isEmpty()) "10-20" else arg)
                    cmds.add(Cmd("esperar", "${r.first / 1000.0}-${r.second / 1000.0}", 0L, 0L, "descanso"))
                }
                "hora" -> {
                    if (!Regex("\\d{1,2}[:.]\\d{2}").matches(arg)) {
                        toast(service, "Pon la hora así: «hora 21:30»")
                        return
                    }
                    cmds.add(Cmd("hora", arg.replace('.', ':'), 0L, 0L))
                }
                "esperar", "tocar", "escribir", "campo", "enlace", "imagen", "mantener", "mirar", "inicio", "historias", "megusta", "seguir", "historia", "comprobar", "guardar", "repost" -> cmds.add(Cmd(op, arg, extra, extraMax))
                "me" -> if (arg.lowercase().replace(" ", "") == "gusta") cmds.add(Cmd("megusta", "", extra, extraMax))
                "like" -> cmds.add(Cmd("megusta", "", extra, extraMax))
                "atras", "atrás" -> cmds.add(Cmd("atras", arg, extra, extraMax))
                "clic", "click", "pulsar" -> cmds.add(Cmd("tocar", arg, extra, extraMax))
                "cuenta" -> {
                    // «cuenta nombre»: cierra teclado y comentarios, abre la lista de cuentas
                    // (pulsación larga en el perfil, abajo a la derecha) y pulsa esa cuenta
                    if (arg.isEmpty()) {
                        toast(service, "Pon el nombre de la cuenta: por ejemplo «cuenta del_mar190»")
                        return
                    }
                    if (arg.lowercase() == "doble") {
                        // «cuenta doble»: doble toque en la foto de perfil de abajo a la derecha.
                        // Ojo: Instagram así solo salta entre las dos últimas cuentas usadas.
                        cmds.add(Cmd("irperfil", "", 800L))
                        cmds.add(Cmd("dobleperfil", "", maxOf(extra, 4000L), maxOf(extraMax, 4000L)))
                        continue
                    }
                    cmds.add(Cmd("irperfil", "", 800L))
                    cmds.add(Cmd("abrirlista", "", 0L))
                    val name = if (arg.lowercase() == "siguiente") NEXT_ACCOUNT else arg.removePrefix("@")
                    cmds.add(Cmd("tocarcuenta", name, maxOf(extra, 5000L), maxOf(extraMax, 5000L)))
                }
                "cuentas" -> {
                    // «cuentas a b c»: las cuentas por las que va pasando «cuenta siguiente», en orden
                    accounts.clear()
                    accounts.addAll(arg.split(Regex("[\\s,;]+")).map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() })
                }
                else -> {
                    toast(service, "No entiendo esta línea: $raw")
                    return
                }
            }
        }
        if (cmds.any { it.arg == NEXT_ACCOUNT } && accounts.size == 1) {
            toast(service, "En «cuentas» pon al menos 2 cuentas, o quita esa línea para que use todas las de Instagram")
            return
        }
        if (cmds.isEmpty()) {
            toast(service, "El guion está vacío")
            return
        }
        svc = service
        traceCtx = service.applicationContext
        synchronized(traceLines) { traceLines.clear() }
        trace("INICIO: ${cmds.size} pasos, repetir $repeats, cuentas=${if (accounts.isEmpty()) "todas las de Instagram" else accounts.joinToString(",")}, límite=$dailyLimit")
        val ver = try { service.packageManager.getPackageInfo(service.packageName, 0).versionName } catch (e: Exception) { "?" }
        trace("Star App versión $ver · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} · pantalla ${service.screenSize().first}x${service.screenSize().second}")
        running = true
        token++
        service.showOverlay()
        service.setOverlayText("■")
        toast(service, "Guion iniciado. Toca ■ en el botón flotante para parar.")
        val r = Runner(service, cmds, repeats, comments, token, accounts.toList(), dailyLimit)
        runner = r
        if (BuildConfig.FLAVOR.startsWith("sencilla")) {
            // Si se paró con el botón flotante hace poco y es el mismo guion, sigue donde iba
            val pp = service.getSharedPreferences("cfg", Context.MODE_PRIVATE)
            if (pp.getLong("pausa_hora", 0L) > 0L) {
                if (System.currentTimeMillis() - pp.getLong("pausa_hora", 0L) < 6 * 3600_000L && pp.getInt("pausa_script", 0) == script.hashCode()) {
                    r.restaurar(pp.getInt("pausa_vuelta", 0), pp.getInt("pausa_paso", 0), pp.getString("pausa_cuenta", "")?.ifEmpty { null })
                    toast(service, "▶ Sigo donde lo dejé (vuelta ${pp.getInt("pausa_vuelta", 0) + 1})")
                }
                pp.edit().remove("pausa_hora").apply()
            }
        }
        val myToken = token
        val dog = object : Runnable {
            override fun run() {
                if (!running || token != myToken) return
                r.watchdog()
                main.postDelayed(this, 15_000L)
            }
        }
        main.postDelayed(dog, 15_000L)
        r.step()
    }

    fun stop() {
        // Al parar con el botón flotante se apunta dónde iba (vuelta, publicación y cuenta) para seguir igual al dar a play
        val r = runner
        val sv = svc
        if (BuildConfig.FLAVOR.startsWith("sencilla") && r != null && sv != null) {
            val (vuelta, paso, cuenta) = r.estadoPausa()
            sv.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit()
                .putInt("pausa_vuelta", vuelta).putInt("pausa_paso", paso).putString("pausa_cuenta", cuenta ?: "")
                .putLong("pausa_hora", System.currentTimeMillis())
                .putInt("pausa_script", (sv.getSharedPreferences("cfg", Context.MODE_PRIVATE).getString("reanudar_script", "") ?: "").hashCode()).apply()
        }
        finish("Guion detenido", false)
    }

    /** Al arrancar el servicio: si el guion estaba en marcha y se cortó (app cerrada, móvil reiniciado), lo reanuda. */
    fun intentarReanudar(service: ClickService) {
        if (!BuildConfig.FLAVOR.startsWith("sencilla") || running) return
        val p = service.getSharedPreferences("cfg", Context.MODE_PRIVATE)
        if (!p.getBoolean("reanudar_on", false) || !p.getBoolean("s_reanudar", true)) return
        if (System.currentTimeMillis() - p.getLong("reanudar_latido", 0L) > 30 * 60_000L) return
        val script = p.getString("reanudar_script", "") ?: ""
        if (script.isBlank()) return
        toast(service, "🔄 El guion se cortó: lo reanudo en 15 segundos")
        main.postDelayed({
            if (!running && ClickService.instance != null) start(service, script, emptyList())
        }, 15_000L)
    }

    private fun finish(msg: String, alert: Boolean = true) {
        if (!running) return
        trace("FIN: $msg")
        saveTrace()
        if (msg != "Guion detenido") svc?.getSharedPreferences("cfg", Context.MODE_PRIVATE)?.edit()?.remove("pausa_hora")?.apply()
        svc?.getSharedPreferences("cfg", Context.MODE_PRIVATE)?.edit()?.putBoolean("reanudar_on", false)?.apply()
        running = false
        runner = null
        token++
        main.removeCallbacksAndMessages(null)
        val s = svc
        if (s != null) {
            s.esconderTeclado(false) // al parar, el teclado vuelve a salir como siempre
            s.mantenerPantalla(false)
            s.setOverlayText("▶")
            toast(s, msg)
            if (alert) buzz(s)
        }
    }

    /** Vibra tres veces para avisar de que el guion se ha parado solo. */
    private fun buzz(s: ClickService) {
        try {
            val v = s.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
            v.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 400), -1))
        } catch (e: Exception) {
        }
    }

    private fun today(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    /** Registro: {"2026-11-10": {"cory_gm0": 12, ...}, ...} (se guardan los últimos 30 días). */
    fun loadLog(ctx: android.content.Context): org.json.JSONObject = try {
        org.json.JSONObject(ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("registro", "{}") ?: "{}")
    } catch (e: Exception) {
        org.json.JSONObject()
    }

    fun todayCount(ctx: android.content.Context, account: String): Int =
        loadLog(ctx).optJSONObject(today())?.optInt(account.lowercase(), 0) ?: 0

    fun addCount(ctx: android.content.Context, account: String) {
        val log = loadLog(ctx)
        val d = today()
        val day = log.optJSONObject(d) ?: org.json.JSONObject().also { log.put(d, it) }
        val k = account.lowercase()
        day.put(k, day.optInt(k, 0) + 1)
        val days = log.keys().asSequence().toList().sorted()
        if (days.size > 30) days.take(days.size - 30).forEach { log.remove(it) }
        ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).edit().putString("registro", log.toString()).apply()
    }

    /** Comentarios escritos en cada publicación: {"código": {"total": 30, "dias": {...}, "cuentas": {...}}}. No se borra con los días. */
    fun loadPubs(ctx: android.content.Context): org.json.JSONObject = try {
        org.json.JSONObject(ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("registro_publicaciones", "{}") ?: "{}")
    } catch (e: Exception) {
        org.json.JSONObject()
    }

    /** La misma publicación cuenta junta aunque el enlace lleve cosas distintas detrás. */
    private fun clavePub(url: String): String =
        ReglasGuion.idPublicacion(url) ?: url.trim().substringAfter("://").trimEnd('/')

    fun pubTotal(ctx: android.content.Context, url: String): Int =
        if (url.isBlank()) 0 else loadPubs(ctx).optJSONObject(clavePub(url))?.optInt("total", 0) ?: 0

    /** Suma las menciones de un comentario a la publicación (en total y por cuenta). */
    fun addPubMentions(ctx: android.content.Context, url: String, account: String?, n: Int) {
        if (url.isBlank() || n <= 0) return
        val log = loadPubs(ctx)
        val pub = log.optJSONObject(clavePub(url)) ?: org.json.JSONObject().also { log.put(clavePub(url), it) }
        pub.put("url", url)
        pub.put("menciones", pub.optInt("menciones", 0) + n)
        val cm = pub.optJSONObject("cuentasMen") ?: org.json.JSONObject().also { pub.put("cuentasMen", it) }
        val c = account?.lowercase() ?: "(sin saber la cuenta)"
        cm.put(c, cm.optInt(c, 0) + n)
        ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).edit().putString("registro_publicaciones", log.toString()).apply()
    }

    fun addPubCount(ctx: android.content.Context, url: String, account: String?) {
        if (url.isBlank()) return
        val log = loadPubs(ctx)
        val k = clavePub(url)
        val pub = log.optJSONObject(k) ?: org.json.JSONObject().also { log.put(k, it) }
        pub.put("url", url)
        pub.put("total", pub.optInt("total", 0) + 1)
        val dias = pub.optJSONObject("dias") ?: org.json.JSONObject().also { pub.put("dias", it) }
        dias.put(today(), dias.optInt(today(), 0) + 1)
        val cuentas = pub.optJSONObject("cuentas") ?: org.json.JSONObject().also { pub.put("cuentas", it) }
        val c = account?.lowercase() ?: "(sin saber la cuenta)"
        cuentas.put(c, cuentas.optInt(c, 0) + 1)
        ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).edit().putString("registro_publicaciones", log.toString()).apply()
    }

    /** Quita uno: el comentario se escribió pero no se pudo publicar. */
    fun removePubCount(ctx: android.content.Context, url: String, account: String?, menciones: Int = 0) {
        val log = loadPubs(ctx)
        val pub = log.optJSONObject(clavePub(url)) ?: return
        if (menciones > 0) {
            pub.put("menciones", maxOf(0, pub.optInt("menciones", 0) - menciones))
            val cm = pub.optJSONObject("cuentasMen")
            val k = account?.lowercase() ?: "(sin saber la cuenta)"
            if (cm != null) cm.put(k, maxOf(0, cm.optInt(k, 0) - menciones))
        }
        fun menos(o: org.json.JSONObject?, k: String) {
            if (o != null && o.optInt(k, 0) > 0) o.put(k, o.optInt(k) - 1)
        }
        menos(pub, "total")
        menos(pub.optJSONObject("dias"), today())
        menos(pub.optJSONObject("cuentas"), account?.lowercase() ?: "(sin saber la cuenta)")
        ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).edit().putString("registro_publicaciones", log.toString()).apply()
    }

    fun todayKey(): String = today()

    private var mencionesDeFabricaPuestas = false

    /**
     * Menciones fijas que van dentro de la app (assets/menciones_fijas.txt): así salen en cualquier móvil.
     * Se suman a las tuyas (las que añadas tú se quedan) y, si falta alguna de las fijas, se vuelve a poner.
     */
    fun ponerMencionesDeFabrica(ctx: android.content.Context) {
        if (mencionesDeFabricaPuestas) return
        mencionesDeFabricaPuestas = true
        val fabrica = try {
            ctx.assets.open("menciones_fijas.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
                .lines().map { it.trim() }.filter { it.isNotEmpty() }
        } catch (e: Exception) { emptyList() }
        if (fabrica.isEmpty()) return
        val p = ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
        fun unir(actual: String): String {
            val mias = actual.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val ya = mias.map { it.lowercase().removePrefix("@") }.toHashSet()
            val faltan = fabrica.filter { ya.add(it.lowercase().removePrefix("@")) }
            return (mias + faltan).joinToString("\n")
        }
        val ed = p.edit()
        for (k in listOf("menciones_fijas", "friends", "s_menciones")) {
            val a = p.getString(k, "") ?: ""
            val u = unir(a)
            if (u != a.trim()) ed.putString(k, u)
        }
        ed.putBoolean("menciones_fijas_on", true)
        ed.apply()
    }

    /** Las frases fijas «Trono + bolso» del Etiquetador (las mismas que salen en su cuadro de palabras). */
    /** Tus menciones: las fijas (si están activadas y guardadas) o, si no, las del cuadro «TUS MENCIONES». */
    fun misMenciones(ctx: android.content.Context): String {
        ponerMencionesDeFabrica(ctx)
        val p = ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
        val fijas = p.getString("menciones_fijas", "") ?: ""
        return if (p.getBoolean("menciones_fijas_on", true) && fijas.isNotBlank()) fijas else (p.getString("friends", "") ?: "")
    }

    fun fixedPhrases(ctx: android.content.Context): List<String> = try {
        val html = ctx.assets.open("etiquetador.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val m = Regex("var PALABRAS_GUARDADAS=(\".*?\");\\n").find(html)
            ?: Regex("var PALABRAS_GUARDADAS=(\"[^\\n]*\");").find(html)
        if (m == null) emptyList()
        else org.json.JSONArray("[" + m.groupValues[1] + "]").getString(0).lines().map { it.trim() }.filter { it.isNotEmpty() }
    } catch (e: Exception) { emptyList() }

    /** Lista fija de frases «Chris Botti» (402), en assets/frases_chrisbotti.txt. */
    fun chrisBottiPhrases(ctx: android.content.Context): List<String> = try {
        ctx.assets.open("frases_chrisbotti.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
    } catch (e: Exception) { emptyList() }

    /** Lista fija «Chris Botti 1000» (100 me gusta, 100 me encanta, 59 me flipa y más), en assets/frases_chrisbotti_1000.txt. */
    fun chrisBotti1000Phrases(ctx: android.content.Context): List<String> = try {
        ctx.assets.open("frases_chrisbotti_1000.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
    } catch (e: Exception) { emptyList() }

    /** Lista fija «Celebro» (1980 frases de celebración, Navidad y año nuevo), en assets/frases_celebro.txt. */
    fun celebroPhrases(ctx: android.content.Context): List<String> = try {
        ctx.assets.open("frases_celebro.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
    } catch (e: Exception) { emptyList() }

    /** Lista fija «Hotpoint» (2000 frases sobre qué prenda o textil se lava más en fiestas), en assets/frases_hotpoint.txt. */
    fun hotpointPhrases(ctx: android.content.Context): List<String> = try {
        ctx.assets.open("frases_hotpoint.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
    } catch (e: Exception) { emptyList() }

    /** Menciones hechas: {"2026-11-11": {"cuentas": {"cory_gm0": 10}, "personas": {"@ana": 3}}} (últimos 30 días). */
    fun loadMentions(ctx: android.content.Context): org.json.JSONObject = try {
        org.json.JSONObject(ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("registro_menciones", "{}") ?: "{}")
    } catch (e: Exception) {
        org.json.JSONObject()
    }

    fun addMentions(ctx: android.content.Context, account: String?, handles: List<String>, extraForAccount: Int = 0) {
        if (handles.isEmpty() && extraForAccount == 0) return
        val log = loadMentions(ctx)
        val d = today()
        val day = log.optJSONObject(d) ?: org.json.JSONObject().also { log.put(d, it) }
        val accts = day.optJSONObject("cuentas") ?: org.json.JSONObject().also { day.put("cuentas", it) }
        val people = day.optJSONObject("personas") ?: org.json.JSONObject().also { day.put("personas", it) }
        if (account != null) {
            val k = account.lowercase()
            accts.put(k, accts.optInt(k, 0) + handles.size + extraForAccount)
        } else {
            accts.put("(sin saber la cuenta)", accts.optInt("(sin saber la cuenta)", 0) + handles.size)
        }
        for (h in handles) {
            val k = h.lowercase()
            people.put(k, people.optInt(k, 0) + 1)
        }
        val days = log.keys().asSequence().toList().sorted()
        if (days.size > 30) days.take(days.size - 30).forEach { log.remove(it) }
        ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).edit().putString("registro_menciones", log.toString()).apply()
    }

    private fun toast(s: ClickService, m: String) {
        Toast.makeText(s, m, Toast.LENGTH_LONG).show()
    }

    class Runner(
        private val s: ClickService,
        private val cmds: List<Cmd>,
        private val repeats: Int,
        private val comments: List<String>,
        private val id: Int,
        private val accounts: List<String> = emptyList(),
        private val dailyLimit: Int = 0
    ) {
        /** Cuenta con la que se está comentando ahora (null = aún no se sabe, en modo «todas las cuentas»). */
        private var current: String? = accounts.firstOrNull()

        /** Dónde va: vuelta, paso donde empieza la publicación actual y cuenta (para seguir tras parar con ■). */
        fun estadoPausa(): Triple<Int, Int, String?> =
            Triple(loop, (i.coerceAtMost(cmds.size - 1) downTo 0).firstOrNull { cmds[it].op == "enlace" } ?: 0, current)

        fun restaurar(vuelta: Int, paso: Int, cuenta: String?) {
            loop = vuelta.coerceAtLeast(0)
            i = paso.coerceIn(0, maxOf(cmds.size - 1, 0))
            if (cuenta != null) current = cuenta
        }
        /** Comentarios hechos antes de saber el nombre de la cuenta actual. */
        private var pending = 0
        /** Cuentas ya usadas en esta ronda (modo «todas las cuentas de Instagram»). */
        private val visited = LinkedHashSet<String>()
        private var scrolls = 0
        /** Veces seguidas que se ha saltado una cuenta por el límite diario. */
        private var skipsInARow = 0
        /** Menciones escritas en este guion (todas las cuentas). */
        private var mentionsRun = 0
        private var i = 0
        private var loop = 0
        private var tries = 0
        /** Para «mirar»: los deslizamientos que quedan por hacer (true = bajar por los comentarios). */
        private var swipes: ArrayDeque<Boolean>? = null
        /** Para «inicio»: 0 = empezar, 1 = volviendo a la pantalla principal, 2 = mirando publicaciones. */
        private var feedPhase = 0
        /** Para esperas largas: cuándo acaba (0 = no hay espera en marcha). */
        private var waitEnd = 0L
        /** Para «abrirlista»: en qué parte va (0 = mantener pulsado, 2 = por el perfil, …). */
        private var listPhase = 0
        /** Veces que se ha vuelto a intentar abrir la lista de cuentas desde el paso de pulsar la cuenta. */
        private var reopens = 0
        /** Veces que se ha esperado un poco más a que se abra la lista de cuentas. */
        private var listWaits = 0
        /** Para «historias»: en qué parte va y cuántas quedan por ver. */
        private var storyPhase = 0
        private var storiesLeft = 0
        /** «historias 1-2 min»: hasta cuándo se miran las historias (0 = se cuentan por número). */
        private var storyEnd = 0L
        /** «historia»: en qué paso va al subir la publicación a la historia y a quién etiqueta. */
        private var sharePhase = 0
        /** «seguir descripcion»: en qué parte va, las cuentas mencionadas en la descripción y cuál toca. */
        private var fmPhase = 0
        private var fmList: List<String> = emptyList()
        private var fmIdx = 0
        private var fmUrl = ""
        /** El último comentario publicado (cuenta, menciones y enlace), para mirar desde otra cuenta si se ve. */
        private var postedBy: String? = null
        private var postedHandles: List<String> = emptyList()
        private var postedUrl = ""
        private var visPhase = 0
        private var shareOwner = ""
        /** Texto que se escribe en la historia: la frase, la cuenta y las menciones («historia frase menciones 3»). */
        private var storyText = ""
        /** En la historia: false = escribiendo la etiqueta de la tienda; true = escribiendo la frase y las menciones (otro texto). */
        private var storyPaso2 = false
        /** Veces que se ha cerrado lo que quedaba abierto de la búsqueda de menciones. */
        private var cierresBusqueda = 0
        /** true cuando ya se ha tocado la sugerencia de la tienda (para que quede etiquetada). */
        private var storyTagged = false
        /** true si el sticker visible «@MENCIÓN» no se ha podido poner y se usa la @ de la derecha (mención oculta). */
        private var stickerFallido = false
        /** Cuentas que se mencionan en la historia: la tienda y las de la descripción. Y la que toca ahora. */
        private var storyMenciones: MutableList<String> = ArrayList()
        private var mencionActual = ""
        private var mencionesPuestas = 0
        private var mencionSaltada = false
        /** Ya se ha mirado en el perfil qué cuenta está puesta (una vez por cuenta). */
        private var cuentaMirada = false
        /** Cuenta que se acaba de tocar en la lista y dónde (para comprobar que de verdad se cambió). */
        private var pendingSwitch: Triple<String, Float, Float>? = null
        private var switchChecks = 0
        /** Último paso apuntado en el informe (para no repetirlo en cada reintento). */
        private var tracedAt = -1
        /** Cambia en cada llamada a step(): las respuestas que llegan tarde de un intento anterior se ignoran. */
        private var stepGen = 0
        /** Cuándo debería volver a moverse el guion; si pasa mucho más, la alarma de atasco lo reintenta. */
        @Volatile var nextDue = System.currentTimeMillis()
        /** Paso (vuelta y línea) en el que ya se pulsó la caja de comentarios; así se espera a que se abra antes de escribir. */
        private var openedAt = -1
        private var commentIdx = 0
        private var used = 0
        private var last = 0L
        private var linkTurn = 0
        private val usedCombos = HashSet<String>()
        /** Menciones del último comentario escrito: al tocar «publicar» se comprueba que ha salido bien. */
        private var checkMention: List<String>? = null
        private val pool = ArrayList<String>()

        private fun later(ms: Long) {
            nextDue = System.currentTimeMillis() + ms
            val g = laterGen
            main.postDelayed({ if (g == laterGen) step() }, ms)
        }

        /** Sube cada vez que se salta un paso a mano: los «siguiente paso» que ya estaban programados se anulan. */
        private var laterGen = 0

        /** Botón ⏭: salta el paso actual (anula lo que estuviera esperando) y pasa al siguiente. */
        fun skipStep() {
            if (id != token || !running) return
            laterGen++
            stepGen++
            trace("⏭ el usuario salta el paso ${i + 1}")
            advance(0L)
        }

        /** Busca en todas las ventanas del móvil (también en las de permisos, que no son de Instagram). */
        private fun findEnTodasLasVentanas(pred: (text: String, r: Rect, n: AccessibilityNodeInfo) -> Boolean): Rect? {
            var found: Rect? = null
            for (root in windowRoots()) {
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 45 || found != null) return
                    if (n.isVisibleToUser) {
                        val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim().lowercase()
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (t.isNotEmpty() && r.width() > 0 && r.height() > 0 && pred(t, r, n)) { found = r; return }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
                if (found != null) break
            }
            return found
        }

        /** ¿Hay en esta ventana un texto que cumpla la condición? */
        private fun textoEnVentana(root: AccessibilityNodeInfo, pred: (String) -> Boolean): Boolean {
            fun walk(n: AccessibilityNodeInfo?, depth: Int): Boolean {
                if (n == null || depth > 45) return false
                val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim().lowercase()
                if (t.isNotEmpty() && pred(t)) return true
                for (k in 0 until n.childCount) if (walk(n.getChild(k), depth + 1)) return true
                return false
            }
            return walk(root, 0)
        }

        /** Tras un Atrás de cierre, el siguiente paso vuelve a abrir el enlace: así no se comenta en otra publicación. */
        private var reabrir = false
        private var repeticiones = 0
        private var saltadosSeguidos = 0
        private var ultimasMencionesPub = 0

        // ---- Teclado: si está delante, la lista de a quién etiquetar queda tapada y el toque cae en el teclado ----
        private var bajadasTeclado = 0
        // En algunos móviles bajar el teclado cierra la búsqueda de menciones de la historia: entonces ya no se baja
        private var noBajarTeclado = false
        private var reaperturasBusqueda = 0

        /** Pulsa la fila de la cuenta en la lista de menciones aunque el teclado la tape (pulsa el elemento, no la pantalla). */
        private fun pulsarFilaMencion(owner: String): Boolean {
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                var hit: AccessibilityNodeInfo? = null
                fun walk(n: AccessibilityNodeInfo?, d: Int) {
                    if (n == null || d > 45 || hit != null) return
                    val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim().lowercase()
                    if (!n.isEditable && t.isNotEmpty() && (t == owner || t == "@$owner" || t.startsWith("$owner\n") || t.startsWith("$owner "))) { hit = n; return }
                    for (k in 0 until n.childCount) walk(n.getChild(k), d + 1)
                }
                walk(root, 0)
                var x = hit
                var up = 0
                while (x != null && up < 6) {
                    if (x.isClickable && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                    x = x.parent
                    up++
                }
            }
            return false
        }
        private fun tecladoVisible(): Boolean = try {
            s.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        } catch (e: Exception) { false }

        /** true si ha bajado el teclado y hay que volver a mirar la lista antes de tocar. */
        private fun bajarTecladoAntesDeTocar(): Boolean {
            if (!noBajarTeclado && bajadasTeclado < 3 && tecladoVisible()) {
                bajadasTeclado++
                trace("  el teclado está delante de la lista: lo bajo antes de tocar")
                s.esconderTeclado(true)
                // Solo la primera vez se usa «Atrás»: una segunda vez sacaba del editor y salía «¿Descartar foto?»
                if (bajadasTeclado == 1) s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                return true
            }
            bajadasTeclado = 0
            s.esconderTeclado(false)
            return false
        }

        // ---- Pausas: en vez de parar del todo, espera un rato y sigue (solo paras tú) ----
        private var pausaHasta = 0L
        private fun pausar(ms: Long, msg: String) {
            trace("  ⏸ $msg: espero ${ms / 60_000L} min y sigo")
            toast(s, "⏸ $msg: espero ${ms / 60_000L} min y sigo")
            pausaHasta = System.currentTimeMillis() + ms
            ultimoAvance = System.currentTimeMillis()
        }

        // ---- Pantalla con el bloqueo puesto: no se puede tocar nada; espera y, al desbloquear, vuelve al enlace ----
        private var esperandoDesbloqueo = false
        private fun pantallaBloqueada(): Boolean {
            val km = try { s.getSystemService(android.content.Context.KEYGUARD_SERVICE) as android.app.KeyguardManager } catch (e: Exception) { null } ?: return false
            if (km.isKeyguardLocked) {
                if (!esperandoDesbloqueo) {
                    esperandoDesbloqueo = true
                    trace("  🔒 la pantalla está bloqueada: espero a que la desbloquees")
                    toast(s, "🔒 Pantalla bloqueada: espero a que la desbloquees")
                }
                ultimoAvance = System.currentTimeMillis()
                later(5000L)
                return true
            }
            if (esperandoDesbloqueo) {
                esperandoDesbloqueo = false
                trace("  🔓 pantalla desbloqueada: vuelvo al enlace")
                reabrir = true
                later(1500L)
                return true
            }
            return false
        }

        // ---- Horario: solo funciona entre las horas elegidas; fuera de ellas espera ----
        private var esperandoHorario = false
        private var ultimoLatido = 0L
        private fun fueraDeHorario(): Boolean {
            val p = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
            if (!p.getBoolean("s_horario_on", false)) { esperandoHorario = false; return false }
            val d = p.getInt("s_horario_desde", 8).coerceIn(0, 23)
            val h = p.getInt("s_horario_hasta", 23).coerceIn(0, 23)
            if (d == h) return false
            val hora = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val dentro = if (d < h) hora in d until h else hora >= d || hora < h
            if (dentro) {
                if (esperandoHorario) {
                    esperandoHorario = false
                    trace("  ⏰ ya es mi horario: vuelvo al enlace y sigo")
                    toast(s, "⏰ Ya es mi horario: sigo")
                    // Se retoma desde el principio de la publicación, no a mitad de un comentario
                    i = (i downTo 0).firstOrNull { cmds[it].op == "enlace" } ?: 0
                    ultimoAvance = System.currentTimeMillis()
                }
                return false
            }
            if (!esperandoHorario) {
                esperandoHorario = true
                trace("  ⏸ fuera de horario: espero hasta las $d:00")
                toast(s, "⏸ Fuera de horario: espero hasta las $d:00")
            }
            ultimoAvance = System.currentTimeMillis()
            s.setOverlayText("⏸ ${d}h")
            later(30_000L)
            return true
        }

        // ---- Batería: avisa al 20 % y para al 8 % (si no está enchufado) ----
        private var avisoBateria = false
        private var ultimaBateria = 0L
        private fun bateriaBaja(): Boolean {
            val now = System.currentTimeMillis()
            if (now - ultimaBateria < 30_000L) return false
            ultimaBateria = now
            val b = try { s.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)) } catch (e: Exception) { null } ?: return false
            val nivel = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            val escala = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            if (nivel < 0 || escala <= 0) return false
            val pct = nivel * 100 / escala
            if (b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0) { avisoBateria = false; return false }
            if (pct <= 8) {
                // No se para: solo avisa cada rato (si el móvil se apaga, al volver sigue solo)
                trace("  🔋 batería al $pct %")
                toast(s, "🔋 Batería al $pct %: enchufa el móvil ya")
                buzz(s)
                return false
            }
            if (pct <= 20 && !avisoBateria) {
                avisoBateria = true
                trace("  🔋 batería al $pct %")
                toast(s, "🔋 Batería al $pct %: enchufa el móvil.")
                buzz(s)
            }
            return false
        }

        // ---- Fin del sorteo de un enlace (fecha de «Tiendas»): días que faltan; negativo = ya terminó ----
        private val avisadosSorteo = HashSet<String>()
        private fun diasSorteo(url: String): Long? {
            val id = ReglasGuion.idPublicacion(url) ?: return null
            var res: Long? = null
            for (l in (s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("tiendas_fin", "") ?: "").lines()) {
                val p = l.split("|", limit = 5)
                if (p.size < 3 || ReglasGuion.idPublicacion(p[2]) != id) continue
                val d = ReglasGuion.diasHasta(today(), p[0]) ?: continue
                res = if (res == null) d else maxOf(res, d)
            }
            return res
        }

        // ---- ¿Se ha salido de la publicación? Atrás un par de veces y, si no, vuelve a abrir el enlace ----
        private var perdidoSeguidos = 0
        private fun perdido(op: String): Boolean {
            if (op != "imagen" && op != "escribir") return false
            val roots = windowRoots().filter { it.packageName?.toString() == INSTAGRAM }
            val fuera = roots.isEmpty()
            var dentro = false
            if (!fuera) {
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || dentro || depth > 45) return
                    if (n.isVisibleToUser) {
                        val id = n.viewIdResourceName ?: ""
                        val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim().lowercase()
                        if (n.isEditable || id.contains("comment") || id.endsWith("row_feed_photo_profile_name") ||
                            t.startsWith("añade un comentario") || t.startsWith("add a comment") || t == "comentarios" || t == "comments") dentro = true
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                for (root in roots) walk(root, 0)
            }
            if (dentro) { perdidoSeguidos = 0; return false }
            perdidoSeguidos++
            if (perdidoSeguidos > 8) { perdidoSeguidos = 0; return false }
            // Un momento sin ver la caja (la pantalla se está moviendo) no es estar perdido: se mira varias veces antes de tocar nada
            if (perdidoSeguidos <= 3) {
                if (perdidoSeguidos == 1) trace("  no veo la publicación un momento: miro otra vez antes de hacer nada")
                return true
            }
            // Solo UN «Atrás» (dos seguidos sacaban de Instagram y se iba al inicio); si sigue fuera, se vuelve a abrir el enlace
            if (!fuera && perdidoSeguidos == 4) {
                trace("  ↩ no estoy en la publicación: pulso Atrás una vez. En pantalla: ${describirPantalla()}")
                s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                return true
            }
            trace("  ↩ sigo fuera de la publicación" + (if (fuera) " (Instagram no está delante)" else "") + ": vuelvo a abrir el enlace")
            reabrir = true
            return true
        }

        // ---- ¿Está en la publicación del enlace? Se aprende el autor y luego se comprueba ----
        private var aprenderAutor = false
        private var autorMalSeguidos = 0
        private fun publicacionIncorrecta(op: String): Boolean {
            val key = ReglasGuion.idPublicacion(s.lastUrl) ?: return false
            if (op == "esperar" || op == "enlace") return false
            val prefs = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
            val guardado = (prefs.getString("autor_$key", "") ?: "").split(",").filter { it.isNotEmpty() }
            val vistos = autoresPublicacion()
            if (vistos.isEmpty()) return false // no se ve el nombre (comentarios abiertos…): no se puede saber
            // Solo se mira en la pantalla de UNA publicación (título «Publicaciones»): en el inicio o el feed salen otras cuentas y no significa nada
            val (_, hh) = s.screenSize()
            val vistaPub = findIg { t, r, n -> !n.isEditable && r.centerY() < hh * 0.2f && (t == "publicaciones" || t == "publicación" || t == "posts" || t == "post") } != null
            if (!vistaPub) return false
            if (guardado.isEmpty()) {
                if (aprenderAutor && vistos.size == 1) {
                    prefs.edit().putString("autor_$key", vistos.joinToString(",")).apply()
                    trace("  📌 autor de la publicación: ${vistos.joinToString(", ")}")
                }
                aprenderAutor = false
                return false
            }
            aprenderAutor = false
            if (vistos.any { it in guardado }) { autorMalSeguidos = 0; return false }
            autorMalSeguidos++
            if (autorMalSeguidos > 2) {
                // Si se equivoca tantas veces, lo aprendido estaba mal: se olvida y se aprende de nuevo la próxima vez
                autorMalSeguidos = 0
                prefs.edit().remove("autor_$key").apply()
                trace("  olvido el autor guardado de este enlace (me equivoqué): lo aprendo de nuevo")
                aprenderAutor = true
                return false
            }
            trace("  ⚠ no estoy en la publicación del enlace (veo ${vistos.joinToString(", ")}, esperaba ${guardado.joinToString(", ")}): vuelvo a abrir el enlace")
            reabrir = true
            return true
        }

        /** Al acabar una vuelta: si el guion sube historias y a alguna cuenta de tu lista le falta la de este enlace, te lo dice. */
        private fun avisarSiFaltanHistorias() {
            if (!BuildConfig.FLAVOR.startsWith("sencilla") || cmds.none { it.op == "historia" } || s.lastUrl.isEmpty()) return
            val pub = ReglasGuion.idPublicacion(s.lastUrl) ?: return
            val hechas = (s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("historias_hechas", "") ?: "")
                .lines().filter { it.substringAfter("|").let { x -> x == pub || ReglasGuion.idPublicacion(x) == pub } }
                .map { it.substringBefore("|").lowercase().removePrefix("@") }.toSet()
            val faltan = accounts.map { it.lowercase().removePrefix("@").trim() }.filter { it.isNotEmpty() && it !in hechas }.distinct()
            if (faltan.isEmpty()) return
            trace("  ⏳ Faltan por subir la historia de este enlace: " + faltan.joinToString(", ") { "@$it" })
            toast(s, "Faltan por subir la historia: " + faltan.joinToString(", ") { "@$it" })
            buzz(s)
        }
        private fun atrasYReabrir() {
            s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            reabrir = true
        }

        private var cierresSeguidos = 0

        /**
         * Ventanas que tapan el guion: «Nueva colección» (al guardar) y los permisos del móvil («Ahora no», «Denegar»…).
         * Se cierran y se sigue. Si no consigue cerrarlas tras varios intentos seguidos, lo deja al vigilante de atasco.
         */
        private fun cerrarVentanasTapadas(): Boolean {
            if (cierresSeguidos >= 12) { cierresSeguidos = 0; return false }
            val (_, h) = s.screenSize()
            // El navegador pregunta «¿Permitir a esta página abrir Instagram?»: se pulsa «Aceptar» y se abre la app
            if (windowRoots().any { textoEnVentana(it) { t -> t.contains("abrir instagram") || t.contains("open instagram") } }) {
                val ok = findEnTodasLasVentanas { t, _, n ->
                    !n.isEditable && t in setOf("aceptar", "permitir", "abrir", "ok", "allow", "open", "sí", "si", "yes")
                }
                if (ok != null) {
                    cierresSeguidos++
                    trace("  el navegador pregunta si abre Instagram: pulso «Aceptar»")
                    s.tapAt(ok.exactCenterX(), ok.exactCenterY())
                    return true
                }
            }
            val coleccion = findIg { t, _, _ -> t.contains("nueva colección") || t.contains("nombre de la colección") || t.contains("elige un nombre para la colección") } != null
            if (coleccion) {
                cierresSeguidos++
                trace("  se ha abierto «Nueva colección» al guardar: la cierro y sigo")
                val c = findIg { t, _, n -> !n.isEditable && t == "cancelar" }
                // Primero «Cancelar»; si sigue ahí en el siguiente intento, Atrás (cierra el teclado y luego la pantalla)
                if (c != null && cierresSeguidos == 1) s.tapAt(c.exactCenterX(), c.exactCenterY())
                else atrasYReabrir()
                return true
            }
            // Pantalla de «Guardado / Organizar las publicaciones que has guardado»: se abrió sin querer. Se cierra con Atrás (sin reabrir el enlace)
            val guardado = findIg { t, _, _ ->
                t.contains("empezar una colección") || t.contains("organizar las publicaciones") || t.contains("start a collection") ||
                    t.startsWith("las colecciones te ayudan")
            } != null
            if (guardado) {
                cierresSeguidos++
                trace("  se ha abierto la pantalla de «Guardado» (colecciones): la cierro con Atrás y sigo")
                s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                return true
            }
            val permiso = findEnTodasLasVentanas { t, r, n ->
                !n.isEditable && t in setOf("ahora no", "no ahora", "más tarde", "later", "no permitir", "denegar", "not now", "don't allow", "no thanks", "no, gracias")
            }
            if (permiso != null) {
                cierresSeguidos++
                trace("  pantalla de permisos o notificaciones: la cierro y sigo")
                s.tapAt(permiso.exactCenterX(), permiso.exactCenterY())
                return true
            }
            // Pantalla de notificaciones del sistema sin botón reconocible: se cierra con Atrás (no es de Instagram)
            // Solo las ventanas de permisos del sistema (nunca el escritorio ni Star App): si no, Atrás sacaba del guion
            val permisosPkgs = setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller",
                "com.huawei.permissioncontroller", "com.android.packageinstaller")
            val sistema = windowRoots().any { root ->
                root.packageName?.toString() in permisosPkgs && textoEnVentana(root) { it.contains("notificaci") || it.contains("notification") }
            }
            if (sistema) {
                cierresSeguidos++
                trace("  pantalla de permisos del sistema sin botón conocido: la cierro con Atrás y sigo")
                atrasYReabrir()
                return true
            }
            cierresSeguidos = 0
            return false
        }

        /** Último momento en que el guion avanzó (cambió de paso o terminó uno). */
        private var ultimoAvance = System.currentTimeMillis()
        private var ultimoPaso = -2

        /** Si lleva 3 minutos sin avanzar (por ejemplo, se quedó en una pantalla de permisos o avisos), vuelve al enlace y sigue. */
        private fun atascadoTresMinutos(): Boolean =
            esperasSinConexion == 0 && System.currentTimeMillis() - ultimoAvance > 180_000L

        /** Alarma de atasco: el paso lleva más de un minuto sin responder (por ejemplo, una captura que no llegó). */
        fun watchdog() {
            if (id != token || !running) return
            val late = System.currentTimeMillis() - nextDue
            if (late > 60_000L) {
                val c = cmds.getOrNull(i)
                trace("⚠ atasco: el paso ${i + 1} (${c?.op}) lleva ${late / 1000} s sin responder; lo vuelvo a intentar")
                retry("respuesta en el paso ${i + 1}")
            }
        }

        private fun advance(ms: Long) {
            ultimoAvance = System.currentTimeMillis()
            tries = 0
            swipes = null
            feedPhase = 0
            waitEnd = 0L
            listPhase = 0
            listWaits = 0
            pendingSwitch = null
            switchChecks = 0
            storyPhase = 0
            storiesLeft = 0
            sharePhase = 0
            visPhase = 0
            openedAt = -1
            i++
            later(maxOf(ms, 400L))
        }

        /** ¿Instagram dice que no puede cargar (sin internet o cuenta frenada)? */
        private fun instagramSinConexion(): Boolean = findIg { t, _, _ ->
            t.contains("no se puede actualizar") || t.contains("sin conexión") || t.contains("no hay conexión") ||
                t.contains("comprueba tu conexión") || t.contains("couldn't refresh") || t.contains("no internet connection") ||
                t.contains("no se ha podido cargar") || t.contains("couldn't load")
        } != null

        private var esperasSinConexion = 0

        private fun retry(what: String) {
            if (instagramSinConexion()) {
                // No sirve reintentar: Instagram no carga. Se espera y se vuelve a abrir la publicación
                esperasSinConexion++
                val seg = minOf(30 * esperasSinConexion, 300)
                trace("  ⚠ Instagram no carga («No se puede actualizar»: sin internet o cuenta frenada). Espero $seg s y vuelvo a abrir la publicación")
                tries = 0
                val url = s.lastUrl
                main.postDelayed({ if (url.isNotEmpty()) s.openUrl(url) }, seg * 1000L - 6000L)
                later(seg * 1000L)
                return
            }
            esperasSinConexion = 0
            // Tras 3 intentos sin encontrar la acción, se vuelve al enlace (puede haberse salido de la publicación)
            val opAct = cmds.getOrNull(i)?.op
            val esImg1 = opAct == "imagen" && (cmds.getOrNull(i)?.arg?.trim()?.startsWith("1") == true)
            if (BuildConfig.FLAVOR.startsWith("sencilla") && s.lastUrl.isNotEmpty() && tries == 3 &&
                (esImg1 || opAct in setOf("escribir", "campo", "seguir", "megusta", "guardar", "repost"))) {
                trace("  3 intentos sin encontrar $what: vuelvo al enlace")
                reabrir = true
                tries++
                later(500L)
                return
            }
            trace("  reintento ${tries + 1}/$MAX_TRIES: no encuentro $what")
            if (hojaDeOpcionesAbierta()) {
                // Una hoja de opciones (Guardar, Reproducción, Denunciar…) tapa la publicación: se cierra con Atrás
                trace("  hay abierta una hoja de opciones de la publicación: la cierro con Atrás")
                atrasYReabrir()
            }
            if (tries == 0) trace("  En pantalla: ${describirPantalla()}")
            // Si no encuentra una acción: baja el teclado y baja un poco la pantalla (sin tocar la flecha de enviar)
            if (BuildConfig.FLAVOR.startsWith("sencilla") && what != "la caja de texto" && cmds.getOrNull(i)?.op in setOf("imagen", "campo", "seguir", "megusta", "guardar", "repost")) {
                val flechaOp = cmds[i].op == "imagen" && cmds[i].arg.trim().startsWith("2")
                if (tries == 1 || tries == 4) {
                    trace("  no lo encuentro: bajo el teclado")
                    s.esconderTeclado(true)
                } else if (!flechaOp && (tries == 2 || tries == 5)) {
                    trace("  no lo encuentro: bajo un poco la pantalla")
                    val (w, h) = s.screenSize()
                    s.swipe(w * 0.5f, h * 0.70f, w * 0.5f, h * 0.55f, 500L)
                }
            }
            if (what == "la caja de texto") {
                // Sin caja: se abre la de comentarios pulsando el bocadillo de Instagram (por su nombre)
                val sencilla = BuildConfig.FLAVOR.startsWith("sencilla") && s.lastUrl.isNotEmpty()
                if (sencilla && (tries == 1 || tries == 12)) {
                    // Primero se vuelve al enlace: así el bocadillo que se pulse es el de ESA publicación
                    trace("  no veo la caja: vuelvo a abrir el enlace")
                    s.openUrl(s.lastUrl)
                    tries++
                    later(3500L)
                    return
                }
                val mirar = if (sencilla) (tries in 2..10 || tries in 13..18) else tries == 2 || tries == 8 || tries == 15
                // A veces el botón de comentar está un poco más abajo: se baja solo un poco (dos veces como mucho)
                val bajar = sencilla && (tries in 3..10 || tries in 14..18)
                if (mirar || bajar) {
                    val (w, h) = s.screenSize()
                    val b = findIg { t, r, node ->
                        r.exactCenterY() > h * 0.1f && (node.viewIdResourceName?.let { it.endsWith("row_feed_button_comment") || it.endsWith("comment_button") } == true ||
                            t == "comentar" || t == "comment" || t == "comentarios" || t == "comments" || t.startsWith("comentar") || t.startsWith("ver los") || t.startsWith("ver comentario") || t.startsWith("view all"))
                    }
                    if (b != null) {
                        trace("  pulso el bocadillo de comentarios de Instagram")
                        s.tapAt(b.exactCenterX(), b.exactCenterY())
                    } else if (bajar) {
                        trace("  no veo el bocadillo: bajo un poco")
                        s.swipe(w * 0.5f, h * 0.70f, w * 0.5f, h * 0.48f, 600L)
                    }
                }
            }
            tries++
            if (tries > MAX_TRIES) recover(what) else later(800L)
        }

        /** La hoja que sale al pulsar «⋯» en una publicación o reel (Guardar, Reproducción, No me interesa, Denunciar…). */
        private fun hojaDeOpcionesAbierta(): Boolean {
            // Solo cuenta si aparecen a la vez al menos dos opciones de la hoja (la barra lateral del reel tiene «Guardar» suelto)
            val (_, h) = s.screenSize()
            val opciones = listOf("no me interesa", "denunciar", "por qué ves esta", "por que ves esta", "reproducción")
            val vistas = opciones.count { op ->
                findIg { t, r, _ -> r.exactCenterY() > h * 0.2f && t.contains(op) } != null
            }
            return vistas >= 2
        }

        /** Fallos seguidos sin avanzar (se pone a 0 al escribir un comentario o al cambiar de cuenta). */
        private var recoveries = 0

        /**
         * En vez de parar cuando no encuentra algo: vuelve a la pantalla principal de Instagram y lo intenta de nuevo.
         * Si estaba cambiando de cuenta, repite el cambio de cuenta; si no, empieza la vuelta desde el principio.
         * Con muchos fallos seguidos espera más entre intento e intento (hasta 5 minutos), pero no se para.
         */
        private fun recover(what: String) {
            recoveries++
            val switchOps = setOf("irperfil", "abrirlista", "tocarcuenta", "perfil", "dobleperfil")
            val inSwitch = cmds.getOrNull(i)?.op in switchOps
            // Estaba comentando: se vuelve a abrir ESA publicación y se repite el paso (sin ir al inicio ni empezar la vuelta)
            val commentOps = setOf("imagen", "campo", "escribir", "seguir", "megusta", "guardar", "repost")
            val enComentario = BuildConfig.FLAVOR.startsWith("sencilla") && !inSwitch && cmds.getOrNull(i)?.op in commentOps &&
                s.lastUrl.isNotEmpty() && recoveries <= 3
            trace("⟲ NO ENCUENTRO $what: " + (if (enComentario) "vuelvo a abrir la publicación y repito el paso" else "vuelvo a Instagram y lo intento de nuevo") + " (vez $recoveries)")
            toast(s, if (enComentario) "No encuentro $what: vuelvo a abrir la publicación" else if (inSwitch) "No encuentro $what: vuelvo a Instagram y repito el cambio de cuenta"
                     else "No encuentro $what: vuelvo a Instagram y empiezo la vuelta de nuevo")
            if (enComentario) {
                tries = 0
                swipes = null
                feedPhase = 0
                waitEnd = 0L
                sharePhase = 0
                visPhase = 0
                tracedAt = -1
                s.openUrl(s.lastUrl)
                later(4000L)
                return
            }
            tries = 0
            swipes = null
            feedPhase = 0
            waitEnd = 0L
            listPhase = 0
            listWaits = 0
            pendingSwitch = null
            switchChecks = 0
            storyPhase = 0
            storiesLeft = 0
            sharePhase = 0
            visPhase = 0
            openedAt = -1
            reopens = 0
            scrolls = 0
            if (inSwitch) {
                // Al principio del bloque de cambio de cuenta
                while (i > 0 && cmds[i - 1].op in switchOps) i--
            } else {
                i = 0
            }
            tracedAt = -1
            openInstagramHome()
            val pause = if (recoveries <= 3) 5000L else minOf(recoveries * 60_000L, 300_000L)
            if (recoveries > 3) trace("  muchos fallos seguidos: espero ${pause / 1000} s antes de seguir")
            later(pause)
        }

        fun step() {
            if (id != token || !running) return
            stepGen++
            nextDue = System.currentTimeMillis()
            if (i >= cmds.size) {
                loop++
                if (loop >= repeats) {
                    finish("Guion terminado: $repeats vuelta(s)" + (if (used > 0) ", $used comentario(s) escritos" else ""))
                    return
                }
                i = 0
                later(500L)
                return
            }
            if (i != ultimoPaso) { ultimoPaso = i; ultimoAvance = System.currentTimeMillis() }
            if (reabrir) {
                reabrir = false
                val url = s.lastUrl
                if (url.isNotEmpty()) {
                    trace("  vuelvo a abrir la publicación del enlace antes de seguir (para no comentar en otra)")
                    s.openUrl(url)
                    later(3000L)
                    return
                }
            }
            showProgress() // el botón flotante siempre muestra el paso actual, también cuando se cierra algo
            if (cerrarVentanasTapadas()) { later(1500L); return }
            // Se ha abierto la hoja «Enviar a» (Buscar, Copiar enlace, WhatsApp…) sin querer: se cierra con Atrás
            // (solo fuera del paso «historia», que sí la usa para «Añadir a historia»)
            if (cmds[i].op != "historia" && sharePhase == 0 && hojaEnviarAbierta()) {
                trace("  se ha abierto «Enviar a» sin querer: la cierro con Atrás (paso ${i + 1}: ${cmds[i].op})")
                s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                later(1200L)
                return
            }
            if (BuildConfig.FLAVOR.startsWith("sencilla")) {
                if (pausaHasta > 0L) {
                    if (System.currentTimeMillis() < pausaHasta) {
                        ultimoAvance = System.currentTimeMillis()
                        s.setOverlayText("⏸")
                        later(30_000L)
                        return
                    }
                    pausaHasta = 0L
                    trace("  ▶ termina la pausa: vuelvo al enlace y sigo")
                    reabrir = true
                    later(500L)
                    return
                }
                if (pantallaBloqueada()) return
                if (fueraDeHorario()) return
                if (bateriaBaja()) return
                val ahoraL = System.currentTimeMillis()
                if (ahoraL - ultimoLatido > 20_000L) {
                    ultimoLatido = ahoraL
                    s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).edit().putLong("reanudar_latido", ahoraL).apply()
                }
                if (s.lastUrl.isNotEmpty() && publicacionIncorrecta(cmds[i].op)) { later(300L); return }
                if (s.lastUrl.isNotEmpty() && perdido(cmds[i].op)) { later(1200L); return }
            }
            if (atascadoTresMinutos()) {
                // Lleva 3 minutos sin avanzar: se cierra lo que tape (Atrás) y se vuelve al enlace para seguir su curso
                val volver = (i downTo 0).firstOrNull { cmds[it].op == "enlace" } ?: 0
                // Sin Atrás: en la pantalla principal de Instagram sacaría de la app. Se vuelve al enlace directamente.
                trace("⟲ 3 minutos sin avanzar en el paso ${i + 1} (${cmds[i].op}): vuelvo al enlace y sigo")
                i = volver - 1
                ultimoPaso = -2
                advance(4000L)
                return
            }
            if (blocked()) {
                bloqueada(cmds[i])
                return
            }
            showProgress()
            val c = cmds[i]
            // En las Sencilla el teclado no sale mientras comenta; en la historia sí, porque ese paso lo usa
            if (BuildConfig.FLAVOR.startsWith("sencilla")) s.esconderTeclado(c.op != "historia")
            val here = loop * 100000 + i
            if (here != tracedAt) {
                tracedAt = here
                trace("paso ${i + 1}/${cmds.size} (vuelta ${loop + 1}): ${c.op} ${if (c.arg == NEXT_ACCOUNT) "siguiente" else c.arg}".trimEnd())
            }
            exigirCajaComentario = BuildConfig.FLAVOR.startsWith("sencilla") && (c.op == "campo" || c.op == "escribir" || c.op == "imagen")
            when (c.op) {
                "esperar" -> {
                    val now = System.currentTimeMillis()
                    ultimoAvance = now // una espera programada no es un atasco (ni los descansos largos)
                    if (waitEnd == 0L) {
                        val r = parseSecs(c.arg)
                        var wait = r.first + (Math.random() * (r.second - r.first)).toLong()
                        if (c.label == "descanso") wait *= 60
                        wait += c.extra()
                        if (wait <= 10000L) {
                            advance(wait)
                            return
                        }
                        waitEnd = now + wait
                    }
                    val left = waitEnd - now
                    if (left <= 0L) {
                        advance(400L)
                        return
                    }
                    // Espera larga: el botón flotante enseña cuánto falta
                    val secs = (left + 999) / 1000
                    showProgress(String.format(java.util.Locale.US, "%s · quedan %d:%02d",
                        if (c.label.isNotEmpty()) c.label else "esperando", secs / 60, secs % 60))
                    later(minOf(left, 1000L))
                }
                "hora" -> {
                    // Espera hasta esa hora (hoy, o mañana si ya ha pasado)
                    val (hh, mm) = c.arg.split(":").map { it.trim().toInt() }
                    val now = java.util.Calendar.getInstance()
                    val at = (now.clone() as java.util.Calendar).apply {
                        set(java.util.Calendar.HOUR_OF_DAY, hh.coerceIn(0, 23))
                        set(java.util.Calendar.MINUTE, mm.coerceIn(0, 59))
                        set(java.util.Calendar.SECOND, 0)
                        if (!after(now)) add(java.util.Calendar.DAY_OF_MONTH, 1)
                    }
                    toast(s, "El guion seguirá a las ${c.arg}. Deja el móvil encendido y sin bloquear.")
                    advance(at.timeInMillis - now.timeInMillis)
                }
                "tocar" -> {
                    if (tapTarget(c.arg)) advance(c.extra()) else retry("«" + c.arg + "»")
                }
                "campo" -> {
                    val f = findField()
                    if (f == null) {
                        retry("la caja de texto")
                    } else {
                        f.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        f.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                        advance(c.extra())
                    }
                }
                "atras" -> {
                    // Como el botón «atrás» del móvil: cierra el teclado, los comentarios…
                    s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    advance(maxOf(c.extra(), 1000L))
                }
                "escribir" -> write(ajustePorEnlace(c))
                "enlace" -> openLink(c)
                "imagen" -> tapImage(c)
                "tocarcuenta" -> {
                    if (pendingSwitch != null) {
                        verifySwitch(c)
                        return
                    }
                    showProgress("leyendo la lista de cuentas")
                    // En la vuelta 1 se comenta con la primera cuenta de «cuentas» y se pasa a la segunda, etc.
                    if (c.arg == NEXT_ACCOUNT && accounts.isEmpty()) {
                        autoAccount(c)
                    } else {
                        val name = if (c.arg == NEXT_ACCOUNT) accounts[(loop + 1) % accounts.size] else c.arg
                        tapAccount(c, name)
                    }
                }
                "mirar" -> look(c)
                "megusta" -> likePost(c)
                "guardar" -> savePost(c)
                "repost" -> repostPost(c)
                "historia" -> shareToStory(c)
                "comprobar" -> checkVisible(c)
                "seguir" -> if (fmPhase != 0 || c.arg.lowercase().startsWith("descrip") || c.arg.lowercase().startsWith("cuentas")) followMentioned(c) else followAccount(c)
                "inicio" -> feed(c)
                "historias" -> stories(c)
                "irperfil" -> {
                    // Ir a la pantalla principal de Instagram (con la barra de abajo y tu icono de perfil).
                    // Primero cierra el teclado; luego abre Instagram desde cero en su pantalla principal,
                    // porque ir hacia atrás a veces vuelve a la publicación con los comentarios.
                    val icon = profileIcon()
                    if (icon != null || tries >= 7) {
                        trace(if (icon != null) "  ya se ve la barra de Instagram (perfil en ${icon.first.toInt()},${icon.second.toInt()})"
                              else "  no veo la barra de Instagram, sigo igualmente. " + describeBottom())
                        advance(c.extra())
                        return
                    }
                    if (tries == 0) {
                        tries++
                        trace("  atrás (cerrar teclado)")
                        s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                        later(1000L)
                    } else {
                        tries++
                        trace("  no veo la barra de Instagram (intento $tries)")
                        openInstagramHome()
                        later(4000L)
                    }
                }
                "abrirlista" -> openAccountList(c)
                "dobleperfil" -> {
                    val p = profileIcon()
                    if (p == null) {
                        if (tries < 3) {
                            tries++
                            openInstagramHome()
                            later(4500L)
                            return
                        }
                        retry("tu foto de perfil abajo a la derecha")
                        return
                    }
                    trace("  doble toque en el perfil en ${p.first.toInt()},${p.second.toInt()}")
                    s.doubleTapAt(p.first, p.second)
                    current = null
                    cuentaMirada = false
                    used = 0
                    toast(s, "Doble toque en tu perfil: cambio de cuenta")
                    advance(c.extra())
                }
                "perfil" -> {
                    // Pulsación larga en el icono de perfil de abajo (lo busca por su nombre; si no, abajo a la derecha)
                    val p = profileIcon() ?: run {
                        if (tries < 3) {
                            tries++
                            openInstagramHome()
                            later(4500L)
                            return
                        }
                        recover("tu foto de perfil abajo a la derecha de Instagram")
                        return
                    }
                    s.longPressAt(p.first, p.second)
                    advance(maxOf(c.extra(), 1500L))
                }
                "mantener" -> {
                    val p = parsePoint(c.arg)
                    if (p == null) {
                        finish("No entiendo la posición «${c.arg}» de «mantener». Usa por ejemplo mantener 90%,95%. Guion detenido.")
                        return
                    }
                    s.longPressAt(p.first, p.second)
                    advance(maxOf(c.extra(), 1500L))
                }
                else -> advance(0L)
            }
        }

        /**
         * «abrirlista»: abre la lista de cuentas de Instagram y comprueba que de verdad está abierta.
         * 1) Mantiene pulsada la foto de perfil de abajo a la derecha.
         * 2) Si no se abre, va a tu perfil y pulsa tu nombre de arriba (la otra forma que tiene Instagram).
         * Lo intenta hasta 3 veces; si no hay manera, para el guion y avisa.
         */
        private fun openAccountList(c: Cmd) {
            val myTry = stepGen
            when (listPhase) {
                0 -> {
                    val p = profileIcon()
                    if (p == null) {
                        if (tries < 6) {
                            tries++
                            trace("  no veo tu foto de perfil abajo (intento $tries)")
                            openInstagramHome()
                            later(4000L)
                        } else {
                            trace("  " + describeBottom())
                            recover("la barra de abajo de Instagram")
                        }
                        return
                    }
                    trace("  mantengo pulsada tu foto de perfil en ${p.first.toInt()},${p.second.toInt()}")
                    showProgress("abriendo la lista de cuentas")
                    s.longPressAt(p.first, p.second)
                    listPhase = 1
                    listWaits = 0
                    later(2800L)
                }
                1, 4 -> {
                    showProgress("esperando la lista de cuentas")
                    checkListOpen { open ->
                        if (myTry != stepGen || id != token || !running) return@checkListOpen
                        if (open) {
                            trace("  la lista de cuentas está abierta")
                            advance(maxOf(c.extra(), 600L))
                        } else if (listWaits < 3) {
                            // En algunos móviles la lista tarda en salir: se espera un poco más antes de probar otra cosa
                            listWaits++
                            trace("  la lista aún no ha salido: espero un poco más ($listWaits/3)")
                            later(1800L)
                        } else if (listPhase == 1) {
                            trace("  la lista no se abrió manteniendo pulsado: pruebo por tu perfil")
                            listPhase = 2
                            later(300L)
                        } else if (tries < 3) {
                            tries++
                            trace("  tampoco se abrió por el perfil: vuelvo a empezar (intento $tries)")
                            listPhase = 0
                            listWaits = 0
                            openInstagramHome()
                            later(4500L)
                        } else {
                            recover("la lista de cuentas")
                        }
                    }
                }
                2 -> {
                    // Ir a tu perfil (toque normal en la foto de abajo)
                    val p = profileIcon()
                    if (p == null) {
                        trace("  no veo tu foto de perfil: abro Instagram")
                        openInstagramHome()
                        listPhase = 0
                        tries++
                        if (tries > 3) recover("la barra de abajo de Instagram") else later(4500L)
                        return
                    }
                    trace("  toco tu foto de perfil para ir a tu perfil")
                    showProgress("probando por tu perfil")
                    s.tapAt(p.first, p.second)
                    listPhase = 3
                    listWaits = 0
                    later(3000L)
                }
                3 -> {
                    // Pulsar tu nombre de usuario de arriba del todo
                    val t = profileTitle()
                    if (t != null) {
                        trace("  toco tu nombre de arriba en ${t.first.toInt()},${t.second.toInt()}")
                        s.tapAt(t.first, t.second)
                        listPhase = 4
                        listWaits = 0
                        later(2500L)
                        return
                    }
                    s.readScreen { lines ->
                        if (myTry != stepGen || id != token || !running) return@readScreen
                        val (w, h) = s.screenSize()
                        val top = lines?.filter { it.second.centerY() > h * 0.035f && it.second.centerY() < h * 0.16f }
                            ?.sortedBy { it.second.top }
                        trace("  arriba leo: " + (top?.joinToString(" | ") { it.first } ?: "nada"))
                        // Tu nombre (aunque salga cortado con «…»), el más cerca del centro
                        val title = top?.filter { looksLikeTitle(it.first) && it.second.centerX() < w * 0.85f }
                            ?.minByOrNull { Math.abs(it.second.centerX() - w / 2) }
                        if (title != null) {
                            trace("  toco «${title.first}» (tu nombre de arriba)")
                            s.tapAt(title.second.exactCenterX(), title.second.exactCenterY())
                        } else {
                            trace("  no encuentro tu nombre de arriba")
                        }
                        listPhase = 4
                        listWaits = 0
                        later(2500L)
                    }
                }
            }
        }

        /**
         * Reconoce la lista de cuentas por su forma: varios nombres de cuenta uno debajo de otro,
         * alineados por la izquierda y a la misma distancia (como sale en la ventana que sube desde abajo).
         * Devuelve esos nombres de arriba abajo, o null si en la pantalla no hay nada así.
         */
        private fun accountColumn(items: List<Pair<String, Rect>>): List<Pair<String, Rect>>? {
            val (w, h) = s.screenSize()
            val userRx = Regex("^@?[A-Za-z0-9._]{2,30}$")
            // Palabras de botones y pantallas de Instagram que no son cuentas (la bandeja de mensajes se confundía con la lista de cuentas)
            val skip = setOf("instagram", "meta", "facebook", "threads", "home", "inicio", "responder", "mensajes", "mensaje", "chats",
                "solicitudes", "notas", "buscar", "enviar", "seguir", "siguiendo", "perfil", "reply", "messages", "message", "requests",
                "notes", "search", "send", "follow", "following", "profile", "principal", "general", "mensajeria", "cerrar", "volver")
            val names = items
                .map { Pair(it.first.trim().removePrefix("@"), it.second) }
                .filter { userRx.matches(it.first) && it.first.any { ch -> ch.isLetter() } && it.first.lowercase() !in skip }
                .filter { it.second.centerY() > h * 0.12f }
                .distinctBy { it.first.lowercase() }
            val hint = items.any { l ->
                val low = l.first.lowercase()
                LIST_MARKS.any { low.contains(it) } || low.contains("insignias") || low.contains("chats y") || low.contains("notificaciones")
            }
            var best: List<Pair<String, Rect>> = emptyList()
            for (a in names) {
                val col = names.filter { Math.abs(it.second.left - a.second.left) < w * 0.04f }.sortedBy { it.second.top }
                var run = ArrayList<Pair<String, Rect>>()
                var bestRun: List<Pair<String, Rect>> = emptyList()
                for (it in col) {
                    if (run.isEmpty()) {
                        run.add(it)
                    } else {
                        val gap = it.second.top - run.last().second.top
                        if (gap > h * 0.035f && gap < h * 0.17f) {
                            run.add(it)
                        } else {
                            if (run.size > bestRun.size) bestRun = run
                            run = arrayListOf(it)
                        }
                    }
                }
                if (run.size > bestRun.size) bestRun = run
                if (bestRun.size > best.size) best = bestRun
            }
            return if (best.size >= 3 || (best.size >= 2 && hint)) best else null
        }

        /** El texto de tu nombre de usuario arriba en tu perfil, o null. */
        private fun nombrePerfil(): String? {
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                for (id in listOf("action_bar_large_title_auto_size", "action_bar_large_title", "action_bar_title",
                    "action_bar_textview_title", "action_bar_title_chevron", "title_chevron")) {
                    val l = try { root.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/$id") } catch (e: Exception) { null }
                    for (n in l ?: emptyList()) {
                        if (!n.isVisibleToUser) continue
                        val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim().removePrefix("@")
                            .split(" ", "\n", "•")[0].trimEnd('.', '…').lowercase()
                        if (Regex("[a-z0-9._]{2,30}").matches(t)) return t
                    }
                }
            }
            return null
        }

        /** Tu nombre de usuario arriba del todo en tu perfil (el que abre la lista de cuentas), o null. */
        private fun profileTitle(): Pair<Float, Float>? {
            for (id in listOf("action_bar_large_title_auto_size", "action_bar_large_title", "action_bar_title_chevron",
                "action_bar_title", "action_bar_textview_title", "title_chevron")) {
                byInstagramId(id)?.let { return it }
            }
            // Por lo que pone: tu nombre (aunque salga cortado «enamorada_d…») o «Cambiar de cuenta», arriba del todo
            val (w, h) = s.screenSize()
            var best: Rect? = null
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 60) return
                    if (n.isVisibleToUser) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.centerY() > h * 0.03f && r.centerY() < h * 0.16f && r.width() > 0) {
                            val t = ((n.text ?: n.contentDescription)?.toString() ?: "")
                            val low = t.lowercase()
                            val ok = looksLikeTitle(t) || low.contains("cambiar de cuenta") || low.contains("switch account")
                            if (ok && (best == null || Math.abs(r.centerX() - w / 2) < Math.abs(best!!.centerX() - w / 2))) best = r
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
                if (best != null) break
            }
            return best?.let { Pair(it.exactCenterX(), it.exactCenterY()) }
        }

        /**
         * ¿Parece tu nombre de usuario de arriba? Acepta que salga cortado («enamorada_d…» / «enamorada_d...»)
         * y con la flechita ⌄ al lado.
         */
        private fun looksLikeTitle(t: String): Boolean {
            var x = t.trim().removePrefix("@")
            x = x.replace("…", "").replace("...", "")
            x = x.trimEnd(' ', '⌄', '˅', '∨', '▾', '▼', '~', '.', '·', '•')
            if (x.endsWith(" v") || x.endsWith(" V")) x = x.dropLast(2).trimEnd()
            return Regex("^[A-Za-z0-9._]{2,30}$").matches(x) && x.any { it.isLetter() } &&
                x.lowercase() !in setOf("instagram", "threads", "editar", "compartir")
        }

        /** ¿Está abierta la lista de cuentas? Primero por accesibilidad; si no, leyendo la pantalla. */
        private fun checkListOpen(done: (Boolean) -> Unit) {
            // Si se sabe qué cuentas son las tuyas, la lista solo vale si sale alguna de ellas
            val mias = accounts.map { it.lowercase().removePrefix("@") }.filter { it.isNotEmpty() }.toSet()
            fun valida(l: List<String>) = mias.isEmpty() || l.any { it.lowercase().removePrefix("@").trimEnd('.', '…') in mias ||
                mias.any { m -> m.startsWith(it.lowercase().removePrefix("@").trimEnd('.', '…')) && it.length >= 4 } }
            val list = accountListNames()
            if (list != null && valida(list.map { it.first })) {
                trace("  lista (accesibilidad): " + list.joinToString(", ") { it.first })
                done(true)
                return
            }
            s.readScreen { lines ->
                val col0 = if (lines != null) accountColumn(lines) else null
                val col = if (col0 != null && valida(col0.map { it.first })) col0 else null
                trace("  leo en pantalla: " + (lines?.take(16)?.joinToString(" | ") { it.first } ?: "no puedo leer la pantalla"))
                if (col != null) trace("  lista (leída de la pantalla): " + col.joinToString(", ") { it.first })
                done(col != null)
            }
        }

        /** Muestra en el botón flotante el paso en el que va, la vuelta y los comentarios escritos. */
        private fun showProgress(override: String? = null) {
            val c = cmds.getOrNull(i) ?: return
            val what = override ?: when {
                c.label.isNotEmpty() -> c.label + " " + c.arg + " min"
                c.op == "tocarcuenta" || c.op == "irperfil" || c.op == "perfil" || c.op == "dobleperfil" || c.op == "abrirlista" -> "cambiando cuenta"
                c.op == "inicio" -> "paseo por inicio"
                c.op == "megusta" -> "me gusta"
                c.op == "guardar" -> "guardar publicación"
                c.op == "repost" -> "volver a publicar"
                c.op == "historia" -> "subir a historia"
                c.op == "comprobar" -> "¿se ve el comentario?"
                c.op == "seguir" && c.arg.lowercase().startsWith("descrip") -> "seguir cuentas de la descripción"
                c.op == "seguir" -> "seguir cuenta"
                c.op == "historias" -> "viendo historias"
                else -> (c.op + " " + c.arg).trim().take(14)
            }
            var t = "■ ${i + 1}/${cmds.size} $what"
            if (tries > 0) t += " · intento $tries/$MAX_TRIES"
            val extra = ArrayList<String>()
            if (repeats > 1) extra.add("vuelta ${loop + 1}/$repeats")
            if (used > 0) extra.add("$used escritos")
            if (mentionsRun > 0) extra.add("$mentionsRun menciones")
            current?.let { extra.add(it) }
            if (extra.isNotEmpty()) t += "\n" + extra.joinToString(" · ")
            s.setOverlayText(t)
        }

        private fun blocked(): Boolean {
            val root = s.rootInActiveWindow ?: return false
            for (t in BLOCK_TEXTS) {
                val found = root.findAccessibilityNodeInfosByText(t)
                if (found != null && found.isNotEmpty()) return true
            }
            return false
        }

        /**
         * Si en Instagram se ha quedado abierto el editor de una historia a medias (o el aviso «¿Descartar foto?»),
         * tapa la publicación y no se encuentra nada (ni «Seguir», ni la caja de comentarios). Se descarta.
         * Devuelve true si había algo que cerrar.
         */
        private fun cerrarHistoriaAMedias(): Boolean {
            val descartar = findIg { t, _, n -> !n.isEditable && (t == "descartar" || t == "discard" || t.startsWith("descartar ")) }
            if (descartar != null) {
                trace("  había una historia a medias («¿Descartar?»): la descarto")
                s.tapAt(descartar.exactCenterX(), descartar.exactCenterY())
                return true
            }
            val editor = findIg { t, _, _ ->
                t.startsWith("añade una descripción") || t.startsWith("add a caption") ||
                    t == "mejores amigos" || t == "close friends" || t.startsWith("mejores a")
            }
            if (editor != null) {
                trace("  está abierto el editor de una historia a medias: lo cierro. En pantalla: ${describirPantalla()}")
                s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                return true
            }
            return false
        }

        private fun openLink(c: Cmd) {
            if (sharePhase == 0 && tries < 5 && cerrarHistoriaAMedias()) {
                tries++
                later(1500L)
                return
            }
            tries = 0
            val n = c.arg.trim().toIntOrNull()
            val ok = if (n != null) {
                s.openSavedLink(n - 1)
            } else {
                val marked = s.selectedLinkUrl()
                val sen = BuildConfig.FLAVOR.startsWith("sencilla")
                val prefsC = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
                if (sen && marked.isNotEmpty() && (diasSorteo(marked) ?: 0L) < 0L) {
                    redAlarm()
                    pausar(300_000L, "El sorteo del enlace marcado ya terminó")
                    later(1000L)
                    return
                }
                if (marked.isNotEmpty()) {
                    // El enlace marcado con el círculo en el Etiquetador
                    s.openUrl(marked)
                    true
                } else {
                    val todos = s.savedLinks()
                    // Los sorteos que ya terminaron (fecha de «Tiendas» anterior a hoy) se dejan de comentar; el último día sí
                    var all = if (!sen) todos else todos.filter { (diasSorteo((prefsC.getString("link$it", "") ?: "").trim()) ?: 0L) >= 0L }
                    if (sen) {
                        // Solo los enlaces marcados con ☑ se turnan (si hay alguno marcado y con enlace)
                        val marcados = (prefsC.getString("s_alternar", "") ?: "").split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
                        val soloEsos = all.filter { it in marcados }
                        if (marcados.isNotEmpty() && soloEsos.isNotEmpty()) all = soloEsos
                    }
                    if (sen && prefsC.getBoolean("s_orden_fecha", true)) {
                        // Primero los sorteos que acaban antes; los que no tienen fecha, al final
                        all = all.sortedBy { diasSorteo((prefsC.getString("link$it", "") ?: "").trim()) ?: Long.MAX_VALUE }
                    }
                    if (sen && todos.isNotEmpty() && all.isEmpty()) {
                        redAlarm()
                        pausar(300_000L, "Los sorteos de todos tus enlaces ya terminaron (pon otro enlace o fecha)")
                        later(1000L)
                        return
                    }
                    if (sen) {
                        for (t in todos) {
                            val u = (prefsC.getString("link$t", "") ?: "").trim()
                            val d = diasSorteo(u) ?: continue
                            if (d < 0 && avisadosSorteo.add("fin$t")) {
                                toast(s, "⏹ El sorteo del enlace ${t + 1} ya terminó: lo dejo de comentar")
                                trace("  ⏹ sorteo terminado, enlace ${t + 1}: no se comenta")
                            } else if (d == 0L && avisadosSorteo.add("hoy$t")) {
                                toast(s, "⚠ Hoy es el último día del sorteo del enlace ${t + 1}")
                                trace("  ⚠ último día del sorteo, enlace ${t + 1}")
                            }
                        }
                    }
                    if (all.isEmpty()) false else {
                        // En las Sencilla se elige cuándo cambiar: en cada cuenta (0), al pasar todas (1) o nunca (2)
                        val turno = if (!BuildConfig.FLAVOR.startsWith("sencilla")) linkTurn++
                        else ReglasGuion.turnoEnlace(
                            s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getInt("s_enlace_modo", 0),
                            loop, accounts.size
                        )
                        val idx = all[turno % all.size]
                        s.openSavedLink(idx)
                    }
                }
            }
            if (!ok) {
                finish("No hay ningún enlace. Ponlo en «Enlaces del sorteo» del Etiquetador o en «Enlace 1» de la pantalla principal. Guion detenido.")
                return
            }
            aprenderAutor = true
            advance(maxOf(c.extra(), 3000L))
        }

        private fun tapImage(c: Cmd) {
            if (android.os.Build.VERSION.SDK_INT < 30 && ScreenCaptureService.instance == null) {
                finish("Falta el permiso de captura de pantalla. Abre Star App y pulsa ▶ Iniciar: te lo pedirá.")
                return
            }
            // «imagen 1 opcional»: si no aparece, se salta y el guion sigue (p. ej. la caja ya está abierta)
            val optional = c.arg.contains("opcional")
            val n = c.arg.trim().split(" ")[0].toIntOrNull() ?: 1
            // «imagen 1 opcional» (abrir comentarios): si la caja de comentarios ya está abierta no se toca nada, para no salirse sin querer
            if (optional && n == 1 && BuildConfig.FLAVOR.startsWith("sencilla") && findField() != null) {
                trace("  la caja de comentarios ya está abierta: sigo")
                advance(c.extra())
                return
            }
            val myTry = stepGen
            s.locateSavedImage(n) { pos0, missing ->
                if (myTry != stepGen || id != token || !running) return@locateSavedImage
                // Si la foto no coincide (por ejemplo por el fondo), el bocadillo y la flecha se buscan también por lo que son
                val pos = pos0 ?: if (missing) null else buttonFor(n)
                when {
                    missing -> finish("No encuentro la imagen $n. Añádela en la app. Guion detenido.")
                    pos != null -> {
                        // No tocar siempre en el mismo punto exacto: un poco al azar dentro del botón (hasta ±5 dp)
                        val jit = 5f * s.resources.displayMetrics.density
                        val tx = pos.first + ((Math.random() * 2 - 1) * jit).toFloat()
                        val ty = pos.second + ((Math.random() * 2 - 1) * jit).toFloat()
                        trace("  imagen $n encontrada: toco ${tx.toInt()},${ty.toInt()}")
                        val pick = checkMention
                        // Lo que ya se veía antes de publicar, para no confundirlo con un aviso nuevo
                        val before = if (pick != null) screenTexts().toSet() else emptySet()
                        s.tapAt(tx, ty)
                        if (pick != null) {
                            // Era «publicar» después de escribir menciones: mirar si Instagram lo ha publicado
                            checkMention = null
                            nextDue = System.currentTimeMillis() + 4000L
                            main.postDelayed({
                                if (myTry == stepGen && id == token && running) checkPosted(pick, before, c)
                            }, 3500L)
                        } else {
                            advance(c.extra())
                        }
                    }
                    optional -> {
                        trace("  imagen $n no está: sigo sin ella. En pantalla: ${describirPantalla()}")
                        advance(c.extra())
                    }
                    // Si tras varios intentos sigue sin verse la flecha, no se para ahí: se salta ese comentario y sigue
                    BuildConfig.FLAVOR.startsWith("sencilla") && esFlecha(n) && tries >= 10 -> {
                        trace("  no consigo ver la flecha: salto este comentario y sigo. En pantalla: ${describirPantalla()}")
                        if (checkMention != null) {
                            checkMention = null
                            removePubCount(s, s.lastUrl, current, ultimasMencionesPub) // no se llegó a publicar: no se cuenta
                            s.refreshBadge()
                        }
                        reabrir = true // antes de seguir se vuelve a abrir el enlace: así no se comenta en otra publicación
                        // Si se salió de la publicación, se vuelve al enlace y se repite ese comentario (hasta 3 veces seguidas)
                        val ini = (i downTo 0).firstOrNull { cmds[it].op == "imagen" && cmds[it].arg.trim().startsWith("1") }
                        if (ini != null && repeticiones < 3) {
                            repeticiones++
                            trace("  vuelvo al enlace y repito el comentario (vez $repeticiones)")
                            i = ini - 1
                            advance(2000L)
                            return@locateSavedImage
                        }
                        repeticiones = 0
                        saltadosSeguidos++
                        if (saltadosSeguidos >= 3) {
                            saltadosSeguidos = 0
                            buzz(s)
                            pausar(120_000L, "No consigue publicar (3 comentarios seguidos saltados)")
                            advance(1000L)
                            return@locateSavedImage
                        }
                        advance(c.extra())
                    }
                    else -> {
                        // La caja de comentarios (y la flecha) puede quedar escondida debajo del teclado:
                        // «atrás» solo baja el teclado, el comentario escrito se queda en la caja y se vuelve a buscar
                        if (esFlecha(n) && (tries == 1 || tries == 4 || tries == 8) && tecladoAbierto()) {
                            trace("  no veo la flecha: bajo el teclado, que puede estar tapando la caja")
                            s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                        } else {
                            nudgeToFind(n)
                        }
                        retry("la imagen $n en la pantalla")
                    }
                }
            }
        }

        /** ¿La imagen [n] es la flecha de publicar el comentario? */
        private fun esFlecha(n: Int): Boolean =
            StepStore.load(s).filter { it.type == "image" }.getOrNull(n - 1)?.value?.lowercase()?.contains("flecha") == true

        /**
         * Para las imágenes fijas: el bocadillo 💬 (abrir comentarios) y la flecha ➤ (publicar el comentario).
         * Si la foto no se reconoce en la pantalla, busca el botón de Instagram por su nombre o descripción.
         */
        private fun buttonFor(n: Int): Pair<Float, Float>? {
            val file = StepStore.load(s).filter { it.type == "image" }.getOrNull(n - 1)?.value?.lowercase() ?: return null
            val (_, h) = s.screenSize()
            val r = when {
                "bocadillo" in file -> findIg { t, _, node ->
                    node.viewIdResourceName?.let { it.endsWith("row_feed_button_comment") || it.endsWith("comment_button") } == true ||
                        t == "comentar" || t == "comment" || t == "comentarios" || t == "comments" }
                "flecha" in file -> {
                    // La caja de comentarios puede estar abajo (normal) o arriba (cuando Instagram abre la lista de menciones
                    // y la sube): el botón de publicar vale si está abajo o a la altura de la caja, a su derecha.
                    val fr = Rect()
                    val campo = findField()
                    val hayCampo = campo != null
                    if (campo != null) campo.getBoundsInScreen(fr)
                    fun juntoACaja(rr: Rect): Boolean =
                        hayCampo && Math.abs(rr.exactCenterY() - fr.exactCenterY()) < h * 0.07f && rr.exactCenterX() > fr.exactCenterX()
                    findIg { t, rr, node ->
                        (node.viewIdResourceName?.let { "post_button" in it || it.endsWith("send_button") } == true ||
                            t == "publicar" || t == "post" || t == "enviar" || t == "send") &&
                            (rr.exactCenterY() > h * 0.3f || juntoACaja(rr))
                    } ?: if (hayCampo) {
                        // Último recurso: el botón azul con la flecha, que en Instagram a veces NO tiene texto ni descripción.
                        // Se busca entre lo pulsable, dentro de la fila de la caja (no la fila de emojis de encima) y a su derecha;
                        // si hay varios, el que está más a la derecha.
                        val anchoPantalla = s.screenSize().first
                        var mejor: Rect? = null
                        for (root in windowRoots()) {
                            if (root.packageName?.toString() != INSTAGRAM) continue
                            fun recorrer(n: AccessibilityNodeInfo?, depth: Int) {
                                if (n == null || depth > 45) return
                                if (n.isVisibleToUser && n.isClickable && !n.isEditable) {
                                    val rr = Rect()
                                    n.getBoundsInScreen(rr)
                                    val enFila = rr.exactCenterY() >= fr.top - h * 0.01f && rr.exactCenterY() <= fr.bottom + h * 0.01f
                                    if (rr.width() > 0 && rr.height() > 0 && enFila &&
                                        rr.exactCenterX() > fr.exactCenterX() && rr.exactCenterX() > anchoPantalla * 0.7f &&
                                        (mejor == null || rr.exactCenterX() > mejor!!.exactCenterX())) mejor = rr
                                }
                                for (k in 0 until n.childCount) recorrer(n.getChild(k), depth + 1)
                            }
                            recorrer(root, 0)
                        }
                        mejor
                    } else null
                }
                else -> null
            } ?: return null
            trace("  imagen $n reconocida por su botón de Instagram")
            return Pair(r.exactCenterX(), r.exactCenterY())
        }

        /**
         * Si no se ve la imagen, a veces está un poco más abajo (por ejemplo al abrir el enlace):
         * baja la pantalla poco a poco unas veces y, si tampoco, vuelve a subir.
         * Con el teclado abierto no se desliza, para no escribir nada sin querer.
         */
        private fun nudgeToFind(n: Int) {
            val attempt = tries + 1
            val down = attempt == 2 || attempt == 4 || attempt == 6
            val up = attempt == 9 || attempt == 11 || attempt == 13 || attempt == 15
            if (!down && !up) return
            if (BuildConfig.FLAVOR.startsWith("sencilla") && esFlecha(n)) return
            val keyboard = try {
                s.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            } catch (e: Exception) { false }
            if (keyboard) return
            val (w, h) = s.screenSize()
            val x = w * 0.5f
            if (down) {
                trace("  no veo la imagen $n: bajo un poco la pantalla para buscarla")
                s.swipe(x, h * 0.68f, x, h * 0.46f, 550L)
            } else {
                trace("  sigo sin ver la imagen $n: vuelvo a subir un poco")
                s.swipe(x, h * 0.46f, x, h * 0.68f, 550L)
            }
        }

        /** Frases de Chris Botti sin repetir hasta haber usado todas. */
        private val soloPool = ArrayList<String>()

        /** «escribir solo frase»: escribe SOLO una frase (de tus frases; si no hay, de Chris Botti), sin menciones. */
        private fun writeOnlyPhrase(c: Cmd) {
            if (last != 0L) {
                val wait = last + MIN_GAP_MS - System.currentTimeMillis()
                if (wait > 0) { later(wait); return }
            }
            val f = findField()
            if (f == null) { retry("la caja de texto"); return }
            // Tus frases (las de «TUS FRASES» o las del Etiquetador); si no hay ninguna, las de Chris Botti
            if (soloPool.isEmpty()) soloPool.addAll(
                (s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("phrases", "") ?: "")
                    .lines().map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { chrisBottiPhrases(s) })
            if (soloPool.isEmpty()) {
                finish("No encuentro las frases de Chris Botti. Guion detenido.")
                return
            }
            val text = soloPool.removeAt((Math.random() * soloPool.size).toInt().coerceAtMost(soloPool.size - 1))
            if (!putText(f, text)) {
                retry("dónde escribir: Instagram no deja escribir en la caja")
                return
            }
            written(c, text, "solo:" + text, emptyList())
        }

        private fun writeMentions(c: Cmd) {
            if (c.arg.trim().split(" ").any { it.lowercase() == "solo" }) { writeOnlyPhrase(c); return }
            val prefs = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
            val friends = misMenciones(s).lines()
                .map { it.trim() }.filter { it.isNotEmpty() }
                .filter { it.removePrefix("@").lowercase() !in saltar }
                .map { if (it.startsWith("@")) it else "@$it" }.distinct()
            if (friends.isEmpty()) {
                finish("No hay menciones. Pon tus amigos en el cuadro de menciones. Guion detenido.")
                return
            }
            val allTokens0 = c.arg.trim().split(" ").filter { it.isNotEmpty() }
            // «frase»: pone SIEMPRE una frase (las tuyas o, si no hay, las fijas «Trono + bolso» del Etiquetador)
            val alwaysPhrase = allTokens0.any { it.lowercase() == "frase" || it.lowercase() == "frases" }
            // «sinfrase»: solo menciones, nunca frase
            val noPhrase = allTokens0.any { it.lowercase() == "sinfrase" }
            val allTokens = allTokens0.filter { it.lowercase() != "frase" && it.lowercase() != "frases" && it.lowercase() != "sinfrase" }
            // «lento 5-20»: algunas veces (la mitad, al azar) escribe poco a poco, tardando entre 5 y 20 segundos
            val slowAt = allTokens.indexOfFirst { it.lowercase() == "lento" }
            val tokens = if (slowAt < 0) allTokens else allTokens.subList(0, slowAt)
            val slowRange: Pair<Long, Long>? = if (slowAt < 0) null else
                parseSecs(allTokens.getOrNull(slowAt + 1)?.lowercase()?.removeSuffix("s")?.replace("s-", "-") ?: "5-20")
            val withCopied = tokens.firstOrNull()?.lowercase()?.startsWith("copiado") == true
            if (withCopied && comments.isEmpty()) {
                finish("No hay comentarios copiados. Pégalos en «TUS COMENTARIOS». Guion detenido.")
                return
            }
            val asked = tokens.lastOrNull()?.toIntOrNull()
            val n = (asked ?: prefs.getInt("mentionsN", 2)).coerceIn(1, 20).coerceAtMost(friends.size)
            if (last != 0L) {
                val wait = last + MIN_GAP_MS - System.currentTimeMillis()
                if (wait > 0) {
                    later(wait)
                    return
                }
            }
            // Combinación al azar que no se haya usado ya en esta tanda
            var pick: List<String> = emptyList()
            var key = ""
            var found = false
            for (attempt in 0 until 200) {
                pick = friends.shuffled().take(n)
                key = pick.sorted().joinToString(",")
                if (key !in usedCombos) { found = true; break }
            }
            if (!found) {
                // Sin límite: si se gastaron todas las combinaciones, se vuelve a empezar
                usedCombos.clear()
                pick = friends.shuffled().take(n)
                key = pick.sorted().joinToString(",")
            }
            val f = findField()
            if (f == null) {
                retry("la caja de texto")
                return
            }
            var text = pick.joinToString(" ")
            val phrases = if (withCopied) {
                // Un comentario copiado al azar, sin repetir hasta haber usado todos los de la lista
                if (pool.isEmpty()) pool.addAll(comments)
                listOf(pool.removeAt((Math.random() * pool.size).toInt().coerceAtMost(pool.size - 1)))
            } else {
                (prefs.getString("phrases", "") ?: "").lines().map { it.trim() }.filter { it.isNotEmpty() }
                    .ifEmpty { if (alwaysPhrase) fixedPhrases(s) else emptyList() }
            }
            val chance = if (withCopied || alwaysPhrase) 100 else prefs.getInt("phraseChance", 100).coerceIn(0, 100)
            if (!noPhrase && phrases.isNotEmpty() && Math.random() * 100 < chance) {
                val phrase = phrases[(Math.random() * phrases.size).toInt().coerceAtMost(phrases.size - 1)]
                val pos = prefs.getInt("phrasePos", 0)
                val before = if (pos == 2) Math.random() < 0.5 else pos == 0
                text = if (before) "$phrase $text" else "$text $phrase"
            }
            if (slowRange != null && Math.random() < 0.5) {
                val ms = slowRange.first + (Math.random() * (slowRange.second - slowRange.first + 1)).toLong()
                typeSlowly(c, f, text, ms, key, pick)
                return
            }
            if (!putText(f, text)) {
                if (tries == 0) toast(s, "Intento escribir: $text")
                retry("dónde escribir: Instagram no deja escribir en la caja")
                return
            }
            written(c, text, key, pick)
        }

        /** Escribe el texto poco a poco (letra a letra), tardando en total unos «ms» milisegundos. */
        private fun typeSlowly(c: Cmd, first: AccessibilityNodeInfo, text: String, ms: Long, key: String, pick: List<String>) {
            trace("  escribo despacio, en unos ${ms / 1000} s")
            showProgress("escribiendo despacio (${ms / 1000} s)")
            val gen = stepGen
            val step = (ms / text.length.coerceAtLeast(1)).coerceAtLeast(60L)
            nextDue = System.currentTimeMillis() + ms + 15_000L
            var k = 0
            fun tick() {
                if (gen != stepGen || id != token || !running) return
                k++
                val f = findField() ?: first
                if (!putText(f, text.substring(0, k.coerceAtMost(text.length)))) {
                    retry("dónde escribir: Instagram no deja escribir en la caja")
                    return
                }
                if (k >= text.length) {
                    written(c, text, key, pick)
                    return
                }
                // Un poco de variación entre letras, como al teclear
                main.postDelayed({ tick() }, (step * (0.5 + Math.random())).toLong())
            }
            tick()
        }

        /** El comentario ya está escrito en la caja. */
        private fun written(c: Cmd, text: String, key: String, pick: List<String>) {
            toast(s, "Escrito: $text")
            trace("  escrito: $text")
            usedCombos.add(key)
            checkMention = pick
            countComment(text)
            used++
            last = System.currentTimeMillis()
            showProgress()
            advance(c.extra())
        }

        /** Todos los textos que se ven en pantalla (menos lo que hay escrito en la caja). */
        private fun screenTexts(): List<String> {
            val out = ArrayList<String>()
            fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                if (n == null || depth > 40) return
                if (!n.isEditable) {
                    n.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
                    n.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
                }
                for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
            }
            try {
                for (w in s.windows) {
                    if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                    walk(w.root, 0)
                }
            } catch (e: Exception) {
                walk(s.rootInActiveWindow, 0)
            }
            return out
        }

        /**
         * Después de tocar «publicar»: si sale cualquier aviso o línea en rojo que antes no estaba,
         * quita de la lista a la persona que no deja que la mencionen (si se sabe cuál) y pasa a la siguiente cuenta.
         * Si es un aviso de bloqueo, se para como siempre.
         */
        private fun checkPosted(pick: List<String>, before: Set<String>, c: Cmd) {
            if (blocked()) {
                bloqueada(c)
                return
            }
            val texts = screenTexts()
            val err = texts.firstOrNull { t -> t !in before && t.lowercase().let { l -> NOT_POSTED_TEXTS.any { l.contains(it) } } }
            if (err != null) {
                notPosted(pick, err, c)
                return
            }
            // Sin aviso conocido: mirar si ha aparecido cualquier línea en rojo que antes no estaba
            if (s.redBefore) {
                posted(pick, c)
                return
            }
            val gen = stepGen
            nextDue = System.currentTimeMillis() + 10_000L
            s.checkRedText { red ->
                if (gen != stepGen || id != token || !running) return@checkRedText
                if (red) notPosted(pick, null, c) else posted(pick, c)
            }
        }

        private var repostPhase = 0

        /** «guardar»: pulsa el marcador 🔖 de la publicación, solo si todavía no está guardada. */
        private fun savePost(c: Cmd) {
            val (_, h) = s.screenSize()
            val yaGuardada = findIg { t, r, n ->
                r.exactCenterY() > h * 0.15f && (t.startsWith("quitar de guardad") || t.startsWith("quitar de los guardad") ||
                    t.startsWith("eliminar de guardad") || t.startsWith("eliminar de los guardad") || t.startsWith("unsave") ||
                    t == "guardado" || t.startsWith("remove") && t.contains("saved") || t == "saved" ||
                    (n.viewIdResourceName?.contains("save") == true && (n.isSelected || n.isChecked)))
            } != null
            // Lo guardó esta app antes para esta publicación: no vuelve a pulsar (si lo volviera a pulsar, la quitaría)
            val idPub = ReglasGuion.idPublicacion(s.lastUrl)
            val prefsCfg = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
            val guardadasAntes = (prefsCfg.getString("pubs_guardadas", "") ?: "").lines().filter { it.isNotBlank() }
            val yaPorMemoria = idPub != null && idPub in guardadasAntes
            if (yaGuardada || yaPorMemoria) {
                trace("  la publicación ya está guardada: no la toco")
                advance(c.extra()); return
            }
            val boton = findIg { t, r, n ->
                r.exactCenterY() > h * 0.15f && r.bottom <= h &&
                    (n.viewIdResourceName?.endsWith("row_feed_button_save") == true || t == "guardar" || t == "save" ||
                        t == "añadir a guardados" || t == "add to saved")
            }
            if (boton == null) {
                if (tries < 2) {
                    tries++
                    s.swipe(s.screenSize().first * 0.5f, h * 0.7f, s.screenSize().first * 0.5f, h * 0.55f, 400L)
                    later(1500L); return
                }
                trace("  no veo el botón de guardar 🔖: sigo. En pantalla: ${describirPantalla()}")
                advance(c.extra()); return
            }
            trace("  guardo la publicación 🔖")
            if (idPub != null) {
                prefsCfg.edit().putString("pubs_guardadas", (guardadasAntes + idPub).distinct().takeLast(500).joinToString("\n")).apply()
            }
            s.tapAt(boton.exactCenterX(), boton.exactCenterY())
            advance(maxOf(c.extra(), 1200L))
        }

        /** «repost»: «Volver a publicar» la publicación (las flechas 🔁), solo si todavía no se ha hecho. */
        private fun repostPost(c: Cmd) {
            val (w, h) = s.screenSize()
            when (repostPhase) {
                0 -> {
                    val hecho = findIg { t, r, n ->
                        r.exactCenterY() > h * 0.15f && (t.startsWith("deshacer") && t.contains("publica") || t.startsWith("undo repost") ||
                            t.startsWith("eliminar la publicación vuelta") || t.contains("has vuelto a publicar") || t.contains("you reposted") ||
                            ((t.contains("volver a publicar") || t.contains("repost") || t.contains("republicar")) && n.isSelected))
                    }
                    if (hecho != null) {
                        trace("  ya la volviste a publicar: no la toco")
                        advance(c.extra()); return
                    }
                    val boton = findIg { t, r, n ->
                        r.exactCenterY() > h * 0.15f && r.bottom <= h && !n.isEditable && t.length < 40 &&
                            (t == "volver a publicar" || t == "repost" || t == "republicar" || t.startsWith("volver a publicar") ||
                                n.viewIdResourceName?.let { it.endsWith("row_feed_button_repost") || it.endsWith("repost_button") } == true)
                    }
                    if (boton == null) {
                        if (tries < 2) {
                            tries++
                            s.swipe(w * 0.5f, h * 0.7f, w * 0.5f, h * 0.55f, 400L)
                            later(1500L); return
                        }
                        trace("  no veo el botón de volver a publicar 🔁: sigo. En pantalla: ${describirPantalla()}")
                        advance(c.extra()); return
                    }
                    trace("  pulso volver a publicar 🔁")
                    s.tapAt(boton.exactCenterX(), boton.exactCenterY())
                    repostPhase = 1
                    tries = 0
                    later(2000L)
                }
                else -> {
                    // A veces sale una ventana para confirmar (o añadir una nota): se confirma
                    val confirmar = findIg { t, r, n ->
                        !n.isEditable && r.exactCenterY() > h * 0.4f &&
                            (t == "volver a publicar" || t == "repost" || t == "publicar" || t == "compartir" || t == "republicar")
                    }
                    repostPhase = 0
                    if (confirmar != null && tries == 0) {
                        trace("  confirmo volver a publicar")
                        s.tapAt(confirmar.exactCenterX(), confirmar.exactCenterY())
                    }
                    advance(maxOf(c.extra(), 1500L))
                }
            }
        }

        /** Cuentas seguidas con aviso de bloqueo sin ningún comentario bien publicado entre medias. */
        private var bloqueosSeguidos = 0

        /**
         * Aviso de bloqueo o límite de Instagram (pantalla roja): se cierra el aviso y se cambia de cuenta.
         * Solo se para del todo si les pasa a 3 cuentas seguidas (o si no hay cambio de cuenta en el guion).
         */
        private fun bloqueada(c: Cmd) {
            bloqueosSeguidos++
            redAlarm()
            trace("  ⛔ aviso de bloqueo o límite en @${current ?: "?"} ($bloqueosSeguidos seguidas). En pantalla: ${describirPantalla()}")
            val hayCambio = (0 until cmds.size).any { cmds[it].op == "irperfil" }
            if (!hayCambio || bloqueosSeguidos >= 3) {
                // No se para del todo: cierra el aviso, espera 30 minutos y sigue
                val ok0 = findIg { t, _, n -> !n.isEditable && t in setOf("ok", "aceptar", "entendido", "cerrar", "vale", "ignorar", "dismiss", "close") }
                if (ok0 != null) s.tapAt(ok0.exactCenterX(), ok0.exactCenterY()) else s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                bloqueosSeguidos = 0
                pausar(30 * 60_000L, "Instagram muestra un aviso de bloqueo o límite" + (if (hayCambio) " en 3 cuentas seguidas" else ""))
                later(1000L)
                return
            }
            // Cerrar el aviso
            current?.let { c0 ->
                val pb = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
                // Se apunta la hora del bloqueo: esa cuenta se salta solo 3 horas
                val ahoraB = System.currentTimeMillis()
                val prev = (pb.getString("bloqueadas_3h", "") ?: "").lines()
                    .filter { (it.substringBefore("|").toLongOrNull() ?: 0L) > ahoraB - 3 * 3600_000L && it.substringAfter("|") != c0.lowercase() }
                pb.edit().putString("bloqueadas_3h", (prev + "$ahoraB|${c0.lowercase()}").joinToString("\n")).apply()
            }
            val ok = findIg { t, _, n -> !n.isEditable && t in setOf("ok", "aceptar", "entendido", "cerrar", "vale", "ignorar", "dismiss", "close") }
            if (ok != null) s.tapAt(ok.exactCenterX(), ok.exactCenterY())
            else s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            toast(s, "Aviso de bloqueo en ${current ?: "esta cuenta"}: cambio de cuenta")
            val j = (i + 1 until cmds.size).firstOrNull { cmds[it].op == "irperfil" }
                ?: (0 until cmds.size).first { cmds[it].op == "irperfil" }
            trace("  cambio de cuenta por el aviso de bloqueo")
            tries = 0
            swipes = null
            sharePhase = 0
            fmPhase = 0
            repostPhase = 0
            i = j
            later(2500L)
        }

        /** El comentario se ha publicado bien: se apunta para comprobar luego, desde otra cuenta, si se ve. */
        private fun posted(pick: List<String>, c: Cmd) {
            bloqueosSeguidos = 0
            postedBy = current
            postedHandles = pick
            postedUrl = s.lastUrl
            advance(c.extra())
        }

        /**
         * «comprobar»: con los comentarios abiertos y otra cuenta, los ordena por «Los más recientes» y busca
         * el último comentario que publicó la cuenta anterior. Apunta si se ve o no (🐞 Informe y 📊 Registro).
         */
        private fun checkVisible(c: Cmd) {
            val (_, h) = s.screenSize()
            fun tap(r: Rect) = s.tapAt(r.exactCenterX(), r.exactCenterY())
            when (visPhase) {
                0 -> {
                    if (postedHandles.isEmpty()) {
                        trace("  todavía no hay ningún comentario que comprobar")
                        advance(c.extra()); return
                    }
                    if (postedUrl != s.lastUrl) {
                        trace("  el último comentario era de otra publicación: no lo compruebo")
                        advance(c.extra()); return
                    }
                    if (postedBy != null && postedBy == current) {
                        trace("  sigo con la misma cuenta que comentó: desde ella siempre se ve, no lo compruebo")
                        advance(c.extra()); return
                    }
                    val sort = findIg { t, r, _ -> r.exactCenterY() < h * 0.6f && t in setOf("para ti", "for you", "más relevantes", "most relevant", "relevantes", "más relevante") }
                    if (sort != null) {
                        tap(sort)
                        visPhase = 1
                        later(2000L)
                    } else {
                        visPhase = 2
                        later(500L)
                    }
                }
                1 -> {
                    val recent = findIg { t, _, _ -> t in setOf("los más recientes", "más recientes", "most recent", "newest", "recientes", "más nuevos") }
                    if (recent != null) tap(recent)
                    visPhase = 2
                    tries = 0
                    later(3000L)
                }
                2 -> {
                    val want = postedHandles.map { it.lowercase() }
                    val seen = screenTexts().any { t -> val l = t.lowercase(); want.all { l.contains(it) } }
                    if (!seen && tries < 2) {
                        tries++
                        later(2500L)
                        return
                    }
                    val who = postedBy?.let { "@$it" } ?: "la cuenta anterior"
                    val from = current?.let { "@$it" } ?: "otra cuenta"
                    val line = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(java.util.Date()) +
                        " " + who + ": " + (if (seen) "SE VE ✅" else "NO SE VE ❌") + " (mirado desde $from)"
                    trace("  ¿se ve el comentario de $who?: " + (if (seen) "sí ✅" else "no lo encuentro ❌"))
                    toast(s, if (seen) "El comentario de $who se ve ✅" else "No veo el comentario de $who ❌")
                    val p = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
                    val old = (p.getString("visibilidad", "") ?: "").lines().filter { it.isNotBlank() }
                    p.edit().putString("visibilidad", (old + line).takeLast(60).joinToString("\n")).apply()
                    postedHandles = emptyList()
                    visPhase = 0
                    advance(c.extra())
                }
            }
        }

        /** Ha salido algo en rojo al publicar: quitar la mención culpable (si se sabe) y pasar a la siguiente cuenta. */
        private fun notPosted(pick: List<String>, err: String?, c: Cmd) {
            trace("  ⚠ ha salido un aviso en rojo al publicar" + (if (err != null) ": «${err.take(150)}»" else ""))
            redAlarm()
            if (err == null) {
                findField()?.let { f -> if ((f.text?.length ?: 0) > 0) putText(f, "") }
                switchNow(c)
                return
            }
            // ¿Por culpa de quién? La persona que sale en el aviso o, si solo había una mención y el aviso habla de menciones, esa.
            val low = err.lowercase()
            val aboutMention = MENTION_ERROR_HINTS.any { low.contains(it) }
            var culprit = if (aboutMention) pick.filter { low.contains(it.removePrefix("@").lowercase()) } else emptyList()
            if (culprit.isEmpty() && pick.size == 1 && aboutMention) culprit = pick
            if (culprit.isNotEmpty()) removeMentions(culprit)
            // Borrar lo que quede escrito y cambiar de cuenta
            findField()?.let { f -> if ((f.text?.length ?: 0) > 0) putText(f, "") }
            switchNow(c)
        }

        /** Suena (el tono de notificación del móvil) y vibra cuando salen letras rojas. */
        private fun redAlarm() {
            val mudo = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getBoolean("s_aviso_mudo", false)
            if (!mudo) try {
                val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                android.media.RingtoneManager.getRingtone(s, uri)?.play()
            } catch (e: Exception) {
            }
            if (!mudo) try {
                val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 100)
                tg.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 600)
                main.postDelayed({ try { tg.release() } catch (e: Exception) {} }, 1500L)
            } catch (e: Exception) {
            }
            try {
                val v = s.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
                v.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
            } catch (e: Exception) {
            }
        }

        /** Salta al cambio de cuenta del guion (si no hay, sigue con el paso siguiente). */
        private fun switchNow(c: Cmd) {
            val j = (i + 1 until cmds.size).firstOrNull { cmds[it].op == "irperfil" }
            if (j == null) {
                advance(c.extra())
                return
            }
            toast(s, "Ha salido un aviso en rojo: paso a la siguiente cuenta")
            trace("  paso a la siguiente cuenta")
            tries = 0
            swipes = null
            i = j
            later(1500L)
        }

        /** Menciones que no dejan mencionarlas: se saltan durante este guion (las menciones fijas no se borran). */
        private val saltar = HashSet<String>()

        /** Quita personas de la lista de menciones (y las apunta en «no_mencionar»). */
        private fun removeMentions(handles: List<String>) {
            val prefs = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
            val bad = handles.map { it.removePrefix("@").lowercase() }.toSet()
            val keep = (prefs.getString("friends", "") ?: "").lines()
                .filter { it.trim().removePrefix("@").lowercase() !in bad }
            // Con las menciones fijas no se borra a nadie de tu lista: solo se salta mientras dure el guion
            if (prefs.getBoolean("menciones_fijas_on", true) && !(prefs.getString("menciones_fijas", "") ?: "").isBlank()) {
                saltar.addAll(bad)
                toast(s, "Salto a ${handles.joinToString(" ")} en esta vuelta (no deja que la mencionen). Tus menciones fijas no cambian.")
                trace("  salto en esta vuelta: ${handles.joinToString(" ")} (tus menciones fijas no se tocan)")
                return
            }
            val old = (prefs.getString("no_mencionar", "") ?: "").lines().filter { it.isNotBlank() }
            prefs.edit()
                .putString("friends", keep.joinToString("\n"))
                .putString("no_mencionar", (old + handles).distinct().joinToString("\n"))
                .apply()
            toast(s, "Quito de tus menciones: ${handles.joinToString(" ")} (no deja que la mencionen)")
            trace("  quito de la lista de menciones: ${handles.joinToString(" ")}")
        }

        /** Si la cuenta actual ya llegó al límite de hoy, salta al cambio de cuenta. Devuelve true si ha saltado. */
        private fun overLimit(): Boolean {
            val who = current ?: return false
            val bloqueadaHoy = BuildConfig.FLAVOR.startsWith("sencilla") &&
                (s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("bloqueadas_3h", "") ?: "").lines().any {
                    it.substringAfter("|") == who.lowercase() && (it.substringBefore("|").toLongOrNull() ?: 0L) > System.currentTimeMillis() - 3 * 3600_000L
                }
            if (!bloqueadaHoy && (dailyLimit <= 0 || todayCount(s, who) < dailyLimit)) return false
            val j = (i + 1 until cmds.size).firstOrNull { cmds[it].op == "irperfil" }
            skipsInARow++
            val total = if (accounts.isNotEmpty()) accounts.size else maxOf(visited.size, 2)
            if (j == null || skipsInARow > total) {
                skipsInARow = 0
                pausar(10 * 60_000L, if (bloqueadaHoy) "Todas las cuentas están bloqueadas por Instagram (hace menos de 3 horas)" else "Todas las cuentas han hecho ya $dailyLimit comentarios hoy")
                later(1000L)
                return true
            }
            toast(s, if (bloqueadaHoy) "$who está bloqueada (hace menos de 3 horas): paso a la siguiente cuenta" else "$who ya hizo $dailyLimit comentarios hoy: paso a la siguiente cuenta")
            tries = 0
            swipes = null
            i = j
            later(600L)
            return true
        }

        private fun countComment(text: String) {
            skipsInARow = 0
            recoveries = 0
            repeticiones = 0
            saltadosSeguidos = 0
            val who = current
            if (who == null) pending++ else addCount(s, who)
            addPubCount(s, s.lastUrl, who)
            s.refreshBadge()
            // Menciones de este comentario (@nombre)
            val handles = Regex("@[A-Za-z0-9._]+").findAll(text).map { it.value.trimEnd('.') }.toList()
            mentionsRun += handles.size
            addMentions(s, who, handles)
            ultimasMencionesPub = handles.size
            addPubMentions(s, s.lastUrl, who, handles.size)
        }

        /** Toca la cuenta [name] de la lista como lo haría un dedo y luego comprueba que Instagram ha cambiado. */
        private fun startSwitch(name: String, x: Float, y: Float) {
            trace("  toco el nombre de la cuenta $name en ${x.toInt()},${y.toInt()}")
            showProgress("cambiando a $name")
            s.fingerTap(x, y)
            pendingSwitch = Triple(name, x, y)
            switchChecks = 0
            later(2600L)
        }

        /** Después de tocar una cuenta: si la lista se ha cerrado, el cambio está hecho; si no, se vuelve a tocar. */
        private fun verifySwitch(c: Cmd) {
            val (name, x, y) = pendingSwitch ?: return
            val g = stepGen
            checkListOpen { open ->
                if (g != stepGen || id != token || !running) return@checkListOpen
                if (!open) {
                    trace("  la lista se ha cerrado: cambio hecho")
                    pendingSwitch = null
                    switchedTo(name)
                    advance(c.extra())
                } else if (switchChecks < 2) {
                    switchChecks++
                    // Siempre en el NOMBRE de la cuenta (nunca en su foto): la segunda vez un poco más a la derecha
                    val (w, _) = s.screenSize()
                    val tx = if (switchChecks == 1) x else minOf(x + w * 0.10f, w * 0.85f)
                    trace("  la lista sigue abierta: vuelvo a tocar el nombre $name (vez ${switchChecks + 1}) en ${tx.toInt()},${y.toInt()}")
                    s.fingerTap(tx, y, 220L)
                    later(3000L)
                } else {
                    trace("  no consigo cambiar a $name: pruebo con otra cuenta")
                    pendingSwitch = null
                    visited.add(name)
                    retry("cómo cambiar a la cuenta $name")
                }
            }
        }

        /** Ya estamos en la cuenta [name]. */
        private fun switchedTo(name: String) {
            recoveries = 0
            trace("  CAMBIO A LA CUENTA $name")
            current = name
            used = 0
            reopens = 0
            cuentaMirada = false
        }

        /** La lista de cuentas no está: se vuelve al paso de abrirla (como mucho 2 veces seguidas). */
        private fun reopenList() {
            if (reopens < 2 && i > 0 && cmds[i - 1].op == "abrirlista") {
                reopens++
                trace("  vuelvo a abrir la lista de cuentas (vez $reopens)")
                i -= 1
                tries = 0
                listPhase = 0
                tracedAt = -1
                later(500L)
            } else {
                recover("la lista de cuentas")
            }
        }

        /**
         * «cuenta siguiente» sin línea «cuentas»: lee los nombres de la lista de cuentas de Instagram
         * y pulsa el primero que no se haya usado en esta ronda. Cuando se han usado todas, empieza otra ronda.
         */
        private fun autoAccount(c: Cmd) {
            val list = accountListNames()
            if (list == null) {
                // Este móvil no da los nombres por accesibilidad: se lee la pantalla como una foto
                val myTry = stepGen
                s.readScreen { lines ->
                    if (myTry != stepGen || id != token || !running) return@readScreen
                    if (lines != null && autoAccountOcr(c, lines)) return@readScreen
                    trace("  no veo la lista de cuentas. Leo: " + (lines?.take(14)?.joinToString(" | ") { it.first } ?: "no puedo leer la pantalla"))
                    // La lista no está abierta (o se ha cerrado): se vuelve a abrir
                    if (tries >= 5) reopenList() else retry("la lista de cuentas de Instagram")
                }
                return
            }
            trace("  lista (accesibilidad): " + list.joinToString(", ") { it.first })
            if (current == null) {
                // La primera de la lista es la cuenta en la que estamos
                list.firstOrNull()?.first?.let { first ->
                    current = first
                    if (pending > 0) repeat(pending) { addCount(s, first) }
                    pending = 0
                }
            }
            current?.let { visited.add(it) }
            var target = list.map { it.first }.firstOrNull { it !in visited }
            val spot = Rect().also { list.last().second.getBoundsInScreen(it) }
            if (target == null && scrolls < 3) {
                // Puede que haya más cuentas más abajo
                scrolls++
                trace("  ya usé todas las cuentas que se ven: bajo por la lista")
                scrollList(true, spot)
                later(1200L)
                return
            }
            if (target == null) {
                // Ronda terminada: se vuelve a empezar por las demás
                visited.clear()
                current?.let { visited.add(it) }
                if (scrolls > 0) {
                    scrolls = 0
                    trace("  ronda terminada: vuelvo arriba de la lista")
                    scrollList(false, spot); scrollList(false, spot); scrollList(false, spot)
                    later(1200L)
                    return
                }
                target = list.map { it.first }.firstOrNull { it !in visited }
            }
            if (target == null) {
                recover("otra cuenta en la lista de cuentas")
                return
            }
            scrolls = 0
            val node = list.first { it.first == target }.second
            val r = Rect()
            node.getBoundsInScreen(r)
            visited.add(target)
            toast(s, "Cambio a la cuenta $target")
            startSwitch(target, r.exactCenterX(), r.exactCenterY())
        }

        /** Igual que [autoAccount] pero con el texto leído de la pantalla. Devuelve false si la lista no está abierta. */
        private fun autoAccountOcr(c: Cmd, lines: List<Pair<String, Rect>>): Boolean {
            val names = accountColumn(lines) ?: return false
            trace("  lista (leída de la pantalla): " + names.joinToString(", ") { it.first })
            if (current == null) {
                current = names.first().first
                if (pending > 0) repeat(pending) { addCount(s, names.first().first) }
                pending = 0
            }
            current?.let { visited.add(it) }
            fun seen(n: String) = visited.any { it.equals(n, ignoreCase = true) }
            var target = names.firstOrNull { !seen(it.first) }
            val spot = names.last().second
            if (target == null && scrolls < 3) {
                scrolls++
                trace("  ya usé todas las cuentas que se ven: bajo por la lista")
                scrollList(true, spot)
                later(1200L)
                return true
            }
            if (target == null) {
                visited.clear()
                current?.let { visited.add(it) }
                if (scrolls > 0) {
                    scrolls = 0
                    trace("  ronda terminada: vuelvo arriba de la lista")
                    scrollList(false, spot); scrollList(false, spot); scrollList(false, spot)
                    later(1200L)
                    return true
                }
                target = names.firstOrNull { !seen(it.first) }
            }
            if (target == null) {
                recover("otra cuenta en la lista de cuentas")
                return true
            }
            scrolls = 0
            visited.add(target.first)
            toast(s, "Cambio a la cuenta ${target.first}")
            startSwitch(target.first, target.second.exactCenterX(), target.second.exactCenterY())
            return true
        }

        /**
         * Si la lista de cuentas de Instagram está abierta, los nombres que se ven (de arriba abajo) con su texto;
         * si no está abierta, null.
         */
        private fun accountListNames(): List<Pair<String, AccessibilityNodeInfo>>? {
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                val items = ArrayList<Triple<String, Rect, AccessibilityNodeInfo>>()
                fun walk(n: AccessibilityNodeInfo?) {
                    if (n == null) return
                    val t = (n.text ?: n.contentDescription)?.toString()?.trim() ?: ""
                    if (t.isNotEmpty() && n.isVisibleToUser) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.width() > 0 && r.height() > 0) items.add(Triple(t, r, n))
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k))
                }
                walk(root)
                val col = accountColumn(items.map { Pair(it.first, it.second) }) ?: continue
                return col.mapNotNull { c ->
                    items.firstOrNull { it.second == c.second && it.first.trim().removePrefix("@") == c.first }
                        ?.let { Pair(c.first, it.third) }
                }
            }
            return null
        }

        private fun write(c: Cmd) {
            if (overLimit()) return
            val low = c.arg.lowercase()
            if (low.startsWith("solo frase")) {
                writeOnlyPhrase(c)
                return
            }
            if (low.startsWith("menciones") || (low.startsWith("copiado") && low.contains("mencion"))) {
                writeMentions(c)
                return
            }
            val word = if (low.startsWith("copiado")) "azar" else low
            val isRandom = word == "azar"
            val isList = word == "lista" || isRandom
            // Comprueba que hay una caja donde escribir antes de elegir el comentario, para no gastar ninguno
            if (findField() == null) {
                retry("la caja de texto")
                return
            }
            var text = c.arg
            if (isList) {
                if (comments.isEmpty() || (!isRandom && commentIdx >= comments.size)) {
                    finish("Se acabaron los comentarios de tu lista")
                    return
                }
                if (last != 0L) {
                    val wait = last + MIN_GAP_MS - System.currentTimeMillis()
                    if (wait > 0) {
                        later(wait)
                        return
                    }
                }
                if (isRandom) {
                    // Al azar, sin repetir hasta haber usado todos los de la lista
                    if (pool.isEmpty()) pool.addAll(comments)
                    text = pool.removeAt((Math.random() * pool.size).toInt().coerceAtMost(pool.size - 1))
                } else {
                    text = comments[commentIdx]
                }
            }
            val f = findField()
            if (f == null) {
                retry("la caja de texto")
                return
            }
            if (!putText(f, text)) {
                if (tries == 0) toast(s, "Intento escribir: $text")
                retry("dónde escribir: Instagram no deja escribir en la caja")
                return
            }
            toast(s, "Escrito: $text")
            trace("  escrito: $text")
            countComment(text)
            if (isList) {
                commentIdx++
                used++
                last = System.currentTimeMillis()
                showProgress()
            }
            advance(c.extra())
        }

        /** «500,1200» (píxeles) o «90%,95%» (porcentaje del ancho y del alto de la pantalla). Null si no es una posición. */
        private fun parsePoint(arg: String): Pair<Float, Float>? {
            val xy = arg.split(",")
            if (xy.size != 2) return null
            fun one(text: String, total: Int): Float? {
                val v = text.trim()
                return if (v.endsWith("%")) {
                    v.dropLast(1).trim().toFloatOrNull()?.let { it.coerceIn(0f, 100f) / 100f * total }
                } else {
                    v.toFloatOrNull()
                }
            }
            val size = s.screenSize()
            val x = one(xy[0], size.first) ?: return null
            val y = one(xy[1], size.second) ?: return null
            return Pair(x, y)
        }

        private fun tapTarget(arg: String): Boolean {
            val p = parsePoint(arg)
            if (p != null) {
                s.tapAt(p.first, p.second)
                return true
            }
            val root = s.rootInActiveWindow ?: return false
            val node = root.findAccessibilityNodeInfosByText(arg)
                ?.firstOrNull { it.isVisibleToUser } ?: return false
            var n: AccessibilityNodeInfo? = node
            while (n != null && !n.isClickable) n = n.parent
            if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            val r = Rect()
            node.getBoundsInScreen(r)
            s.tapAt(r.exactCenterX(), r.exactCenterY())
            return true
        }

        /**
         * Escribe el texto en la caja y comprueba que de verdad se ha escrito.
         * Si Instagram no lo acepta, lo pega como desde el portapapeles; y si aun así no, prueba en las demás ventanas.
         */
        private fun putText(first: AccessibilityNodeInfo, text: String): Boolean {
            val want = text.trim()
            fun has(n: AccessibilityNodeInfo): Boolean {
                n.refresh()
                return (n.text?.toString() ?: "").contains(want)
            }
            fun tryOn(n: AccessibilityNodeInfo): Boolean {
                n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val b = Bundle()
                b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
                if (has(n)) return true
                try {
                    val cm = s.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("comentario", text))
                    n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                } catch (e: Exception) {
                }
                return has(n)
            }
            val f = findField() ?: first
            if (tryOn(f)) return true
            try {
                for (w in s.windows) {
                    if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                    val r = w.root ?: continue
                    val focused = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    val e = if (okField(focused)) focused else findEditable(r)
                    if (e != null && e != f && tryOn(e)) return true
                }
            } catch (e: Exception) {
            }
            return false
        }

        /**
         * «mirar»: baja por los comentarios unas cuantas veces y vuelve a subir, con pausas al azar, como una persona.
         * «mirar 3» = 3 deslizamientos hacia abajo; «mirar azar» = solo la mitad de las veces.
         */
        private fun look(c: Cmd) {
            if (swipes == null) {
                val a = c.arg.trim().lowercase()
                if (a.startsWith("azar") && Math.random() < 0.5) {
                    advance(c.extra())
                    return
                }
                val n = (a.filter { it.isDigit() }.toIntOrNull() ?: (2 + (Math.random() * 3).toInt())).coerceIn(1, 10)
                val plan = ArrayDeque<Boolean>()
                repeat(n) { plan.add(true) }
                repeat(n) { plan.add(false) }
                swipes = plan
                // Con el teclado abierto se cierra primero, para no deslizar sobre el teclado
                val keyboard = try {
                    s.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                } catch (e: Exception) { false }
                if (keyboard) {
                    s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    later(900L)
                    return
                }
            }
            val down = swipes?.removeFirstOrNull()
            if (down == null) {
                advance(c.extra())
                return
            }
            val (w, h) = s.screenSize()
            val x = w * (0.42f + (Math.random() * 0.16).toFloat())
            val ms = 300L + (Math.random() * 300).toLong()
            if (down) {
                // Dedo hacia arriba: se ven comentarios de más abajo
                s.swipe(x, h * 0.66f, x, h * (0.34f + (Math.random() * 0.06).toFloat()), ms)
            } else {
                // Dedo hacia abajo (un poco menos, para no cerrar los comentarios)
                s.swipe(x, h * 0.34f, x, h * (0.56f + (Math.random() * 0.04).toFloat()), ms)
            }
            later(900L + (Math.random() * 1600).toLong())
        }

        /**
         * «inicio»: sale a la pantalla principal de Instagram, baja y sube por las publicaciones un rato
         * (con pausas al azar) y sigue. «inicio azar» = solo la mitad de las veces.
         * Después en el guion conviene poner «enlace» para volver a la publicación del sorteo.
         */
        private fun feed(c: Cmd) {
            when (feedPhase) {
                0 -> {
                    if (c.arg.trim().lowercase().startsWith("azar") && Math.random() < 0.5) {
                        advance(c.extra())
                        return
                    }
                    feedPhase = 1
                    tries = 0
                    later(200L)
                }
                1 -> {
                    // Atrás hasta ver la barra de abajo de Instagram (si se sale de Instagram, lo vuelve a abrir)
                    if (profileIcon() != null || tries >= 4) {
                        val home = homeIcon()
                        trace(if (home != null) "  en Inicio: toco la casita y bajo por las publicaciones" else "  no veo la casita; bajo por lo que haya")
                        home?.let { s.tapAt(it.first, it.second) }
                        val plan = ArrayDeque<Boolean>()
                        repeat(3 + (Math.random() * 4).toInt()) { plan.add(true) }
                        repeat(1 + (Math.random() * 3).toInt()) { plan.add(false) }
                        swipes = plan
                        feedPhase = 2
                        later(2000L)
                        return
                    }
                    tries++
                    if (tries == 1) {
                        s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                        later(1000L)
                    } else {
                        openInstagramHome()
                        later(4500L)
                    }
                }
                else -> {
                    val down = swipes?.removeFirstOrNull()
                    if (down == null) {
                        advance(c.extra())
                        return
                    }
                    val (w, h) = s.screenSize()
                    val x = w * (0.40f + (Math.random() * 0.20).toFloat())
                    val ms = 280L + (Math.random() * 320).toLong()
                    if (down) s.swipe(x, h * 0.74f, x, h * (0.26f + (Math.random() * 0.08).toFloat()), ms)
                    else s.swipe(x, h * 0.30f, x, h * (0.68f + (Math.random() * 0.06).toFloat()), ms)
                    // Se para un poco en cada publicación, como si la mirara
                    later(1500L + (Math.random() * 3500).toLong())
                }
            }
        }

        /**
         * «megusta»: da me gusta a la publicación abierta solo si el corazón no está rojo (si ya está, no lo toca,
         * para no quitarlo). Si no ve el corazón, sigue con el guion.
         */
        private fun likePost(c: Cmd) {
            val (w, h) = s.screenSize()
            val liked = listOf("ya no me gusta", "te gusta", "unlike", "liked")
            val unliked = listOf("me gusta", "like")
            var target: Rect? = null
            var already = false
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                val byId = try { root.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/row_feed_button_like") } catch (e: Exception) { null }
                for (n in byId ?: emptyList()) {
                    if (!n.isVisibleToUser) continue
                    val d = (n.contentDescription?.toString() ?: "").trim().lowercase()
                    val r = Rect()
                    n.getBoundsInScreen(r)
                    if (r.width() <= 0 || r.top < 0 || r.bottom > h) continue
                    if (n.isSelected || n.isChecked || liked.any { d == it }) { already = true; break }
                    if (target == null) target = r
                }
                if (already || target != null) break
                // Sin el nombre interno: el corazón de la publicación está a la izquierda (los de los comentarios, a la derecha)
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 40 || already) return
                    val d = (n.contentDescription?.toString() ?: "").trim().lowercase()
                    if (d.isNotEmpty() && n.isVisibleToUser) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.width() > 0 && r.exactCenterX() < w * 0.3f && r.top >= 0 && r.bottom <= h) {
                            if (liked.any { d == it } || n.isSelected) already = true
                            else if (target == null && unliked.any { d == it }) target = r
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
                if (already || target != null) break
            }
            if (already) {
                trace("  el corazón ya está rojo: no lo toco")
                advance(c.extra())
                return
            }
            val t = target
            if (t == null) {
                if (tries < 3) {
                    tries++
                    later(1500L)
                } else {
                    // Sin corazón a la vista: doble toque en la foto o el vídeo (da me gusta y nunca lo quita)
                    var media: Rect? = null
                    for (root in windowRoots()) {
                        if (root.packageName?.toString() != INSTAGRAM) continue
                        for (idn in listOf("row_feed_photo_imageview", "zoomable_view_container", "carousel_media_group", "clips_video_container", "media_group")) {
                            val l = try { root.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/$idn") } catch (e: Exception) { null }
                            val n = l?.firstOrNull { it.isVisibleToUser } ?: continue
                            val r = Rect(); n.getBoundsInScreen(r)
                            val vis = Rect(r.left, maxOf(r.top, (h * 0.12f).toInt()), r.right, minOf(r.bottom, (h * 0.85f).toInt()))
                            if (vis.width() > w * 0.3f && vis.height() > h * 0.1f) { media = vis; break }
                        }
                        if (media != null) break
                    }
                    val m = media
                    if (m != null) {
                        trace("  no veo el corazón: doy me gusta con doble toque en la foto")
                        s.doubleTapAt(m.exactCenterX(), m.exactCenterY())
                    } else {
                        trace("  no veo el corazón de la publicación: sigo. En pantalla: ${describirPantalla()}")
                    }
                    advance(maxOf(c.extra(), 1500L))
                }
                return
            }
            trace("  doy me gusta (el corazón no estaba rojo)")
            s.tapAt(t.exactCenterX(), t.exactCenterY())
            advance(maxOf(c.extra(), 1200L))
        }

        /** Busca en Instagram un elemento visible que cumpla la condición (texto o descripción, en minúsculas). */
        private fun findIg(pred: (text: String, r: Rect, n: AccessibilityNodeInfo) -> Boolean): Rect? {
            var found: Rect? = null
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 45 || found != null) return
                    if (n.isVisibleToUser) {
                        val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim().lowercase()
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (t.isNotEmpty() && r.width() > 0 && r.height() > 0 && pred(t, r, n)) {
                            found = r
                            return
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
                if (found != null) break
            }
            return found
        }

        /** Las cuentas (tuyas) que ya subieron a su historia cada enlace: «cuenta|enlace». */
        /** Cuenta + publicación (solo el código de la publicación: así da igual lo que lleve el enlace detrás). */
        private fun storyKey(): String {
            val u = s.lastUrl
            val id = ReglasGuion.idPublicacion(u) ?: u.substringBefore("?").trimEnd('/')
            return cuentaLimpia() + "|" + id
        }

        /** La cuenta puesta, con el mismo nombre de siempre: si de tu lista hay una que está dentro de lo leído, se usa esa. */
        private fun cuentaLimpia(): String {
            val leida = (current ?: "?").lowercase().removePrefix("@").trim()
            val mia = accounts.map { it.lowercase().removePrefix("@").trim() }.filter { it.isNotEmpty() }
                .firstOrNull { leida == it || leida.startsWith(it) || leida.contains(it) }
            return mia ?: leida.split(" ", "\n", "•")[0]
        }

        private fun storyDone(): Boolean {
            // Sin saber qué cuenta está puesta se apunta como «?»: así una publicación solo se sube una vez así, no cinco
            val hechas = (s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("historias_hechas", "") ?: "").lines()
            // También la forma antigua de apuntarlo (cuenta|enlace entero)
            val sinArroba = hechas.map { it.replace("|@", "|") }
            val pub = storyKey().substringAfter("|")
            // Vale cualquier forma antigua de apuntarlo: cuenta|enlace entero o cuenta|código
            return hechas.contains(storyKey()) || hechas.contains((current ?: "?") + "|" + s.lastUrl) ||
                sinArroba.any { it.substringBefore("|").lowercase().removePrefix("@") == cuentaLimpia() && (it.substringAfter("|") == pub || ReglasGuion.idPublicacion(it.substringAfter("|")) == pub) }
        }

        private fun markStoryDone() {
            noBajarTeclado = false
            reaperturasBusqueda = 0
            val p = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
            val old = (p.getString("historias_hechas", "") ?: "").lines().filter { it.isNotBlank() }
            p.edit().putString("historias_hechas", (old + storyKey()).distinct().takeLast(500).joinToString("\n")).apply()
        }

        /** Algo ha fallado al subir la historia: vuelve a abrir la publicación y sigue con el guion. */
        private fun storyGiveUp(c: Cmd, why: String) {
            trace("  ⚠ no he podido subir la historia: $why. Salgo sin subirla y sigo con la publicación. En pantalla: ${describirPantalla()}")
            sharePhase = 0
            visPhase = 0
            noBajarTeclado = false
            reaperturasBusqueda = 0
            s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            main.postDelayed({
                // Instagram pregunta «¿seguir con la publicación o descartar?»: se descarta (la historia no se sube)
                val descartar = findIg { t, _, _ -> t.startsWith("descartar") || t == "discard" }
                if (descartar != null) {
                    trace("  Instagram pregunta si descartar la historia: la descarto")
                    s.tapAt(descartar.exactCenterX(), descartar.exactCenterY())
                } else {
                    s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                }
            }, 700L)
            val url = s.lastUrl
            if (url.isNotEmpty()) main.postDelayed({ s.openUrl(url) }, 2000L)
            advance(maxOf(c.extra(), 5000L))
        }

        /** Busca el primer elemento visible de Instagram que cumpla la condición, tenga texto o no (p. ej. un icono). */
        private fun encontrar(pred: (Rect, AccessibilityNodeInfo) -> Boolean): Rect? {
            var found: Rect? = null
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 45 || found != null) return
                    if (n.isVisibleToUser) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.width() > 0 && r.height() > 0 && pred(r, n)) {
                            found = r
                            return
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
                if (found != null) break
            }
            return found
        }

        /** ¿Está abierto el teclado? (así se sabe que sigue el texto de la historia). */
        private fun tecladoAbierto(): Boolean = try {
            s.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        } catch (e: Exception) {
            false
        }

        /** «Listo» al terminar de escribir el texto: por su texto o, si es solo un icono ✓, la marca de arriba a la derecha. */
        private fun pulsarListo(aLaFuerza: Boolean = false): Boolean {
            val (w, h) = s.screenSize()
            val porTexto = findIg { t, _, _ -> t == "listo" || t == "hecho" || t == "done" || t == "aceptar" || t == "✓" || t == "✔" }
            if (porTexto != null) {
                s.tapAt(porTexto.exactCenterX(), porTexto.exactCenterY())
                return true
            }
            // Icono pequeño arriba a la derecha. Nunca «cerrar», «atrás» ni «descartar»: esos salen del editor y piden si descartar
            val arriba = encontrar { r, n ->
                val d = (n.contentDescription ?: n.text)?.toString()?.lowercase() ?: ""
                n.isClickable && r.exactCenterX() > w * 0.7f && r.exactCenterY() < h * 0.18f &&
                    r.width() < w * 0.25f && r.height() < h * 0.12f &&
                    listOf("cerr", "close", "atr", "back", "salir", "descart", "discard").none { it in d }
            }
            if (arriba != null) {
                trace("  pulso el icono de arriba a la derecha (¿«Listo»?). En pantalla: ${describirPantalla()}")
                s.tapAt(arriba.exactCenterX(), arriba.exactCenterY())
                return true
            }
            if (aLaFuerza) {
                // Último recurso: el «Listo» de arriba a la derecha aunque no se vea su texto
                s.tapAt(w * 0.9f, h * 0.06f)
                return true
            }
            return false
        }

        /** Si sale un aviso con un botón típico («Aceptar», «Entendido»…), lo cierra y devuelve true. */
        /** La hoja de compartir de una publicación («Enviar a»): se ve «Copiar enlace» y «WhatsApp» o «Añadir a historia». */
        private fun hojaEnviarAbierta(): Boolean {
            val copiar = findIg { t, _, _ -> t.startsWith("copiar enlace") || t.startsWith("copy link") }
            if (copiar == null) return false
            return findIg { t, _, _ -> t == "whatsapp" || t.startsWith("añadir a historia") || t.startsWith("add to story") || t == "meta ai" } != null
        }

        private fun cerrarAviso(): Boolean {
            val (_, h) = s.screenSize()
            val boton = findIg { t, r, _ ->
                r.exactCenterY() > h * 0.25f && r.exactCenterY() < h * 0.9f &&
                    t in setOf("aceptar", "ok", "entendido", "vale", "de acuerdo", "continuar", "cerrar", "omitir", "no ahora", "ahora no")
            }
            if (boton == null) return false
            trace("  sale un aviso: lo cierro. En pantalla: ${describirPantalla()}")
            s.tapAt(boton.exactCenterX(), boton.exactCenterY())
            return true
        }

        /**
         * Instagram pregunta si salir de la historia sin subirla («Si sales…», con «Seguir» o «Descartar»):
         * se elige seguir, así la historia no se pierde. Devuelve true si estaba ese aviso.
         */
        private fun avisoSalir(): Boolean {
            val (_, h) = s.screenSize()
            val pregunta = findIg { t, _, _ -> t.startsWith("si sales") || t.startsWith("¿seguir") }
            val seguir = findIg { t, r, _ -> t.startsWith("seguir") && r.exactCenterY() > h * 0.3f }
            val descartar = findIg { t, _, _ -> t.startsWith("descartar") || t == "discard" }
            if (pregunta == null && !(seguir != null && descartar != null)) return false
            trace("  Instagram pregunta si salir de la historia: sigo con la publicación. En pantalla: ${describirPantalla()}")
            val boton = seguir ?: findIg { t, r, _ -> t == "cancelar" && r.exactCenterY() > h * 0.3f }
            if (boton != null) {
                s.tapAt(boton.exactCenterX(), boton.exactCenterY())
            } else {
                // Sin botón que lo diga: «atrás» cierra el aviso y se queda en la historia
                s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            }
            return true
        }

        /** Lo que se ve en pantalla (textos y botones), para saber qué botón falta cuando no se encuentra. */
        private fun describirPantalla(): String {
            val (_, h) = s.screenSize()
            val out = LinkedHashSet<String>()
            for (root in windowRoots()) {
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 50 || out.size >= 25) return
                    if (n.isVisibleToUser) {
                        val d = (n.text ?: n.contentDescription)?.toString()?.trim()?.take(20) ?: ""
                        if (d.isNotEmpty()) {
                            val r = Rect()
                            n.getBoundsInScreen(r)
                            val donde = if (r.centerY() < h / 2) "arriba" else "abajo"
                            out.add("«$d» ($donde" + (if (n.isClickable) ", pulsable" else "") + ")")
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
            }
            return if (out.isEmpty()) "nada que reconozca" else out.joinToString(", ")
        }

        /** Lo que se puede pulsar en la mitad de abajo, también los iconos sin texto (para saber dónde está el botón azul). */
        private fun pulsablesAbajo(): String {
            val (_, h) = s.screenSize()
            val out = mutableListOf<String>()
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 50 || out.size >= 12) return
                    if (n.isVisibleToUser && n.isClickable) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.width() > 0 && r.height() > 0 && r.exactCenterY() > h * 0.5f) {
                            val d = (n.text ?: n.contentDescription)?.toString()?.trim()?.take(20) ?: ""
                            val clase = n.className?.toString()?.substringAfterLast('.') ?: "?"
                            out.add("(${r.exactCenterX().toInt()},${r.exactCenterY().toInt()}) $clase" + (if (d.isNotEmpty()) " «$d»" else ""))
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
            }
            return if (out.isEmpty()) "ninguno" else out.joinToString("; ")
        }

        /** Un icono de cerrar, atrás o descartar no es el botón de publicar: no se pulsa. */
        private fun etiquetaSegura(n: AccessibilityNodeInfo): Boolean {
            val d = (n.contentDescription ?: n.text)?.toString()?.lowercase() ?: return true
            return listOf("cerr", "close", "atr", "back", "salir", "descart", "discard").none { it in d }
        }

        /**
         * «historia» (solo en Star App Historias): sube la publicación abierta a tu historia y etiqueta a la cuenta
         * que la publicó (o a la que pongas: «historia @cuenta»). Cada cuenta tuya lo hace una sola vez por enlace.
         */
        private fun shareToStory(c: Cmd) {
            // Solo en las apps que suben historias: Star App Historias y Star App Sencilla
            if (!s.packageName.endsWith(".historias") && !s.packageName.endsWith(".sencilla")) {
                trace("  «historia» solo funciona en Star App Historias y Star App Sencilla: lo salto")
                advance(c.extra())
                return
            }
            val (w, h) = s.screenSize()
            fun tap(r: Rect) = s.tapAt(r.exactCenterX(), r.exactCenterY())
            fun again(what: String, max: Int = 4) {
                if (tries < max) { tries++; later(1500L) } else storyGiveUp(c, "no encuentro $what")
            }
            // Si Instagram pregunta si salir (y perder la historia), se elige seguir antes de seguir con la historia
            if (avisoSalir()) {
                if (tries < 8) { tries++; later(1500L); return }
                storyGiveUp(c, "Instagram quiere salir de la historia")
                return
            }
            when (sharePhase) {
                0 -> {
                    // Sin saber en qué cuenta estamos no se puede saber si ya subió la historia: se mira en tu perfil
                    if (current.isNullOrBlank() && !cuentaMirada) {
                        cuentaMirada = true
                        val perfil = profileIcon()
                        if (perfil != null) {
                            trace("  miro en tu perfil qué cuenta está puesta (para no repetir la historia)")
                            s.tapAt(perfil.first, perfil.second)
                            sharePhase = 20
                            tries = 0
                            later(3000L)
                            return
                        }
                    }
                    if (storyDone()) {
                        trace("  @$current ya subió esta publicación a su historia: no la repito")
                        advance(c.extra())
                        return
                    }
                    // A quién etiquetar: la cuenta que pongas o la que publicó (el nombre de arriba de la publicación)
                    // «historia frase menciones 3»: además escribe una frase y 3 menciones de tu lista
                    val toks = c.arg.trim().split(" ").filter { it.isNotEmpty() }
                    val kw = setOf("frase", "frases", "menciones", "mencion", "mención")
                    shareOwner = toks.firstOrNull { it.lowercase() !in kw && it.toIntOrNull() == null }?.removePrefix("@") ?: ""
                    if (shareOwner.isEmpty()) {
                        val nameRect = findIg { _, _, n -> n.viewIdResourceName?.endsWith("row_feed_photo_profile_name") == true }
                        if (nameRect != null) {
                            for (root in windowRoots()) {
                                val l = try { root.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/row_feed_photo_profile_name") } catch (e: Exception) { null }
                                val t = l?.firstOrNull { it.isVisibleToUser }?.text?.toString()
                                if (!t.isNullOrBlank()) { shareOwner = t.trim().split(" ", "•", "\n")[0].removePrefix("@"); break }
                            }
                        }
                    }
                    // La historia solo lleva la etiqueta de la tienda (la frase y las menciones van en el comentario)
                    storyText = ""
                    // En la historia se menciona a la tienda y también a las cuentas de la descripción (y colaboradores)
                    val mias = accounts.map { it.lowercase().removePrefix("@") }.toSet() + (current?.lowercase() ?: "")
                    storyMenciones = (listOf(shareOwner.lowercase()) + autoresPublicacion() + (captionHandles() ?: emptyList()))
                        .map { it.trim().removePrefix("@") }.filter { it.isNotEmpty() && it !in mias }.distinct().take(6).toMutableList()
                    mencionActual = storyMenciones.firstOrNull() ?: ""
                    mencionesPuestas = 0
                    if (storyMenciones.size > 1) trace("  en la historia mencionaré a: " + storyMenciones.joinToString(" ") { "@$it" })
                    storyPaso2 = storyMenciones.isEmpty()
                    storyTagged = false
                    stickerFallido = false
                    val share = findIg { t, r, n ->
                        n.viewIdResourceName?.endsWith("row_feed_button_share") == true ||
                            (r.exactCenterX() < w * 0.5f && t in setOf("compartir", "enviar publicación", "enviar", "share", "send post", "send"))
                    }
                    if (share == null) { again("el botón de compartir ✈"); return }
                    trace("  subo la publicación a la historia" + (if (shareOwner.isNotEmpty()) " y etiqueto a @$shareOwner" else " (no sé a quién etiquetar)"))
                    tap(share)
                    sharePhase = 1
                    tries = 0
                    later(2500L)
                }
                1 -> {
                    val add = findIg { t, _, _ ->
                        (("añadir" in t || "agregar" in t) && "historia" in t) || ("add" in t && "story" in t)
                    }
                    if (add == null) { again("«Añadir publicación a tu historia»"); return }
                    tap(add)
                    sharePhase = 2
                    tries = 0
                    later(4000L)
                }
                2 -> {
                    if (storyMenciones.isEmpty() && storyText.isEmpty()) { sharePhase = 5; later(500L); return }
                    // Con la tienda conocida, la etiqueta se pone con el sticker de mención (@): escribir el nombre no sale en la lista
                    if (!storyPaso2) { sharePhase = 7; tries = 0; later(1500L); return }
                    // Abrir el texto: el botón «Aa» o, si no se ve, tocar arriba en un hueco de la pantalla
                    val aa = findIg { t, r, _ -> r.exactCenterY() < h * 0.2f && (t == "aa" || t == "texto" || t == "text" || t == "añadir texto" || t == "add text") }
                    // Para el segundo texto, si no se ve «Aa», se toca más arriba para no tocar la etiqueta de la tienda
                    if (aa != null) tap(aa) else s.tapAt(w * 0.5f, if (storyPaso2) h * 0.13f else h * 0.22f)
                    sharePhase = 3
                    later(2000L)
                }
                3 -> {
                    val f = findField()
                    if (f == null) {
                        if (tries < 2) { tries++; sharePhase = 2; later(1000L) } else storyGiveUp(c, "dónde escribir el texto")
                        return
                    }
                    // Primero la etiqueta de la tienda (sola, para tocar su nombre y que quede etiquetada de verdad);
                    // después, en otro texto, la frase y tus menciones
                    val parts = storyText.split("|")
                    val full = if (!storyPaso2) "@$shareOwner"
                        else listOf(parts.getOrElse(0) { "" }, parts.getOrElse(1) { "" }).filter { it.isNotBlank() }.joinToString(" ")
                    trace(if (!storyPaso2) "  etiqueto a la tienda en la historia: $full" else "  escribo en la historia: $full")
                    putText(f, full)
                    sharePhase = 4
                    tries = 0
                    later(2500L)
                }
                4 -> {
                    // Tocar la sugerencia con ese nombre (así queda como etiqueta de verdad) y luego «Listo».
                    // Sin tocarla la tienda no queda etiquetada: se espera a que salga la lista; si no sale, no se publica sin etiqueta.
                    val owner = shareOwner.lowercase()
                    if (!storyPaso2 && owner.isNotEmpty() && !storyTagged) {
                        val sug = findIg { t, r, n ->
                            !n.isEditable && r.exactCenterY() > h * 0.3f && (t == owner || t == "@$owner" || t.startsWith("$owner\n") || t.startsWith("$owner "))
                        }
                        if (sug == null) {
                            // El teclado puede tapar la lista: se baja para que se vea quién hay que etiquetar
                            if (tries % 2 == 1) { trace("  bajo el teclado para ver la lista"); s.esconderTeclado(true) }
                            // La lista de sugerencias puede tardar (red lenta): se espera hasta unos 18 s antes de rendirse
                            if (tries < 12) {
                                tries++
                                trace("  esperando la lista para etiquetar a @$shareOwner ($tries)")
                                later(1500L)
                            } else {
                                storyGiveUp(c, "no aparece @$shareOwner en la lista de sugerencias")
                            }
                            return
                        }
                        if (bajarTecladoAntesDeTocar()) { later(1500L); return }
                        trace("  toco @$shareOwner en la lista para que quede etiquetada")
                        tap(sug)
                        storyTagged = true
                        tries = 0
                        later(1500L)
                        return
                    }
                    // Tras etiquetar puede salir un aviso: se cierra; después «Listo» arriba mientras siga abierto el texto
                    if (tries < 6 && cerrarAviso()) {
                        tries++
                        later(1500L)
                        return
                    }
                    val listoVisible = findIg { t, _, _ -> t == "listo" || t == "hecho" || t == "done" } != null
                    if (tries < 6 && (tecladoAbierto() || listoVisible)) {
                        tries++
                        if (!pulsarListo()) trace("  no veo «Listo». En pantalla: ${describirPantalla()}")
                        later(1500L)
                        return
                    }
                    val falta = !storyPaso2 && storyText.replace("|", "").isNotBlank()
                    if (falta) {
                        // Ya está la etiqueta de la tienda: ahora otro texto con la frase y las menciones
                        storyPaso2 = true
                        sharePhase = 2
                        tries = 0
                        later(2500L)
                        return
                    }
                    sharePhase = 5
                    tries = 0
                    later(2500L)
                }
                5 -> {
                    // Si sigue abierta la lista de menciones con «Añadir», se pulsa (nunca «atrás»: perdería la mención)
                    if (storyTagged && tries < 8) {
                        val anadir = botonAnadirMencion()
                        if (anadir != null) {
                            tries++
                            trace("  pulso «Añadir» en la lista de menciones")
                            tap(anadir)
                            later(2000L)
                            return
                        }
                    }
                    // Si la búsqueda de menciones sigue abierta con su campo activo, se cierra (sin salir de la historia)
                    if (storyTagged && cierresBusqueda < 3 && tecladoAbierto() &&
                        findIg { _, _, n -> n.isEditable && n.isFocused && n.isVisibleToUser } != null) {
                        cierresBusqueda++
                        trace("  cierro lo que queda abierto de la búsqueda de menciones")
                        s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                        later(1500L)
                        return
                    }
                    // Desde el editor hay que llegar a la pantalla «Tu historia» (con «Siguiente» por el camino).
                    // «Tu historia» solo se busca abajo: arriba está la burbuja de tu historia en Inicio.
                    if (tries < 8 && cerrarAviso()) {
                        tries++
                        later(1500L)
                        return
                    }
                    // Si ya está la pantalla «Compartir también en», la historia ya se ha publicado: lo sigue la fase 6 (pulsa «Listo»)
                    if (findIg { t, _, _ -> t.contains("compartir también") || t.contains("compartir tambien") || t.contains("historias destacadas") || t.contains("share to") || t.contains("also share") || t.contains("highlights") } != null) {
                        markStoryDone()
                        sharePhase = 6
                        tries = 0
                        later(500L)
                        return
                    }
                    val your = findIg { t, r, _ -> r.exactCenterY() > h * 0.6f && !t.startsWith("tu historia de") && !t.startsWith("your story on") && (t == "tu historia" || t == "your story" || t.startsWith("tu historia") || t.startsWith("your story")) }
                    if (your != null) {
                        // En la pantalla de compartir se pulsa el botón azul (abajo a la derecha); si no se ve, «Tu historia»
                        val azul = encontrar { r, n -> (n.isClickable || n.parent?.isClickable == true) && r.exactCenterX() > w * 0.7f && r.exactCenterY() > h * 0.75f && etiquetaSegura(n) }
                        if (azul != null) {
                            trace("  pulso el botón azul para publicar la historia")
                            s.tapAt(azul.exactCenterX(), azul.exactCenterY())
                        } else {
                            trace("  pulso «Tu historia» para publicarla")
                            s.tapAt(your.exactCenterX(), your.exactCenterY())
                        }
                        markStoryDone()
                        sharePhase = 6
                        tries = 0
                        later(4000L)
                        return
                    }
                    // «Compartir» y la flecha azul van antes que el teclado: así se pulsan aunque haya cosas arriba
                    if (tries < 8) {
                        val share = findIg { t, r, n -> !n.isEditable && (t.startsWith("compartir") || t.startsWith("share")) && r.exactCenterY() > h * 0.7f }
                        if (share != null) {
                            trace("  pulso «Compartir» para publicar la historia")
                            s.tapAt(share.exactCenterX(), share.exactCenterY())
                            markStoryDone()
                            sharePhase = 6
                            tries = 0
                            later(4000L)
                            return
                        }
                        // «Siguiente»: por su texto o, si es solo un icono, el de abajo a la derecha
                        // Con el teclado abierto, lo de abajo queda tapado por el teclado: el icono de abajo solo se busca sin teclado
                        val teclado = tecladoAbierto()
                        val next = findIg { t, _, n -> !n.isEditable && (t.startsWith("siguiente") || t.startsWith("next")) }
                            ?: if (!teclado) encontrar { r, n -> (n.isClickable || n.parent?.isClickable == true) && r.exactCenterX() > w * 0.7f && r.exactCenterY() > h * 0.75f && etiquetaSegura(n) } else null
                        if (next != null) {
                            trace("  pulso «Siguiente» para ir a «Tu historia»")
                            s.tapAt(next.exactCenterX(), next.exactCenterY())
                            tries++
                            later(2500L)
                            return
                        }
                        if (teclado) {
                            // El texto sigue abierto: «Listo» si se ve; si no, «atrás» solo cierra el teclado (no sale de la historia)
                            tries++
                            val listo = findIg { t, _, _ -> t == "listo" || t == "hecho" || t == "done" || t == "✓" || t == "✔" }
                            if (listo != null) {
                                trace("  pulso «Listo» para cerrar el texto")
                                s.tapAt(listo.exactCenterX(), listo.exactCenterY())
                            } else {
                                trace("  cierro el teclado (no veo «Listo»)")
                                s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                            }
                            later(1500L)
                            return
                        }
                        tries++
                        trace("  no veo «Tu historia» ni la flecha azul ($tries). Pulsable abajo: ${pulsablesAbajo()}. En pantalla: ${describirPantalla()}")
                        later(2000L)
                        return
                    }
                    storyGiveUp(c, "no llego a la pantalla «Tu historia»")
                }
                6 -> {
                    // Pantalla «Compartir también en» (Facebook, WhatsApp…): se pulsa «Listo». Allí sale «Tu historia de…»
                    // (la de Facebook), que antes se confundía con la pantalla de publicar y la app se quedaba esperando.
                    val hojaCompartir = findIg { t, _, _ -> t.contains("compartir también") || t.contains("compartir tambien") || t.contains("historias destacadas") || t.contains("share to") || t.contains("also share") || t.contains("highlights") }
                        ?: findIg { t, r, n -> !n.isEditable && (t == "listo" || t == "done") && r.exactCenterY() > h * 0.75f }
                    if (hojaCompartir != null) {
                        val listoHoja = findIg { t, r, n -> !n.isEditable && (t == "listo" || t == "done") && r.exactCenterY() > h * 0.6f }
                        tries++
                        if (listoHoja != null) {
                            trace("  pulso «Listo» en «Compartir también en»")
                            s.tapAt(listoHoja.exactCenterX(), listoHoja.exactCenterY())
                        } else if (tries >= 3) {
                            trace("  no veo «Listo» en «Compartir también en»: pulso atrás")
                            s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                        }
                        later(2500L)
                        return
                    }
                    // Tras «Tu historia» la historia se sube y se vuelve a la publicación.
                    // Si sigue en esa pantalla, se vuelve a pulsar (como mucho 2 veces).
                    val still = findIg { t, r, _ -> r.exactCenterY() > h * 0.6f && !t.startsWith("tu historia de") && !t.startsWith("your story on") && (t == "tu historia" || t == "your story" || t.startsWith("tu historia") || t.startsWith("your story")) }
                        ?: findIg { t, r, n -> !n.isEditable && (t == "compartir" || t == "share") && r.exactCenterY() > h * 0.8f }
                    if (still != null) {
                        // La historia puede tardar en subirse: se espera hasta unos 44 s, y solo se vuelve a pulsar una vez
                        if (tries < 11) {
                            tries++
                            if (tries == 2) {
                                trace("  sigo en la pantalla de la historia: vuelvo a pulsar «Tu historia» una vez")
                                tap(still)
                            } else if (tries % 4 == 0) {
                                trace("  esperando a que se suba la historia ($tries)")
                            }
                            later(4000L)
                            return
                        }
                        storyGiveUp(c, "la historia no se ha subido")
                        return
                    }
                    markStoryDone()
                    trace("  historia subida" + (if (shareOwner.isNotEmpty()) " con @$shareOwner" else ""))
                    sharePhase = 0
                    visPhase = 0
                    // Volver a la publicación para seguir con el guion
                    val url = s.lastUrl
                    if (url.isNotEmpty()) main.postDelayed({ s.openUrl(url) }, 1500L)
                    advance(maxOf(c.extra(), 5000L))
                }
                7 -> {
                    // Etiqueta VISIBLE: botón de stickers (la carita) → sticker «@MENCIÓN».
                    // La @ de la derecha en Instagram nuevo menciona pero el nombre NO se ve: solo se usa si falla el sticker.
                    if (!stickerFallido) {
                        val stickers = findIg { t, r, _ ->
                            r.exactCenterX() > w * 0.7f && r.exactCenterY() > h * 0.08f && r.exactCenterY() < h * 0.5f &&
                                (t.contains("sticker") || t.contains("pegatina") || t.contains("adhesivo") || t.contains("emoji"))
                        }
                        if (stickers != null) {
                            trace("  abro los stickers para poner la mención visible de @$mencionActual")
                            tap(stickers)
                            sharePhase = 11
                            tries = 0
                            later(2500L)
                            return
                        }
                        if (tries < 3) {
                            tries++
                            trace("  no veo el botón de stickers ($tries). En pantalla: ${describirPantalla()}")
                            later(1500L)
                            return
                        }
                        trace("  sin botón de stickers: uso la @ de la derecha (la mención puede no verse)")
                        stickerFallido = true
                        tries = 0
                    }
                    // Etiquetar a la tienda con la @ de la derecha (mención oculta)
                    val mencion = findIg { t, r, _ ->
                        r.exactCenterX() > w * 0.7f && r.exactCenterY() > h * 0.12f && r.exactCenterY() < h * 0.5f &&
                            (t == "@" || t.contains("menci") || t.contains("mention"))
                    }
                    if (mencion != null) {
                        trace("  abro el sticker de mención (@) para etiquetar a @$mencionActual")
                        tap(mencion)
                        sharePhase = 8
                        tries = 0
                        later(2000L)
                        return
                    }
                    if (tries < 3) {
                        tries++
                        trace("  no veo el sticker de mención (@) ($tries). En pantalla: ${describirPantalla()}")
                        later(1500L)
                        return
                    }
                    // Sin nombre accesible: se pulsa el icono de la derecha, donde suele estar la @
                    trace("  pulso el icono de la derecha, donde suele estar la @")
                    s.tapAt(w * 0.9f, h * 0.29f)
                    sharePhase = 8
                    tries = 0
                    later(2000L)
                }
                8 -> {
                    // Se escribe el nombre de la tienda en la búsqueda de menciones.
                    // Solo en el buscador de arriba: nunca en «Añade una descripción…» de abajo.
                    val campo = campoBusquedaMencion()
                    if (campo == null) {
                        tries++
                        when {
                            tries == 3 -> {
                                // No se abrió la lista de menciones: se vuelve a pulsar la @
                                trace("  no se abre la búsqueda de menciones: vuelvo a pulsar la @. En pantalla: ${describirPantalla()}")
                                stickerFallido = true
                                sharePhase = 7
                                later(1000L)
                            }
                            tries < 7 -> later(1500L)
                            else -> storyGiveUp(c, "no se abre la búsqueda de menciones")
                        }
                        return
                    }
                    trace("  escribo @$mencionActual en la búsqueda de menciones")
                    campo.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    val b = Bundle()
                    b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, mencionActual)
                    campo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
                    campo.refresh()
                    if (!(campo.text?.toString() ?: "").lowercase().contains(mencionActual.lowercase())) {
                        // Si no entra así, se pega
                        if (!putText(campo, mencionActual) && tries < 6) {
                            tries++
                            trace("  no se ha escrito la mención: lo intento otra vez ($tries)")
                            later(1500L)
                            return
                        }
                    }
                    sharePhase = 9
                    tries = 0
                    later(3000L)
                }
                9 -> {
                    // Se toca el nombre de la tienda en los resultados: así queda etiquetada de verdad
                    val owner = mencionActual.lowercase()
                    val fila = findIg { t, r, n ->
                        !n.isEditable && r.exactCenterY() > h * 0.2f &&
                            (t == owner || t == "@$owner" || t.startsWith("$owner\n") || t.startsWith("$owner "))
                    }
                    if (fila == null) {
                        // El teclado puede tapar la fila: se pulsa el elemento directamente, sin tocar la pantalla
                        if (tries >= 1 && pulsarFilaMencion(owner)) {
                            trace("  toco @$mencionActual en los resultados (aunque el teclado la tape)")
                            storyTagged = true
                            cierresBusqueda = 0
                            sharePhase = 10
                            tries = 0
                            later(1500L)
                            return
                        }
                        // Si bajar el teclado cerró la búsqueda, se vuelve a abrir y ya no se baja el teclado
                        if (tries >= 1 && campoBusquedaMencion() == null && reaperturasBusqueda < 3) {
                            reaperturasBusqueda++
                            noBajarTeclado = true
                            s.esconderTeclado(false)
                            trace("  la búsqueda de menciones se ha cerrado: la abro otra vez sin bajar el teclado ($reaperturasBusqueda)")
                            sharePhase = 7
                            tries = 0
                            later(1200L)
                            return
                        }
                        // El teclado puede tapar los resultados: se baja para ver a quién hay que etiquetar
                        if (!noBajarTeclado && (tries == 1 || tries == 2 || tries == 4 || tries == 5)) { trace("  bajo el teclado para ver los resultados"); s.esconderTeclado(true) }
                        if (tries == 3) {
                            // A veces la lista no sale si el nombre entra de golpe: se borra la última letra y se vuelve a poner
                            campoBusquedaMencion()?.let { f ->
                                val b1 = Bundle()
                                b1.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, mencionActual.dropLast(1))
                                f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b1)
                                main.postDelayed({
                                    val b2 = Bundle()
                                    b2.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, mencionActual)
                                    f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b2)
                                }, 600L)
                            }
                        }
                        if (tries < 6) {
                            tries++
                            trace("  esperando a @$mencionActual en los resultados ($tries)")
                            later(1500L)
                        } else {
                            if (mencionesPuestas == 0 && mencionActual == shareOwner.lowercase()) {
                                storyGiveUp(c, "no aparece @$mencionActual en la búsqueda de menciones")
                            } else {
                                // Una cuenta de la descripción que no sale: se quita y se sigue con las demás
                                trace("  no aparece @$mencionActual: la quito y sigo")
                                mencionSaltada = true
                                val f = campoBusquedaMencion()
                                if (f != null) {
                                    val b0 = Bundle()
                                    b0.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                                    f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b0)
                                }
                                storyTagged = true
                                sharePhase = 10
                                tries = 0
                                later(1000L)
                            }
                        }
                        return
                    }
                    if (bajarTecladoAntesDeTocar()) { later(1500L); return }
                    trace("  toco @$mencionActual en los resultados para etiquetarla")
                    tap(fila)
                    storyTagged = true
                    cierresBusqueda = 0
                    sharePhase = 10
                    tries = 0
                    later(1500L)
                }
                20 -> {
                    // En tu perfil: el nombre de arriba es la cuenta puesta. Luego se vuelve a la publicación
                    val nombre = nombrePerfil()
                    if (nombre == null && tries < 3) { tries++; later(1500L); return }
                    if (nombre != null) {
                        current = nombre
                        trace("  la cuenta puesta es @$nombre")
                    } else {
                        trace("  no leo el nombre de la cuenta. En pantalla: ${describirPantalla()}")
                    }
                    val url = s.lastUrl
                    if (url.isNotEmpty()) s.openUrl(url)
                    sharePhase = 0
                    tries = 0
                    later(7000L)
                }
                11 -> {
                    // En la bandeja de stickers se toca «@MENCIÓN». Si no se ve, se busca escribiendo «mención».
                    val tile = findIg { t, r, n ->
                        !n.isEditable && r.exactCenterY() > h * 0.12f && t.length < 30 &&
                            (t.contains("menci") || t.contains("mention")) && !t.contains("mencionar")
                    }
                    if (tile != null) {
                        trace("  toco el sticker «@MENCIÓN»")
                        tap(tile)
                        sharePhase = 8
                        tries = 0
                        later(2500L)
                        return
                    }
                    tries++
                    if (tries == 2) {
                        val buscar = campoBusquedaMencion()
                        if (buscar != null) {
                            trace("  busco «mención» entre los stickers")
                            val b = Bundle()
                            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "mención")
                            buscar.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
                        }
                        later(2500L)
                        return
                    }
                    if (tries < 5) {
                        trace("  no veo el sticker «@MENCIÓN» ($tries). En pantalla: ${describirPantalla()}")
                        later(1500L)
                        return
                    }
                    // No sale: se cierra la bandeja y se usa la @ de la derecha
                    trace("  no encuentro el sticker «@MENCIÓN»: uso la @ de la derecha")
                    s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    stickerFallido = true
                    sharePhase = 7
                    tries = 0
                    later(2000L)
                }
                10 -> {
                    // Instagram nuevo: tras marcar la tienda (✓) hay que pulsar el botón «Añadir» de abajo.
                    // Sin pulsarlo, la mención no se pone y «atrás» acaba preguntando si descartar la foto.
                    val anadir = botonAnadirMencion()
                    if (anadir != null) {
                        if (tries < 4) {
                            tries++
                            trace("  pulso «Añadir» para poner la mención de @$mencionActual")
                            tap(anadir)
                            later(2000L)
                        } else {
                            storyGiveUp(c, "no se cierra la lista de menciones al pulsar «Añadir»")
                        }
                        return
                    }
                    // Sticker de mención clásico: el nombre queda escrito en la historia y hay que pulsar «Listo» arriba
                    val listo = findIg { t, _, n -> !n.isEditable && (t == "listo" || t == "hecho" || t == "done" || t == "✓" || t == "✔") }
                    if (tries < 6 && (listo != null || tecladoAbierto())) {
                        tries++
                        if (listo != null) {
                            trace("  pulso «Listo» para dejar puesta la mención de @$mencionActual")
                            tap(listo)
                        } else if (!pulsarListo(aLaFuerza = tries >= 3)) {
                            trace("  no veo «Listo». En pantalla: ${describirPantalla()}")
                        }
                        later(1800L)
                        return
                    }
                    trace("  mención de @$mencionActual puesta")
                    // Cada sticker sale en el centro: se lleva arriba, uno debajo de otro, para que no se tapen
                    if (!mencionSaltada) {
                        if (storyMenciones.size > 1 || mencionesPuestas > 0) {
                            val y = h * (0.16f + 0.07f * (mencionesPuestas % 8))
                            s.swipe(w * 0.5f, h * 0.5f, w * 0.5f, y, 700L)
                        }
                        mencionesPuestas++
                    }
                    mencionSaltada = false
                    cierresBusqueda = 3
                    if (storyMenciones.isNotEmpty()) storyMenciones.removeAt(0)
                    if (storyMenciones.isNotEmpty()) {
                        mencionActual = storyMenciones[0]
                        trace("  ahora menciono a @$mencionActual")
                        storyTagged = false
                        sharePhase = 7
                        tries = 0
                        later(2000L)
                        return
                    }
                    sharePhase = 5
                    tries = 0
                    later(2000L)
                }
            }
        }

        /** El buscador de la lista de menciones (arriba). No vale la «descripción» del editor de la historia. */
        private fun campoBusquedaMencion(): AccessibilityNodeInfo? {
            val (_, h) = s.screenSize()
            var found: AccessibilityNodeInfo? = null
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 45 || found != null) return
                    if (n.isVisibleToUser && n.isEditable) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        val pista = ((n.hintText?.toString() ?: "") + " " + (n.text?.toString() ?: "") + " " +
                            (n.contentDescription?.toString() ?: "")).lowercase()
                        val esDescripcion = listOf("descrip", "caption", "pie de foto", "añade una", "add a").any { it in pista }
                        if (r.height() > 0 && r.exactCenterY() < h * 0.7f && !esDescripcion) { found = n; return }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
                if (found != null) break
            }
            return found
        }

        /** El botón «Añadir» de abajo en la lista de menciones de la historia (Instagram nuevo). */
        private fun botonAnadirMencion(): Rect? {
            val (_, h) = s.screenSize()
            return findIg { t, r, n ->
                !n.isEditable && r.exactCenterY() > h * 0.75f &&
                    (t == "añadir" || t == "agregar" || t == "add" || t == "añadir mención" || t == "add mention")
            }
        }

        /**
         * «seguir»: si en la publicación abierta sale el botón «Seguir» junto al nombre de la cuenta, lo toca.
         * Si ya pone «Siguiendo» o «Solicitado», no hace nada. Si no lo ve, sigue con el guion.
         */
        /** Cuentas mencionadas (@) en la descripción de la publicación abierta. */
        private fun captionHandles(): List<String>? {
            var cap: String? = null
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                for (idn in listOf("row_feed_comment_textview_layout", "row_feed_caption", "caption_text")) {
                    val l = try { root.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/$idn") } catch (e: Exception) { null }
                    val t = l?.firstOrNull { it.isVisibleToUser && !it.text.isNullOrBlank() }?.text?.toString()
                    if (t != null) { cap = t; break }
                }
                if (cap != null) break
            }
            if (cap == null) {
                // Otra forma: el texto largo que empieza por el nombre de quien publica
                val autores = autoresPublicacion()
                for (root in windowRoots()) {
                    if (root.packageName?.toString() != INSTAGRAM) continue
                    fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                        if (n == null || depth > 45 || cap != null) return
                        val t = n.text?.toString()
                        if (n.isVisibleToUser && t != null && t.length > 15 && autores.any { t.lowercase().startsWith(it) }) { cap = t; return }
                        for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                    }
                    walk(root, 0)
                    if (cap != null) break
                }
            }
            val txt = cap ?: return null
            val mias = accounts.map { it.lowercase().removePrefix("@") }.toSet() + (current?.lowercase() ?: "")
            return Regex("@([A-Za-z0-9._]{2,30})").findAll(txt).map { it.groupValues[1].trimEnd('.').lowercase() }
                .filter { it.isNotEmpty() && it !in mias }.distinct().take(12).toList()
        }

        private fun seguidasKey(h: String) = (current ?: "?").lowercase() + "|" + h
        private fun yaSeguida(h: String): Boolean =
            (s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("seguidas_desc", "") ?: "").lines().contains(seguidasKey(h))
        private fun apuntaSeguida(h: String) {
            val p = s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE)
            val old = (p.getString("seguidas_desc", "") ?: "").lines().filter { it.isNotBlank() }
            p.edit().putString("seguidas_desc", (old + seguidasKey(h)).distinct().takeLast(3000).joinToString("\n")).apply()
        }

        /**
         * «seguir descripcion»: sigue a las cuentas que salen con @ en la descripción de la publicación,
         * solo si la cuenta no las sigue ya. Abre cada perfil, mira el botón y vuelve a la publicación.
         */
        private fun followMentioned(c: Cmd) {
            val (w, h) = s.screenSize()
            when (fmPhase) {
                0 -> {
                    // Abrir la descripción entera si pone «… más»
                    val mas = findIg { t, r, _ -> (t == "más" || t == "more" || t.endsWith("… más") || t.endsWith("... más") || t.endsWith("… more")) && r.exactCenterY() > h * 0.3f }
                    if (mas != null && tries == 0) { s.tapAt(mas.exactCenterX(), mas.exactCenterY()); tries = 1; later(1200L); return }
                    var hs = captionHandles()
                    if (hs == null) {
                        if (tries < 3) { tries++; s.swipe(w * 0.5f, h * 0.7f, w * 0.5f, h * 0.5f, 500L); later(1500L); return }
                        // Sin descripción: al menos se siguen las cuentas que publican
                        trace("  no veo la descripción")
                        hs = emptyList()
                    }
                    // Primero las cuentas que publican (por si no se pudo seguir arriba), después las de la descripción
                    fmList = (autoresPublicacion() + hs).distinct().filter { !yaSeguida(it) }
                    fmIdx = 0
                    tries = 0
                    if (fmList.isEmpty()) {
                        trace(if (hs.isEmpty()) "  la descripción no menciona a ninguna cuenta" else "  ya sigues a las cuentas de la descripción")
                        advance(c.extra())
                        return
                    }
                    fmUrl = s.lastUrl
                    trace("  cuentas de la descripción por seguir: " + fmList.joinToString(" ") { "@$it" })
                    fmPhase = 1
                    later(500L)
                }
                1 -> {
                    s.openUrl("https://www.instagram.com/" + fmList[fmIdx] + "/")
                    fmPhase = 2
                    tries = 0
                    later(4500L)
                }
                2 -> {
                    val hnd = fmList[fmIdx]
                    val follow = setOf("seguir", "follow", "seguir también", "seguir de vuelta", "follow back")
                    val done = setOf("siguiendo", "following", "solicitado", "requested")
                    val dn = findIg { t, r, _ -> t in done && r.exactCenterY() < h * 0.6f }
                    val fb = if (dn == null) findIg { t, r, _ -> t in follow && r.exactCenterY() < h * 0.6f } else null
                    when {
                        dn != null -> { trace("  ya sigues a @$hnd"); apuntaSeguida(hnd) }
                        fb != null -> { trace("  sigo a @$hnd (ponía «Seguir»)"); s.tapAt(fb.exactCenterX(), fb.exactCenterY()); apuntaSeguida(hnd) }
                        tries < 3 -> { tries++; later(1500L); return }
                        else -> trace("  no veo el botón de seguir de @$hnd: la salto")
                    }
                    fmIdx++
                    tries = 0
                    if (fmIdx < fmList.size) { fmPhase = 1; later(2500L + (Math.random() * 2000).toLong()) }
                    else { fmPhase = 3; later(2000L) }
                }
                3 -> {
                    fmPhase = 0
                    val url = fmUrl.ifEmpty { s.lastUrl }
                    trace("  vuelvo a la publicación")
                    if (url.isNotEmpty()) s.openUrl(url)
                    advance(maxOf(c.extra(), 5000L))
                }
            }
        }

        private fun apuntaSeguidaSiNo(h: String) { if (!yaSeguida(h)) apuntaSeguida(h) }

        /** Quién ha publicado (en colaboraciones, todas las cuentas del encabezado). */
        private fun autoresPublicacion(): List<String> {
            val out = LinkedHashSet<String>()
            val mias = accounts.map { it.lowercase().removePrefix("@") }.toSet() + (current?.lowercase() ?: "")
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                for (idn in listOf("row_feed_photo_profile_name", "clips_author_username", "reel_viewer_title")) {
                    val l = try { root.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/$idn") } catch (e: Exception) { null }
                    for (n in l ?: emptyList()) {
                        if (!n.isVisibleToUser) continue
                        val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").lowercase()
                        for (tok in t.split(" y ", " and ", "•", "\n", ",", " ")) {
                            val hnd = tok.trim().removePrefix("@").trimEnd('.')
                            if (Regex("[a-z0-9._]{2,30}").matches(hnd) && hnd != "y" && hnd != "and" && hnd !in mias) out.add(hnd)
                        }
                    }
                }
            }
            if (shareOwner.isNotEmpty() && shareOwner.lowercase() !in mias) out.add(shareOwner.lowercase())
            return out.take(4).toList()
        }

        /**
         * Si para esta publicación se guardó en Star App Sencilla cuántas menciones y si lleva frase (botón 💾),
         * se usa eso en vez de lo general.
         */
        private fun ajustePorEnlace(c: Cmd): Cmd {
            val a = c.arg.trim().lowercase()
            if (!a.startsWith("menciones") && !a.startsWith("solo frase")) return c
            val u = s.lastUrl
            val id = Regex("/(p|reel|reels|tv)/([A-Za-z0-9_-]+)").find(u)?.groupValues?.get(2) ?: return c
            val linea = (s.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getString("por_enlace", "") ?: "")
                .lines().firstOrNull { it.startsWith("$id|") } ?: return c
            val partes = linea.split("|")
            val n = partes.getOrNull(1)?.toIntOrNull() ?: return c
            val frase = partes.getOrNull(2) == "1"
            // Lo que venga detrás (por ejemplo «lento 5-20») se mantiene
            val resto = a.split(" ").filter { it.isNotEmpty() && it !in setOf("menciones", "solo", "frase", "sinfrase") && it.toIntOrNull() == null }
                .joinToString(" ")
            val nuevo = (when {
                n == 0 -> "solo frase"
                frase -> "menciones $n frase"
                else -> "menciones $n sinfrase"
            } + if (resto.isNotEmpty()) " $resto" else "")
            if (nuevo != a) trace("  esta publicación tiene lo suyo guardado: $nuevo")
            return Cmd(c.op, nuevo, c.extraMs, c.extraMaxMs, c.label)
        }

        private fun followAccount(c: Cmd) {
            val (_, h) = s.screenSize()
            val follow = setOf("seguir", "follow", "seguir también", "seguir de vuelta", "follow back")
            val done = setOf("siguiendo", "following", "solicitado", "requested")
            var target: Rect? = null
            var already = false
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 40) return
                    val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim().lowercase()
                    if (t.isNotEmpty() && n.isVisibleToUser) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        // Solo arriba (la cabecera de la publicación), no los «Seguir» de cuentas sugeridas más abajo
                        if (r.width() > 0 && r.top >= 0 && r.exactCenterY() < h * 0.45f) {
                            if (t in done) already = true
                            else if (t in follow && target == null) target = r
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
            }
            if (already && target == null) {
                trace("  ya sigues a esta cuenta")
                advance(c.extra())
                return
            }
            val t = target
            if (t == null) {
                if (tries < 3) {
                    tries++
                    later(1500L)
                } else {
                    // Sin «Seguir» arriba (reel, colaboración…): se abre el perfil de cada autor y se sigue desde ahí
                    val autores = autoresPublicacion().filter { !yaSeguida(it) }
                    if (autores.isEmpty()) {
                        trace("  no veo el botón «Seguir» ni el nombre de la cuenta: sigo. En pantalla: ${describirPantalla()}")
                        advance(c.extra())
                        return
                    }
                    trace("  sigo desde su perfil a: " + autores.joinToString(" ") { "@$it" })
                    fmList = autores
                    fmIdx = 0
                    fmUrl = s.lastUrl
                    fmPhase = 1
                    tries = 0
                    later(500L)
                }
                return
            }
            autoresPublicacion().forEach { apuntaSeguidaSiNo(it) }
            trace("  sigo a la cuenta (ponía «Seguir»)")
            s.tapAt(t.exactCenterX(), t.exactCenterY())
            advance(maxOf(c.extra(), 1500L))
        }

        /** Centro de una vista de Instagram por su nombre interno (por ejemplo «profile_tab»), si se ve. */
        private fun byInstagramId(name: String): Pair<Float, Float>? {
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                val found = try { root.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/$name") } catch (e: Exception) { null } ?: continue
                for (n in found) {
                    if (!n.isVisibleToUser) continue
                    val r = Rect()
                    n.getBoundsInScreen(r)
                    if (r.width() > 0 && r.height() > 0) return Pair(r.exactCenterX(), r.exactCenterY())
                }
            }
            return null
        }

        /** Abre Instagram desde cero en su pantalla principal (Inicio, con la barra de abajo). */
        /** Cuántas veces se ha intentado ir a Inicio (para ir probando una forma distinta cada vez). */
        private var homeTries = 0

        /**
         * Ir a la pantalla principal de Instagram (Inicio, con la barra de abajo). Cada vez prueba una forma distinta,
         * porque según el móvil una funciona y otra no:
         * 1) abrir instagram.com (Instagram lo abre en su Inicio),
         * 2) el botón atrás (sale de la publicación que abrió el enlace),
         * 3) abrir Instagram desde cero.
         */
        private fun openInstagramHome() {
            val method = homeTries % 3
            homeTries++
            when (method) {
                0 -> {
                    trace("  voy a Inicio de Instagram abriendo instagram.com")
                    val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.instagram.com/"))
                        .setPackage(INSTAGRAM)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    try { s.startActivity(i) } catch (e: Exception) { launchInstagramFresh() }
                }
                1 -> {
                    trace("  voy a Inicio de Instagram con el botón atrás")
                    s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                }
                else -> {
                    trace("  voy a Inicio de Instagram abriéndolo desde cero")
                    launchInstagramFresh()
                }
            }
        }

        private fun launchInstagramFresh() {
            val i = s.packageManager.getLaunchIntentForPackage(INSTAGRAM) ?: return
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            try { s.startActivity(i) } catch (e: Exception) {}
        }

        /**
         * «historias 3»: va a la pantalla principal de Instagram, abre la primera historia de arriba,
         * la mira unos segundos y pasa a la siguiente hasta ver 3; luego cierra las historias y sigue.
         * «historias azar» = solo la mitad de las veces. Después en el guion conviene poner «enlace».
         */
        private fun stories(c: Cmd) {
            val a = c.arg.trim().lowercase()
            when (storyPhase) {
                0 -> {
                    if (a.contains("azar") && Math.random() < 0.5) {
                        advance(c.extra())
                        return
                    }
                    // Ir a la pantalla principal (con la barra de abajo)
                    if (profileIcon() != null) {
                        homeIcon()?.let { s.tapAt(it.first, it.second) }
                        trace("  en Inicio: busco las historias de arriba")
                        storyPhase = 1
                        tries = 0
                        later(2500L)
                        return
                    }
                    if (tries >= 4) {
                        trace("  no consigo ir a Inicio: me salto las historias")
                        advance(c.extra())
                        return
                    }
                    tries++
                    if (tries == 1) {
                        s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                        later(1000L)
                    } else {
                        openInstagramHome()
                        later(4500L)
                    }
                }
                1 -> {
                    // Abrir la primera historia que no sea la tuya
                    val p = firstStory()
                    if (p != null) {
                        trace("  abro la primera historia en ${p.first.toInt()},${p.second.toInt()}")
                        s.fingerTap(p.first, p.second)
                        storyPhase = 2
                        later(2500L)
                        return
                    }
                    val g = stepGen
                    s.readScreen { lines ->
                        if (g != stepGen || id != token || !running) return@readScreen
                        val (_, h) = s.screenSize()
                        val yours = lines?.firstOrNull { it.first.lowercase().contains("tu historia") || it.first.lowercase().contains("your story") }
                        // El nombre que hay debajo de la burbuja de al lado de «Tu historia» (tocarlo también abre la historia)
                        val next = if (yours == null) null else lines.filter {
                            Math.abs(it.second.centerY() - yours.second.centerY()) < h * 0.02f && it.second.left > yours.second.right
                        }.minByOrNull { it.second.left }
                        if (next != null) {
                            val x = next.second.exactCenterX()
                            val y = next.second.exactCenterY()
                            trace("  abro la primera historia tocando su nombre «${next.first}» en ${x.toInt()},${y.toInt()}")
                            s.fingerTap(x, y)
                            storyPhase = 2
                            later(2500L)
                        } else {
                            trace("  no veo las historias de arriba: me las salto")
                            advance(c.extra())
                        }
                    }
                }
                2 -> {
                    if (inStoryViewer()) {
                        // «historias 3» = 3; «historias 3-5» = entre 3 y 5 al azar
                        val m = Regex("(\\d+)\\s*-\\s*(\\d+)").find(a)
                        if (a.contains("min")) {
                            // «historias 1-2 min» = mirarlas entre 1 y 2 minutos (al azar)
                            val lo = (m?.groupValues?.get(1)?.toIntOrNull() ?: Regex("\\d+").find(a)?.value?.toIntOrNull() ?: 1).coerceIn(1, 10)
                            val hi = maxOf(lo, m?.groupValues?.get(2)?.toIntOrNull() ?: lo).coerceIn(lo, 10)
                            val mins = lo + (Math.random() * (hi - lo + 1)).toInt()
                            storyEnd = System.currentTimeMillis() + mins * 60_000L
                            storiesLeft = 999
                            trace("  viendo historias durante $mins min")
                        } else {
                            storyEnd = 0L
                            storiesLeft = if (m != null) {
                                val lo = m.groupValues[1].toInt()
                                val hi = maxOf(lo, m.groupValues[2].toInt())
                                lo + (Math.random() * (hi - lo + 1)).toInt()
                            } else {
                                Regex("\\d+").find(a)?.value?.toIntOrNull() ?: 3
                            }.coerceIn(1, 20)
                            trace("  viendo historias ($storiesLeft)")
                        }
                        storyPhase = 3
                        later(3000L + (Math.random() * 3000).toLong())
                    } else if (tries < 2) {
                        tries++
                        trace("  la historia no se ha abierto: lo intento otra vez")
                        storyPhase = 1
                        later(1000L)
                    } else {
                        trace("  no consigo abrir las historias: me las salto")
                        advance(c.extra())
                    }
                }
                3 -> {
                    ultimoAvance = System.currentTimeMillis() // mirar historias durante minutos no es un atasco
                    storiesLeft--
                    if (storiesLeft <= 0 || !inStoryViewer() || (storyEnd > 0L && System.currentTimeMillis() >= storyEnd)) {
                        storyPhase = 4
                        tries = 0
                        later(300L)
                        return
                    }
                    // Pasar a la siguiente historia (toque en la parte derecha)
                    val (w, h) = s.screenSize()
                    trace("  paso a la siguiente historia")
                    s.fingerTap(w * 0.86f, h * 0.45f)
                    later(3000L + (Math.random() * 3000).toLong())
                }
                else -> {
                    // Cerrar las historias
                    storyEnd = 0L
                    if (inStoryViewer() && tries < 3) {
                        tries++
                        trace("  cierro las historias")
                        s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                        later(1500L)
                        return
                    }
                    advance(c.extra())
                }
            }
        }

        /** Centro de la primera historia de arriba que no es la tuya, o null. */
        private fun firstStory(): Pair<Float, Float>? {
            val (_, h) = s.screenSize()
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                // 1) Por su descripción: «Historia de …» / «…'s story» (las burbujas de arriba)
                val bubbles = ArrayList<Rect>()
                var tray: AccessibilityNodeInfo? = null
                fun walk(n: AccessibilityNodeInfo?) {
                    if (n == null) return
                    if (n.isVisibleToUser) {
                        // Solo la descripción (no el texto), para no confundirla con una frase de una publicación
                        val d = (n.contentDescription?.toString() ?: "").lowercase()
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        val isStory = (d.contains("historia de ") || d.contains("'s story") || d.contains("story by") ||
                            d.contains("historia sin ver") || d.contains("unseen story")) &&
                            !d.contains("tu historia") && !d.contains("your story")
                        if (isStory && r.width() > 0 && r.centerY() < h * 0.40f) bubbles.add(r)
                        if (tray == null && n.viewIdResourceName?.endsWith(":id/reels_tray_container") == true) tray = n
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k))
                }
                walk(root)
                // La primera burbuja de la izquierda es siempre la tuya: se coge la siguiente
                val (sw, _) = s.screenSize()
                bubbles.filter { it.centerX() > sw * 0.25f }.minByOrNull { it.left }?.let {
                    trace("  historia encontrada por su descripción")
                    return Pair(it.exactCenterX(), it.exactCenterY())
                }
                // 2) Por la fila de historias: la segunda (la primera es «Tu historia»)
                val t = tray ?: continue
                val items = (0 until t.childCount).mapNotNull { t.getChild(it) }
                    .filter { it.isVisibleToUser }
                    .map { val r = Rect(); it.getBoundsInScreen(r); r }
                    .filter { it.width() > 0 && it.height() > 0 }
                    .sortedBy { it.left }
                val r = items.getOrNull(1) ?: continue
                trace("  historia encontrada en la fila de historias")
                return Pair(r.exactCenterX(), r.exactCenterY())
            }
            return null
        }

        /** ¿Están abiertas las historias? (pantalla de historias de Instagram) */
        private fun inStoryViewer(): Boolean {
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                var found = false
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || found || depth > 40) return
                    val vid = n.viewIdResourceName ?: ""
                    val t = ((n.text ?: n.contentDescription)?.toString() ?: "").lowercase()
                    if (vid.contains("reel_viewer") || t.startsWith("enviar mensaje") || t.startsWith("send message") ||
                        t.startsWith("responder a ")) {
                        found = true
                        return
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
                if (found) return true
            }
            return false
        }

        /** Centro del icono «Inicio» (la casita de abajo a la izquierda de Instagram), o null. */
        private fun homeIcon(): Pair<Float, Float>? {
            byInstagramId("feed_tab")?.let { return it }
            homeByLabel()?.let { return it }
            return tabBar()?.first()?.let { Pair(it.exactCenterX(), it.exactCenterY()) }
        }

        private fun homeByLabel(): Pair<Float, Float>? {
            val (w, h) = s.screenSize()
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                for (word in listOf("Inicio", "Home")) {
                    val found = root.findAccessibilityNodeInfosByText(word) ?: continue
                    for (n in found) {
                        if (!n.isVisibleToUser) continue
                        val low = ((n.contentDescription ?: n.text)?.toString() ?: "").trim().lowercase()
                        if (!low.startsWith(word.lowercase())) continue
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.centerY() < h * 0.80f || r.centerX() > w * 0.40f) continue
                        return Pair(r.exactCenterX(), r.exactCenterY())
                    }
                }
            }
            return null
        }

        /** Las ventanas de la pantalla, de la de más arriba (por ejemplo la lista de cuentas) a la de más abajo. */
        private fun windowRoots(): List<AccessibilityNodeInfo> {
            val out = ArrayList<AccessibilityNodeInfo>()
            try {
                for (w in s.windows.sortedByDescending { it.layer }) {
                    if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                    val r = w.root ?: continue
                    if (r.packageName?.toString() == s.packageName) continue
                    out.add(r)
                }
            } catch (e: Exception) {
            }
            if (out.isEmpty()) s.rootInActiveWindow?.let { out.add(it) }
            return out
        }

        /** Busca el nombre exacto de la cuenta (no otro que lo contenga) en todas las ventanas. */
        private fun findAccountNode(name: String): AccessibilityNodeInfo? {
            val low = name.lowercase()
            val exact = Regex("(^|[^a-z0-9._])" + Regex.escape(low) + "($|[^a-z0-9._])")
            for (root in windowRoots()) {
                val found = root.findAccessibilityNodeInfosByText(name) ?: continue
                for (n in found) {
                    if (!n.isVisibleToUser) continue
                    val t = ((n.text ?: n.contentDescription)?.toString() ?: "").lowercase()
                    if (exact.containsMatchIn(t)) return n
                }
            }
            return null
        }

        /** Pulsa la cuenta en la lista de cuentas: la busca por su nombre; si no, leyendo la pantalla; si no, baja por la lista. */
        private fun tapAccount(c: Cmd, name: String) {
            val node = findAccountNode(name)
            if (node != null) {
                val r = Rect()
                node.getBoundsInScreen(r)
                startSwitch(name, r.exactCenterX(), r.exactCenterY())
                return
            }
            val myTry = stepGen
            s.locateText(name) { pos ->
                if (myTry != stepGen || id != token || !running) return@locateText
                if (pos != null) {
                    startSwitch(name, pos.first, pos.second)
                    return@locateText
                }
                // Con muchas cuentas la lista no cabe: baja y luego sube para buscarla
                if (tries >= 8) {
                    reopenList()
                    return@locateText
                }
                scrollList(tries < 4)
                retry("la cuenta «$name» en la lista de cuentas")
            }
        }

        /**
         * Desplaza una lista hacia abajo (o hacia arriba). Si se da [near], usa la lista que está en ese sitio
         * (la de cuentas, no la de publicaciones que queda detrás); si no, la primera de la ventana de más arriba.
         */
        private fun scrollList(down: Boolean, near: Rect? = null) {
            fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
                if (n == null) return null
                if (n.isScrollable && n.isVisibleToUser) {
                    if (near == null) return n
                    val r = Rect()
                    n.getBoundsInScreen(r)
                    if (r.contains(near.centerX(), near.centerY())) {
                        // Si dentro hay otra lista más ajustada a ese sitio, mejor esa
                        for (k in 0 until n.childCount) find(n.getChild(k))?.let { return it }
                        return n
                    }
                }
                for (k in 0 until n.childCount) find(n.getChild(k))?.let { return it }
                return null
            }
            val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            for (root in windowRoots()) {
                val list = find(root) ?: continue
                list.performAction(action)
                return
            }
            if (near != null) {
                // Sin lista desplazable a la vista: se desliza con el dedo sobre la lista de cuentas
                val (w, h) = s.screenSize()
                val x = w * 0.5f
                if (down) s.swipe(x, h * 0.80f, x, h * 0.55f, 500L) else s.swipe(x, h * 0.55f, x, h * 0.80f, 500L)
            }
        }

        /**
         * Centro del icono «Perfil» de la pestaña de abajo a la derecha de Instagram, o null si no se ve
         * (por ejemplo con los comentarios abiertos). Tiene que llamarse exactamente «Perfil» (no «foto del perfil»)
         * y estar abajo del todo y a la derecha.
         */
        /**
         * La barra de abajo de Instagram (Inicio, Reels, Mensajes, Buscar, Perfil) buscada por su forma:
         * 4 a 6 botones en fila abajo del todo, repartidos por todo el ancho. Devuelve sus posiciones de izquierda a derecha.
         * Sirve aunque cada versión de Instagram llame a los botones de otra manera.
         */
        private fun tabBar(): List<Rect>? {
            val (w, h) = s.screenSize()
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                val cands = ArrayList<Rect>()
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 60) return
                    if (n.isVisibleToUser && (n.isClickable || !n.contentDescription.isNullOrEmpty())) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.centerY() > h * 0.82f && r.height() in 1..(h * 0.12f).toInt() && r.width() in 1..(w * 0.35f).toInt()) {
                            cands.add(r)
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
                // Agrupar por altura y quedarse con una fila de 4 a 6 botones que ocupe casi todo el ancho
                val rows = cands.groupBy { (it.centerY() / (h * 0.03f)).toInt() }.values
                for (row in rows.sortedByDescending { it.first().centerY() }) {
                    val cols = row.sortedBy { it.centerX() }
                        .fold(ArrayList<Rect>()) { acc, r ->
                            if (acc.isEmpty() || r.centerX() - acc.last().centerX() > w * 0.08f) acc.add(r)
                            acc
                        }
                    if (cols.size in 4..6 && cols.last().centerX() - cols.first().centerX() > w * 0.6f) return cols
                }
            }
            return null
        }

        /** Qué hay abajo del todo de la pantalla (para el informe cuando no se encuentra la barra de Instagram). */
        private fun describeBottom(): String {
            val (_, h) = s.screenSize()
            val out = ArrayList<String>()
            val pkg = s.rootInActiveWindow?.packageName?.toString() ?: "?"
            for (root in windowRoots()) {
                fun walk(n: AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 60 || out.size > 14) return
                    if (n.isVisibleToUser) {
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.centerY() > h * 0.82f) {
                            val d = (n.contentDescription ?: n.text)?.toString()?.take(25) ?: ""
                            val vid = n.viewIdResourceName?.substringAfter(":id/") ?: ""
                            if (d.isNotEmpty() || vid.isNotEmpty()) out.add("$d[$vid]@${r.centerX()},${r.centerY()}")
                        }
                    }
                    for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
                }
                walk(root, 0)
            }
            return "app delante: $pkg · abajo: " + (if (out.isEmpty()) "nada" else out.joinToString(" | "))
        }

        private fun profileIcon(): Pair<Float, Float>? {
            byInstagramId("profile_tab")?.let { return it }
            val (w, h) = s.screenSize()
            var best: Rect? = null
            for (root in windowRoots()) {
                if (root.packageName?.toString() != INSTAGRAM) continue
                for (word in listOf("Perfil", "Profile")) {
                    val found = root.findAccessibilityNodeInfosByText(word) ?: continue
                    for (n in found) {
                        if (!n.isVisibleToUser) continue
                        val label = ((n.contentDescription ?: n.text)?.toString() ?: "").trim()
                        val low = label.lowercase()
                        if (!low.startsWith(word.lowercase()) || low.contains("foto") || low.contains("photo")) continue
                        val r = Rect()
                        n.getBoundsInScreen(r)
                        if (r.width() <= 0 || r.height() <= 0) continue
                        if (r.centerY() < h * 0.80f || r.centerX() < w * 0.60f) continue
                        if (best == null || r.centerY() > best!!.centerY()) best = r
                    }
                }
                if (best != null) break
            }
            val b = best ?: return tabBar()?.last()?.let { Pair(it.exactCenterX(), it.exactCenterY()) }
            return Pair(b.exactCenterX(), b.exactCenterY())
        }

        /** Mientras comenta, nunca se escribe en el buscador de Instagram (lupa / explorar), solo en la caja de comentarios. */
        private var exigirCajaComentario = false

        private fun esBuscador(n: AccessibilityNodeInfo): Boolean {
            val id = (n.viewIdResourceName ?: "").lowercase()
            val pista = ((n.hintText?.toString() ?: "") + " " + (n.contentDescription?.toString() ?: "")).lowercase()
            return id.contains("search") || pista.contains("buscar") || pista.contains("search") || pista.contains("pregunta a meta")
        }

        /** Una caja donde se puede escribir que no sea del teclado ni de esta misma app. */
        private fun okField(n: AccessibilityNodeInfo?): Boolean {
            if (n == null || !n.isEditable) return false
            if (n.packageName?.toString() == s.packageName) return false
            if (exigirCajaComentario && esBuscador(n)) return false
            return try { n.window?.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD } catch (e: Exception) { true }
        }

        /**
         * Busca la caja de comentarios: primero la que tiene el cursor en cualquier ventana
         * (en Instagram la caja de comentarios a veces va en una ventana aparte), luego cualquier caja visible.
         */
        private fun findField(): AccessibilityNodeInfo? {
            try {
                val f = s.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (okField(f)) return f
            } catch (e: Exception) {
            }
            val root = s.rootInActiveWindow
            if (root != null) {
                val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (okField(focused)) return focused
                findEditable(root)?.let { return it }
            }
            try {
                for (w in s.windows) {
                    if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                    findEditable(w.root)?.let { return it }
                }
            } catch (e: Exception) {
            }
            return null
        }

        private fun findEditable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (n == null) return null
            if (n.isVisibleToUser && okField(n)) return n
            for (k in 0 until n.childCount) {
                val f = findEditable(n.getChild(k))
                if (f != null) return f
            }
            return null
        }
    }
}
