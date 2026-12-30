package com.example.autoclick

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File

/**
 * «Star App Sencilla»: una sola pantalla. Pones los enlaces que quieras (empiezas con 5 y añades más con ➕), tus menciones y unas pocas opciones,
 * y el resto se hace solo: seguir a la tienda, me gusta, seguir cuentas de la descripción,
 * comentar, mirar historias y cambiar de cuenta, y vuelve a empezar.
 */
class SencillaActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    // Enlaces de publicación (5 al empezar, hasta 30 con el botón ➕), cada uno con su foto al lado
    private val linkBoxes = mutableListOf<EditText>()
    private val botonesElegir = mutableListOf<TextView>()
    private var enlaceElegido = -1 // el enlace que usa el guion en todas las vueltas; -1 = todos en orden
    private lateinit var estadoEnlaces: TextView
    private lateinit var avisos: LinearLayout
    private var tiendaBoxRef: EditText? = null
    private var enlaceTiendaRef: EditText? = null
    private var fechaTienda = ""
    private var ultimoEnlaceCopiado = ""
    private var seccionTiendas: View? = null
    private var scrollRef: ScrollView? = null
    private var botonFechaRef: Button? = null
    private var listaTiendasRef: LinearLayout? = null
    private lateinit var enlaceModoSpin: Spinner
    private val fotos = mutableListOf<ImageView>()
    private val fotoPendiente = arrayOfNulls<Runnable>(ReglasGuion.MAX_ENLACES)
    private val fotoHandler = Handler(Looper.getMainLooper())
    private lateinit var cuentasBox: EditText
    private lateinit var mencionesBox: EditText
    private lateinit var nMencionesSpin: Spinner
    private val botonesGuardar = ArrayList<TextView>()
    private val botonesAlternar = ArrayList<TextView>()
    private val totalesEnlace = ArrayList<TextView>()
    private val totalesHandler = Handler(Looper.getMainLooper())
    private val totalesRun = object : Runnable {
        override fun run() {
            refrescarTotales()
            totalesHandler.postDelayed(this, 3000L)
        }
    }
    private lateinit var botonListas: Button
    private lateinit var resumenMenciones: TextView
    private lateinit var resumenFrases: TextView
    private var listasRecogidas = true
    private lateinit var fraseBox: CheckBox
    private lateinit var frasesSpin: Spinner
    private lateinit var frasesTextoBox: EditText
    private lateinit var seguidosBox: EditText
    private lateinit var rapidoBox: CheckBox
    private lateinit var cambioBox: CheckBox
    private lateinit var cambioNBox: EditText
    private lateinit var cambioSegBox: EditText
    private lateinit var cambioSegMaxBox: EditText
    private lateinit var superBox: CheckBox
    private lateinit var rapidoHistBox: CheckBox
    private lateinit var horarioBox: CheckBox
    private lateinit var horarioDesdeBox: EditText
    private lateinit var horarioHastaBox: EditText
    private lateinit var reanudarBox: CheckBox
    private lateinit var ordenFechaBox: CheckBox
    private lateinit var avisoMudoBox: CheckBox
    private lateinit var superHistBox: CheckBox
    private lateinit var rapidoNBox: EditText
    private lateinit var entreSpin: Spinner
    private lateinit var historiasSpin: Spinner
    private lateinit var subirHistoriaBox: CheckBox
    private lateinit var megustaBox: CheckBox
    private lateinit var seguirDescBox: CheckBox
    private lateinit var guardarPubBox: CheckBox
    private lateinit var repostBox: CheckBox
    private lateinit var estado: TextView
    private var pendingScript: String? = null
    private val captureCode = 78

    companion object {
        private val ENTRE_VALORES = listOf("3-5", "10-20", "20-30", "30-45", "45-60", "60-90")
        private val ENTRE_TEXTOS = listOf("3 a 5 segundos", "10 a 20 segundos", "20 a 30 segundos", "30 a 45 segundos", "45 a 60 segundos", "1 a 1,5 minutos")
        private val HIST_VALORES = listOf("1-2", "2-3", "")
        private val HIST_TEXTOS = listOf("Mirar historias 1 a 2 minutos", "Mirar historias 2 a 3 minutos", "No mirar historias")

        // Colores de la pantalla
        private val AZUL = Color.parseColor("#1E88E5")
        private val MORADO = Color.parseColor("#8E24AA")
        private val NARANJA = Color.parseColor("#FB8C00")
        private val ROSA = Color.parseColor("#D81B60")
        private val FUCSIA = Color.parseColor("#EC407A")
        private val VERDE_AZULADO = Color.parseColor("#00897B")
        private val INDIGO = Color.parseColor("#3949AB")
        private val CIAN = Color.parseColor("#00ACC1")
        private val ROJO = Color.parseColor("#E53935")
        private val TEXTO = Color.parseColor("#263238")
        private val GRIS = Color.parseColor("#455A64")
        private val GRIS_CLARO = Color.parseColor("#90A4AE")
        private val FONDO_ARRIBA = Color.parseColor("#FDE2F3")
        private val FONDO_ABAJO = Color.parseColor("#DDEBFF")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Macro.installCrashLogger(this)
        prefs = getSharedPreferences("cfg", Context.MODE_PRIVATE)
        val ctx = this
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(36), dp(16), dp(28))
        }
        // Cada bloque va en su tarjeta blanca; «seccion» es la tarjeta donde se coloca lo siguiente
        var seccion: LinearLayout = root
        var colorSec: Int = AZUL

        fun seccionNueva(titulo: String, color: Int) {
            colorSec = color
            val tarjeta = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = redondo(Color.WHITE, 18)
                elevation = dp(4).toFloat()
                setPadding(dp(14), dp(14), dp(14), dp(14))
            }
            root.addView(tarjeta, lpRaiz(abajo = 14))
            seccion = tarjeta
            tarjeta.addView(TextView(ctx).apply {
                text = titulo
                textSize = 15f
                setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(14), dp(9), dp(14), dp(9))
                background = redondo(color, 12)
            })
        }

        fun texto(t: String, tam: Float = 13f, color: Int = GRIS): TextView = TextView(ctx).apply {
            text = t
            textSize = tam
            setTextColor(color)
            setPadding(dp(2), dp(10), dp(2), 0)
            seccion.addView(this, lpRaiz(arriba = 10))
        }

        fun caja(valor: String, multi: Boolean = false, numero: Boolean = false, pista: String = ""): EditText = EditText(ctx).apply {
            setText(valor)
            hint = pista
            setHintTextColor(GRIS_CLARO)
            setTextColor(TEXTO)
            inputType = when {
                numero -> InputType.TYPE_CLASS_NUMBER
                multi -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                else -> InputType.TYPE_CLASS_TEXT
            }
            if (multi) {
                minLines = 3
                gravity = Gravity.TOP
            }
            background = redondo(Color.parseColor("#FAFAFA"), 12, colorSec)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            seccion.addView(this, lpRaiz(arriba = 10))
        }

        fun lista(opciones: List<String>, sel: Int): Spinner = Spinner(ctx).apply {
            adapter = object : ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_item, opciones) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    (super.getView(position, convertView, parent) as TextView).apply {
                        setTextColor(TEXTO)
                        textSize = 15f
                    }

                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                    (super.getDropDownView(position, convertView, parent) as TextView).apply {
                        setTextColor(TEXTO)
                        setBackgroundColor(Color.WHITE)
                        setPadding(dp(14), dp(12), dp(14), dp(12))
                    }
            }
            setSelection(sel.coerceIn(0, opciones.size - 1))
            background = redondo(claro(colorSec), 12, colorSec)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            seccion.addView(this, lpRaiz(arriba = 10))
        }

        fun marca(t: String, on: Boolean): CheckBox = CheckBox(ctx).apply {
            text = t
            textSize = 15f
            setTextColor(TEXTO)
            buttonTintList = ColorStateList.valueOf(colorSec)
            isChecked = on
            setPadding(dp(4), dp(10), dp(4), dp(4))
            seccion.addView(this, lpRaiz(arriba = 6))
        }

        // Cabecera con degradado
        val cabecera = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = degradado(MORADO, Color.parseColor("#FF4081"), 22)
            setPadding(dp(20), dp(20), dp(20), dp(20))
            elevation = dp(6).toFloat()
        }
        cabecera.addView(TextView(ctx).apply {
            text = (when (BuildConfig.FLAVOR) { "sencillanueva" -> "⭐ Sencilla NUEVA v"; "sencilladuplicado" -> "⭐ Sencilla Duplicado v"; else -> "⭐ Star App Sencilla v" }) + (try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" })
            textSize = 24f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        })
        cabecera.addView(TextView(ctx).apply {
            text = "Pon hasta 5 enlaces y tus menciones. Lo demás se hace solo: sigue a la tienda, sube la historia, da me gusta, sigue las cuentas de la descripción, comenta, mira historias y cambia de cuenta, y vuelve a empezar."
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(0, dp(6), 0, 0)
        })
        root.addView(cabecera, lpRaiz(abajo = 12))

        // Carteles de los sorteos que acaban (arriba del todo, para verlos al abrir)
        avisos = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(avisos, lpRaiz())

        // Estado de la accesibilidad (verde si está activada, naranja si falta)
        estado = TextView(ctx).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        root.addView(estado, lpRaiz(abajo = 10))

        root.addView(Button(ctx).apply {
            text = "⚙ Activar la app (accesibilidad)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = conEfecto(redondo(AZUL, 16))
            elevation = dp(4).toFloat()
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { pedirAccesibilidad() }
        }, lpRaiz(abajo = 6))

        // Recoger / mostrar las listas largas (menciones y frases) para no tener que bajar tanto
        botonListas = Button(ctx).apply {
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = conEfecto(redondo(NARANJA, 16))
            elevation = dp(4).toFloat()
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener {
                listasRecogidas = !listasRecogidas
                prefs.edit().putBoolean("s_listas_recogidas", listasRecogidas).apply()
                aplicarListas()
            }
        }
        root.addView(botonListas, lpRaiz(abajo = 6))

        // 1. Hasta 5 enlaces, cada uno con la foto de su publicación
        seccionNueva("🔗 1. Enlaces de publicaciones", AZUL)
        texto("📷 Si no sale la foto de la publicación, pulsa el cuadro gris y elige tú una foto de la galería (por ejemplo una captura).")
        texto("📝 Debajo de cada enlace hay un cuadro amarillo para una nota corta (hasta 20 letras), por ejemplo «Chris Botti viernes». Se guarda sola.")
        texto("Pega cada enlace. A la izquierda sale la foto de la publicación. Si no marcas ninguno, el guion los usa uno tras otro, en orden. Si marcas ○ en uno, el guion usa solo ese.")
        texto("💾 al lado de un enlace guarda para esa publicación las menciones de «4» (cuántas y si llevan frase). Cuando el guion vuelva a ese enlace, las usa solas. Si sale ✅, ya tiene lo suyo guardado (pulsa ✅ para cambiarlo o quitarlo).")
        Button(ctx).apply {
            isAllCaps = false
            text = "🧹 Olvidar lo que la app tiene guardado por publicación"
            setOnClickListener {
                prefs.edit().remove("pubs_guardadas").apply()
                toast("Hecho: la app puede volver a guardar esas publicaciones")
            }
        }.also { seccion.addView(it, lpRaiz(arriba = 6)) }
        estadoEnlaces = texto("")
        enlaceElegido = prefs.getInt("s_link_sel", -1)
        val guardados = (prefs.getString("s_links", null) ?: prefs.getString("s_link", "") ?: "").lines()
        val filasEnlaces = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        seccion.addView(filasEnlaces, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        fun anadirFilaEnlace(i: Int) {
            val foto = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = redondo(Color.parseColor("#E0E0E0"), 10)
                // La foto se recorta con las mismas esquinas redondeadas del fondo
                clipToOutline = true
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                contentDescription = "Foto del enlace ${i + 1}: pulsa para subirla"
                // Pulsar la foto: elegir tú una foto de la galería para ese enlace
                setOnClickListener { elegirFotoDeGaleria(i) }
            }
            fotos.add(foto)
            val campo = EditText(ctx).apply {
                setText(guardados.getOrElse(i) { "" }.trim())
                hint = "Enlace ${i + 1}"
                setHintTextColor(GRIS_CLARO)
                setTextColor(TEXTO)
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                setSingleLine(true)
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                background = redondo(Color.parseColor("#FAFAFA"), 12, colorSec)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnEditorActionListener { v, _, _ -> cerrarTeclado(v); true }
                // Al pegar un enlace entero se baja el teclado solo, así la pantalla no se queda subida
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(t: CharSequence?, st: Int, c: Int, af: Int) {}
                    override fun onTextChanged(t: CharSequence?, st: Int, before: Int, count: Int) {
                        if (count >= 15 && t?.trim()?.startsWith("http") == true) post { cerrarTeclado(this@apply) }
                    }
                    override fun afterTextChanged(t: Editable?) {}
                })
            }
            linkBoxes.add(campo)
            // 📝 Nota corta de ese enlace (máximo 20 letras); se guarda sola al escribir
            val nota = EditText(ctx).apply {
                setText(prefs.getString("s_nota$i", "") ?: "")
                hint = "📝 Nota (20 letras)"
                setHintTextColor(GRIS_CLARO)
                setTextColor(TEXTO)
                textSize = 14f
                isSingleLine = true
                filters = arrayOf(android.text.InputFilter.LengthFilter(20))
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                background = redondo(Color.parseColor("#FFF8E1"), 10, colorSec)
                setPadding(dp(10), dp(6), dp(10), dp(6))
            }
            nota.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    prefs.edit().putString("s_nota$i", s?.toString() ?: "").apply()
                }
            })
            // Total de comentarios y menciones de ese enlace, con todas las cuentas juntas
            val total = TextView(ctx).apply {
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#6A1B9A"))
                visibility = View.GONE
            }
            totalesEnlace.add(total)
            val columna = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(campo, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(nota, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
                addView(total, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            }
            val elegir = TextView(ctx).apply {
                textSize = 26f
                gravity = Gravity.CENTER
                setTextColor(colorSec)
                setPadding(dp(10), dp(4), dp(4), dp(4))
                contentDescription = "Usar solo el enlace ${i + 1}"
                setOnClickListener { elegirEnlace(i) }
            }
            botonesElegir.add(elegir)
            // ☑ Alternar: se marcan los enlaces que se turnan (uno y otro). Sin ninguno marcado, se turnan todos.
            val alternarBtn = TextView(ctx).apply {
                textSize = 24f
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
                contentDescription = "Alternar el enlace ${i + 1} con los demás marcados"
                text = if (i in alternarMarcados()) "☑️" else "⬜"
                setOnClickListener {
                    val m = alternarMarcados().toMutableSet()
                    if (!m.add(i)) m.remove(i)
                    prefs.edit().putString("s_alternar", m.sorted().joinToString(",")).apply()
                    text = if (i in m) "☑️" else "⬜"
                    toast(if (m.isEmpty()) "Ninguno marcado: se turnan todos los enlaces" else "Se turnan solo los enlaces: " + m.sorted().joinToString(", ") { (it + 1).toString() })
                }
            }
            botonesAlternar.add(alternarBtn)
            val guardarBtn = TextView(ctx).apply {
                textSize = 22f
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
                contentDescription = "Guardar las menciones para el enlace ${i + 1}"
                setOnClickListener { guardarParaEnlace(i) }
            }
            botonesGuardar.add(guardarBtn)
            // 🏪 Pasa este enlace a «Tiendas», preparado para poner la fecha de fin
            val tiendaBtn = TextView(ctx).apply {
                text = "🏪"
                textSize = 22f
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
                contentDescription = "Pasar el enlace ${i + 1} a tiendas"
                setOnClickListener { pasarATienda(i) }
            }
            val fila = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(foto, LinearLayout.LayoutParams(dp(72), dp(72)))
                addView(columna, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10) })
                addView(alternarBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(2) })
                addView(elegir, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(4) })
                addView(guardarBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(2) })
                addView(tiendaBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(2) })
            }
            filasEnlaces.addView(fila, lpRaiz(arriba = 10))
            alEscribir(campo) {
                // El enlace que pegas arriba se copia solo al cuadro del enlace de «Tiendas» (si no has puesto otro ahí)
                val u = campo.text.toString().trim()
                val destino = enlaceTiendaRef
                if (destino != null && u.contains("instagram.com") || destino != null && u.contains("tiktok.com")) {
                    val actual = destino!!.text.toString().trim()
                    if (actual.isEmpty() || actual == ultimoEnlaceCopiado) {
                        ultimoEnlaceCopiado = u
                        destino.setText(u)
                    }
                }
                guardarListas()
                pedirFoto(i)
                refrescarGuardados()
            }
            pedirFoto(i)
        }

        // Al empezar: 5 filas, o más si ya tenías más enlaces guardados
        val ultimoConEnlace = guardados.indexOfLast { it.trim().isNotEmpty() }
        val filasIniciales = maxOf(5, prefs.getInt("s_n_enlaces", 5), ultimoConEnlace + 1).coerceAtMost(ReglasGuion.MAX_ENLACES)
        for (i in 0 until filasIniciales) anadirFilaEnlace(i)

        // ➕ Añadir otro enlace (se queda guardado cuántas filas llevas)
        val masEnlaces = Button(ctx).apply {
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = conEfecto(redondo(AZUL, 16))
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        fun textoMas() {
            masEnlaces.text = if (linkBoxes.size >= ReglasGuion.MAX_ENLACES) "Máximo ${ReglasGuion.MAX_ENLACES} enlaces"
            else "➕ Añadir otro enlace (${linkBoxes.size} ahora)"
            masEnlaces.isEnabled = linkBoxes.size < ReglasGuion.MAX_ENLACES
        }
        masEnlaces.setOnClickListener {
            if (linkBoxes.size < ReglasGuion.MAX_ENLACES) {
                anadirFilaEnlace(linkBoxes.size)
                prefs.edit().putInt("s_n_enlaces", linkBoxes.size).apply()
                textoMas()
                refrescarEnlaces()
                refrescarGuardados()
            }
        }
        textoMas()
        seccion.addView(masEnlaces, lpRaiz(arriba = 8))

        texto("🔄 Cambiar de enlace (opcional). Una «vuelta» son los comentarios seguidos de una cuenta:")
        enlaceModoSpin = lista(
            listOf("Siguiente enlace en cada vuelta", "Siguiente enlace cuando pasen todas las cuentas", "No cambiar: solo el primer enlace"),
            prefs.getInt("s_enlace_modo", 0)
        )
        texto("Si marcas ● en un enlace, se usa solo ese.")
        refrescarEnlaces()

        // Lista aparte de sorteos (tienda y fecha de fin): no depende de los enlaces, así no se pierde al borrarlos
        seccionNueva("🏪 Tiendas y fecha de fin del sorteo", INDIGO)
        texto("Se quedan guardadas aunque borres el enlace.")
        val tiendaBox = caja("", pista = "Nombre de la tienda")
        tiendaBoxRef = tiendaBox
        tiendaBox.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        tiendaBox.setOnEditorActionListener { _, _, _ -> guardarTiendaAuto(true); false }
        seccionTiendas = seccion
        val enlaceTiendaBox = caja("", pista = "Enlace de la publicación (para ver quién gana)")
        enlaceTiendaRef = enlaceTiendaBox
        val botonFecha = Button(ctx).apply {
            isAllCaps = false
            text = "📅 Elegir fecha de fin (se guarda sola)"
        }
        botonFechaRef = botonFecha
        seccion.addView(botonFecha, lpRaiz(arriba = 6))
        botonFecha.setOnClickListener {
            val hoy = java.util.Calendar.getInstance()
            android.app.DatePickerDialog(ctx, { _, a, m, d ->
                fechaTienda = String.format(java.util.Locale.US, "%04d-%02d-%02d", a, m + 1, d)
                botonFecha.text = "📅 Acaba el " + fechaBonita(fechaTienda)
                guardarTiendaAuto(true)
            }, hoy.get(java.util.Calendar.YEAR), hoy.get(java.util.Calendar.MONTH), hoy.get(java.util.Calendar.DAY_OF_MONTH)).show()
        }
        val listaTiendas = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        listaTiendasRef = listaTiendas
        seccion.addView(listaTiendas, lpRaiz(arriba = 4))
        pintarTiendas(listaTiendas)

        seccionNueva("👥 2. Cuentas (en orden; vacío = todas)", MORADO)
        texto("Sepáralas con espacios. Con 2 o más, la app cambia de cuenta sola.")
        cuentasBox = caja(prefs.getString("s_cuentas", "") ?: "", pista = "cuenta1 cuenta2 …")

        seccionNueva("💬 3. Tus menciones (una por línea)", NARANJA)
        Macro.ponerMencionesDeFabrica(this)
        mencionesBox = caja(prefs.getString("s_menciones", "") ?: "", multi = true, pista = "@amiga1")
        texto("📌 Tus 379 menciones van fijas dentro de la app (salen también en otro móvil). Puedes añadir más abajo del todo, una por línea: se quedan guardadas.")
        resumenMenciones = texto("")
        alEscribir(mencionesBox) { guardarListas(); aplicarListas() }

        seccionNueva("🔢 4. Menciones por comentario", ROSA)
        nMencionesSpin = lista(
            listOf("Sin menciones (solo frase)") + (1..20).map { if (it == 1) "1 mención" else "$it menciones" },
            prefs.getInt("s_nmen", 3)
        )
        fraseBox = marca("✅ Con frase", prefs.getBoolean("s_frase", true))
        fraseBox.setOnCheckedChangeListener { _, _ -> refrescarGuardados() }
        nMencionesSpin.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) = refrescarGuardados()
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        refrescarGuardados()

        seccionNueva("✨ 5. Frases", FUCSIA)
        frasesSpin = lista(
            listOf("Lista fija (frases de Trono)", "Chris Botti", "Mis frases (escribo abajo)", "📌 Chris Botti fijo (4179 frases)", "🧺 Hotpoint lavadora (2000 frases)", "📌 Celebro (1980 frases)"),
            prefs.getInt("s_frases_op", 0)
        )
        frasesTextoBox = caja(prefs.getString("s_frases_texto", "") ?: "", multi = true, pista = "Solo si eliges «Mis frases», una por línea")
        alEscribir(frasesTextoBox) { guardarListas(); aplicarListas() }
        texto("Las listas fijas ya vienen guardadas en la app.")
        resumenFrases = texto("")
        listasRecogidas = prefs.getBoolean("s_listas_recogidas", true)
        // «Fija las frases»: la primera vez se deja puesta la lista fija Chris Botti
        if (!prefs.getBoolean("s_frases_fijadas", false)) {
            frasesSpin.setSelection(3)
            prefs.edit().putBoolean("s_frases_fijadas", true).putInt("s_frases_op", 3).apply()
        }
        frasesSpin.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                prefs.edit().putInt("s_frases_op", pos).apply()
                aplicarListas()
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        aplicarListas()

        seccionNueva("🔁 6. Comentarios seguidos por publicación", VERDE_AZULADO)
        seguidosBox = caja(prefs.getInt("s_seguidos", 10).toString(), numero = true)
        texto("Escribe cuántos comentarios seguidos quieres en cada publicación (hasta 50), o pulsa un atajo:")
        seccion.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf(5, 10, 20, 30, 50).forEach { n ->
                addView(Button(ctx).apply {
                    isAllCaps = false
                    text = "$n"
                    setOnClickListener { seguidosBox.setText(n.toString()) }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
            }
        }, lpRaiz(arriba = 6))

        seccionNueva("⏱ 7. Segundos entre comentarios", INDIGO)
        entreSpin = lista(ENTRE_TEXTOS, ENTRE_VALORES.indexOf(prefs.getString("s_entre", "10-20") ?: "10-20").coerceAtLeast(0))

        seccionNueva("📸 8. Historias", CIAN)
        subirHistoriaBox = marca("📤 Subir historia etiquetando a la tienda", prefs.getBoolean("s_subir_hist", true))
        texto("La historia solo lleva la etiqueta de la tienda, sin frase ni menciones.")
        historiasSpin = lista(HIST_TEXTOS, HIST_VALORES.indexOf(prefs.getString("s_hist", "1-2") ?: "1-2").coerceAtLeast(0))

        seccionNueva("⚡ Modo rápido", ROJO)
        rapidoBox = marca("⚡ Solo cambiar de cuenta, volver al enlace, mencionar y publicar (sin historia, me gusta ni repost)", prefs.getBoolean("s_rapido", false))
        superBox = marca("🚀 SÚPER rápido: sube la historia etiquetando, sigue y comenta, con casi sin esperas (más riesgo de que Instagram bloquee)", prefs.getBoolean("s_super", false))
        texto("Cuántos comentarios seguidos en cada cuenta, uno tras otro en la misma publicación (hasta 50):")
        rapidoNBox = caja(prefs.getInt("s_rapido_n", 10).toString(), numero = true)
        texto("¿Subir la historia etiquetando a la tienda en estos modos?")
        rapidoHistBox = marca("📤 Subir historia en el modo ⚡ rápido", prefs.getBoolean("s_rapido_hist", false))
        superHistBox = marca("📤 Subir historia en el modo 🚀 súper rápido", prefs.getBoolean("s_super_hist", true))
        // Al marcar el súper rápido se pone 6 comentarios por cuenta (se puede cambiar)
        superBox.setOnCheckedChangeListener { _, marcado -> if (marcado) rapidoNBox.setText("6") }
        seccion.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf(5, 6, 10, 20, 30, 50).forEach { n ->
                addView(Button(ctx).apply {
                    isAllCaps = false
                    text = "$n"
                    setOnClickListener { rapidoNBox.setText(n.toString()) }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
            }
        }, lpRaiz(arriba = 6))

        seccionNueva("🔁 Solo mencionar y cambiar de cuenta", ROJO)
        cambioBox = marca("🔁 En cada cuenta: mencionar, publicar y pasar enseguida a la siguiente cuenta (sin historia, seguir, me gusta ni repost)", prefs.getBoolean("s_cambio", false))
        texto("Escribe comentarios con las menciones, los publica, cambia de cuenta y vuelve a mencionar. Si lo marcas, vale más que el modo rápido y el súper rápido de arriba.")
        texto("Cuántos comentarios en cada cuenta antes de cambiar (hasta 50):")
        cambioNBox = caja(prefs.getInt("s_cambio_n", 1).toString(), numero = true)
        seccion.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf(1, 2, 3, 5, 10).forEach { n ->
                addView(Button(ctx).apply {
                    isAllCaps = false
                    text = "$n"
                    setOnClickListener { cambioNBox.setText(n.toString()) }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
            }
        }, lpRaiz(arriba = 6))
        texto("Segundos entre un comentario y el siguiente, al azar entre dos números (de 3 a 120; menos segundos = más rápido, pero más riesgo de que Instagram bloquee).")
        texto("Desde (mínimo, segundos):")
        cambioSegBox = caja(prefs.getInt("s_cambio_seg", 5).toString(), numero = true)
        texto("Hasta (máximo, segundos):")
        cambioSegMaxBox = caja(prefs.getInt("s_cambio_seg_max", 15).toString(), numero = true)
        seccion.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf(Pair(5, 15), Pair(15, 30), Pair(30, 50), Pair(50, 60)).forEach { (d, h) ->
                addView(Button(ctx).apply {
                    isAllCaps = false
                    text = "$d-$h"
                    setOnClickListener { cambioSegBox.setText(d.toString()); cambioSegMaxBox.setText(h.toString()) }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
            }
        }, lpRaiz(arriba = 6))

        seccionNueva("⏰ Horario, reanudar y orden", VERDE_AZULADO)
        horarioBox = marca("⏰ Funcionar solo entre estas horas (fuera de ellas espera y sigue sola)", prefs.getBoolean("s_horario_on", false))
        texto("Desde las (hora, 0 a 23):")
        horarioDesdeBox = caja(prefs.getInt("s_horario_desde", 8).toString(), numero = true)
        texto("Hasta las (hora, 0 a 23):")
        horarioHastaBox = caja(prefs.getInt("s_horario_hasta", 23).toString(), numero = true)
        reanudarBox = marca("🔄 Si se cierra la app o se reinicia el móvil, seguir sola", prefs.getBoolean("s_reanudar", true))
        ordenFechaBox = marca("📅 Comentar primero los sorteos que acaban antes", prefs.getBoolean("s_orden_fecha", true))
        avisoMudoBox = marca("🔇 Que no suene el aviso rojo (solo vibra)", prefs.getBoolean("s_aviso_mudo", false))

        seccionNueva("❤️ 9. En cada publicación", ROJO)
        megustaBox = marca("❤️ Dar me gusta si el corazón está vacío", prefs.getBoolean("s_megusta", true))
        seguirDescBox = marca("➕ Seguir a las cuentas de la descripción (solo si no las sigues)", prefs.getBoolean("s_seguirdesc", true))
        guardarPubBox = marca("🔖 Guardar la publicación (solo si no está guardada)", prefs.getBoolean("s_guardarpub", false))
        repostBox = marca("🔁 Volver a publicar / repost (solo si no lo has hecho)", prefs.getBoolean("s_repost", false))

        root.addView(Button(ctx).apply {
            text = "👁 Ver los pasos que hará"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = conEfecto(redondo(MORADO, 16))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { verPasos() }
        }, lpRaiz(arriba = 8))

        root.addView(Button(ctx).apply {
            text = "🚀 EMPEZAR TODO AUTOMÁTICO"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            textSize = 18f
            background = conEfecto(degradado(Color.parseColor("#FF4081"), Color.parseColor("#FF6D00"), 30))
            elevation = dp(8).toFloat()
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setOnClickListener { empezar() }
        }, lpRaiz(arriba = 8, abajo = 14))

        root.addView(Button(ctx).apply {
            text = "💾 Copia de seguridad (guardar o restaurar todo)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = conEfecto(redondo(INDIGO, 16))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { copiaDeSeguridad() }
        }, lpRaiz(arriba = 6))

        root.addView(Button(ctx).apply {
            text = "📖 Historias ya subidas (qué cuenta y qué enlace)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = conEfecto(redondo(INDIGO, 16))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { verHistoriasSubidas() }
        }, lpRaiz(arriba = 6))

        root.addView(Button(ctx).apply {
            text = "📌 Cuánto he comentado en cada publicación"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = conEfecto(redondo(ROSA, 16))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { verPorPublicacion() }
        }, lpRaiz(arriba = 6))

        root.addView(Button(ctx).apply {
            text = "📊 Ver lo hecho: comentarios y menciones"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = conEfecto(redondo(VERDE_AZULADO, 16))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { verLoHecho() }
        }, lpRaiz(arriba = 6))

        root.addView(Button(ctx).apply {
            text = "🐞 Informe (si algo falla)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = conEfecto(degradado(Color.parseColor("#7C4DFF"), Color.parseColor("#536DFE"), 30))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { mostrarInforme() }
        }, lpRaiz(arriba = 0, abajo = 14))

        root.addView(TextView(ctx).apply {
            text = "Para parar, toca ■ en el botón flotante."
            textSize = 13f
            setTextColor(Color.parseColor("#6A1B9A"))
            gravity = Gravity.CENTER
        }, lpRaiz())

        // Hueco al final: aunque el teclado esté abierto, la pantalla siempre puede bajar
        root.addView(View(ctx), LinearLayout.LayoutParams(1, dp(320)))
        setContentView(QuietScroll(ctx).also { scrollRef = it }.apply {
            background = degradado(FONDO_ARRIBA, FONDO_ABAJO, 0)
            isFocusable = true
            isFocusableInTouchMode = true
            descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
            addView(root)
        })
    }

    /**
     * Si el cuadro de menciones está vacío, trae las de Star App (o Historias) al abrir la app.
     * Si ya hay lista, se queda fija: no cambia sola aunque cambie la de Star App.
     */
    private fun traerMencionesDeOtraApp() {
        if (mencionesBox.text.toString().isNotBlank()) return
        Thread {
            val lista = leerMencionesDeOtraApp()
            if (lista != null) fotoHandler.post {
                if (mencionesBox.text.toString().isNotBlank()) return@post
                mencionesBox.setText(lista)
                toast("Menciones de Star App cargadas: ${lista.lines().size}")
            }
        }.start()
    }

    /** Lee las menciones de la primera de estas apps que esté instalada (null si no hay ninguna). */
    private fun leerMencionesDeOtraApp(): String? {
        for (autoridad in listOf("com.example.autoclick.menciones", "com.example.autoclick.historias.menciones")) {
            try {
                contentResolver.query(Uri.parse("content://$autoridad/menciones"), null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val texto = (c.getString(0) ?: "").lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                        if (texto.isNotEmpty()) return texto
                    }
                }
            } catch (e: Exception) {
                // Esa app no está instalada o no deja leer: se prueba la siguiente
            }
        }
        return null
    }

    /** Desde Android 13 hay que pedir permiso para poder avisar. */
    private fun pedirNotificaciones() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 90)
    }

    /** Índices de los enlaces marcados con ☑ para turnarse (vacío = todos). */
    private fun alternarMarcados(): Set<Int> =
        (prefs.getString("s_alternar", "") ?: "").split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()

    /** Pone bajo cada enlace cuántos comentarios y menciones lleva en total (todas las cuentas). */
    private fun refrescarTotales() {
        val pubs = Macro.loadPubs(this)
        linkBoxes.forEachIndexed { i, campo ->
            val t = totalesEnlace.getOrNull(i) ?: return@forEachIndexed
            val url = campo.text.toString().trim()
            val p = if (url.isEmpty()) null else pubs.optJSONObject(idPublicacion(url) ?: url.substringAfter("://").trimEnd('/'))
            if (p == null) {
                if (t.visibility != View.GONE) t.visibility = View.GONE
            } else {
                val txt = "💬 ${p.optInt("total", 0)} comentarios · 🏷️ ${p.optInt("menciones", 0)} menciones en total"
                // Solo se toca si ha cambiado: así la pantalla no se recoloca cada 3 segundos
                if (t.text.toString() != txt) t.text = txt
                if (t.visibility != View.VISIBLE) t.visibility = View.VISIBLE
            }
        }
    }

    override fun onResume() {
        super.onResume()
        totalesHandler.removeCallbacks(totalesRun)
        totalesHandler.post(totalesRun)
        pintarAvisos()
        if (leerTiendas().isNotEmpty()) AvisoSorteos.programar(this)
        asegurarImagenes()
        traerMencionesDeOtraApp()
        val activa = ClickService.instance != null
        estado.text = if (activa) "✅ Activada: ya puedes empezar" else "⚠ Falta activarla en Accesibilidad (pulsa el botón azul)"
        estado.background = redondo(Color.parseColor(if (activa) "#43A047" else "#FB8C00"), 14)
    }

    override fun onPause() {
        super.onPause()
        totalesHandler.removeCallbacks(totalesRun)
        guardarTiendaAuto(false)
        guardar()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun redondo(color: Int, radio: Int, borde: Int? = null): GradientDrawable = GradientDrawable().apply {
        setCornerRadius(dp(radio).toFloat())
        setColor(color)
        if (borde != null) setStroke(dp(2), borde)
    }

    private fun degradado(a: Int, b: Int, radio: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(a, b)).apply {
            setCornerRadius(dp(radio).toFloat())
        }

    /** Al pulsar se ve un destello blanco sobre el botón. */
    private fun conEfecto(fondo: GradientDrawable): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf(Color.parseColor("#55FFFFFF")), fondo, null)

    /** Un tono muy claro del color (para el fondo de las listas). */
    private fun claro(c: Int): Int = Color.rgb(
        Color.red(c) + ((255 - Color.red(c)) * 0.85f).toInt(),
        Color.green(c) + ((255 - Color.green(c)) * 0.85f).toInt(),
        Color.blue(c) + ((255 - Color.blue(c)) * 0.85f).toInt()
    )

    private fun lpRaiz(arriba: Int = 0, abajo: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(arriba)
            bottomMargin = dp(abajo)
        }

    /** Llama a «accion» cada vez que cambia lo escrito en un cuadro. */
    private fun cerrarTeclado(v: View) {
        try {
            (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(v.windowToken, 0)
            // El foco pasa a la propia pantalla (no a otro cuadro): así no vuelve a subir sola hasta el enlace
            scrollRef?.requestFocus() ?: v.clearFocus()
        } catch (e: Exception) {}
    }

    private fun alEscribir(campo: EditText, accion: () -> Unit) {
        campo.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                accion()
            }
        })
    }

    /** Marca (○ pasa a ●) o quita la marca del enlace que usa el guion en todas las vueltas. */
    private fun elegirEnlace(i: Int) {
        if (linkBoxes[i].text.toString().trim().isEmpty()) {
            toast("Pon primero el enlace ${i + 1}")
            return
        }
        enlaceElegido = if (enlaceElegido == i) -1 else i
        guardarListas()
        refrescarEnlaces()
        if (enlaceElegido == i) cargarDeEnlace(i)
    }

    /** Oculta o enseña los cuadros largos de menciones y frases; cuando están recogidos se dice cuántas hay. */
    private fun aplicarListas() {
        if (!::botonListas.isInitialized || !::resumenFrases.isInitialized) return
        val nMen = mencionesBox.text.toString().lines().count { it.trim().isNotEmpty() }
        val nFr = when (frasesSpin.selectedItemPosition) {
            1 -> Macro.chrisBottiPhrases(this).size
            2 -> frasesTextoBox.text.toString().lines().count { it.trim().isNotEmpty() }
            3 -> Macro.chrisBotti1000Phrases(this).size
            4 -> Macro.hotpointPhrases(this).size
            5 -> Macro.celebroPhrases(this).size
            else -> Macro.fixedPhrases(this).size
        }
        botonListas.text = if (listasRecogidas) "🔽 Ver las listas de menciones y frases" else "🔼 Recoger las listas de menciones y frases"
        val vis = if (listasRecogidas) View.GONE else View.VISIBLE
        mencionesBox.visibility = vis
        // El cuadro de «Mis frases» solo hace falta si se eligen tus frases
        frasesTextoBox.visibility = if (listasRecogidas || frasesSpin.selectedItemPosition != 2) View.GONE else View.VISIBLE
        resumenMenciones.text = "📋 $nMen menciones guardadas" + if (listasRecogidas) " (recogidas: pulsa «Ver las listas» arriba)" else ""
        resumenFrases.text = "📋 $nFr frases en la lista elegida" + if (frasesSpin.selectedItemPosition >= 3) " · 📌 fijas" else ""
    }

    // ---- Menciones guardadas por publicación (botón 💾) ----

    private fun idPublicacion(u: String): String? = ReglasGuion.idPublicacion(u)

    private fun porEnlace(): MutableList<String> =
        (prefs.getString("por_enlace", "") ?: "").lines().filter { it.contains("|") }.toMutableList()

    private fun guardadoDe(id: String): Pair<Int, Boolean>? {
        val p = porEnlace().firstOrNull { it.startsWith("$id|") }?.split("|") ?: return null
        val n = p.getOrNull(1)?.toIntOrNull() ?: return null
        return Pair(n, p.getOrNull(2) == "1")
    }

    private fun describir(n: Int, frase: Boolean): String = ReglasGuion.describirMenciones(n, frase)

    /** 💾: guarda para esa publicación lo que está puesto en «4. Menciones por comentario». */
    private fun guardarParaEnlace(i: Int) {
        val id = idPublicacion(linkBoxes[i].text.toString().trim())
        if (id == null) {
            toast("Pon primero el enlace ${i + 1} (de una publicación de Instagram)")
            return
        }
        val n = nMencionesSpin.selectedItemPosition
        val frase = fraseBox.isChecked || n == 0
        val ya = guardadoDe(id)
        if (ya != null && ya == Pair(n, frase)) {
            // Ya estaba igual: se pregunta si se quiere quitar
            android.app.AlertDialog.Builder(this)
                .setTitle("Enlace ${i + 1}")
                .setMessage("Ya tiene guardado: ${describir(n, frase)}.\n\nPara cambiarlo, elige otras menciones en «4» y pulsa 💾 otra vez.")
                .setPositiveButton("Dejarlo") { _, _ -> }
                .setNegativeButton("Quitar lo guardado") { _, _ ->
                    prefs.edit().putString("por_enlace", porEnlace().filter { !it.startsWith("$id|") }.joinToString("\n")).apply()
                    refrescarGuardados()
                    toast("Quitado: el enlace ${i + 1} usará lo general")
                }
                .show()
            return
        }
        val lista = porEnlace().filter { !it.startsWith("$id|") }.toMutableList()
        lista.add("$id|$n|${if (frase) 1 else 0}")
        prefs.edit().putString("por_enlace", lista.joinToString("\n")).apply()
        refrescarGuardados()
        toast("💾 Guardado para el enlace ${i + 1}: ${describir(n, frase)}")
    }

    /** Al marcar un enlace, se ponen en «4» las menciones que tenga guardadas. */
    private fun cargarDeEnlace(i: Int) {
        val id = idPublicacion(linkBoxes[i].text.toString().trim()) ?: return
        val g = guardadoDe(id) ?: return
        nMencionesSpin.setSelection(g.first.coerceIn(0, 20))
        fraseBox.isChecked = g.second
        toast("Enlace ${i + 1}: ${describir(g.first, g.second)} (lo guardado)")
    }

    /**
     * Estados del botón de cada enlace:
     * 💾 gris = no hay nada guardado · ✅ rojo = guardado igual que «4» · 💾 naranja = guardado distinto (pulsa para guardar el cambio).
     */
    private fun refrescarGuardados() {
        if (!::nMencionesSpin.isInitialized || !::fraseBox.isInitialized) return
        val n = nMencionesSpin.selectedItemPosition
        val frase = fraseBox.isChecked || n == 0
        botonesGuardar.forEachIndexed { i, b ->
            val id = idPublicacion(linkBoxes.getOrNull(i)?.text?.toString()?.trim() ?: "")
            val g = if (id != null) guardadoDe(id) else null
            when {
                id == null -> {
                    b.text = "💾"; b.alpha = 0.35f; b.background = null
                }
                g == null -> {
                    b.text = "💾"; b.alpha = 1f; b.background = redondo(Color.parseColor("#EEEEEE"), 10)
                }
                g == Pair(n, frase) -> {
                    b.text = "✅"; b.alpha = 1f; b.background = redondo(Color.parseColor("#E53935"), 10)
                }
                else -> {
                    b.text = "💾"; b.alpha = 1f; b.background = redondo(Color.parseColor("#FFE0B2"), 10)
                }
            }
        }
    }

    /** Pone ● en el enlace marcado (○ en los demás) y dice qué usará el guion. */
    private fun refrescarEnlaces() {
        if (!::estadoEnlaces.isInitialized) return
        botonesElegir.forEachIndexed { i, b -> b.text = if (i == enlaceElegido) "●" else "○" }
        estadoEnlaces.text = if (enlaceElegido in linkBoxes.indices) {
            "Ahora el guion usa solo el enlace ${enlaceElegido + 1}. Pulsa ● para quitar la marca."
        } else {
            "No hay ningún enlace marcado: se usa lo elegido abajo en «Cambiar de enlace»."
        }
    }

    /** Espera un momento (mientras se escribe el enlace) y luego busca la foto de su publicación. */
    private fun pedirFoto(i: Int) {
        fotoPendiente[i]?.let { fotoHandler.removeCallbacks(it) }
        val r = Runnable { mostrarFoto(i) }
        fotoPendiente[i] = r
        fotoHandler.postDelayed(r, 900L)
    }

    private val FOTO_CODE = 7300

    /** Abre la galería para elegir la foto del enlace i (por si Instagram no deja sacarla sola). */
    private fun elegirFotoDeGaleria(i: Int) {
        if (linkBoxes[i].text.toString().trim().isEmpty()) {
            toast("Pon primero el enlace ${i + 1}")
            return
        }
        try {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), FOTO_CODE + i)
        } catch (e: Exception) {
            toast("No se puede abrir la galería")
        }
    }

    private fun mostrarFoto(i: Int) {
        val url = linkBoxes[i].text.toString().trim()
        if (url.isEmpty()) {
            fotos[i].setImageDrawable(null)
            return
        }
        FotoEnlace.cargar(this, url) { bmp ->
            // Solo se pone si el enlace sigue siendo el mismo; si no hay foto, se quita la anterior
            if (linkBoxes[i].text.toString().trim() == url) fotos[i].setImageBitmap(bmp)
        }
    }

    /** El bocadillo (imagen 1) y la flecha de enviar (imagen 2) vienen dentro de la app: se dejan como primeras. */
    private fun asegurarImagenes() {
        val nombres = listOf("img_fija_0_bocadillo_t.png", "img_fija_1_flecha.jpg")
        val enAssets = listOf("bocadillo_t.png", "flecha.jpg")
        val todas = StepStore.load(this)
        val ahora = System.currentTimeMillis()
        val fijas = nombres.mapIndexed { i, nombre ->
            todas.firstOrNull { it.type == "image" && it.value == nombre } ?: run {
                val f = File(filesDir, nombre)
                if (!f.exists()) assets.open(enAssets[i]).use { inp -> f.outputStream().use { inp.copyTo(it) } }
                Step(ahora + i, "image", nombre)
            }
        }
        val resto = todas.filterNot { it.type == "image" && it.value in nombres }
        val nueva = fijas + resto
        if (nueva != todas) StepStore.save(this, nueva)
    }

    /**
     * Lo que se escribe a mano (enlaces, menciones y tus frases): se guarda al momento, así no se pierde.
     * Los enlaces van como link0…link29; «linkSelUrl» es el que marcas con ● (vacío: el guion los usa uno tras otro).
     */
    private fun guardarListas() {
        // Mientras la pantalla se monta, algún cuadro aún no existe: en ese caso no se guarda nada
        if (!::mencionesBox.isInitialized || !::frasesTextoBox.isInitialized) return
        val enlaces = linkBoxes.map { it.text.toString().trim() }
        // Si el enlace marcado se ha vaciado, vuelve a usarse todos en orden
        if (enlaceElegido in linkBoxes.indices && enlaces.getOrElse(enlaceElegido) { "" }.isEmpty()) enlaceElegido = -1
        refrescarEnlaces()
        val menciones = mencionesBox.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        val ed = prefs.edit()
        enlaces.forEachIndexed { i, u -> ed.putString("link$i", u) }
        ed.putString("s_links", enlaces.joinToString("\n"))
        ed.putString("linkSelUrl", if (enlaceElegido in linkBoxes.indices) enlaces.getOrElse(enlaceElegido) { "" } else "")
        ed.putInt("s_link_sel", enlaceElegido)
        ed.putString("s_menciones", mencionesBox.text.toString())
        ed.putString("friends", menciones)
        ed.putString("menciones_fijas", menciones)
        ed.putBoolean("menciones_fijas_on", true)
        ed.putString("s_frases_texto", frasesTextoBox.text.toString())
        ed.apply()
    }

    /** Guarda lo que hay en la pantalla y lo deja listo para el motor de la app. */
    private fun guardar() {
        guardarListas()
        val frases = when (frasesSpin.selectedItemPosition) {
            1 -> Macro.chrisBottiPhrases(this).joinToString("\n")
            2 -> frasesTextoBox.text.toString()
            3 -> Macro.chrisBotti1000Phrases(this).joinToString("\n")
            4 -> Macro.hotpointPhrases(this).joinToString("\n")
            5 -> Macro.celebroPhrases(this).joinToString("\n")
            else -> Macro.fixedPhrases(this).joinToString("\n")
        }
        prefs.edit()
            .putString("s_cuentas", cuentasBox.text.toString().trim())
            .putInt("s_enlace_modo", enlaceModoSpin.selectedItemPosition)
            .putInt("s_nmen", nMencionesSpin.selectedItemPosition)
            .putBoolean("s_frase", fraseBox.isChecked)
            .putInt("s_frases_op", frasesSpin.selectedItemPosition)
            .putInt("s_seguidos", seguidosBox.text.toString().toIntOrNull()?.coerceIn(1, 50) ?: 10)
            .putString("s_entre", ENTRE_VALORES[entreSpin.selectedItemPosition])
            .putString("s_hist", HIST_VALORES[historiasSpin.selectedItemPosition])
            .putBoolean("s_megusta", megustaBox.isChecked)
            .putBoolean("s_seguirdesc", seguirDescBox.isChecked)
            .putBoolean("s_guardarpub", guardarPubBox.isChecked)
            .putBoolean("s_repost", repostBox.isChecked)
            .putBoolean("s_subir_hist", subirHistoriaBox.isChecked)
            .putBoolean("s_rapido", rapidoBox.isChecked)
            .putBoolean("s_cambio", cambioBox.isChecked)
            .putInt("s_cambio_n", cambioNBox.text.toString().toIntOrNull()?.coerceIn(1, 50) ?: 1)
            .putInt("s_cambio_seg", cambioSegBox.text.toString().toIntOrNull()?.coerceIn(3, 120) ?: 5)
            .putInt("s_cambio_seg_max", cambioSegMaxBox.text.toString().toIntOrNull()?.coerceIn(3, 120) ?: 15)
            .putBoolean("s_super", superBox.isChecked)
            .putBoolean("s_horario_on", horarioBox.isChecked)
            .putInt("s_horario_desde", horarioDesdeBox.text.toString().toIntOrNull()?.coerceIn(0, 23) ?: 8)
            .putInt("s_horario_hasta", horarioHastaBox.text.toString().toIntOrNull()?.coerceIn(0, 23) ?: 23)
            .putBoolean("s_reanudar", reanudarBox.isChecked)
            .putBoolean("s_orden_fecha", ordenFechaBox.isChecked)
            .putBoolean("s_aviso_mudo", avisoMudoBox.isChecked)
            .putBoolean("s_rapido_hist", rapidoHistBox.isChecked)
            .putBoolean("s_super_hist", superHistBox.isChecked)
            .putInt("s_rapido_n", rapidoNBox.text.toString().toIntOrNull()?.coerceIn(1, 50) ?: 10)
            // Lo que lee el motor: las frases elegidas
            .putString("phrases", frases)
            .apply()
    }

    /** El guion que se ejecuta, hecho con lo que hay elegido en la pantalla. */
    private fun guion(): String {
        val n = nMencionesSpin.selectedItemPosition
        val frase = fraseBox.isChecked || n == 0
        val linea = when {
            n == 0 -> "escribir solo frase"
            frase -> "escribir menciones $n frase"
            else -> "escribir menciones $n sinfrase"
        }
        val cambio = cambioBox.isChecked
        val superRapido = superBox.isChecked && !cambio
        val rapido = rapidoBox.isChecked || superRapido || cambio
        val seguidos = if (cambio) (cambioNBox.text.toString().toIntOrNull()?.coerceIn(1, 50) ?: 1) else (if (rapido) rapidoNBox else seguidosBox).text.toString().toIntOrNull()?.coerceIn(1, 50) ?: 10
        val segA = cambioSegBox.text.toString().toIntOrNull()?.coerceIn(3, 120) ?: 5
        val segB = cambioSegMaxBox.text.toString().toIntOrNull()?.coerceIn(3, 120) ?: 15
        val entre = if (cambio) "${minOf(segA, segB)}-${maxOf(segA, segB)}" else if (superRapido) "0.5-1" else ENTRE_VALORES[entreSpin.selectedItemPosition]
        val hist = if (rapido) "" else HIST_VALORES[historiasSpin.selectedItemPosition]
        val cuentas = cuentasBox.text.toString().trim().split(Regex("[\\s,;]+")).map { it.removePrefix("@") }.filter { it.isNotEmpty() }
        val sb = StringBuilder()
        if (cuentas.size >= 2) sb.append("cuentas ${cuentas.joinToString(" ")}\n")
        // Lo primero tras abrir el enlace: subir la historia etiquetando a la tienda (y a las cuentas de la descripción)
        sb.append(if (superRapido || cambio) "enlace\nesperar 4\n" else "enlace\nesperar 8\n")
        // Modo rápido: sin historia, seguir, me gusta, guardar ni repost; solo comentar y cambiar de cuenta
        // Súper rápido: sí sube la historia etiquetando y sigue, pero con esperas cortas
        if (superRapido) {
            if (superHistBox.isChecked) sb.append("historia\nesperar 1-2\n")
            sb.append("seguir\nesperar 0.5-1\n")
        } else if (cambio) {
            // Solo mencionar y cambiar de cuenta: nada antes del comentario
        } else if (rapido) {
            if (rapidoHistBox.isChecked) sb.append("historia\nesperar 2-3\n")
        } else {
            if (subirHistoriaBox.isChecked) sb.append("historia\nesperar 3-5\n")
            sb.append("seguir\nesperar 1-3\n")
            if (megustaBox.isChecked) sb.append("megusta\nesperar 1-2\n")
            if (guardarPubBox.isChecked) sb.append("guardar\nesperar 1-2\n")
            if (repostBox.isChecked) sb.append("repost\nesperar 2-4\n")
            if (seguirDescBox.isChecked) sb.append("seguir descripcion\nesperar 2-4\n")
        }
        for (k in 1..seguidos) {
            // Entre un comentario y el siguiente, los segundos que hayas elegido
            if (cambio) sb.append("imagen 1 opcional | 0.5-1\n$linea\nesperar 1-2\nimagen 2 | ${if (k < seguidos) entre else "2-4"}\n")
            else if (superRapido) sb.append("imagen 1 opcional | 0.3-0.6\n$linea\nesperar 0.3-0.6\nimagen 2 | ${if (k < seguidos) entre else "1-2"}\n")
            else sb.append("imagen 1 opcional | 1-2\n$linea\nesperar 2-4\nimagen 2 | ${if (k < seguidos) entre else "2-4"}\n")
        }
        if (hist.isNotEmpty()) sb.append("historias $hist min\n")
        sb.append("cuenta siguiente\nrepetir 1000")
        return sb.toString()
    }

    /** Lo que falta antes de empezar (vacío si todo está listo). */
    private fun problemas(): List<String> {
        val out = ArrayList<String>()
        if (linkBoxes.none { it.text.toString().trim().isNotEmpty() }) out.add("Pon al menos un enlace de publicación (cuadro 1).")
        if (nMencionesSpin.selectedItemPosition > 0 && mencionesBox.text.toString().lines().none { it.trim().isNotEmpty() }) {
            out.add("Pon tus menciones (cuadro 3), o elige «Sin menciones» en el cuadro 4.")
        }
        val cuentas = cuentasBox.text.toString().trim().split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }
        if (cuentas.size == 1) out.add("En el cuadro 2 pon 2 o más cuentas, o déjalo vacío para usar todas las de Instagram.")
        if (enlaceModoSpin.selectedItemPosition == 1 && cuentas.isEmpty()) {
            out.add("Para cambiar de enlace cuando pasen todas las cuentas, escribe tus cuentas en el cuadro 2.")
        }
        if (frasesSpin.selectedItemPosition == 2 && frasesTextoBox.text.toString().trim().isEmpty()) {
            out.add("Escribe tus frases (cuadro 5), o elige otra opción.")
        }
        return out
    }

    /** «Ver lo hecho»: comentarios y menciones de los últimos 7 días, por cuenta y por persona mencionada. */
    private fun verLoHecho() {
        val log = Macro.loadLog(this)
        val men = Macro.loadMentions(this)
        val dias = (log.keys().asSequence() + men.keys().asSequence()).toSortedSet().toList().sortedDescending().take(7)
        val sb = StringBuilder()
        var totalC = 0
        var totalM = 0
        for (d in dias) {
            val day = log.optJSONObject(d)
            val mday = men.optJSONObject(d)
            val maccts = mday?.optJSONObject("cuentas")
            val people = mday?.optJSONObject("personas")
            var c = 0
            day?.keys()?.forEach { c += day.optInt(it) }
            var m = 0
            maccts?.keys()?.forEach { m += maccts.optInt(it) }
            totalC += c
            totalM += m
            sb.append("📅 $d: $c comentarios · $m menciones\n")
            val cuentas = ((day?.keys()?.asSequence() ?: emptySequence()) + (maccts?.keys()?.asSequence() ?: emptySequence())).toSortedSet()
            for (k in cuentas) {
                sb.append("   • $k: ${day?.optInt(k, 0) ?: 0} comentarios · ${maccts?.optInt(k, 0) ?: 0} menciones\n")
            }
            val top = people?.keys()?.asSequence()?.map { Pair(it, people.optInt(it)) }?.sortedByDescending { it.second }?.take(8)?.toList() ?: emptyList()
            if (top.isNotEmpty()) sb.append("   👥 Más mencionados: " + top.joinToString(", ") { "${it.first} ×${it.second}" } + "\n")
            sb.append("\n")
        }
        val resumen = if (dias.isEmpty()) "Todavía no hay nada registrado." else
            "Total en estos días: $totalC comentarios · $totalM menciones\n\n"
        AlertDialog.Builder(this)
            .setTitle("Lo hecho (últimos 7 días)")
            .setMessage(resumen + sb.toString())
            .setPositiveButton("Cerrar", null)
            .show()
    }

    // ---- Tiendas y fecha de fin del sorteo (aparte de los enlaces) ----

    /** Una tienda guardada. [res]: «» (sin saber), «gane» o «no». */
    private data class Tienda(val fecha: String, val nombre: String, val enlace: String, val res: String = "", val ganador: String = "")

    /** Cada línea guardada es «aaaa-mm-dd|tienda|enlace|resultado|ganador». */
    private fun leerTiendas(): List<Tienda> =
        (prefs.getString("tiendas_fin", "") ?: "").lines().filter { it.contains("|") }
            .map { it.split("|", limit = 5) }
            .map { Tienda(it[0], it[1], it.getOrElse(2) { "" }, it.getOrElse(3) { "" }, it.getOrElse(4) { "" }) }

    private fun guardarTiendas(lista: List<Tienda>) {
        prefs.edit().putString("tiendas_fin", lista.sortedBy { it.fecha }.joinToString("\n") { "${it.fecha}|${it.nombre}|${it.enlace}|${it.res}|${it.ganador}" }).apply()
    }

    /** Apunta si ganaste y quién ganó. */
    private fun resultadoTienda(t: Tienda, caja: LinearLayout) {
        fun poner(res: String, ganador: String) {
            guardarTiendas(leerTiendas().map { if (it == t) it.copy(res = res, ganador = ganador.trim().replace("|", " ")) else it })
            pintarTiendas(caja)
        }
        AlertDialog.Builder(this)
            .setTitle("Resultado: ${t.nombre}")
            .setItems(arrayOf("🎉 Gané", "❌ No gané (apuntar quién ganó)", "Sin saber todavía")) { _, w ->
                when (w) {
                    0 -> poner("gane", "")
                    2 -> poner("", "")
                    else -> {
                        val campo = EditText(this).apply { hint = "@cuenta que ganó (puedes dejarlo vacío)"; setSingleLine() }
                        AlertDialog.Builder(this)
                            .setTitle("¿Quién ganó?")
                            .setView(campo)
                            .setPositiveButton("Guardar") { _, _ -> poner("no", campo.text.toString()) }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    // ---- Copia de seguridad ----

    private fun copiaDeSeguridad() {
        AlertDialog.Builder(this)
            .setTitle("Copia de seguridad")
            .setMessage("Guarda tus enlaces, cuentas, menciones, frases, tiendas e historias hechas en un texto, para pasarlo a otro móvil o recuperarlo.")
            .setPositiveButton("Copiar y compartir") { _, _ ->
                val o = org.json.JSONObject()
                for ((k, v) in prefs.all) {
                    val item = org.json.JSONObject()
                    when (v) {
                        is String -> item.put("t", "s").put("v", v)
                        is Int -> item.put("t", "i").put("v", v)
                        is Long -> item.put("t", "l").put("v", v)
                        is Boolean -> item.put("t", "b").put("v", v)
                        is Float -> item.put("t", "f").put("v", v.toDouble())
                        else -> continue
                    }
                    o.put(k, item)
                }
                val texto = "STARAPP-COPIA:" + o.toString()
                (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("copia", texto))
                toast("Copia hecha y copiada. Pégala en WhatsApp o en Notas para guardarla")
                try {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto), "Guardar la copia en…"))
                } catch (e: Exception) {
                }
            }
            .setNeutralButton("Restaurar") { _, _ ->
                val campo = EditText(this).apply { hint = "Pega aquí la copia"; minLines = 4; gravity = Gravity.TOP }
                AlertDialog.Builder(this)
                    .setTitle("Restaurar copia")
                    .setMessage("Cambia lo que hay ahora por lo de la copia.")
                    .setView(campo)
                    .setPositiveButton("Restaurar") { _, _ ->
                        try {
                            val o = org.json.JSONObject(campo.text.toString().trim().removePrefix("STARAPP-COPIA:"))
                            val e = prefs.edit()
                            for (k in o.keys()) {
                                val it = o.getJSONObject(k)
                                when (it.getString("t")) {
                                    "s" -> e.putString(k, it.getString("v"))
                                    "i" -> e.putInt(k, it.getInt("v"))
                                    "l" -> e.putLong(k, it.getLong("v"))
                                    "b" -> e.putBoolean(k, it.getBoolean("v"))
                                    "f" -> e.putFloat(k, it.getDouble("v").toFloat())
                                }
                            }
                            e.apply()
                            toast("Copia restaurada")
                            recreate()
                        } catch (e: Exception) {
                            toast("Esa copia no se entiende: pégala entera, desde el principio")
                        }
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    /** Marcar a mano qué cuentas subieron la historia de un enlace. */
    private fun marcarHistoriasAMano() {
        val enlaces = linkBoxes.withIndex().mapNotNull { (i, c) -> idPublicacion(c.text.toString().trim())?.let { Triple(i, c.text.toString().trim(), it) } }
        if (enlaces.isEmpty()) {
            toast("Pon primero algún enlace")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("¿De qué enlace?")
            .setItems(enlaces.map { "Enlace ${it.first + 1}: ${it.third}" }.toTypedArray()) { _, w ->
                val pub = enlaces[w].third
                val lineas = (prefs.getString("historias_hechas", "") ?: "").lines().filter { it.contains("|") }
                val hechas = lineas.filter { it.substringAfter("|").let { x -> x == pub || idPublicacion(x) == pub } }
                    .map { it.substringBefore("|").removePrefix("@").lowercase() }.toSet()
                val mias = cuentasBox.text.toString().split(Regex("[\\s,;]+")).map { it.removePrefix("@").lowercase() }.filter { it.isNotEmpty() }
                val todas = (mias + hechas).distinct()
                if (todas.isEmpty()) { toast("Escribe antes tus cuentas en el cuadro 2"); return@setItems }
                val marcadas = BooleanArray(todas.size) { todas[it] in hechas }
                AlertDialog.Builder(this)
                    .setTitle("Ya subieron la historia")
                    .setMultiChoiceItems(todas.map { "@$it" }.toTypedArray(), marcadas) { _, i, v -> marcadas[i] = v }
                    .setPositiveButton("Guardar") { _, _ ->
                        val resto = lineas.filterNot { it.substringAfter("|").let { x -> x == pub || idPublicacion(x) == pub } }
                        val nuevas = todas.filterIndexed { i, _ -> marcadas[i] }.map { "$it|$pub" }
                        prefs.edit().putString("historias_hechas", (resto + nuevas).distinct().joinToString("\n")).apply()
                        toast("Guardado")
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    /** 🏪: copia el enlace i a «Tiendas» (con su nota como nombre si la hay), baja hasta allí y abre la fecha. */
    private fun pasarATienda(i: Int) {
        val u = linkBoxes[i].text.toString().trim()
        if (u.isEmpty()) {
            toast("Pon primero el enlace ${i + 1}")
            return
        }
        enlaceTiendaRef?.setText(u)
        ultimoEnlaceCopiado = u
        val nota = (prefs.getString("s_nota$i", "") ?: "").trim()
        if (nota.isNotEmpty() && (tiendaBoxRef?.text?.toString() ?: "").isBlank()) tiendaBoxRef?.setText(nota)
        fechaTienda = ""
        botonFechaRef?.text = "📅 Elegir fecha de fin (se guarda sola)"
        val destino = seccionTiendas
        scrollRef?.post { if (destino != null) scrollRef?.smoothScrollTo(0, destino.top - dp(8)) }
        if ((tiendaBoxRef?.text?.toString() ?: "").isBlank()) {
            tiendaBoxRef?.requestFocus()
            toast("Enlace pasado a Tiendas: escribe el nombre y pulsa «Hecho»; luego elige la fecha")
        } else {
            toast("Enlace pasado a Tiendas: elige la fecha de fin")
            botonFechaRef?.performClick()
        }
    }

    /** Guarda la tienda (nombre, enlace y fecha) sola cuando están el nombre y la fecha. */
    private fun guardarTiendaAuto(avisar: Boolean) {
        val nombre = (tiendaBoxRef?.text?.toString() ?: "").trim().replace("\n", " ").replace("|", " ")
        if (fechaTienda.isEmpty()) return
        if (nombre.isEmpty()) {
            if (avisar) toast("Escribe el nombre de la tienda y vuelve a elegir la fecha")
            return
        }
        val enlace = (enlaceTiendaRef?.text?.toString() ?: "").trim().replace("|", "")
        guardarTiendas(leerTiendas() + Tienda(fechaTienda, nombre, enlace))
        tiendaBoxRef?.setText("")
        enlaceTiendaRef?.setText("")
        fechaTienda = ""
        botonFechaRef?.text = "📅 Elegir fecha de fin (se guarda sola)"
        listaTiendasRef?.let { pintarTiendas(it) }
        pedirNotificaciones()
        toast("✅ Guardado: $nombre")
    }

    private fun fechaBonita(f: String): String = f.split("-").reversed().joinToString("/")

    /** Cartel arriba cuando quedan 2 días o menos; el día del sorteo, rojo y más grande. */
    private fun pintarAvisos() {
        if (!::avisos.isInitialized) return
        avisos.removeAllViews()
        val hoy = Macro.todayKey()
        for ((fecha, nombre, enlace) in leerTiendas()) {
            val dias = ReglasGuion.diasHasta(hoy, fecha) ?: continue
            if (dias < 0 || dias > 2) continue
            val esHoy = dias == 0L
            avisos.addView(TextView(this).apply {
                text = when (dias) {
                    0L -> "🔴 ¡HOY ES EL SORTEO!\n$nombre"
                    1L -> "⏰ Queda 1 día: $nombre"
                    else -> "⏰ Quedan 2 días: $nombre"
                }
                text = "$text\n👉 Toca aquí para ver su enlace"
                setOnClickListener { irAlEnlace(nombre, enlace) }
                textSize = if (esHoy) 26f else 16f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (esHoy) Color.WHITE else ROJO)
                background = redondo(if (esHoy) ROJO else Color.parseColor("#FFEBEE"), 16, ROJO)
                val alto = if (esHoy) 26 else 12
                setPadding(dp(14), dp(alto), dp(14), dp(alto))
            }, lpRaiz(abajo = 10))
        }
    }

    /** Abre la publicación del sorteo (desde el cartel de aviso o el botón «Ver»). */
    private fun abrirSorteo(enlace: String) {
        if (enlace.isEmpty()) {
            toast("Este sorteo no tiene ningún enlace guardado")
            return
        }
        try {
            val u = if (enlace.contains("://")) enlace else "https://$enlace"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
        } catch (e: Exception) {
            toast("No se pudo abrir el enlace")
        }
    }

    /** Al tocar el cartel: baja o sube hasta donde está el enlace de ese sorteo (sin abrirlo). */
    private fun irAlEnlace(nombre: String, enlace: String) {
        val pub = idPublicacion(enlace)
        val arriba: View? = if (enlace.isEmpty()) null else linkBoxes.firstOrNull {
            val u = it.text.toString().trim()
            u == enlace || (pub != null && idPublicacion(u) == pub)
        }
        // Si ya no está en los cuadros de enlaces, se va a su ficha en «Tiendas»
        val destino = arriba ?: listaTiendasRef?.findViewWithTag<View>("$nombre|$enlace") ?: seccionTiendas ?: return
        val sv = scrollRef ?: return
        sv.post {
            val r = android.graphics.Rect()
            destino.getDrawingRect(r)
            sv.offsetDescendantRectToMyCoords(destino, r)
            sv.smoothScrollTo(0, r.top - dp(80))
            // Parpadea para que se vea cuál es
            destino.animate().alpha(0.2f).setStartDelay(400).setDuration(300).withEndAction {
                destino.animate().alpha(1f).setStartDelay(0).setDuration(600).start()
            }.start()
        }
    }

    private fun pintarTiendas(caja: LinearLayout) {
        pintarAvisos()
        AvisoSorteos.programar(this)
        caja.removeAllViews()
        val hoy = Macro.todayKey()
        for (t in leerTiendas()) {
            val (fecha, nombre, enlace) = t
            val resultado = when (t.res) {
                "gane" -> "\n🎉 ¡Gané!"
                "no" -> "\n❌ No gané" + (if (t.ganador.isNotEmpty()) " · ganó " + t.ganador else "")
                else -> ""
            }
            val fila = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            fila.addView(TextView(this).apply {
                val estado = when {
                    fecha < hoy -> " · acabado: mira quién ganó"
                    fecha == hoy -> " · ¡acaba hoy!"
                    else -> ""
                }
                text = "🏪 $nombre\n📅 ${fechaBonita(fecha)}$estado$resultado"
                textSize = 15f
                setTextColor(if (fecha <= hoy) ROJO else TEXTO)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (enlace.isNotEmpty()) fila.addView(Button(this).apply {
                isAllCaps = false
                text = "🏆 Ver"
                setOnClickListener { abrirSorteo(enlace) }
            })
            if (fecha <= hoy) fila.addView(Button(this).apply {
                isAllCaps = false
                text = "📝"
                contentDescription = "Apuntar el resultado de $nombre"
                setOnClickListener { resultadoTienda(t, caja) }
            })
            fila.addView(TextView(this).apply {
                text = "✕"
                textSize = 20f
                setPadding(dp(14), dp(8), dp(8), dp(8))
                contentDescription = "Borrar $nombre"
                setOnClickListener {
                    AlertDialog.Builder(this@SencillaActivity)
                        .setMessage("¿Borrar «$nombre»?")
                        .setPositiveButton("Borrar") { _, _ ->
                            guardarTiendas(leerTiendas() - t)
                            pintarTiendas(caja)
                        }
                        .setNegativeButton("Cancelar", null)
                        .show()
                }
            })
            fila.tag = "$nombre|$enlace"
            caja.addView(fila, lpRaiz(arriba = 8))
        }
    }

    /** Las historias que ya subió cada cuenta: la app no repite la misma publicación en la misma cuenta. */
    private fun verHistoriasSubidas() {
        val lineas = (prefs.getString("historias_hechas", "") ?: "").lines().filter { it.contains("|") }
        val porPub = LinkedHashMap<String, MutableList<String>>()
        for (l in lineas) {
            val cuenta = l.substringBefore("|").removePrefix("@")
            val pub = l.substringAfter("|").let { idPublicacion(it) ?: it.substringAfter("://").trimEnd('/') }
            porPub.getOrPut(pub) { mutableListOf() }.let { if (cuenta !in it) it.add(cuenta) }
        }
        val sb = StringBuilder()
        val mias = cuentasBox.text.toString().split(Regex("[\\s,;]+")).map { it.removePrefix("@").lowercase() }.filter { it.isNotEmpty() }.distinct()
        val mostradas = HashSet<String>()
        // Primero tus enlaces de ahora: qué cuentas ya subieron la historia y cuáles faltan
        linkBoxes.forEachIndexed { i, campo ->
            val u = campo.text.toString().trim()
            val pub = idPublicacion(u) ?: return@forEachIndexed
            if (!mostradas.add(pub)) return@forEachIndexed
            val hechas = porPub[pub] ?: mutableListOf()
            sb.append("🔗 Enlace ${i + 1}\n")
            sb.append("   ✅ Ya la subieron: " + (if (hechas.isEmpty()) "ninguna" else hechas.sorted().joinToString(", ") { "@$it" }) + "\n")
            val faltan = mias.filter { it !in hechas.map { h -> h.lowercase() } }
            if (mias.isNotEmpty()) sb.append("   ⏳ Faltan: " + (if (faltan.isEmpty()) "ninguna, ¡todas!" else faltan.joinToString(", ") { "@$it" }) + "\n")
            sb.append("\n")
        }
        for ((pub, cuentas) in porPub) {
            if (pub in mostradas) continue
            sb.append("🔗 $pub (ya no está en tus enlaces)\n   ✅ " + cuentas.sorted().joinToString(", ") { "@$it" } + "\n\n")
        }
        AlertDialog.Builder(this)
            .setTitle("Historias ya subidas")
            .setMessage(sb.toString().ifEmpty { "Todavía no se ha subido ninguna historia." } + "Esas cuentas no vuelven a subir la misma publicación.")
            .setPositiveButton("Cerrar", null)
            .setNeutralButton("Marcar a mano") { _, _ -> marcarHistoriasAMano() }
            .setNegativeButton("Borrar la lista") { _, _ ->
                AlertDialog.Builder(this)
                    .setMessage("¿Borrar la lista? Las cuentas volverán a subir las historias de estos enlaces.")
                    .setPositiveButton("Borrar") { _, _ -> prefs.edit().remove("historias_hechas").apply(); toast("Lista borrada") }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            .show()
    }

    /** Comentarios escritos en cada publicación: primero tus enlaces de ahora y después las anteriores. */
    private fun verPorPublicacion() {
        val pubs = Macro.loadPubs(this)
        val hoy = Macro.todayKey()
        val vistas = HashSet<String>()
        val sb = StringBuilder()
        fun detalle(p: org.json.JSONObject?) {
            val total = p?.optInt("total", 0) ?: 0
            val deHoy = p?.optJSONObject("dias")?.optInt(hoy, 0) ?: 0
            sb.append("💬 $total comentarios (hoy $deHoy) · 🏷️ ${p?.optInt("menciones", 0) ?: 0} menciones\n")
            val cuentas = p?.optJSONObject("cuentas") ?: return
            val cm = p.optJSONObject("cuentasMen")
            for (k in cuentas.keys().asSequence().sorted()) sb.append("   • $k: ${cuentas.optInt(k)} comentarios" + (if (cm != null) " · ${cm.optInt(k, 0)} menciones" else "") + "\n")
        }
        linkBoxes.forEachIndexed { i, campo ->
            val url = campo.text.toString().trim()
            if (url.isEmpty()) return@forEachIndexed
            val clave = idPublicacion(url) ?: url.substringAfter("://").trimEnd('/')
            vistas.add(clave)
            val nota = (prefs.getString("s_nota$i", "") ?: "").trim()
            sb.append("🔗 Enlace ${i + 1}" + (if (nota.isEmpty()) "" else " · $nota") + "\n")
            detalle(pubs.optJSONObject(clave))
            sb.append("\n")
        }
        val antes = pubs.keys().asSequence().filter { it !in vistas }.toList()
        if (antes.isNotEmpty()) sb.append("— Publicaciones que ya no están en tus enlaces —\n\n")
        for (k in antes) {
            val p = pubs.optJSONObject(k)
            sb.append((p?.optString("url") ?: k) + "\n")
            detalle(p)
            sb.append("\n")
        }
        AlertDialog.Builder(this)
            .setTitle("Por publicación")
            .setMessage(sb.toString().ifEmpty { "Todavía no hay enlaces ni comentarios." } + "\nSe cuenta desde esta versión.")
            .setPositiveButton("Cerrar", null)
            .show()
    }

    /** «Ver los pasos»: enseña, en palabras normales, lo que hará el guion con lo que hay elegido. */
    private fun verPasos() {
        guardar()
        val lineas = guion().lines().map { ReglasGuion.pasoEnTexto(it) }.filter { it.isNotBlank() }
        val texto = lineas.mapIndexed { k, l -> "${k + 1}. $l" }.joinToString("\n")
        AlertDialog.Builder(this)
            .setTitle("Pasos del guion (${lineas.size})")
            .setMessage(texto.ifEmpty { "No hay pasos todavía: pon al menos un enlace." })
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun empezar() {
        guardar()
        val faltan = problemas()
        if (faltan.isNotEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Antes de empezar, falta esto")
                .setMessage("• " + faltan.joinToString("\n\n• "))
                .setPositiveButton("Vale", null)
                .show()
            return
        }
        val s = ClickService.instance
        if (s == null) {
            pedirAccesibilidad()
            return
        }
        val script = guion()
        if (android.os.Build.VERSION.SDK_INT < 30 && ScreenCaptureService.instance == null) {
            // En Android 10 o anterior hace falta el permiso de captura de pantalla para ver las imágenes
            pendingScript = script
            AlertDialog.Builder(this)
                .setTitle("Falta el permiso de captura de pantalla")
                .setMessage("Sin él no se ven las imágenes. Pulsa «Dar permiso» y el guion empezará solo.")
                .setPositiveButton("Dar permiso") { _, _ ->
                    val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
                    try {
                        startActivityForResult(mgr.createScreenCaptureIntent(), captureCode)
                    } catch (e: Exception) {
                        toast("No se pudo pedir el permiso")
                    }
                }
                .setNegativeButton("Cancelar") { _, _ -> pendingScript = null }
                .show()
            return
        }
        arrancar(s, script)
    }

    private fun arrancar(s: ClickService, script: String) {
        Macro.start(s, script, emptyList())
        moveTaskToBack(true)
    }

    private fun pedirAccesibilidad() {
        val on = ClickService.enabledInSettings(this)
        AlertDialog.Builder(this)
            .setTitle("Falta la accesibilidad de Star App Sencilla")
            .setMessage(
                if (on) "Está activada, pero no funciona: en Ajustes, apágala y vuelve a encenderla."
                else "Pulsa «Abrir Ajustes», busca Star App Sencilla y actívala."
            )
            .setPositiveButton("Abrir Ajustes") { _, _ ->
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (e: Exception) {
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode in FOTO_CODE until FOTO_CODE + ReglasGuion.MAX_ENLACES) {
            val i = requestCode - FOTO_CODE
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) {
                val url = linkBoxes[i].text.toString().trim()
                val ok = try {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    bytes != null && FotoEnlace.guardarManual(this, url, bytes)
                } catch (e: Exception) { false }
                if (ok) { mostrarFoto(i); toast("📷 Foto puesta en el enlace ${i + 1}") } else toast("No se ha podido poner esa foto")
            }
            return
        }
        if (requestCode == captureCode) {
            val pending = pendingScript
            pendingScript = null
            if (resultCode == RESULT_OK && data != null) {
                startForegroundService(Intent(this, ScreenCaptureService::class.java).putExtra("code", resultCode).putExtra("data", data))
                val s = ClickService.instance
                if (pending != null && s != null) {
                    // Un momento para que la captura arranque; luego empieza el guion solo
                    Handler(Looper.getMainLooper()).postDelayed({ arrancar(s, pending) }, 1200L)
                }
            }
        }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    /** Enseña el informe del último guion (qué ha hecho y dónde se ha atascado), para copiarlo y pegarlo en el chat. */
    private fun mostrarInforme() {
        val txt = Macro.traceText(this)
        val head = Macro.reportHead(this)
        val body = txt.removePrefix(head)
        AlertDialog.Builder(this)
            .setTitle("🐞 Informe")
            .setMessage(head + (if (body.isBlank()) "Todavía no hay informe. Pulsa «Empezar todo automático» y, si falla, vuelve aquí." else body.takeLast(6000)))
            .setPositiveButton("Copiar") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("informe Sencilla", txt))
                toast("Informe copiado. Pégalo en el chat.")
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }
}

/**
 * Pantalla con scroll que NO se recoloca sola mientras la mueves con el dedo:
 * así, al ir bajando, no vuelve arriba hasta el cuadro donde estaba el cursor.
 */
class QuietScroll(ctx: android.content.Context) : ScrollView(ctx) {
    private var ultimoArrastre = 0L

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_MOVE) ultimoArrastre = android.os.SystemClock.uptimeMillis()
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) soltarCuadroSiTocasOtraCosa(ev)
        return super.dispatchTouchEvent(ev)
    }

    /**
     * Si tocas algo que no es el cuadro donde estaba el cursor (una lista, una casilla, el botón de empezar…),
     * se suelta ese cuadro y se baja el teclado. Si no, al cerrarse la lista la pantalla volvía arriba a ese cuadro.
     */
    private fun soltarCuadroSiTocasOtraCosa(ev: android.view.MotionEvent) {
        val f = findFocus()
        if (f !is android.widget.EditText) return
        val r = android.graphics.Rect()
        if (f.getGlobalVisibleRect(r) && r.contains(ev.rawX.toInt(), ev.rawY.toInt())) return
        try {
            (context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(f.windowToken, 0)
        } catch (e: Exception) {}
        requestFocus()
    }

    override fun requestChildRectangleOnScreen(child: View, rectangle: android.graphics.Rect, immediate: Boolean): Boolean {
        // Si estás moviendo la pantalla (o acaba de pasar), no la lleves de vuelta al cuadro con el cursor
        if (android.os.SystemClock.uptimeMillis() - ultimoArrastre < 1500L) return false
        return super.requestChildRectangleOnScreen(child, rectangle, immediate)
    }
}
