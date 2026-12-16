package com.example.autoclick

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color

/**
 * Notificaciones de los sorteos guardados: cuando quedan 2 días y el día que acaba.
 * Se programa una sola alarma para las próximas 10:00; al sonar avisa de lo que toque y programa la siguiente.
 */
class AvisoSorteos : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Al encender el móvil o actualizar la app solo se vuelve a programar
        if (intent.action == null) avisar(context)
        programar(context)
    }

    companion object {
        private const val CANAL = "sorteos"
        private const val HORA = 10

        private fun lineas(ctx: Context): List<List<String>> =
            (ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE).getString("tiendas_fin", "") ?: "")
                .lines().filter { it.contains("|") }.map { it.split("|", limit = 5) }

        fun programar(ctx: Context) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, AvisoSorteos::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            if (lineas(ctx).isEmpty()) {
                am.cancel(pi)
                return
            }
            val cuando = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, HORA)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(java.util.Calendar.DAY_OF_MONTH, 1)
            }
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando.timeInMillis, pi)
        }

        private fun avisar(ctx: Context) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CANAL, "Sorteos que acaban", NotificationManager.IMPORTANCE_HIGH))
            val abrir = PendingIntent.getActivity(ctx, 0, Intent(ctx, SencillaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val hoy = Macro.todayKey()
            for (l in lineas(ctx)) {
                val titulo = when (ReglasGuion.diasHasta(hoy, l[0])) {
                    0L -> "🔴 HOY acaba el sorteo de ${l[1]}"
                    2L -> "⏰ Quedan 2 días: ${l[1]}"
                    else -> continue
                }
                val n = Notification.Builder(ctx, CANAL)
                    .setSmallIcon(android.R.drawable.ic_dialog_alert)
                    .setColor(Color.RED)
                    .setContentTitle(titulo)
                    .setContentText("Toca para abrir la app")
                    .setContentIntent(abrir)
                    .setAutoCancel(true)
                    .build()
                try {
                    nm.notify((l[0] + l[1]).hashCode(), n)
                } catch (e: SecurityException) {
                    // Sin permiso de notificaciones: queda el cartel rojo dentro de la app
                }
            }
        }
    }
}
