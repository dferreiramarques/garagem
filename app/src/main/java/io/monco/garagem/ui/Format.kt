package io.monco.garagem.ui

import io.monco.garagem.rules.Level
import io.monco.garagem.rules.TaskStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val PT: Locale = Locale.forLanguageTag("pt-PT")
private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val dayTimeFmt = DateTimeFormatter.ofPattern("EEE dd/MM · HH:mm", PT)

fun fmtKm(n: Int): String = String.format(PT, "%,d km", n)
fun fmtKm1(x: Double): String = String.format(PT, "%.1f km", x)
fun fmtDate(d: LocalDate): String = d.format(dateFmt)
fun fmtDayTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(dayTimeFmt)

/** "Faltam 3 200 km · 45 dias", "Passou 2 dias", etc. */
fun describe(s: TaskStatus): String {
    val parts = mutableListOf<String>()
    s.kmLeft?.let { k ->
        parts += if (k >= 0) "faltam ${fmtKm(k)}" else "passou ${fmtKm(-k)}"
    }
    s.daysLeft?.let { d ->
        parts += when {
            d > 1 -> "faltam $d dias"
            d == 1L -> "amanhã"
            d == 0L -> "hoje"
            else -> "passou ${-d} dias"
        }
    }
    s.dueDate?.let { if (s.def.km == null) parts += "até ${fmtDate(it)}" }
    if (parts.isEmpty()) return "Sem dados"
    val head = when (s.level) {
        Level.DUE -> "Agora · "
        Level.SOON -> "Em breve · "
        Level.OK -> ""
    }
    return head + parts.joinToString(" · ")
}
