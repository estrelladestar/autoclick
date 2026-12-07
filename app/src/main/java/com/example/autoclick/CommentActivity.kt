package com.example.autoclick

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.speech.RecognizerIntent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.io.File

class CommentActivity : Activity() {
    /** Guion fijo: siempre está en «Guiones guardados», no se puede borrar y es el que pone «Restaurar». */
    private val fixedName = "⭐ Mi guion (fijo)"
    private val defaultScript = """enlace
esperar 8
seguir
esperar 1-3
imagen 1 | 3-8
escribir menciones 1
esperar 3-8
imagen 3 | 3-8
mirar azar
imagen 2 | 3-8
escribir menciones 1
esperar 3-8
imagen 3 | 3-8
historias 3-5
enlace
esperar 8
seguir
esperar 1-3
imagen 1 | 3-8
escribir menciones 1
esperar 3-8
imagen 3 | 3-8
mirar azar
imagen 2 | 3-8
escribir menciones 1
esperar 3-8
imagen 3 | 3-8
mirar azar
imagen 2 | 3-8
escribir menciones 1
esperar 3-8
imagen 3 | 3-8
inicio azar
descanso 1-2
cuenta siguiente
repetir 1000"""
    /** Igual que «Mi guion», pero la mitad de las veces escribe despacio (entre 5 y 20 segundos). */
    private val slowName = "⭐ Mi guion lento (fijo)"
    private val slowScript get() = defaultScript.replace("escribir menciones 1", "escribir menciones 1 lento 5-20")
    /** Igual que el lento, pero con 2 menciones en cada comentario. */
    private val slow2Name = "⭐ Mi guion lento, 2 menciones (fijo)"
    /** Igual que «Mi guion», pero cada comentario lleva SIEMPRE una frase y 3 menciones. */
    private val phrase3Name = "⭐ Frase + 3 menciones (fijo)"
    /** Usa las 2 imágenes que ya vienen puestas: imagen 1 = bocadillo 💬 (abre los comentarios), imagen 2 = flecha de enviar. */
    private val phrase3Script get() = defaultScript.replace("escribir menciones 1", "escribir menciones 3 frase")
        .replace("imagen 3 |", "IMGPUB").replace("imagen 2 |", "imagen 1 opcional |").replace("imagen 1 |", "imagen 1 opcional |").replace("IMGPUB", "imagen 2 |").let {
        if (packageName.endsWith(".historias")) it.replaceFirst("esperar 8\n", "esperar 8\nhistoria\nesperar 3-5\n") else it }
    private val slow2Script get() = defaultScript.replace("escribir menciones 1", "escribir menciones 2 lento 5-20")
    /** Como el lento, pero escribiendo más rápido: la mitad de las veces tarda entre 2 y 5 segundos. */
    private val fastName = "⭐ Mi guion rápido (fijo)"
    private val fastScript get() = defaultScript.replace("escribir menciones 1", "escribir menciones 1 lento 2-5")
    /** Como «Mi guion» pero dando la vuelta más deprisa: esperas cortas, sin historias, paseos solo a veces y descanso corto. */
    /** Como el veloz, pero cada comentario es SOLO una frase de Chris Botti (sin menciones). */
    private val onlyPhraseName = "⚡ Rápido solo frases (fijo)"
    /** Imagen 1 = bocadillo (abre los comentarios); imagen 2 = botón de publicar. 10 comentarios de frase sola por cuenta. */
    private val onlyPhraseScript = """enlace
esperar 5
seguir
esperar 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
imagen 1 opcional | 1-3
escribir solo frase
esperar 1-3
imagen 2 | 1-3
inicio azar
descanso 0.5-1
cuenta siguiente
repetir 1000"""
    /** Como «Rápido solo frases», pero con 3 imágenes: 1 = bocadillo (primer comentario), 2 = caja de escribir (siguientes), 3 = publicar. */
    private val onlyPhrase3Name = "⚡ Rápido solo frases, 3 imágenes (fijo)"
    private val onlyPhrase3Script = """enlace
esperar 5
seguir
esperar 1-3
imagen 1 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir solo frase
esperar 1-3
imagen 3 | 1-3
inicio azar
descanso 0.5-1
cuenta siguiente
repetir 1000"""
    private val quickName = "⭐ Mi guion veloz (fijo)"
    private val quickScript = """enlace
esperar 5
seguir
esperar 1-3
imagen 1 | 1-3
escribir menciones 1
esperar 1-3
imagen 3 | 1-3
mirar azar
imagen 2 | 1-3
escribir menciones 1
esperar 1-3
imagen 3 | 1-3
enlace
esperar 5
seguir
esperar 1-3
imagen 1 | 1-3
escribir menciones 1
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir menciones 1
esperar 1-3
imagen 3 | 1-3
imagen 2 | 1-3
escribir menciones 1
esperar 1-3
imagen 3 | 1-3
inicio azar
descanso 0.5-1
cuenta siguiente
repetir 1000"""
    /** ¿Es uno de los guiones fijos (que no se pueden borrar ni sobrescribir)? */
    private fun isFixed(name: String) = name == fixedName || name == previousName || name == slowName || name == slow2Name || name == phrase3Name || name == fastName || name == quickName || name == onlyPhraseName || name == onlyPhrase3Name

    /** El guion fijo de antes (con la línea «cuentas» y 10 comentarios de 2 menciones). */
    private val previousName = "⭐ Guion anterior (fijo)"
    private val previousScript = """cuentas cory_gm0 nuberosa56 del_mar190 amimanera6 mama.dedylan morenina.iscar comoyoquiero1 mimi88red
enlace
esperar 8
seguir
esperar 1-3
imagen 1 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
imagen 2 | 3-8
escribir menciones 2
esperar 3-8
imagen 3 | 3-8
cuenta siguiente
repetir 8"""

    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var script: EditText
    private lateinit var box: EditText
    private lateinit var friendsBox: EditText
    private lateinit var mentionsN: Spinner
    private lateinit var phrasesBox: EditText
    private lateinit var frasesFijas: Spinner
    private lateinit var panelMenciones: Spinner
    private lateinit var panelFrase: Spinner
    private lateinit var panelSeguidos: EditText
    private lateinit var panelHistMin: EditText
    private lateinit var panelCuentas: EditText
    private lateinit var panelResumen: TextView
    private lateinit var phrasePos: Spinner
    private lateinit var phraseChance: EditText
    private lateinit var savedSpinner: Spinner
    private lateinit var askBox: EditText
    private lateinit var apiKeyBox: EditText
    private lateinit var imagesBox: LinearLayout
    private lateinit var statusBox: TextView
    private lateinit var startBtn: Button
    private val voiceCode = 77
    private val pickCode = 42
    private val exportCode = 91
    private val importCode = 92

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Macro.installCrashLogger(this)
        prefs = getSharedPreferences("cfg", Context.MODE_PRIVATE)
        val ctx = this
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        fun label(t: String) = TextView(ctx).apply {
            text = t
            setPadding(0, 24, 0, 0)
            root.addView(this)
        }
        fun multi(minL: Int, value: String) = EditText(ctx).apply {
            minLines = minL
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(value)
            root.addView(this)
        }

        Button(ctx).apply {
            text = "❓ Cómo se usa (instrucciones)"
            setOnClickListener { Help.show(this@CommentActivity) }
            root.addView(this)
        }

