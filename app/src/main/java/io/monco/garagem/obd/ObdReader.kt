package io.monco.garagem.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import io.monco.garagem.data.ObdReading
import java.io.IOException

/**
 * Faz uma leitura completa: inicia a ficha, descobre o protocolo e as PIDs
 * suportadas, e lê bateria, temperatura, correções de combustível, avarias,
 * VIN e (se existir) o conta-quilómetros. Corre numa thread de fundo.
 */
object ObdReader {

    @SuppressLint("MissingPermission")
    fun read(context: Context, address: String, progress: (String) -> Unit): ObdReading {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw IOException("Este telemóvel não tem Bluetooth.")
        if (!adapter.isEnabled) throw IOException("Liga o Bluetooth do telemóvel.")
        val device = adapter.getRemoteDevice(address)

        progress("A ligar à ficha…")
        val elm = try {
            Elm.open(device)
        } catch (_: IOException) {
            throw IOException("Não consegui ligar à ficha. Está encaixada e com a luz acesa?")
        }

        elm.use { e ->
            progress("A iniciar a ficha…")
            e.cmd("ATZ", 5000)
            Thread.sleep(300)
            listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1").forEach { e.cmd(it) }
            e.cmd("ATSP0") // protocolo automático

            progress("A procurar o protocolo do carro…")
            val first = e.cmd("0100", 20_000)
            val firstData = ObdParse.pid(first, 0x00)
                ?: throw IOException("O carro não respondeu. Liga a ignição (ou o motor) e tenta outra vez.")

            // PIDs suportadas: 01-20, 21-40, … até A1-C0 (o conta-km é a PID A6).
            val supported = ObdParse.supported(firstData, 0x00).toMutableSet()
            var base = 0x20
            while (base <= 0xA0 && supported.contains(base)) {
                val d = ObdParse.pid(e.cmd(String.format("01%02X", base)), base) ?: break
                supported += ObdParse.supported(d, base)
                base += 0x20
            }
            val protocol = e.cmd("ATDPN").trim().ifEmpty { null }

            fun pidData(pid: Int): List<Int>? =
                if (pid in supported) ObdParse.pid(e.cmd(String.format("01%02X", pid)), pid) else null

            progress("A ler dados do motor…")
            val voltage = Regex("(\\d+(?:\\.\\d+)?)").find(e.cmd("ATRV"))?.value?.toDoubleOrNull()
                ?: pidData(0x42)?.let { if (it.size >= 2) (it[0] * 256 + it[1]) / 1000.0 else null }
            val rpm = pidData(0x0C)?.let { if (it.size >= 2) (it[0] * 256 + it[1]) / 4 else null }
            val coolant = pidData(0x05)?.firstOrNull()?.let { it - 40 }
            val stft = pidData(0x06)?.firstOrNull()?.let { (it - 128) * 100.0 / 128.0 }
            val ltft = pidData(0x07)?.firstOrNull()?.let { (it - 128) * 100.0 / 128.0 }
            val status = pidData(0x01)
            val milOn = status?.firstOrNull()?.let { (it and 0x80) != 0 }
            val kmWithMil = pidData(0x21)?.let { if (it.size >= 2) it[0] * 256 + it[1] else null }
            val warmups = pidData(0x30)?.firstOrNull()
            val kmSinceClear = pidData(0x31)?.let { if (it.size >= 2) it[0] * 256 + it[1] else null }
            val fuel = pidData(0x2F)?.firstOrNull()?.let { it * 100 / 255 }
            val odometer = pidData(0xA6)?.let {
                if (it.size >= 4) {
                    val raw = (it[0].toLong() shl 24) or (it[1].toLong() shl 16) or (it[2].toLong() shl 8) or it[3].toLong()
                    (raw / 10).toInt()
                } else {
                    null
                }
            }

            progress("A ler avarias…")
            val stored = ObdParse.dtcs(e.cmd("03", 8000), 0x43)
            val pending = ObdParse.dtcs(e.cmd("07", 8000), 0x47)

            progress("A ler o número de chassis…")
            val vin = ObdParse.vin(e.cmd("0902", 8000))

            return ObdReading(
                millis = System.currentTimeMillis(),
                vin = vin,
                voltage = voltage,
                rpm = rpm,
                coolantC = coolant,
                stft = stft,
                ltft = ltft,
                milOn = milOn,
                stored = stored,
                pending = pending.filterNot { it in stored },
                kmWithMil = kmWithMil,
                kmSinceClear = kmSinceClear,
                warmupsSinceClear = warmups,
                odometerKm = odometer?.takeIf { it > 0 },
                fuelPct = fuel,
                protocol = protocol,
            )
        }
    }
}
