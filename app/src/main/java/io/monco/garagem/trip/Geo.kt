package io.monco.garagem.trip

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Um ponto GPS. speed em m/s (negativo = desconhecido). */
data class Pt(val lat: Double, val lon: Double, val time: Long, val acc: Float, val speed: Float)

fun haversineM(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(bLat - aLat)
    val dLon = Math.toRadians(bLon - aLon)
    val h = sin(dLat / 2).let { it * it } +
        cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2).let { it * it }
    return 2 * r * asin(sqrt(h))
}

/**
 * Acumula distância e estatísticas de velocidade a partir dos pontos GPS,
 * filtrando pontos imprecisos, saltos impossíveis e o "tremer" parado.
 */
class Tracker {
    val points = mutableListOf<Pt>()
    var meters = 0.0
        private set
    var maxMs = 0.0
        private set
    var fastSec = 0.0
        private set
    private var prev: Pt? = null

    fun add(p: Pt) {
        if (p.acc > 30f) return
        val q = prev
        if (q == null) {
            prev = p
            points.add(p)
            return
        }
        val d = haversineM(q.lat, q.lon, p.lat, p.lon)
        val dt = (p.time - q.time) / 1000.0
        if (dt <= 0) return
        val v = if (p.speed >= 0f) p.speed.toDouble() else d / dt
        if (d / dt > 70.0) return // > 250 km/h: salto de GPS
        if (d < 3.0) return       // parado a tremer: espera por movimento real
        meters += d
        if (v > maxMs && v < 70.0) maxMs = v
        if (v >= 22.2) fastSec += dt // ≥ 80 km/h
        prev = p
        points.add(p)
    }
}

/** Map-matching no OpenStreetMap através do servidor público OSRM. */
object Osrm {
    private const val BASE = "https://router.project-osrm.org/match/v1/driving/"

    /** Devolve a distância em km ao longo das estradas reais, ou null se falhar. */
    fun matchKm(points: List<Pt>): Double? {
        if (points.size < 2) return null
        val s = downsample(points, 90)
        val coords = s.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat) }
        val radiuses = s.joinToString(";") { "25" }
        val stamps = s.joinToString(";") { (it.time / 1000).toString() }
        val url = URL("$BASE$coords?overview=false&radiuses=$radiuses&timestamps=$stamps&gaps=ignore")
        return try {
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", "Garagem/0.1 (app pessoal)")
            if (c.responseCode != 200) return null
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (json.optString("code") != "Ok") return null
            val m = json.getJSONArray("matchings")
            var meters = 0.0
            for (i in 0 until m.length()) meters += m.getJSONObject(i).getDouble("distance")
            if (meters <= 0) null else meters / 1000.0
        } catch (_: Exception) {
            null
        }
    }

    private fun downsample(p: List<Pt>, max: Int): List<Pt> {
        if (p.size <= max) return p
        val step = (p.size - 1).toDouble() / (max - 1)
        return (0 until max).map { p[(it * step).toInt().coerceAtMost(p.size - 1)] }
    }
}
