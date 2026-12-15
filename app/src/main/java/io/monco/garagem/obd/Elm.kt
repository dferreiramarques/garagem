package io.monco.garagem.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.Closeable
import java.io.IOException
import java.util.UUID

/**
 * Ligação a uma ficha ELM327 (ou compatível, ex.: OBDLink) por Bluetooth
 * clássico (perfil de porta série, SPP). Só envia comandos de leitura.
 */
class Elm private constructor(private val socket: BluetoothSocket) : Closeable {
    private val input = socket.inputStream
    private val output = socket.outputStream

    /** Envia um comando e devolve a resposta até ao prompt '>'. */
    fun cmd(command: String, timeoutMs: Long = 4000L): String {
        while (input.available() > 0) input.read() // limpa restos
        output.write((command + "\r").toByteArray(Charsets.US_ASCII))
        output.flush()
        val sb = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (input.available() > 0) {
                val c = input.read()
                if (c == -1 || c.toChar() == '>') break
                sb.append(c.toChar())
            } else {
                Thread.sleep(10)
            }
        }
        return sb.toString().replace("\u0000", "").trim()
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        @SuppressLint("MissingPermission")
        fun open(device: BluetoothDevice): Elm {
            val socket = try {
                device.createRfcommSocketToServiceRecord(SPP).also { it.connect() }
            } catch (_: IOException) {
                // Algumas fichas só aceitam ligação "insegura".
                device.createInsecureRfcommSocketToServiceRecord(SPP).also { it.connect() }
            }
            return Elm(socket)
        }
    }
}

/** Interpretação das respostas em hexadecimal do ELM327. */
object ObdParse {
    private val errorWords = listOf("NO DATA", "ERROR", "UNABLE", "STOPPED", "?")

    fun isError(resp: String): Boolean {
        val r = resp.uppercase()
        return r.isBlank() || errorWords.any { r.contains(it) }
    }

    /**
     * Divide a resposta em mensagens (uma por centralina). Junta as tramas
     * de mensagens longas ("0:", "1:", …) e ignora a linha de comprimento.
     */
    fun messages(resp: String): List<List<Int>> {
        val out = mutableListOf<MutableList<Int>>()
        val lengths = mutableMapOf<Int, Int>() // índice da mensagem → comprimento indicado
        var current: MutableList<Int>? = null
        var nextLength: Int? = null
        resp.uppercase().split('\r', '\n').map { it.trim().replace(" ", "") }.forEach { raw ->
            if (raw.isEmpty() || raw.startsWith("SEARCHING")) return@forEach
            // Linha de comprimento antes de uma mensagem longa (ex.: "00A" = 10 bytes).
            if (Regex("^[0-9A-F]{3}$").matches(raw)) {
                nextLength = raw.toInt(16)
                return@forEach
            }
            val frame = Regex("^([0-9A-F]):(.*)$").find(raw)
            if (frame != null) {
                val idx = frame.groupValues[1]
                val hex = frame.groupValues[2]
                if (idx == "0" || current == null) {
                    current = mutableListOf<Int>().also { out += it }
                    nextLength?.let { lengths[out.size - 1] = it }
                    nextLength = null
                }
                current!!.addAll(hexBytes(hex))
                return@forEach
            }
            if (!Regex("^[0-9A-F]+$").matches(raw)) return@forEach
            current = null
            out += hexBytes(raw).toMutableList()
        }
        // Corta o enchimento da última trama das mensagens longas.
        return out.mapIndexed { i, m -> lengths[i]?.let { n -> m.take(n) } ?: m }
    }

    private fun hexBytes(hex: String): List<Int> =
        hex.chunked(2).filter { it.length == 2 }.mapNotNull { it.toIntOrNull(16) }

    /** Bytes de dados de uma PID do modo 01 (sem o cabeçalho 41 xx). */
    fun pid(resp: String, pid: Int): List<Int>? {
        if (isError(resp)) return null
        for (m in messages(resp)) {
            for (i in 0 until m.size - 1) {
                if (m[i] == 0x41 && m[i + 1] == pid) return m.drop(i + 2)
            }
        }
        return null
    }

    /** Códigos de avaria do modo 03 (guardados) ou 07 (pendentes). */
    fun dtcs(resp: String, marker: Int): List<String> {
        if (isError(resp)) return emptyList()
        val codes = linkedSetOf<String>()
        for (m in messages(resp)) {
            val start = m.indexOf(marker)
            if (start < 0) continue
            var data = m.drop(start + 1)
            // Em CAN o primeiro byte é o número de códigos (fica um número ímpar de bytes).
            if (data.size % 2 == 1) data = data.drop(1)
            data.chunked(2).forEach { p ->
                if (p.size == 2 && (p[0] != 0 || p[1] != 0)) codes += dtc(p[0], p[1])
            }
        }
        return codes.toList()
    }

    fun dtc(a: Int, b: Int): String {
        val type = "PCBU"[(a shr 6) and 3]
        val d1 = (a shr 4) and 3
        val d2 = a and 0xF
        return String.format("%c%d%X%02X", type, d1, d2, b)
    }

    /** VIN do modo 09 PID 02. */
    fun vin(resp: String): String? {
        if (isError(resp)) return null
        val chars = StringBuilder()
        for (m in messages(resp)) {
            val i = (0 until m.size - 1).firstOrNull { m[it] == 0x49 && m[it + 1] == 0x02 } ?: continue
            m.drop(i + 3).forEach { b ->
                val c = b.toChar()
                if (c in '0'..'9' || c in 'A'..'Z') chars.append(c)
            }
        }
        return if (chars.length >= 17) chars.takeLast(17).toString() else null
    }

    /** Lista de PIDs suportadas a partir de uma resposta 01xx (xx = 00, 20, 40…). */
    fun supported(data: List<Int>, base: Int): Set<Int> {
        val s = mutableSetOf<Int>()
        for (i in 0 until 32) {
            val byte = data.getOrNull(i / 8) ?: 0
            if ((byte shr (7 - i % 8)) and 1 == 1) s += base + i + 1
        }
        return s
    }
}
