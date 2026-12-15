package io.monco.garagem.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Uma viagem gravada entre ligar e desligar o carro. */
data class Trip(
    val start: Long,
    val end: Long,
    /** Distância final (via OSM se o map-matching correu bem, senão GPS). */
    val km: Double,
    /** Distância calculada só com o GPS, para comparação. */
    val gpsKm: Double,
    val matched: Boolean,
    val maxKmh: Double,
    /** Minutos acima de 80 km/h — indica via rápida/autoestrada. */
    val fastMin: Double,
    val endLat: Double,
    val endLon: Double,
) {
    val minutes: Double get() = (end - start) / 60000.0
    val avgKmh: Double get() = if (minutes > 0.5) km / (minutes / 60.0) else 0.0

    /** Viagem curta: o motor e o óleo não chegam a aquecer bem. */
    val isShort: Boolean get() = minutes < 15.0

    /** Volta que deixa o filtro de partículas regenerar e carrega a bateria. */
    val isLongRun: Boolean get() = minutes >= 20.0 && fastMin >= 10.0

    val date: LocalDate get() = millisToDate(start)
}

/** Uma leitura feita com a ficha OBD-II. Campos null = o carro não respondeu a essa PID. */
data class ObdReading(
    val millis: Long,
    val vin: String?,
    /** Tensão medida pela ficha (pino 16 = bateria). */
    val voltage: Double?,
    val rpm: Int?,
    val coolantC: Int?,
    /** Correções de combustível de curto e longo prazo, banco 1, em %. */
    val stft: Double?,
    val ltft: Double?,
    val milOn: Boolean?,
    val stored: List<String>,
    val pending: List<String>,
    val kmWithMil: Int?,
    val kmSinceClear: Int?,
    val warmupsSinceClear: Int?,
    val odometerKm: Int?,
    val fuelPct: Int?,
    val protocol: String?,
) {
    val engineRunning: Boolean get() = (rpm ?: 0) > 400
}

/** Registo de uma tarefa feita (manutenção ou cuidados). */
data class Done(val millis: Long, val km: Int) {
    val date: LocalDate get() = millisToDate(millis)
}

data class Settings(
    /** Endereço Bluetooth do sistema multimédia do carro. */
    var carAddress: String? = null,
    var carName: String? = null,
    /** Última leitura real do conta-quilómetros e quando foi feita. */
    var odoKm: Int = 0,
    var odoAt: Long = 0L,
    /** Fator de correção GPS → conta-quilómetros (aprende com as leituras). */
    var gpsFactor: Double = 1.0,
    /** Data da primeira matrícula (para IPO e IUC). */
    var regDate: LocalDate? = null,
    /** Ponto de partida do histórico: a compra do carro. */
    var baselineKm: Int = 0,
    var baselineAt: Long = 0L,
    /** Ficha OBD-II Bluetooth (opcional). */
    var obdAddress: String? = null,
    var obdName: String? = null,
    /** Afinar a distância com o OpenStreetMap (OSRM). */
    var useOsm: Boolean = true,
) {
    val isSetUp: Boolean get() = odoAt > 0L
}

fun millisToDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

fun dateToMillis(date: LocalDate): Long =
    date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
