package io.monco.garagem.rules

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.monco.garagem.R
import io.monco.garagem.data.Store
import io.monco.garagem.ui.MainActivity

object Notifier {
    const val CH_TRIP = "viagem"
    const val CH_ALERTS = "avisos"
    const val CH_BEFORE = "antes_de_arrancar"
    private const val ID_ALERTS = 2001
    private const val ID_LONG_RUN = 2002
    private const val ID_TRIP_DONE = 2003
    private const val ID_PRE_TRIP = 2004
    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_TRIP, "Viagem em curso", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERTS, "Manutenção e cuidados", NotificationManager.IMPORTANCE_DEFAULT)
        )
        // Alta prioridade: aparece no topo do ecrã ao ligar ao carro, antes de arrancar.
        nm.createNotificationChannel(
            NotificationChannel(CH_BEFORE, "Antes de arrancar", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun post(context: Context, id: Int, title: String, text: String, channel: String = CH_ALERTS) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    /**
     * Chamado ao ligar ao Bluetooth do carro: avisa já do que convém ver antes
     * de arrancar (óleo e pneus com o motor frio, volta longa). No máximo de 6 em 6 h.
     */
    fun preTrip(context: Context) {
        if (!Store.settings.isSetUp) return
        val now = System.currentTimeMillis()
        if (now - Store.notifiedAt("antes_de_arrancar") < 6 * HOUR) return

        val lines = Rules.statuses()
            .filter { it.def.beforeTrip && it.level != Level.OK }
            .sortedBy { it.urgency }
            .map { "• ${it.def.name}" }
            .toMutableList()
        if (Rules.usage(now).needsLongRun) {
            lines += "• Se der, inclui 20–30 min de via rápida nesta viagem"
        }
        if (lines.isEmpty()) return

        val title = if (lines.size == 1) "Antes de arrancar" else "Antes de arrancar · ${lines.size} coisas"
        post(context, ID_PRE_TRIP, title, lines.joinToString("\n"), CH_BEFORE)
        Store.setNotified("antes_de_arrancar", now)
    }

    fun tripSummary(context: Context, km: Double, minutes: Double, odo: Int) {
        post(
            context, ID_TRIP_DONE,
            "Viagem: %.1f km · %d min".format(km, minutes.toInt()),
            "Conta-quilómetros estimado: ≈ %,d km".format(odo).replace(',', ' '),
        )
    }

    /**
     * Revê tarefas e uso e avisa do que mudou. Cada aviso repete no máximo
     * uma vez por semana (a volta longa, de 3 em 3 dias).
     */
    fun check(context: Context) {
        if (!Store.settings.isSetUp) return
        val now = System.currentTimeMillis()

        val pending = Rules.statuses().filter {
            it.level == Level.DUE || (it.level == Level.SOON && it.def.category != Category.CUIDADOS)
        }
        val fresh = pending.filter { now - Store.notifiedAt(it.def.id) > 7 * DAY }
        if (fresh.isNotEmpty()) {
            val title = if (fresh.size == 1) fresh[0].def.name else "${fresh.size} tarefas para tratar"
            val text = fresh.sortedBy { it.urgency }.joinToString("\n") { s ->
                val tag = if (s.level == Level.DUE) "Agora" else "Em breve"
                "$tag · ${s.def.name}"
            }
            post(context, ID_ALERTS, title, text)
            fresh.forEach { Store.setNotified(it.def.id, now) }
        }

        val u = Rules.usage(now)
        if (u.needsLongRun && now - Store.notifiedAt("volta_longa") > 3 * DAY) {
            post(
                context, ID_LONG_RUN,
                "Está na altura de uma volta longa",
                "${u.shortsSinceLongRun} viagens curtas desde a última volta longa. " +
                    "20–30 min em via rápida ajudam o filtro de partículas a limpar e carregam a bateria.",
            )
            Store.setNotified("volta_longa", now)
        }
    }
}
