package io.monco.garagem.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Guarda tudo num único ficheiro JSON no armazenamento privado da app.
 * Simples, legível e fácil de exportar mais tarde.
 */
object Store {
    private lateinit var file: File
    private var loaded = false

    val settings = Settings()
    private val trips = mutableListOf<Trip>()
    private val done = mutableMapOf<String, MutableList<Done>>()
    /** Última vez que cada aviso foi notificado (evita repetir notificações). */
    private val notified = mutableMapOf<String, Long>()
    private val obd = mutableListOf<ObdReading>()
    /** Problemas detetados pelo OBD que o utilizador mandou ignorar. */
    private val dismissed = mutableSetOf<String>()

    private val _version = MutableStateFlow(0)
    /** Muda sempre que os dados mudam — a interface observa isto. */
    val version: StateFlow<Int> = _version

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        file = File(context.filesDir, "garagem.json")
        if (file.exists()) {
            runCatching { read(JSONObject(file.readText())) }
        }
        loaded = true
    }

    // ---------- leitura ----------

    @Synchronized
    fun trips(): List<Trip> = trips.toList()

    @Synchronized
    fun doneFor(taskId: String): List<Done> = done[taskId]?.toList() ?: emptyList()

    @Synchronized
    fun lastDone(taskId: String): Done? = done[taskId]?.maxByOrNull { it.millis }

    @Synchronized
    fun notifiedAt(key: String): Long = notified[key] ?: 0L

    @Synchronized
    fun obdReadings(): List<ObdReading> = obd.toList()

    @Synchronized
    fun lastObd(): ObdReading? = obd.maxByOrNull { it.millis }

    @Synchronized
    fun isDismissed(key: String): Boolean = key in dismissed

    /** Estimativa atual do conta-quilómetros: última leitura + km GPS desde então. */
    @Synchronized
    fun odometerEstimate(): Int {
        val since = trips.filter { it.start >= settings.odoAt }.sumOf { it.km }
        return settings.odoKm + (since * settings.gpsFactor).toInt()
    }

    // ---------- escrita ----------

    @Synchronized
    fun addTrip(trip: Trip) {
        trips.add(trip)
        save()
    }

    @Synchronized
    fun markDone(taskId: String, d: Done) {
        done.getOrPut(taskId) { mutableListOf() }.add(d)
        save()
    }

    @Synchronized
    fun undoLast(taskId: String) {
        val list = done[taskId] ?: return
        list.maxByOrNull { it.millis }?.let { list.remove(it) }
        save()
    }

    /** Guarda uma leitura OBD; se trouxer o conta-km, corrige a estimativa. */
    @Synchronized
    fun addObd(r: ObdReading) {
        obd.add(r)
        r.odometerKm?.let { km -> if (km >= settings.odoKm) setOdometer(km, r.millis) }
        save()
    }

    @Synchronized
    fun dismiss(key: String) {
        dismissed += key
        save()
    }

    @Synchronized
    fun setNotified(key: String, at: Long) {
        notified[key] = at
        save()
    }

    /**
     * Nova leitura do conta-quilómetros. Se houver km GPS suficientes desde a
     * última leitura, recalcula o fator de correção.
     */
    @Synchronized
    fun setOdometer(km: Int, now: Long = System.currentTimeMillis()) {
        if (settings.isSetUp) {
            val gpsSince = trips.filter { it.start >= settings.odoAt }.sumOf { it.km }
            if (gpsSince > 50.0) {
                val f = (km - settings.odoKm) / gpsSince
                settings.gpsFactor = f.coerceIn(0.85, 1.15)
            }
        } else {
            settings.baselineKm = km
            settings.baselineAt = now
        }
        settings.odoKm = km
        settings.odoAt = now
        save()
    }

    @Synchronized
    fun update(block: Settings.() -> Unit) {
        settings.block()
        save()
    }

    // ---------- JSON ----------

    private fun save() {
        val root = JSONObject()
        root.put("settings", JSONObject().apply {
            put("carAddress", settings.carAddress ?: JSONObject.NULL)
            put("carName", settings.carName ?: JSONObject.NULL)
            put("odoKm", settings.odoKm)
            put("odoAt", settings.odoAt)
            put("gpsFactor", settings.gpsFactor)
            put("regDate", settings.regDate?.toString() ?: JSONObject.NULL)
            put("baselineKm", settings.baselineKm)
            put("baselineAt", settings.baselineAt)
            put("useOsm", settings.useOsm)
            put("obdAddress", settings.obdAddress ?: JSONObject.NULL)
            put("obdName", settings.obdName ?: JSONObject.NULL)
        })
        root.put("obd", JSONArray().apply {
            obd.forEach { r ->
                put(JSONObject().apply {
                    put("millis", r.millis)
                    putOpt("vin", r.vin)
                    putOpt("voltage", r.voltage)
                    putOpt("rpm", r.rpm)
                    putOpt("coolantC", r.coolantC)
                    putOpt("stft", r.stft)
                    putOpt("ltft", r.ltft)
                    putOpt("milOn", r.milOn)
                    put("stored", JSONArray(r.stored))
                    put("pending", JSONArray(r.pending))
                    putOpt("kmWithMil", r.kmWithMil)
                    putOpt("kmSinceClear", r.kmSinceClear)
                    putOpt("warmupsSinceClear", r.warmupsSinceClear)
                    putOpt("odometerKm", r.odometerKm)
                    putOpt("fuelPct", r.fuelPct)
                    putOpt("protocol", r.protocol)
                })
            }
        })
        root.put("dismissed", JSONArray(dismissed.toList()))
        root.put("trips", JSONArray().apply {
            trips.forEach { t ->
                put(JSONObject().apply {
                    put("start", t.start)
                    put("end", t.end)
                    put("km", t.km)
                    put("gpsKm", t.gpsKm)
                    put("matched", t.matched)
                    put("maxKmh", t.maxKmh)
                    put("fastMin", t.fastMin)
                    put("endLat", t.endLat)
                    put("endLon", t.endLon)
                })
            }
        })
        root.put("done", JSONObject().apply {
            done.forEach { (id, list) ->
                put(id, JSONArray().apply {
                    list.forEach { d -> put(JSONObject().put("millis", d.millis).put("km", d.km)) }
                })
            }
        })
        root.put("notified", JSONObject().apply {
            notified.forEach { (k, v) -> put(k, v) }
        })
        // Escrita atómica: ficheiro temporário e depois renomear.
        val tmp = File(file.parentFile, "garagem.json.tmp")
        tmp.writeText(root.toString())
        tmp.renameTo(file)
        _version.value = _version.value + 1
    }

    private fun read(root: JSONObject) {
        root.optJSONObject("settings")?.let { s ->
            settings.carAddress = s.optStringOrNull("carAddress")
            settings.carName = s.optStringOrNull("carName")
            settings.odoKm = s.optInt("odoKm", 0)
            settings.odoAt = s.optLong("odoAt", 0L)
            settings.gpsFactor = s.optDouble("gpsFactor", 1.0)
            settings.regDate = s.optStringOrNull("regDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            settings.baselineKm = s.optInt("baselineKm", 0)
            settings.baselineAt = s.optLong("baselineAt", 0L)
            settings.useOsm = s.optBoolean("useOsm", true)
            settings.obdAddress = s.optStringOrNull("obdAddress")
            settings.obdName = s.optStringOrNull("obdName")
        }
        root.optJSONArray("obd")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                obd.add(
                    ObdReading(
                        millis = o.getLong("millis"),
                        vin = o.optStringOrNull("vin"),
                        voltage = o.optDoubleOrNull("voltage"),
                        rpm = o.optIntOrNull("rpm"),
                        coolantC = o.optIntOrNull("coolantC"),
                        stft = o.optDoubleOrNull("stft"),
                        ltft = o.optDoubleOrNull("ltft"),
                        milOn = if (o.isNull("milOn")) null else o.optBoolean("milOn"),
                        stored = o.optJSONArray("stored").strings(),
                        pending = o.optJSONArray("pending").strings(),
                        kmWithMil = o.optIntOrNull("kmWithMil"),
                        kmSinceClear = o.optIntOrNull("kmSinceClear"),
                        warmupsSinceClear = o.optIntOrNull("warmupsSinceClear"),
                        odometerKm = o.optIntOrNull("odometerKm"),
                        fuelPct = o.optIntOrNull("fuelPct"),
                        protocol = o.optStringOrNull("protocol"),
                    )
                )
            }
        }
        root.optJSONArray("dismissed")?.strings()?.let { dismissed.addAll(it) }
        root.optJSONArray("trips")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                trips.add(
                    Trip(
                        start = o.getLong("start"),
                        end = o.getLong("end"),
                        km = o.getDouble("km"),
                        gpsKm = o.optDouble("gpsKm", o.getDouble("km")),
                        matched = o.optBoolean("matched", false),
                        maxKmh = o.optDouble("maxKmh", 0.0),
                        fastMin = o.optDouble("fastMin", 0.0),
                        endLat = o.optDouble("endLat", 0.0),
                        endLon = o.optDouble("endLon", 0.0),
                    )
                )
            }
        }
        root.optJSONObject("done")?.let { d ->
            d.keys().forEach { id ->
                val arr = d.getJSONArray(id)
                val list = mutableListOf<Done>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(Done(o.getLong("millis"), o.getInt("km")))
                }
                done[id] = list
            }
        }
        root.optJSONObject("notified")?.let { n ->
            n.keys().forEach { k -> notified[k] = n.getLong(k) }
        }
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key, "").ifEmpty { null }

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (isNull(key)) null else optInt(key)

    private fun JSONArray?.strings(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).map { getString(it) }
    }
}
