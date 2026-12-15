package io.monco.garagem.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.monco.garagem.data.ObdReading
import io.monco.garagem.data.Store
import io.monco.garagem.obd.Dtc
import io.monco.garagem.obd.ObdReader
import io.monco.garagem.rules.Detect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Separador "Leitura": ler o carro com a ficha OBD-II e ver o resultado. */
@Composable
fun ObdScreen(goToSettings: () -> Unit) {
    val key = rememberTick()
    val s = Store.settings
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val last = remember(key) { Store.lastObd() }
    val history = remember(key) { Store.obdReadings().sortedByDescending { it.millis }.drop(1).take(10) }
    val issues = remember(key) { Detect.issues() }

    fun readCar() {
        val addr = s.obdAddress ?: return
        val canConnect = Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
        if (!canConnect) {
            error = "Dá a permissão de aparelhos próximos nas Definições."
            return
        }
        error = null
        busy = "A ligar à ficha…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ObdReader.read(ctx, addr) { msg -> busy = msg } }
            }
            busy = null
            result.onSuccess { Store.addObd(it) }
                .onFailure { error = it.message ?: "A leitura falhou. Tenta outra vez." }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Panel {
                if (s.obdAddress == null) {
                    Text("Sem ficha OBD", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Muted("Emparelha uma ficha OBD-II Bluetooth e escolhe-a nas Definições.")
                    Button(onClick = goToSettings) { Text("Escolher ficha") }
                } else {
                    Text("Ler o carro", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Muted("Ignição ligada ou motor a trabalhar. Com o motor quente, a leitura avalia também o alternador e a mistura.")
                    Button(
                        enabled = busy == null,
                        onClick = { readCar() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (busy == null) "Ler carro" else "A ler…") }
                    busy?.let { msg ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Muted(msg)
                        }
                    }
                    error?.let { Text(it, fontSize = 13.sp, color = Red) }
                    Muted("Ficha: ${s.obdName ?: s.obdAddress} · só leitura, nunca apaga avarias.")
                }
            }
        }

        if (issues.isNotEmpty()) {
            item {
                Panel("Detetado") {
                    issues.forEach { i ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.padding(top = 6.dp)) { Dot(i.level) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(i.title, fontSize = 15.sp)
                                Muted(i.detail)
                            }
                            TextButton(onClick = { Store.dismiss(i.key) }) { Text("Ignorar") }
                        }
                    }
                }
            }
        }

        last?.let { r ->
            item {
                Panel("Última leitura · ${fmtDayTime(r.millis)}") {
                    ReadingTable(r)
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                Panel("Leituras anteriores") {
                    history.forEach { r ->
                        Row {
                            Text(fmtDayTime(r.millis), fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Muted(obdSummary(r))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingTable(r: ObdReading) {
    val rows = mutableListOf<Pair<String, String>>()
    r.voltage?.let { rows += "Bateria" to String.format(PT, "%.2f V", it) }
    r.rpm?.let { rows += "Motor" to (if (r.engineRunning) "a trabalhar · $it rpm" else "desligado (ignição)") }
    r.coolantC?.let { rows += "Líquido de refrigeração" to "$it °C" }
    if (r.stft != null || r.ltft != null) {
        rows += "Correção de combustível" to
            String.format(PT, "curta %+.1f%% · longa %+.1f%%", r.stft ?: 0.0, r.ltft ?: 0.0)
    }
    r.milOn?.let { rows += "Luz de avaria" to (if (it) "acesa" else "apagada") }
    r.kmWithMil?.let { if (it > 0) rows += "Km com a luz acesa" to fmtKm(it) }
    r.kmSinceClear?.let { rows += "Km desde que se apagaram avarias" to fmtKm(it) }
    r.odometerKm?.let { rows += "Conta-quilómetros" to fmtKm(it) }
    r.fuelPct?.let { rows += "Combustível" to "$it%" }
    r.vin?.let { rows += "VIN" to it }
    r.protocol?.let { rows += "Protocolo" to it }

    rows.forEach { (label, value) ->
        Row {
            Text(label, fontSize = 14.sp, color = Color(0xFF5B6670), modifier = Modifier.weight(1f))
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }

    Text("Avarias", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
    if (r.stored.isEmpty() && r.pending.isEmpty()) {
        Muted("Nenhuma avaria guardada ou pendente.")
    }
    r.stored.forEach { Muted("$it · ${Dtc.describe(it)}") }
    r.pending.forEach { Muted("$it (pendente) · ${Dtc.describe(it)}") }
}
