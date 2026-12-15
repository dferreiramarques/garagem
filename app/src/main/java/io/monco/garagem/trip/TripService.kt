package io.monco.garagem.trip

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.monco.garagem.R
import io.monco.garagem.data.Store
import io.monco.garagem.data.Trip
import io.monco.garagem.rules.Notifier
import java.io.File

/**
 * Serviço em primeiro plano que grava a viagem com o GPS enquanto o
 * telemóvel está ligado ao carro. Ao terminar, calcula a distância
 * (afinada pelo OpenStreetMap), guarda a viagem e revê os avisos.
 */
class TripService : Service(), LocationListener {

    companion object {
        private const val ACTION_START = "start"
        private const val NOTIF_ID = 1001
        private const val NOTIF_BLOCKED = 1002
        /** Tolerância a cortes curtos de Bluetooth (ex.: ao ligar o motor). */
        private const val STOP_GRACE_MS = 90_000L

        @Volatile
        var instance: TripService? = null
            private set

        val isRunning: Boolean get() = instance != null

        fun start(context: Context) {
            instance?.let {
                it.cancelPendingStop()
                return
            }
            val i = Intent(context, TripService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (_: Exception) {
                blockedNotice(context)
            }
        }

        /** Desligou do carro: termina depois de um período de tolerância. */
        fun requestStop() {
            instance?.scheduleStop(STOP_GRACE_MS)
        }

        /** Terminar já (botão na app). */
        fun stopNow() {
            instance?.scheduleStop(0L)
        }

        private fun blockedNotice(context: Context) {
            val n = NotificationCompat.Builder(context, Notifier.CH_ALERTS)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Não consegui gravar a viagem")
                .setContentText("Dá permissão de localização \"sempre\" à Garagem nas definições.")
                .setContentIntent(Notifier.openAppIntent(context))
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(NOTIF_BLOCKED, n)
            } catch (_: SecurityException) {
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable { finishTrip() }
    private var tracker = Tracker()
    private var startedAt = 0L
    private var finishing = false
    private lateinit var log: File

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        log = File(filesDir, "viagem_atual.csv")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (instance != null) {
            cancelPendingStop()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, NOTIF_ID, ongoing("A gravar viagem…"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (_: Exception) {
            blockedNotice(this)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!hasLocation()) {
            blockedNotice(this)
            stopSelf()
            return START_NOT_STICKY
        }
        instance = this
        recoverPrevious()
        startedAt = System.currentTimeMillis()
        tracker = Tracker()
        log.writeText("")
        requestUpdates()
        return START_NOT_STICKY
    }

    private fun hasLocation(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun requestUpdates() {
        val lm = getSystemService(LocationManager::class.java)
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 5f, this, Looper.getMainLooper())
        } catch (_: Exception) {
            blockedNotice(this)
        }
    }

    override fun onLocationChanged(location: Location) {
        val p = Pt(
            lat = location.latitude,
            lon = location.longitude,
            time = location.time,
            acc = if (location.hasAccuracy()) location.accuracy else 99f,
            speed = if (location.hasSpeed()) location.speed else -1f,
        )
        tracker.add(p)
        // Guarda em disco para recuperar a viagem se o sistema matar a app.
        log.appendText("${p.lat},${p.lon},${p.time},${p.acc},${p.speed}\n")
        val km = tracker.meters / 1000.0
        val n = ongoing("A gravar viagem · %.1f km".format(km))
        try {
            NotificationManagerCompat.from(this).notify(NOTIF_ID, n)
        } catch (_: SecurityException) {
        }
    }

    // Necessários em Android < 10.
    @Deprecated("API antiga")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    fun scheduleStop(delayMs: Long) {
        handler.removeCallbacks(stopRunnable)
        handler.postDelayed(stopRunnable, delayMs)
    }

    fun cancelPendingStop() {
        handler.removeCallbacks(stopRunnable)
    }

    private fun finishTrip() {
        if (finishing) return
        finishing = true
        getSystemService(LocationManager::class.java).removeUpdates(this)
        val t = tracker
        val start = startedAt
        val end = System.currentTimeMillis()
        Thread {
            saveTrip(t, start, end)
            log.delete()
            handler.post {
                instance = null
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }.start()
    }

    /** Calcula a distância final, guarda a viagem e revê os avisos. */
    private fun saveTrip(t: Tracker, start: Long, end: Long) {
        val gpsKm = t.meters / 1000.0
        if (gpsKm < 0.3 || t.points.size < 2) return // só ligou o rádio, ou manobra
        var km = gpsKm
        var matched = false
        if (Store.settings.useOsm) {
            val osm = Osrm.matchKm(t.points)
            // Aceita só se for coerente com o GPS (evita resultados estranhos).
            if (osm != null && osm / gpsKm in 0.8..1.25) {
                km = osm
                matched = true
            }
        }
        val last = t.points.last()
        val trip = Trip(
            start = start,
            end = end,
            km = km,
            gpsKm = gpsKm,
            matched = matched,
            maxKmh = t.maxMs * 3.6,
            fastMin = t.fastSec / 60.0,
            endLat = last.lat,
            endLon = last.lon,
        )
        Store.addTrip(trip)
        Notifier.tripSummary(this, km, trip.minutes, Store.odometerEstimate())
        Notifier.check(this)
    }

    /** Se a app foi morta a meio de uma viagem, recupera-a a partir do ficheiro. */
    private fun recoverPrevious() {
        if (!log.exists() || log.length() == 0L) return
        val t = Tracker()
        log.readLines().forEach { line ->
            val f = line.split(",")
            if (f.size == 5) {
                runCatching {
                    t.add(Pt(f[0].toDouble(), f[1].toDouble(), f[2].toLong(), f[3].toFloat(), f[4].toFloat()))
                }
            }
        }
        if (t.points.size >= 2) {
            val start = t.points.first().time
            val end = t.points.last().time
            Thread { saveTrip(t, start, end) }.start()
        }
        log.delete()
    }

    private fun ongoing(text: String): Notification =
        NotificationCompat.Builder(this, Notifier.CH_TRIP)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Garagem")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(Notifier.openAppIntent(this))
            .build()

    override fun onDestroy() {
        handler.removeCallbacks(stopRunnable)
        if (!finishing) {
            // Morto pelo sistema: o ficheiro fica para a próxima recuperação.
            runCatching { getSystemService(LocationManager::class.java).removeUpdates(this) }
        }
        instance = null
        super.onDestroy()
    }
}
