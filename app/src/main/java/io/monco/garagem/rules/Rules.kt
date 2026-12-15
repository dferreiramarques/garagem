package io.monco.garagem.rules

import io.monco.garagem.data.Done
import io.monco.garagem.data.Store
import io.monco.garagem.data.millisToDate
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class Level { OK, SOON, DUE }

data class TaskStatus(
    val def: TaskDef,
    val last: Done?,
    val dueKm: Int?,
    val dueDate: LocalDate?,
    val kmLeft: Int?,
    val daysLeft: Long?,
    val level: Level,
) {
    /** Ordenação: o que está mais perto de vencer primeiro. */
    val urgency: Double
        get() {
            val byKm = kmLeft?.let { it / 1000.0 * 30.0 } ?: Double.MAX_VALUE // ~1000 km/mês
            val byDays = daysLeft?.toDouble() ?: Double.MAX_VALUE
            return minOf(byKm, byDays)
        }
}

data class Usage(
    val trips60: Int,
    val shortRatio60: Double,
    val km30: Double,
    val shortsSinceLongRun: Int,
    val daysSinceLongRun: Long,
    val needsLongRun: Boolean,
    val severe: Boolean,
)

object Rules {

    fun statuses(today: LocalDate = LocalDate.now()): List<TaskStatus> {
        val odo = Store.odometerEstimate()
        return Plan.tasks.map { status(it, odo, today) }
    }

    fun status(def: TaskDef, odo: Int, today: LocalDate): TaskStatus {
        val s = Store.settings
        val last = Store.lastDone(def.id)
        // Sem histórico: conta a partir da compra (marca como feito o que vier na entrega).
        val refKm = last?.km ?: s.baselineKm
        val refDate = last?.date ?: (if (s.baselineAt > 0) millisToDate(s.baselineAt) else today)

        var dueKm: Int? = null
        var dueDate: LocalDate? = null
        when (def.special) {
            Special.IPO -> dueDate = s.regDate?.let { nextIpo(it, last?.date) }
            Special.IUC -> dueDate = s.regDate?.let { nextIuc(it, last?.date, today) }
            Special.NONE -> {
                dueKm = def.km?.let { refKm + it }
                dueDate = def.days?.let { refDate.plusDays(it.toLong()) }
            }
        }

        val kmLeft = dueKm?.let { it - odo }
        val daysLeft = dueDate?.let { ChronoUnit.DAYS.between(today, it) }

        // Tarefas curtas (≤ 30 dias) avisam 3 dias antes; as outras 14 dias / 1000 km antes.
        val soonDays = if ((def.days ?: 999) <= 30) 3 else 14
        val level = when {
            (kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0) -> Level.DUE
            (kmLeft != null && kmLeft <= 1000) || (daysLeft != null && daysLeft <= soonDays) -> Level.SOON
            else -> Level.OK
        }
        return TaskStatus(def, last, dueKm, dueDate, kmLeft, daysLeft, level)
    }

    /** IPO: 4 anos após a matrícula, depois de 2 em 2 até aos 8, depois anual. */
    fun nextIpo(reg: LocalDate, lastDone: LocalDate?): LocalDate {
        val after = lastDone ?: reg
        var d = reg.plusYears(4)
        while (!d.isAfter(after.plusMonths(3))) { // pode fazer-se até 3 meses antes
            d = if (d.isBefore(reg.plusYears(8))) d.plusYears(2) else d.plusYears(1)
        }
        return d
    }

    /** IUC: até ao fim do mês da matrícula, todos os anos. */
    fun nextIuc(reg: LocalDate, lastDone: LocalDate?, today: LocalDate): LocalDate {
        fun deadline(year: Int): LocalDate =
            LocalDate.of(year, reg.month, 1).with(TemporalAdjusters.lastDayOfMonth())
        // Já pago este ano (ou depois de vencer) → próximo ano.
        val from = lastDone ?: today.minusDays(1)
        var d = deadline(from.year)
        if (!d.isAfter(from) || (lastDone != null && lastDone.year == d.year)) d = deadline(from.year + 1)
        return d
    }

    fun usage(now: Long = System.currentTimeMillis()): Usage {
        val trips = Store.trips().sortedBy { it.start }
        val day = 86_400_000L
        val last60 = trips.filter { it.start >= now - 60 * day }
        val shortRatio = if (last60.isEmpty()) 0.0 else last60.count { it.isShort }.toDouble() / last60.size
        val km30 = trips.filter { it.start >= now - 30 * day }.sumOf { it.km }

        val lastLong = trips.lastOrNull { it.isLongRun }
        val sinceTime = lastLong?.end ?: Store.settings.baselineAt.takeIf { it > 0 } ?: trips.firstOrNull()?.start ?: now
        val after = trips.filter { it.start > sinceTime }
        val shorts = after.count { it.isShort }
        val days = (now - sinceTime) / day

        // Muitas viagens curtas sem uma volta longa: filtro de partículas e bateria sofrem.
        val needs = shorts >= 10 || (days >= 14 && after.size >= 3)
        return Usage(
            trips60 = last60.size,
            shortRatio60 = shortRatio,
            km30 = km30,
            shortsSinceLongRun = shorts,
            daysSinceLongRun = days,
            needsLongRun = needs,
            severe = last60.size >= 5 && shortRatio >= 0.6,
        )
    }
}