        // ---------- Estado y arranque rápido ----------
        statusBox = TextView(ctx).apply {
            textSize = 15f
            setPadding(0, 24, 0, 8)
            root.addView(this)
        }
        Button(ctx).apply {
            text = "🚀 EMPEZAR TODO AUTOMÁTICO"
            textSize = 17f
            // Hace el guion solo con lo que hay elegido en el panel y lo empieza: no hay que escribir nada
            setOnClickListener { aplicarPanel(false); startBtn.performClick() }
            root.addView(this)
        }
        // ---------- 🎯 PANEL FÁCIL: eliges y el guion se hace solo ----------
        TextView(ctx).apply {
            text = "🎯 ¿CÓMO QUIERES LOS COMENTARIOS?"
            textSize = 19f; setTypeface(null, Typeface.BOLD); setPadding(0, 28, 0, 4)
            root.addView(this)
        }
        label("No tienes que escribir ningún guion: la app lo hace sola con lo que elijas aquí. Cuando esté todo, pulsa 🚀.")
        label("1️⃣ ¿Cuántas menciones?")
        panelMenciones = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item,
                listOf("Sin menciones (solo frase)", "1 mención", "2 menciones", "3 menciones", "4 menciones", "5 menciones"))
            setSelection(prefs.getInt("p_menciones", 3).coerceIn(0, 5))
            root.addView(this)
        }
        label("2️⃣ ¿Con frase?")
        panelFrase = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, listOf("✅ Con frase", "🚫 Sin frase (solo menciones)"))
            setSelection(if (prefs.getBoolean("p_frase", true)) 0 else 1)
            root.addView(this)
        }
        // 📌 Qué frases quedan fijas al abrir (con «Todo fijo»)
        label("3️⃣ ¿Qué frases?")
        val fijasOps = listOf("Trono + bolso", "Chris Botti", "Las mías (las que elijo yo)")
        val fijasIds = listOf("trono", "botti", "mias")
        frasesFijas = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, fijasOps)
            setSelection(fijasIds.indexOf(prefs.getString("frases_fijas", "mias")).coerceAtLeast(0))
            var primera = true
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (primera) { primera = false; return }
                    prefs.edit().putString("frases_fijas", fijasIds[pos]).apply()
                    ponerFrasesFijas()
                    aplicarPanel(true)
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            root.addView(this)
        }
        Button(ctx).apply {
            text = "✔ Elegir mis frases fijas una a una"
            setOnClickListener { elegirFrases() }
            root.addView(this)
        }
        label("4️⃣ En cada publicación:")
        CheckBox(ctx).apply {
            text = "❤️ Dar me gusta (solo si el corazón está vacío)"
            textSize = 15f
            isChecked = prefs.getBoolean("p_megusta", true)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("p_megusta", on).apply(); aplicarPanel(true) }
            root.addView(this)
        }
        CheckBox(ctx).apply {
            text = "➕ Seguir a las cuentas de la descripción (solo si no las sigues)"
            textSize = 15f
            isChecked = prefs.getBoolean("p_seguirdesc", true)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("p_seguirdesc", on).apply(); aplicarPanel(true) }
            root.addView(this)
        }
        // 5️⃣ Ciclo completo: en cada cuenta comenta seguido, mira historias, cambia de cuenta y vuelve a empezar
        label("5️⃣ Ciclo completo (se repite solo, para con ■):")
        CheckBox(ctx).apply {
            text = "🔁 Comentar seguido, mirar historias, cambiar de cuenta y repetir todo"
            textSize = 15f
            isChecked = prefs.getBoolean("p_ciclo", true)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("p_ciclo", on).apply(); aplicarPanel(true) }
            root.addView(this)
        }
        label("¿Cuántos comentarios seguidos en cada publicación?")
        panelSeguidos = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("p_seguidos", 10).toString())
            setOnFocusChangeListener { _, f -> if (!f) { prefs.edit().putInt("p_seguidos", text.toString().toIntOrNull()?.coerceIn(1, 50) ?: 10).apply(); aplicarPanel(false) } }
            root.addView(this)
        }
        label("¿Cuántos segundos entre un comentario y el siguiente?")
        val entreValores = listOf("10-20", "20-30", "30-45", "45-60", "60-90")
        val entreTextos = listOf("10 a 20 segundos", "20 a 30 segundos", "30 a 45 segundos", "45 a 60 segundos", "1 a 1,5 minutos")
        Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, entreTextos)
            setSelection(entreValores.indexOf(prefs.getString("p_entre", "10-20")).coerceAtLeast(0))
            var primera = true
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (primera) { primera = false; return }
                    prefs.edit().putString("p_entre", entreValores[pos]).apply()
                    aplicarPanel(true)
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            root.addView(this)
        }
        label("¿Cuántos minutos mirar historias? (entre dos números, ej. 1-2)")
        panelHistMin = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(prefs.getString("p_hist_min", "1-2"))
            setOnFocusChangeListener { _, f -> if (!f) { prefs.edit().putString("p_hist_min", text.toString().trim().ifEmpty { "1-2" }).apply(); aplicarPanel(false) } }
            root.addView(this)
        }
        label("¿Qué cuentas usar y en qué orden? (separadas por espacio; vacío = todas las de Instagram)")
        panelCuentas = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = "cory_gm0 nuberosa56 del_mar190 …"
            setText(prefs.getString("p_cuentas", "") ?: "")
            setOnFocusChangeListener { _, f -> if (!f) { prefs.edit().putString("p_cuentas", text.toString().trim()).apply(); aplicarPanel(false) } }
            root.addView(this)
        }
        panelResumen = TextView(ctx).apply {
            textSize = 16f; setPadding(16, 16, 16, 16)
            setBackgroundColor(android.graphics.Color.parseColor("#FFF3BF"))
            root.addView(this)
        }
        // 📌 Fijo: al abrir se pone solo lo que hayas elegido aquí
        CheckBox(ctx).apply {
            text = "📌 Dejarlo fijo (al abrir la app se pone solo así)"
            textSize = 15f
            isChecked = prefs.getBoolean("todo_fijo", true)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean("todo_fijo", on).apply()
                if (on) ponerFijo(true)
            }
            root.addView(this)
        }
        listOf(panelMenciones, panelFrase).forEach { sp ->
            var primera = true
            sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (primera) { primera = false; return }
                    aplicarPanel(true)
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        if (isXiaomi()) {
            // En Xiaomi / Redmi / POCO el móvil para la app si no se le dan estos permisos
            val xBar = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                root.addView(this)
            }
            val half = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }
            Button(ctx).apply {
                text = "⚙ Inicio automático (Xiaomi)"
                setOnClickListener { openXiaomi(autostart = true) }
                xBar.addView(this, half)
            }
            Button(ctx).apply {
                text = "⚙ Otros permisos (Xiaomi)"
                setOnClickListener { openXiaomi(autostart = false) }
                xBar.addView(this, LinearLayout.LayoutParams(half))
            }
        }
        val toolsBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            root.addView(this)
        }
        val third = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }
        Button(ctx).apply {
            text = "💾 Guardar copia"
            setOnClickListener { exportBackup() }
            toolsBar.addView(this, third)
        }
        Button(ctx).apply {
            text = "📂 Cargar copia"
            setOnClickListener { importBackup() }
            toolsBar.addView(this, LinearLayout.LayoutParams(third))
        }
        Button(ctx).apply {
            text = "📊 Registro"
            setOnClickListener { showLog() }
            toolsBar.addView(this, LinearLayout.LayoutParams(third))
        }
        val testBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            root.addView(this)
        }
        Button(ctx).apply {
            text = "🧪 Probar cambio de cuenta"
            setOnClickListener { testAccountSwitch() }
            testBar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) })
        }
        Button(ctx).apply {
            text = "🐞 Informe"
            setOnClickListener { showReport() }
            testBar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) })
        }
        Button(ctx).apply {
            text = "❌ Quitar botón flotante (y parar)"
            setOnClickListener {
                val s = ClickService.instance
                if (s == null || !s.overlayShown()) toast("El botón flotante no está puesto")
                else {
                    s.hideOverlay()
                    toast("Botón flotante quitado")
                }
            }
            root.addView(this)
        }

        // ---------- Asistente ----------
        label(
            "🤖 ASISTENTE: dime con tus palabras qué quieres que haga (escribe o pulsa 🎤) y te creo el guion. Por ejemplo:\n" +
            "«Abre el enlace, pulsa la imagen 1, luego la imagen 2, escribe un comentario copiado con 2 menciones, " +
            "pulsa otra imagen y repite 5 veces»\n" +
            "Tu frase se queda guardada: cámbiala o añade lo que falte (también con 🎤) y vuelve a pulsar «Crear guion». " +
            "Antes de usar el guion también puedes corregirlo a mano en la ventana que aparece."
        )
        askBox = multi(3, prefs.getString("ask", "") ?: "")
        askBox.hint = "Escribe aquí lo que quieres que haga…"
        val askBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            root.addView(this)
        }
        Button(ctx).apply {
            text = "🎤 Hablar"
            setOnClickListener { startVoice() }
            askBar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        Button(ctx).apply {
            text = "Crear guion"
            setOnClickListener { createFromAsk() }
            askBar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        label(
            "Clave API de Anthropic (opcional). Con clave, el asistente usa una IA y entiende frases libres (necesita internet y se paga aparte, " +
            "muy poco por frase). Sin clave, o si no hay internet, entiende frases sencillas sin IA. Solo se envía tu frase, " +
            "nunca tus comentarios, menciones ni enlaces:"
        )
        apiKeyBox = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "sk-ant-…"
            setText(prefs.getString("apiKey", "") ?: "")
            root.addView(this)
        }

        // ---------- Imágenes ----------
        label(
            "🖼 IMÁGENES que el guion puede pulsar. En el guion son «imagen 1», «imagen 2»… en este orden. " +
            "Sube una captura recortada del botón que quieres pulsar:"
        )
        imagesBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            root.addView(this)
        }
        Button(ctx).apply {
            text = "📁 MIS FOTOS GUARDADAS (elegir o guardar muchas)"
            setOnClickListener { Galeria.mostrar(this@CommentActivity, null, "📁 Mis fotos") { refreshImages(); refreshStatus() } }
            root.addView(this)
        }
        Button(ctx).apply {
            text = "+ Añadir imagen (PNG o JPG)"
            setOnClickListener {
                try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"; putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/png", "image/jpeg", "image/webp", "image/*")) }, pickCode) }
                catch (e: Exception) { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, pickCode) }
            }
            root.addView(this)
        }
        refreshImages()
        label(
            "GUION (un paso por línea):\n" +
            "• esperar 5 → espera 5 segundos (esperar 5-10 = al azar entre 5 y 10)\n" +
            "• tocar Texto → toca el botón o texto que diga así\n" +
            "• tocar 500,1200 → toca esa posición de la pantalla\n" +
            "• tocar 90%,95% → toca esa zona (porcentaje del ancho y del alto; 90%,95% = abajo a la derecha)\n" +
            "• mantener 90%,95% → pulsación larga en esa zona\n" +
            "• atrás → como el botón atrás del móvil (cierra el teclado o los comentarios)\n" +
            "• cuenta NOMBRE → cambia a esa cuenta de Instagram (cierra los comentarios, abre la lista de cuentas y la pulsa)\n" +
            "• cuentas a b c → tus cuentas en orden; con «cuenta siguiente» + «repetir» cambia a la siguiente en cada vuelta\n" +
            "• mirar → baja y sube por los comentarios un rato (con «mirar azar», solo a veces)\n" +
            "• cuenta siguiente (sin línea «cuentas») → va pasando por TODAS las cuentas que tengas en Instagram\n" +
            "• cuenta doble → doble toque en tu foto de perfil (Instagram solo salta entre tus 2 últimas cuentas)\n" +
            "• descanso 10-20 → pausa al azar de 10 a 20 minutos\n" +
            "• historias 1-2 min → abre las historias de arriba y las mira entre 1 y 2 minutos\n" +
            "• historias 3-5 → abre las historias de arriba y ve entre 3 y 5 pasándolas (con «historias azar», solo a veces); después pon «enlace»\n" +
            "• escribir menciones 1 lento 5-20 → la mitad de las veces (al azar) escribe poco a poco, tardando entre 5 y 20 segundos; las demás, de golpe\n" +
            "• megusta → en la publicación abierta da me gusta, solo si el corazón no está rojo (si ya está rojo no lo toca)\n" +
            "• seguir → si junto al nombre de la cuenta pone «Seguir», la sigue; si ya pone «Siguiendo», no hace nada\n" +
            "• comprobar → con los comentarios abiertos, mira desde la cuenta nueva si se ve el último comentario de la cuenta anterior (en «Los más recientes») y lo apunta en 📊 Registro\n" +
            "• historia → (solo en Star App Historias) sube la publicación a tu historia y etiqueta a la cuenta que la publicó; «historia @cuenta» etiqueta a esa; Cada cuenta tuya lo hace una sola vez por enlace\n" +
            "• inicio → sale a la pantalla principal y baja y sube por las publicaciones (con «inicio azar», solo a veces); después pon «enlace»\n" +
            "• limite 20 → cada cuenta hace como mucho 20 comentarios al día; luego pasa a la siguiente\n" +
            "• hora 21:30 → espera hasta esa hora para seguir (deja el móvil encendido)\n" +
            "• escribir lista → pone el siguiente comentario de tu lista\n" +
            "• escribir azar → pone un comentario de tu lista al azar\n" +
            "• escribir menciones → pone @amigos al azar de tu cuadro de menciones (cuántos: selector de abajo), con una frase tuya si quieres\n" +
            "• escribir menciones 3 → igual, con 3 menciones (de 1 a 5)\n" +
            "• escribir copiados menciones 2 → un comentario copiado al azar (de TUS COMENTARIOS) + 2 menciones\n" +
            "• enlace → abre el enlace marcado en el Etiquetador (si no hay, el siguiente de los guardados); enlace 2 = el enlace 2\n" +
            "• imagen 1 → busca en pantalla la imagen 1 de la app y la pulsa (imagen 2 = otra)\n" +
            "• escribir Hola → pone ese texto fijo\n" +
            "• Añade | 30 al final de cualquier línea para esperar 30 s después (| 30-60 = al azar entre 30 y 60)\n" +
            "• repetir 10 → repite todo el guion 10 veces\n" +
            "• # al inicio = nota (se ignora)"
        )

        // ---------- Guiones guardados ----------
        label("GUIONES GUARDADOS (por ejemplo uno para Instagram y otro para TikTok):")
        savedSpinner = Spinner(ctx)
        root.addView(savedSpinner)
        refreshSaved(null)
        val savedBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            root.addView(this)
        }
        Button(ctx).apply {
            text = "Guardar como…"
            setOnClickListener { askSaveName() }
            savedBar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        Button(ctx).apply {
            text = "Borrar este"
            setOnClickListener { deleteSaved() }
            savedBar.addView(this, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        script = EditText(ctx).apply {
            minLines = 8
            gravity = Gravity.TOP
            typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(prefs.getString("script", null) ?: phrase3Script)
            root.addView(this)
        }
        // El selector carga el guion elegido (se ignora la primera llamada automática)
        var first = true
        savedSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (first) { first = false; return }
                if (pos > 0) {
                    val name = savedSpinner.selectedItem.toString()
                    val text = when (name) {
                        fixedName -> defaultScript
                        previousName -> previousScript
                        slowName -> slowScript
                        slow2Name -> slow2Script
                        phrase3Name -> phrase3Script
                        fastName -> fastScript
                        quickName -> quickScript
                        onlyPhraseName -> onlyPhraseScript
                        onlyPhrase3Name -> onlyPhrase3Script
                        else -> loadScripts().optString(name, "")
                    }
                    if (text.isNotEmpty()) script.setText(text)
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        Button(ctx).apply {
            text = "Poner mi guion fijo"
            setOnClickListener { script.setText(defaultScript) }
            root.addView(this)
        }

        label("TUS COMENTARIOS, uno por línea (se rellenan solos al generar la lista en el Etiquetador; también puedes pegarlos aquí):")
        box = multi(6, prefs.getString("comments", "") ?: "")

        label("TUS MENCIONES, una por línea (se rellenan solas desde el cuadro «Menciones» del Etiquetador; también puedes escribirlas aquí):")
        friendsBox = multi(4, Macro.misMenciones(ctx))
        // 📌 Menciones fijas: se guardan aparte y no se borran ni cambian solas (ni el Etiquetador ni el guion)
        CheckBox(ctx).apply {
            text = "📌 Menciones fijas (no se borran ni cambian solas)"
            textSize = 15f
            isChecked = prefs.getBoolean("menciones_fijas_on", true)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean("menciones_fijas_on", on).apply()
                if (on) guardarMencionesFijas()
                toast(if (on) "📌 Menciones fijas activadas" else "Menciones fijas desactivadas")
            }
            root.addView(this)
        }
        Button(ctx).apply {
            text = "📌 Guardar estas como mis menciones fijas"
            setOnClickListener { guardarMencionesFijas(); toast("Guardadas ${friendsBox.text.lines().count { it.isNotBlank() }} menciones fijas") }
            root.addView(this)
        }

        label("Menciones por comentario (1 a 5), para «escribir menciones»:")
        mentionsN = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, listOf("1", "2", "3", "4", "5"))
            setSelection((prefs.getInt("mentionsN", 2) - 1).coerceIn(0, 4))
            root.addView(this)
        }

        label("TUS FRASES (opcional), una por línea. Con «escribir menciones» se elige una al azar y se junta con las menciones. Déjalo vacío para poner solo menciones:")
        // Si no hay frases, se ponen solas las frases fijas «Trono + bolso»
        phrasesBox = multi(3, (prefs.getString("phrases", "") ?: "").ifBlank { Macro.fixedPhrases(ctx).joinToString("\n") })
        Button(ctx).apply {
            text = "Poner mis frases fijas (Trono + bolso)"
            setOnClickListener { phrasesBox.setText(Macro.fixedPhrases(ctx).joinToString("\n")) }
            root.addView(this)
        }
        Button(ctx).apply {
            text = "Poner frases Chris Botti (402)"
            setOnClickListener {
                val l = Macro.chrisBottiPhrases(ctx)
                phrasesBox.setText(l.joinToString("\n"))
                toast("Puestas ${l.size} frases de Chris Botti")
            }
            root.addView(this)
        }
        label("Dónde va la frase:")
        phrasePos = Spinner(ctx).apply {
            adapter = ArrayAdapter(
                ctx, android.R.layout.simple_spinner_dropdown_item,
                listOf("Delante de las menciones", "Detrás de las menciones", "Al azar (a veces delante, a veces detrás)")
            )
            setSelection(prefs.getInt("phrasePos", 0).coerceIn(0, 2))
            root.addView(this)
        }
        label("Probabilidad de poner frase (0 a 100 %):")
        phraseChance = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("phraseChance", 100).toString())
            root.addView(this)
        }

        label(
            "Límite de seguridad: al menos 10 s entre un comentario y el siguiente. " +
            "Si aparece un aviso de bloqueo de Instagram, el guion se para solo y el móvil vibra."
        )

        startBtn = Button(ctx).apply {
            text = "▶ Iniciar el guion de abajo (solo si lo editas a mano)"
            setOnClickListener {
                val list = box.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
                val s = ClickService.instance
                when {
                    s == null -> askForService()
                    else -> {
                        saveAll()
                        val missing = problems(script.text.toString())
                        if (missing.isEmpty()) {
                            startScript(s, list)
                        } else {
                            AlertDialog.Builder(this@CommentActivity)
                                .setTitle("Antes de empezar, falta esto")
                                .setMessage("• " + missing.joinToString("\n\n• "))
                                .setPositiveButton("Iniciar igualmente") { _, _ -> startScript(s, list) }
                                .setNegativeButton("Cancelar", null)
                                .show()
                        }
                    }
                }
            }
            root.addView(this)
        }
        refreshStatus()
        setContentView(ScrollView(ctx).apply { addView(root) })
        StarColors.watch(root)
        if (prefs.getBoolean("todo_fijo", true)) ponerFijo(false)
        else panelResumen.text = "👆 Elige cuántas menciones y si lleva frase: el guion se pone solo."
    }

    override fun onPause() {
        super.onPause()
        saveAll()
    }

    override fun onResume() {
        super.onResume()
        // El Etiquetador puede haber cambiado los comentarios o las menciones mientras esta pantalla estaba en segundo plano.
        val c = prefs.getString("comments", "") ?: ""
        if (box.text.toString() != c) box.setText(c)
        val f = Macro.misMenciones(this)
        if (friendsBox.text.toString() != f) friendsBox.setText(f)
        refreshImages()
        refreshStatus()
    }

    /** Guarda el cuadro «TUS MENCIONES» como menciones fijas. */
    private fun guardarMencionesFijas() {
        val t = friendsBox.text.toString().trim()
        if (t.isEmpty()) return
        prefs.edit().putString("menciones_fijas", t).putString("friends", t).apply()
    }

    private fun saveAll() {
        // Con las menciones fijas activadas, lo que escribas tú en el cuadro pasa a ser tu lista fija
        if (prefs.getBoolean("menciones_fijas_on", true) && friendsBox.text.isNotBlank()) guardarMencionesFijas()
        // Si has cambiado a mano «TUS FRASES», se quedan como tus frases fijas (no se ponen otra vez las de Chris Botti)
        val ahora = phrasesBox.text.toString().trim()
        val modo = prefs.getString("frases_fijas", "mias")
        val deLista = when (modo) { "trono" -> Macro.fixedPhrases(this); "botti" -> Macro.chrisBottiPhrases(this); else -> null }
        if (ahora.isNotEmpty() && (deLista == null || ahora != deLista.joinToString("\n").trim())) {
            prefs.edit().putString("frases_fijas", "mias").putString("mis_frases_fijas", ahora).apply()
            if (modo != "mias") frasesFijas.setSelection(2)
        }
        prefs.edit()
            .putString("script", script.text.toString())
            .putString("comments", box.text.toString())
            .putString("friends", friendsBox.text.toString())
            .putInt("mentionsN", mentionsN.selectedItemPosition + 1)
            .putString("phrases", phrasesBox.text.toString())
            .putInt("phrasePos", phrasePos.selectedItemPosition)
            .putInt("phraseChance", (phraseChance.text.toString().toIntOrNull() ?: 100).coerceIn(0, 100))
            .putString("ask", askBox.text.toString())
            .putString("apiKey", apiKeyBox.text.toString().trim())
            .apply()
    }

    // ---------- Asistente ----------
    private fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Dime qué quieres que haga")
        try {
            startActivityForResult(i, voiceCode)
        } catch (e: ActivityNotFoundException) {
            toast("Tu móvil no tiene reconocimiento de voz. Escribe la frase en el cuadro.")
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureCode) {
            val pending = pendingScript
            pendingScript = null
            if (resultCode == RESULT_OK && data != null) {
                startForegroundService(Intent(this, ScreenCaptureService::class.java).putExtra("code", resultCode).putExtra("data", data))
                toast("Captura de pantalla permitida")
                val s = ClickService.instance
                if (pending != null && s != null) {
                    // Un momento para que la captura arranque y empieza el guion
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        Macro.start(s, pending, pendingList)
                        moveTaskToBack(true)
                    }, 1200L)
                }
            } else {
                toast("Sin el permiso de captura el guion no puede funcionar")
            }
            refreshStatus()
            return
        }
        if (requestCode == voiceCode && resultCode == RESULT_OK) {
            val said = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
            val old = askBox.text.toString().trim()
            askBox.setText(if (old.isEmpty()) said else "$old. $said")
            askBox.setSelection(askBox.text.length)
        }
        if (requestCode == pickCode && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            addImage(uri)
            Galeria.guardar(this, uri)   // también queda guardada en «Mis fotos»
        }
        if (requestCode == Galeria.PEDIR && resultCode == RESULT_OK) {
            Galeria.recibir(this, data) { refreshImages(); refreshStatus() }
        }
        if (requestCode == exportCode && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            writeBackup(uri)
        }
        if (requestCode == importCode && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            readBackup(uri)
        }
    }

    // ---------- Copia de seguridad ----------
    /** Lo que no se copia: las imágenes (hay que hacerlas en cada móvil) y el registro. */
    private val notInBackup = setOf("steps", "registro", "registro_menciones", "informe", "ultimo_fallo", "servicio_eventos")

    private fun exportBackup() {
        saveAll()
        val name = "StarApp-copia-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".json"
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, name)
        }
        try { startActivityForResult(i, exportCode) } catch (e: Exception) { toast("No se pudo abrir el selector de archivos") }
    }

    private fun writeBackup(uri: android.net.Uri) {
        try {
            val o = org.json.JSONObject()
            o.put("app", "StarApp")
            val data = org.json.JSONObject()
            for ((k, v) in prefs.all) {
                if (k in notInBackup || v == null) continue
                val t = when (v) {
                    is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; is String -> "s"; else -> null
                } ?: continue
                data.put(k, org.json.JSONObject().put("t", t).put("v", v))
            }
            o.put("datos", data)
            contentResolver.openOutputStream(uri)?.use { it.write(o.toString(1).toByteArray()) }
            toast("Copia guardada. Pásala al otro móvil y allí pulsa «📂 Cargar copia».")
        } catch (e: Exception) {
            toast("No se pudo guardar la copia: ${e.message}")
        }
    }

    private fun importBackup() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try { startActivityForResult(i, importCode) } catch (e: Exception) { toast("No se pudo abrir el selector de archivos") }
    }

    private fun readBackup(uri: android.net.Uri) {
        try {
            val txt = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return
            val o = org.json.JSONObject(txt)
            val data = o.optJSONObject("datos")
            if (o.optString("app") != "StarApp" || data == null) {
                toast("Ese archivo no es una copia de Star App")
                return
            }
            AlertDialog.Builder(this)
                .setTitle("Cargar copia")
                .setMessage("Se cambiarán tus menciones, comentarios, guiones, enlaces y ajustes por los de la copia. Las imágenes no se tocan. ¿Seguir?")
                .setPositiveButton("Cargar") { _, _ ->
                    val e = prefs.edit()
                    for (k in data.keys()) {
                        if (k in notInBackup) continue
                        val item = data.optJSONObject(k) ?: continue
                        when (item.optString("t")) {
                            "b" -> e.putBoolean(k, item.optBoolean("v"))
                            "i" -> e.putInt(k, item.optInt("v"))
                            "l" -> e.putLong(k, item.optLong("v"))
                            "f" -> e.putFloat(k, item.optDouble("v").toFloat())
                            "s" -> e.putString(k, item.optString("v"))
                        }
                    }
                    e.commit()
                    toast("Copia cargada. Las imágenes tienes que hacerlas en este móvil.")
                    recreate()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        } catch (e: Exception) {
            toast("No se pudo leer la copia: ${e.message}")
        }
    }

    // ---------- Pruebas e informe ----------
    /** Prueba solo el cambio de cuenta (con la línea «cuentas» del guion, si la hay). */
    private fun testAccountSwitch() {
        val s = ClickService.instance
        if (s == null) {
            askForService()
            return
        }
        saveAll()
        val cuentas = script.text.toString().lines().map { it.trim() }
            .firstOrNull { it.lowercase().startsWith("cuentas ") }
        val test = (if (cuentas != null) "$cuentas\n" else "") + "cuenta siguiente"
        AlertDialog.Builder(this)
            .setTitle("🧪 Probar cambio de cuenta")
            .setMessage("Star App abrirá Instagram y cambiará a otra cuenta, sin comentar nada.\n\n" +
                "Cuando termine (o si se para), vuelve aquí y pulsa «🐞 Informe» para ver qué ha pasado.")
            .setPositiveButton("Probar") { _, _ ->
                if (!captureReady()) {
                    pendingScript = test
                    pendingList = emptyList()
                    askCapture()
                } else {
                    Macro.start(s, test, emptyList())
                    moveTaskToBack(true)
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun isXiaomi(): Boolean {
        val m = (android.os.Build.MANUFACTURER + " " + android.os.Build.BRAND).lowercase()
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")
    }

    /** Abre en Xiaomi la pantalla de «Inicio automático» o la de «Otros permisos» de Star App (o su información si no se puede). */
    private fun openXiaomi(autostart: Boolean) {
        val tries = if (autostart) listOf(
            Intent().setComponent(android.content.ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
        ) else listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity").putExtra("extra_pkgname", packageName),
            Intent("miui.intent.action.APP_PERM_EDITOR").setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity").putExtra("extra_pkgname", packageName)
        )
        for (i in tries) {
            try {
                startActivity(i)
                toast(if (autostart) "Busca Star App y actívala" else "Permite «Mostrar ventanas emergentes mientras se ejecuta en segundo plano»")
                return
            } catch (e: Exception) {
            }
        }
        try {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
            toast(if (autostart) "Busca «Inicio automático» y actívalo" else "Entra en «Otros permisos»")
        } catch (e: Exception) {
            toast("No he podido abrir los ajustes")
        }
    }

    /** Falta el servicio de accesibilidad: explica qué hacer y abre los Ajustes de accesibilidad. */
    private fun askForService() {
        val on = ClickService.enabledInSettings(this)
        val msg = if (on) {
            "Star App está activada en Accesibilidad, pero el servicio no está funcionando.\n\n" +
                "Pulsa «Abrir Ajustes», entra en Star App, APÁGALA y vuelve a ENCENDERLA." +
                (if (isXiaomi()) "\n\nEn Xiaomi/Redmi, antes: «⚙ Inicio automático» activado para Star App y su batería en «Sin restricciones»." else "")
        } else {
            "Pulsa «Abrir Ajustes», busca Star App y actívala."
        }
        AlertDialog.Builder(this)
            .setTitle("Falta la accesibilidad de Star App")
            .setMessage(msg)
            .setPositiveButton("Abrir Ajustes") { _, _ ->
                try { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (e: Exception) {}
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Enseña el informe del último guion, con un botón para copiarlo y pegarlo en el chat. */
    private fun showReport() {
        val txt = Macro.traceText(this)
        val head = Macro.reportHead(this)
        val body = txt.removePrefix(head)
        AlertDialog.Builder(this)
            .setTitle("🐞 Informe (versión " + (try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" }) + ")")
            .setMessage(head + (if (body.isBlank()) "Todavía no hay informe del guion. Inícialo o pulsa «🧪 Probar cambio de cuenta»." else body.takeLast(6000)))
            .setPositiveButton("Copiar") { _, _ ->
                val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("informe Star App", txt))
                toast("Informe copiado. Pégalo en el chat.")
            }
            .setNegativeButton("Cerrar", null)
            .setNeutralButton("Borrar fallo") { _, _ ->
                prefs.edit().remove("ultimo_fallo").apply()
                toast("Fallo borrado del informe")
            }
            .show()
    }

    // ---------- Registro ----------
    private fun showLog() {
        val log = Macro.loadLog(this)
        val men = Macro.loadMentions(this)
        val days = (log.keys().asSequence() + men.keys().asSequence()).toSortedSet().toList().sortedDescending().take(7)
        val sb = StringBuilder()
        if (days.isEmpty()) sb.append("Todavía no hay comentarios registrados.")
        var weekMentions = 0
        for (d in days) {
            val day = log.optJSONObject(d) ?: org.json.JSONObject()
            val mday = men.optJSONObject(d)
            val maccts = mday?.optJSONObject("cuentas") ?: org.json.JSONObject()
            val people = mday?.optJSONObject("personas") ?: org.json.JSONObject()
            var total = 0
            for (k in day.keys()) total += day.optInt(k)
            var totalM = 0
            for (k in maccts.keys()) totalM += maccts.optInt(k)
            weekMentions += totalM
            sb.append("📅 ").append(d).append(" — ").append(total).append(" comentarios · ").append(totalM).append(" menciones\n")
            val accounts = (day.keys().asSequence() + maccts.keys().asSequence()).toSortedSet()
            val lines = accounts.map { Triple(it, day.optInt(it, 0), maccts.optInt(it, 0)) }.sortedByDescending { it.second }
            for ((k, n, m) in lines) {
                sb.append("   • ").append(k).append(": ").append(n).append(" comentarios · ").append(m).append(" menciones\n")
            }
            val top = people.keys().asSequence().map { Pair(it, people.optInt(it)) }.sortedByDescending { it.second }.take(8).toList()
            if (top.isNotEmpty()) {
                sb.append("   👥 Más mencionados: ").append(top.joinToString(", ") { "${it.first} ×${it.second}" }).append("\n")
            }
            sb.append("\n")
        }
        if (days.isNotEmpty()) sb.append("Menciones en estos días: ").append(weekMentions)
        val vis = (prefs.getString("visibilidad", "") ?: "").lines().filter { it.isNotBlank() }
        if (vis.isNotEmpty()) {
            sb.append("\n\n👀 ¿Se ven los comentarios? (mirado desde otra cuenta, en «Los más recientes»)\n")
            for (l in vis.takeLast(15).reversed()) sb.append("   • ").append(l).append("\n")
        }
        AlertDialog.Builder(this)
            .setTitle("📊 Comentarios y menciones (últimos 7 días)")
            .setMessage(sb.toString().trim())
            .setPositiveButton("Cerrar", null)
            .setNeutralButton("Borrar registro") { _, _ ->
                prefs.edit().remove("registro").remove("registro_menciones").remove("visibilidad").apply()
                toast("Registro borrado")
            }
            .show()
    }

    /** Resumen de lo que está conectado y listo, y de lo que falta. */
    private fun refreshStatus() {
        val svc = ClickService.instance != null
        val images = StepStore.load(this).count { it.type == "image" }
        val links = (0 until ReglasGuion.MAX_ENLACES).count { (prefs.getString("link$it", "") ?: "").trim().isNotEmpty() }
        val marked = (prefs.getString("linkSelUrl", "") ?: "").trim().isNotEmpty()
        val comments = box.text.toString().lines().count { it.trim().isNotEmpty() }
        val friends = friendsBox.text.toString().lines().count { it.trim().isNotEmpty() }
        val steps = script.text.toString().lines().map { it.trim() }
            .count { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("repetir") }
        val blockers = ArrayList<String>()
        val onInSettings = ClickService.enabledInSettings(this)
        if (!svc && onInSettings) {
            val ev = Macro.marks(this).lines().filter { it.isNotBlank() }
            val last = ev.takeLast(3).joinToString("\n   ")
            blockers.add("La accesibilidad de Star App está activada en Ajustes, pero el servicio no está funcionando. " +
                "Apágala y vuelve a encenderla (Ajustes → Accesibilidad → Star App)." +
                (if (isXiaomi()) " En Xiaomi/Redmi, antes activa «⚙ Inicio automático» (botón de abajo) y pon la batería de Star App en «Sin restricciones»."
                 else " Si sigue igual, reinicia el móvil y pon la batería de Star App en «Sin restricciones».") +
                "\n   Lo último que apuntó el servicio: " + (if (ev.isEmpty()) "nada, nunca ha arrancado en este móvil" else "\n   $last"))
        }
        else if (!svc) blockers.add("Activa el servicio de accesibilidad de Star App (pantalla principal, botón 1).")
        blockers.addAll(problems(script.text.toString()))
        fun mark(ok: Boolean) = if (ok) "✅" else "➖"
        val sb = StringBuilder()
        sb.append(if (blockers.isEmpty()) "✅ TODO LISTO PARA INICIAR ($steps pasos)" else "⚠ FALTA ALGO ANTES DE INICIAR")
        sb.append("\n").append(if (svc) "✅" else "❌").append(" Servicio de accesibilidad: ")
            .append(if (svc) "activo" else if (onInSettings) "activado en Ajustes pero sin arrancar" else "desactivado")
        if (android.os.Build.VERSION.SDK_INT < 30) {
            val cap = ScreenCaptureService.instance != null
            sb.append("\n").append(if (cap) "✅" else "❌").append(" Captura de pantalla: ")
                .append(if (cap) "permitida" else "falta (al pulsar Iniciar te la pedirá)")
        }
        sb.append("\n").append(mark(links > 0 || marked)).append(" Enlaces: ")
            .append(if (marked) "uno marcado en el Etiquetador, " else "").append(links).append(" guardado(s)")
        sb.append("\n").append(mark(images > 0)).append(" Imágenes: ").append(images)
        sb.append("\n").append(mark(comments > 0)).append(" Comentarios: ").append(comments)
        sb.append("\n").append(mark(friends > 0)).append(" Menciones: ").append(friends)
        if (blockers.isNotEmpty()) sb.append("\n\nFalta:\n• ").append(blockers.joinToString("\n• "))
        statusBox.text = sb.toString()
    }

    private fun startScript(s: ClickService, list: List<String>) {
        saveAll()
        if (!captureReady()) {
            // En Android 10 o anterior el permiso de captura se pierde al actualizar la app o reiniciar el móvil
            pendingScript = script.text.toString()
            pendingList = list
            askCapture()
            return
        }
        Macro.start(s, script.text.toString(), list)
        moveTaskToBack(true)
    }

    /** ¿Puede la app ver la pantalla? (desde Android 11 no hace falta permiso aparte) */
    private fun captureReady(): Boolean =
        android.os.Build.VERSION.SDK_INT >= 30 || ScreenCaptureService.instance != null

    private var pendingScript: String? = null
    private var pendingList: List<String> = emptyList()
    private val captureCode = 77

    private fun askCapture() {
        AlertDialog.Builder(this)
            .setTitle("Falta el permiso de captura de pantalla")
            .setMessage("Sin él la app no puede ver la pantalla ni encontrar tus imágenes.\n\n" +
                "En tu móvil se pierde al instalar una versión nueva o al reiniciar.\n\n" +
                "Pulsa «Dar permiso» y luego «Empezar ahora»; el guion empezará solo.")
            .setPositiveButton("Dar permiso") { _, _ ->
                val mgr = getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
                try { startActivityForResult(mgr.createScreenCaptureIntent(), captureCode) } catch (e: Exception) { toast("No se pudo pedir el permiso") }
            }
            .setNegativeButton("Cancelar") { _, _ -> pendingScript = null }
            .show()
    }

    /** Cosas que faltan para que el guion funcione (vacío si todo está listo). */
    private fun problems(scriptText: String): List<String> {
        var maxImage = 0
        var linkNo = 0
        var usesLink = false
        var usesComments = false
        var usesMentions = false
        for (raw in scriptText.lines()) {
            var line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val bar = line.lastIndexOf('|')
            if (bar >= 0) line = line.substring(0, bar).trim()
            val sp = line.indexOf(' ')
            val op = (if (sp < 0) line else line.substring(0, sp)).lowercase()
            val arg = if (sp < 0) "" else line.substring(sp + 1).trim().lowercase()
            when (op) {
                "imagen" -> maxImage = maxOf(maxImage, arg.toIntOrNull() ?: 1)
                "enlace" -> {
                    usesLink = true
                    linkNo = maxOf(linkNo, arg.toIntOrNull() ?: 0)
                }
                "escribir" -> {
                    if (arg == "azar" || arg == "lista" || arg.startsWith("copiado")) usesComments = true
                    if (arg.startsWith("menciones") || (arg.startsWith("copiado") && arg.contains("mencion"))) usesMentions = true
                }
            }
        }
        val out = ArrayList<String>()
        val images = StepStore.load(this).count { it.type == "image" }
        if (maxImage > images) {
            out.add(
                if (images == 0) "El guion usa imágenes, pero no hay ninguna subida. Añádelas en el panel «Imágenes»."
                else "El guion usa la imagen $maxImage, pero solo tienes $images subida(s). Añade las que falten en el panel «Imágenes»."
            )
        }
        if (usesLink) {
            val links = (0 until ReglasGuion.MAX_ENLACES).map { (prefs.getString("link$it", "") ?: "").trim() }
            val marked = (prefs.getString("linkSelUrl", "") ?: "").trim()
            if (linkNo > 0) {
                if (links.getOrNull(linkNo - 1).isNullOrEmpty()) out.add("El guion abre el enlace $linkNo, pero está vacío.")
            } else if (marked.isEmpty() && links.all { it.isEmpty() }) {
                out.add("El guion abre un enlace, pero no hay ninguno. Ponlo en «Enlaces del sorteo» del Etiquetador o en «Enlace 1» de la pantalla principal.")
            }
        }
        if (usesComments && box.text.toString().lines().none { it.trim().isNotEmpty() }) {
            out.add("El guion escribe comentarios copiados, pero «TUS COMENTARIOS» está vacío (se rellena al generar la lista en el Etiquetador).")
        }
        if (usesMentions && friendsBox.text.toString().lines().none { it.trim().isNotEmpty() }) {
            out.add("El guion escribe menciones, pero la lista de menciones está vacía (escríbelas en el Etiquetador).")
        }
        for (bad in Assistant.badLines(scriptText)) out.add("La app no entiende la línea: $bad")
        return out
    }

    // ---------- Imágenes ----------
    private fun refreshImages() {
        imagesBox.removeAllViews()
        val imgs = StepStore.load(this).filter { it.type == "image" }
        if (imgs.isEmpty()) {
            imagesBox.addView(TextView(this).apply { text = "(Aún no hay imágenes)" })
            return
        }
        imgs.forEachIndexed { n, st ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 12, 0, 12)
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val thumb = BitmapFactory.decodeFile(File(filesDir, st.value).path, opts)
            row.addView(ImageView(this).apply {
                adjustViewBounds = true
                maxHeight = 140
                maxWidth = 280
                if (thumb != null) setImageBitmap(thumb)
            })
            row.addView(
                TextView(this).apply {
                    text = "  Imagen " + (n + 1)
                    textSize = 16f
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(Button(this).apply {
                text = "🔄"
                setOnClickListener {
                    Galeria.mostrar(this@CommentActivity, st.id, "Elige la nueva imagen ${n + 1}") { refreshImages(); refreshStatus() }
                }
            })
            row.addView(Button(this).apply {
                text = "✕"
                setOnClickListener { confirmDeleteImage(st, n + 1) }
            })
            imagesBox.addView(row)
        }
    }

    private fun confirmDeleteImage(st: Step, number: Int) {
        AlertDialog.Builder(this)
            .setTitle("Borrar la imagen $number")
            .setMessage("Las imágenes siguientes pasarán a tener un número menos. Revisa tu guion.")
            .setPositiveButton("Borrar") { _, _ ->
                val all = StepStore.load(this)
                all.removeAll { it.id == st.id }
                File(filesDir, st.value).delete()
                StepStore.save(this, all)
                refreshImages()
                refreshStatus()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun addImage(uri: android.net.Uri) {
        val id = System.currentTimeMillis()
        val name = "img_" + id + ".png"
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                File(filesDir, name).outputStream().use { input.copyTo(it) }
            }
        } catch (e: Exception) {
            toast("No se pudo leer la imagen")
            return
        }
        val all = StepStore.load(this)
        all.add(Step(id, "image", name))
        StepStore.save(this, all)
        refreshImages()
        refreshStatus()
        toast("Añadida como imagen " + all.count { it.type == "image" })
    }

    private fun createFromAsk() {
        val request = askBox.text.toString().trim()
        if (request.isEmpty()) {
            toast("Escribe o di primero lo que quieres que haga")
            return
        }
        val local = Assistant.interpret(request)
        val key = apiKeyBox.text.toString().trim()
        if (key.isEmpty()) {
            useLocal(local, "")
            return
        }
        toast("Pensando… un momento")
        Assistant.askAI(key, request) { script, error ->
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (script != null) {
                    showProposal(script, "Lo ha creado la IA. Revísalo antes de usarlo.")
                } else {
                    useLocal(local, "No he podido usar la IA (" + (error ?: "sin conexión") + "). ")
                }
            }
        }
    }

    /** Usa el intérprete sin IA. «prefix» explica por qué, si venimos de un fallo de la IA. */
    private fun useLocal(local: Assistant.Result, prefix: String) {
        if (local.script != null) {
            val extra = if (local.notes.isEmpty()) "" else "\n\n" + local.notes.joinToString("\n\n")
            showProposal(local.script, prefix + "Lo he entendido sin usar IA." + extra)
            return
        }
        val what = if (local.unknown.isEmpty()) "" else "\n\nNo he entendido esta parte: «" + local.unknown.joinToString("», «") + "»"
        AlertDialog.Builder(this)
            .setTitle("No lo he entendido del todo")
            .setMessage(
                prefix + "Prueba con frases más sencillas, una acción detrás de otra. Por ejemplo: «abre el enlace, pulsa la imagen 1, " +
                "escribe un comentario copiado con 2 menciones, pulsa la imagen 2, repite 3 veces»." + what
            )
            .setPositiveButton("Vale", null)
            .show()
    }

    private fun showProposal(text: String, note: String) {
        val missing = problems(text)
        val fullNote = if (missing.isEmpty()) note else note + "\n\nOjo, antes de iniciar:\n• " + missing.joinToString("\n• ")
        val ed = EditText(this)
        ed.setText(text)
        ed.typeface = Typeface.MONOSPACE
        ed.textSize = 14f
        ed.gravity = Gravity.TOP
        ed.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        ed.setPadding(48, 24, 48, 24)
        AlertDialog.Builder(this)
            .setTitle("Guion creado (puedes cambiarlo aquí)")
            .setMessage(fullNote)
            .setView(ScrollView(this).apply { addView(ed) })
            .setPositiveButton("Usar este guion") { _, _ ->
                script.setText(ed.text.toString())
                refreshStatus()
                toast("Guion puesto. Comprueba tus comentarios y menciones y pulsa Iniciar.")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** «Todo fijo»: guion frase + 3 menciones, 3 menciones y frases (las de siempre si no hay); las imágenes fijas ya van siempre las primeras. */
    private fun ponerFijo(avisar: Boolean) {
        ponerFrasesFijas()
        aplicarPanel(avisar)
    }

    /** El guion según el panel: cuántas menciones y si lleva frase. Usa las 2 imágenes fijas (bocadillo y flecha). */
    private fun guionElegido(n: Int, frase: Boolean): String {
        val linea = when { n == 0 -> "escribir solo frase"; frase -> "escribir menciones $n frase"; else -> "escribir menciones $n sinfrase" }
        val extra = (if (prefs.getBoolean("p_megusta", true)) "megusta\nesperar 1-2\n" else "") +
            (if (prefs.getBoolean("p_seguirdesc", true)) "seguir descripcion\nesperar 2-4\n" else "")
        var g = defaultScript.replace("escribir menciones 1", linea).replace("\nseguir\n", "\nseguir\n$extra")
            .replace("imagen 3 |", "IMGPUB").replace("imagen 2 |", "imagen 1 opcional |").replace("imagen 1 |", "imagen 1 opcional |").replace("IMGPUB", "imagen 2 |")
        if (packageName.endsWith(".historias")) {
            // En la historia: solo la tienda etiquetada (sin frase ni menciones)
            g = g.replaceFirst("esperar 8\n", "esperar 8\nhistoria\nesperar 3-5\n")
        }
        return g
    }

    /**
     * Ciclo completo: en cada cuenta sigue a la tienda, da me gusta, sigue las cuentas de la descripción,
     * escribe N comentarios seguidos (cada uno con sus menciones y frase), mira historias unos minutos
     * y cambia a la siguiente cuenta. Se repite con «repetir» hasta que lo pares con ■.
     */
    private fun cicloElegido(n: Int, frase: Boolean): String {
        val linea = when { n == 0 -> "escribir solo frase"; frase -> "escribir menciones $n frase"; else -> "escribir menciones $n sinfrase" }
        val seguidos = prefs.getInt("p_seguidos", 10).coerceIn(1, 50)
        val minutos = (prefs.getString("p_hist_min", "1-2") ?: "1-2").trim().ifEmpty { "1-2" }
        val cuentas = (prefs.getString("p_cuentas", "") ?: "").trim().split(Regex("[\\s,;]+")).map { it.removePrefix("@") }.filter { it.isNotEmpty() }
        val sb = StringBuilder()
        if (cuentas.size >= 2) sb.append("cuentas ${cuentas.joinToString(" ")}\n")
        // Lo primero tras abrir el enlace: subir la historia
        sb.append("enlace\nesperar 8\n")
        if (packageName.endsWith(".historias")) sb.append("historia\nesperar 3-5\n")
        sb.append("seguir\nesperar 1-3\n")
        if (prefs.getBoolean("p_megusta", true)) sb.append("megusta\nesperar 1-2\n")
        if (prefs.getBoolean("p_seguirdesc", true)) sb.append("seguir descripcion\nesperar 2-4\n")
        val entre = (prefs.getString("p_entre", "10-20") ?: "10-20").trim().ifEmpty { "10-20" }
        for (k in 1..seguidos) {
            // Tras publicar, espera los segundos que hayas elegido antes del siguiente comentario
            sb.append("imagen 1 opcional | 1-2\n$linea\nesperar 2-4\nimagen 2 | ${if (k < seguidos) entre else "2-4"}\n")
        }
        sb.append("historias $minutos min\ncuenta siguiente\nrepetir 1000")
        return sb.toString()
    }

    /** Lee el panel fácil, pone el guion que toca y enseña cómo quedará cada comentario. */
    private fun aplicarPanel(avisar: Boolean) {
        val n = panelMenciones.selectedItemPosition
        var frase = panelFrase.selectedItemPosition == 0
        if (n == 0 && !frase) { frase = true; panelFrase.setSelection(0); toast("Sin menciones tiene que llevar frase") }
        val ciclo = prefs.getBoolean("p_ciclo", true)
        val g = if (ciclo) cicloElegido(n, frase) else guionElegido(n, frase)
        script.setText(g)
        if (n > 0) mentionsN.setSelection(n - 1)
        prefs.edit().putInt("p_menciones", n).putBoolean("p_frase", frase).putString("script", g).apply()
        if (n > 0) prefs.edit().putInt("mentionsN", n).apply()
        val quien = listOf("@amiga1", "@amiga2", "@amiga3", "@amiga4", "@amiga5").take(n).joinToString(" ")
        val qf = listOf("Trono + bolso", "Chris Botti", "tus frases")[frasesFijas.selectedItemPosition.coerceIn(0, 2)]
        val ejemplo = when { n == 0 -> "«frase»"; frase -> "«frase» $quien"; else -> quien }
        panelResumen.text = "✏️ Cada comentario será: $ejemplo" +
            (if (frase) "\n💬 Frases: $qf" else "") +
            (if (n > 0) "\n👥 Menciones de tu lista «TUS MENCIONES»" else "") +
            (if (packageName.endsWith(".historias")) "\n📸 La historia: " + "@tienda etiquetada" else "") +
            (if (prefs.getBoolean("p_megusta", true)) "\n❤️ Me gusta si el corazón está vacío" else "") +
            (if (prefs.getBoolean("p_seguirdesc", true)) "\n➕ Sigue a las cuentas de la descripción que no sigues" else "") +
            (if (ciclo) "\n🔁 Ciclo: ${prefs.getInt("p_seguidos", 10).coerceIn(1, 50)} comentarios seguidos, ${prefs.getString("p_entre", "10-20")} s entre cada uno, historias ${prefs.getString("p_hist_min", "1-2")} min, cambia de cuenta y repite (para con ■)" else "") +
            "\n🖼 Imagen 1 = bocadillo · Imagen 2 = flecha\n👉 Pulsa ▶ Iniciar"
        if (avisar) toast("Listo: " + when { n == 0 -> "solo frase"; frase -> "frase + $n " + (if (n == 1) "mención" else "menciones"); else -> "$n " + (if (n == 1) "mención" else "menciones") + " sin frase" })
    }

    /** Pone en «TUS FRASES» las frases fijas elegidas: Trono + bolso, Chris Botti o las mías. */
    private fun ponerFrasesFijas() {
        val l = when (prefs.getString("frases_fijas", "mias")) {
            "trono" -> Macro.fixedPhrases(this)
            "botti" -> Macro.chrisBottiPhrases(this)
            else -> (prefs.getString("mis_frases_fijas", null) ?: phrasesBox.text.toString()).lines().map { it.trim() }.filter { it.isNotEmpty() }
                .ifEmpty { Macro.fixedPhrases(this) }
        }
        phrasesBox.setText(l.joinToString("\n"))
        prefs.edit().putString("phrases", phrasesBox.text.toString()).apply()
    }

    /** Lista con casillas de todas las frases (Trono + bolso, Chris Botti y las tuyas) para elegir las fijas. */
    private fun elegirFrases(vacio: Boolean = false) {
        val actuales = phrasesBox.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
        val todas = (actuales + Macro.fixedPhrases(this) + Macro.chrisBottiPhrases(this)).distinct()
        val marcadas = BooleanArray(todas.size) { !vacio && todas[it] in actuales }
        AlertDialog.Builder(this)
            .setTitle(if (vacio) "Elige tus frases fijas" else "Elige tus frases fijas (${actuales.size} marcadas)")
            .setMultiChoiceItems(todas.toTypedArray(), marcadas) { _, i, on -> marcadas[i] = on }
            .setPositiveButton("Guardar") { _, _ ->
                val elegidas = todas.filterIndexed { i, _ -> marcadas[i] }
                if (elegidas.isEmpty()) { toast("No has marcado ninguna frase"); return@setPositiveButton }
                prefs.edit().putString("mis_frases_fijas", elegidas.joinToString("\n")).putString("frases_fijas", "mias").apply()
                frasesFijas.setSelection(2)
                ponerFrasesFijas()
                toast("Guardadas ${elegidas.size} frases fijas")
            }
            .setNeutralButton("Desmarcar todas") { _, _ -> elegirFrases(true) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Pone el guion «Frase + 3 menciones», 3 menciones y las frases de siempre si no hay ninguna. */
    private fun ponerFrase3() {
        script.setText(phrase3Script)
        mentionsN.setSelection(2)
        if (phrasesBox.text.isBlank()) phrasesBox.setText(Macro.fixedPhrases(this).joinToString("\n"))
        refreshSaved(phrase3Name)
        prefs.edit().putString("script", phrase3Script).putInt("mentionsN", 3).putString("phrases", phrasesBox.text.toString()).apply()
        val faltan = if (friendsBox.text.isBlank()) "\n\n⚠ Todavía no tienes menciones: ponlas en «TUS MENCIONES» o en el cuadro «Menciones» del Etiquetador." else ""
        AlertDialog.Builder(this)
            .setTitle("⭐ Listo: frase + 3 menciones")
            .setMessage((if (packageName.endsWith(".historias"))
                "Cada comentario llevará una frase y 3 menciones.\n\nY al abrir cada publicación la subirá a tu historia etiquetando solo a la tienda (una vez por cuenta y enlace)."
            else "Cada comentario llevará una frase y 3 menciones de tu lista.") +
                "\n\n🖼 Imágenes: imagen 1 = el bocadillo 💬 y imagen 2 = la flecha de enviar (ya vienen puestas)." +
                "\n\nLas frases salen de «TUS FRASES» (están puestas las de siempre). Pulsa ▶ Iniciar." + faltan)
            .setPositiveButton("Vale", null)
            .show()
    }

    // ---------- Guiones guardados ----------
    private fun loadScripts(): JSONObject =
        try { JSONObject(prefs.getString("scripts", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    private fun refreshSaved(select: String?) {
        val names = ArrayList<String>()
        names.add("— elegir un guion guardado —")
        names.add(phrase3Name)
        names.add(fixedName)
        names.add(slowName)
        names.add(slow2Name)
        names.add(fastName)
        names.add(quickName)
        names.add(onlyPhraseName)
        names.add(onlyPhrase3Name)
        names.add(previousName)
        val it = loadScripts().keys()
        while (it.hasNext()) { val n = it.next(); if (!isFixed(n)) names.add(n) }
        savedSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        if (select != null) savedSpinner.setSelection(names.indexOf(select).coerceAtLeast(0))
    }

    private fun askSaveName() {
        val input = EditText(this)
        input.hint = "Nombre (por ejemplo Instagram)"
        AlertDialog.Builder(this)
            .setTitle("Guardar guion")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val name = input.text.toString().trim()
                if (isFixed(name)) {
                    toast("Ese nombre es el de un guion fijo. Elige otro nombre.")
                } else if (name.isNotEmpty()) {
                    val all = loadScripts()
                    all.put(name, script.text.toString())
                    prefs.edit().putString("scripts", all.toString()).apply()
                    refreshSaved(name)
                    toast("Guion «$name» guardado")
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun deleteSaved() {
        if (savedSpinner.selectedItemPosition <= 0) {
            toast("Elige primero un guion guardado")
            return
        }
        val name = savedSpinner.selectedItem.toString()
        if (isFixed(name)) {
            toast("Los guiones fijos no se pueden borrar")
            return
        }
        val all = loadScripts()
        all.remove(name)
        prefs.edit().putString("scripts", all.toString()).apply()
        refreshSaved(null)
        toast("Guion «$name» borrado")
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()
}
