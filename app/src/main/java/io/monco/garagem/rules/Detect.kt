package io.monco.garagem.rules

import io.monco.garagem.data.ObdReading
import io.monco.garagem.data.Store
import io.monco.garagem.obd.Dtc
import kotlin.math.abs

/** Um problema ou afazer detetado numa leitura OBD. */
data class Issue(
    val id: String,
    val title: String,
    val detail: String,
    val level: Level,
    /** Chave única para "ignorar" (associada à leitura). */
    val key: String,
)

/**
 * Transforma a última leitura OBD em tarefas. Só lê o carro: as avarias
 * nunca são apagadas pela app — isso fica para a oficina.
 */
object Detect {

    fun issues(r: ObdReading? = Store.lastObd()): List<Issue> {
        if (r == null) return emptyList()
        val out = mutableListOf<Issue>()
        fun add(id: String, title: String, detail: String, level: Level) {
            val key = "${r.millis}:$id"
            if (!Store.isDismissed(key)) out += Issue(id, title, detail, level, key)
        }

        if (r.milOn == true) {
            val km = r.kmWithMil?.takeIf { it > 0 }?.let { " há $it km" } ?: ""
            add("mil", "Luz de avaria acesa", "Ligada$km. Marca oficina para diagnóstico.", Level.DUE)
        }
        r.stored.forEach { code ->
            add("dtc:$code", "Avaria $code", Dtc.describe(code), Level.DUE)
        }
        r.pending.forEach { code ->
            add("pend:$code", "Avaria pendente $code", Dtc.describe(code) + " · ainda não confirmada", Level.SOON)
        }

        // Bateria: com motor desligado (ignição) ~12,6 V é carga cheia; a trabalhar, o alternador dá 13,5–14,8 V.
        r.voltage?.let { v ->
            if (r.engineRunning) {
                if (v < 13.2) add("carga", "Tensão de carga baixa", "%.1f V com o motor a trabalhar. Verificar alternador e bateria.".format(v), Level.SOON)
                if (v > 15.0) add("carga_alta", "Tensão de carga alta", "%.1f V com o motor a trabalhar. Verificar regulador.".format(v), Level.SOON)
            } else {
                if (v < 12.2) {
                    add("bateria", "Bateria fraca", "%.1f V parado. Testar a bateria antes que falhe um arranque.".format(v), Level.DUE)
                } else if (v < 12.4) {
                    add("bateria", "Bateria a perder carga", "%.1f V parado. Uma volta longa ajuda; se repetir, testar.".format(v), Level.SOON)
                }
            }
        }

        // Correções de combustível: só fazem sentido com o motor quente a trabalhar.
        if (r.engineRunning && (r.coolantC ?: 0) >= 70) {
            val total = (r.stft ?: 0.0) + (r.ltft ?: 0.0)
            if (abs(total) > 15.0) {
                val kind = if (total > 0) "pobre (entra ar a mais ou falta combustível)" else "rica (combustível a mais)"
                add("trims", "Mistura fora do normal", "Correção de %+.0f%%: mistura %s.".format(total, kind), Level.SOON)
            }
        }

        // Avarias apagadas há pouco: útil ao comprar um carro usado.
        val since = r.kmSinceClear
        if (since != null && since < 200 && (r.warmupsSinceClear ?: 0) < 20 && r.stored.isEmpty()) {
            add(
                "apagado", "Avarias apagadas recentemente",
                "Os códigos foram apagados há só $since km. Volta a ler daqui a umas semanas.",
                Level.SOON,
            )
        }
        return out
    }
}
