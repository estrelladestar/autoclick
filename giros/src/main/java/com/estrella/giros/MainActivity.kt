package com.estrella.giros

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Pantalla única: un botón grande que lanza el servicio que canjea todo y abre Coin Master. */
class MainActivity : Activity() {
    private lateinit var estado: TextView
    private lateinit var boton: Button
    private val h = Handler(Looper.getMainLooper())
    private val refresco = object : Runnable {
        override fun run() {
            estado.text = Estado.texto
            boton.isEnabled = !Estado.corriendo
            boton.text = if (Estado.corriendo) "Canjeando…" else "⚡ CANJEAR TODO Y ABRIR EL JUEGO"
            h.postDelayed(this, 700)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
        }
        raiz.addView(TextView(this).apply {
            text = "🎰 Giros Coin Master"
            textSize = 28f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        })
        raiz.addView(TextView(this).apply {
            text = "Canjea los giros gratis de hoy y de los 3 días anteriores, uno tras otro, y al final abre Coin Master."
            textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, pad / 2, 0, pad)
        })
        boton = Button(this).apply {
            textSize = 18f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(Color.parseColor("#E8590C"))
            setPadding(pad, pad, pad, pad)
            setOnClickListener { empezar() }
        }
        raiz.addView(boton, LinearLayout.LayoutParams(-1, -2))
        estado = TextView(this).apply {
            textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, pad, 0, 0)
        }
        raiz.addView(estado)
        setContentView(raiz)
    }

    private fun empezar() {
        // Hace falta «mostrar sobre otras apps» para que Android deje abrir enlaces mientras Coin Master está delante.
        if (!Settings.canDrawOverlays(this)) {
            Estado.texto = "Activa «Mostrar sobre otras apps» para Giros Coin Master, vuelve atrás y pulsa de nuevo."
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33) {
            try { requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1) } catch (_: Exception) {}
        }
        val i = Intent(this, GirosService::class.java)
        startForegroundService(i)
    }

    override fun onResume() { super.onResume(); h.post(refresco) }
    override fun onPause() { super.onPause(); h.removeCallbacks(refresco) }
}
