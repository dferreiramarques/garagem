package io.monco.garagem.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.monco.garagem.data.Store
import io.monco.garagem.trip.TripService
import kotlinx.coroutines.delay
import java.time.LocalDate

private fun granted(ctx: Context, perm: String): Boolean =
    ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

private data class Paired(val name: String, val address: String)

@SuppressLint("MissingPermission")
private fun pairedDevices(ctx: Context): List<Paired> {
    if (Build.VERSION.SDK_INT >= 31 && !granted(ctx, Manifest.permission.BLUETOOTH_CONNECT)) return emptyList()
    return try {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        adapter.bondedDevices.map { Paired(it.name ?: it.address, it.address) }.sortedBy { it.name }
    } catch (_: SecurityException) {
        emptyList()
    }
}

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val v by Store.version.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    // Revê permissões quando o utilizador volta das definições do sistema.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            refresh++
        }
    }
    val key = v * 100_000 + refresh
    val s = Store.settings

    val askMany = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val askOne = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    val fine = remember(key) { granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION) }
    val background = remember(key) {
        if (Build.VERSION.SDK_INT < 29) fine else granted(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }
    val notif = remember(key) { Build.VERSION.SDK_INT < 33 || granted(ctx, Manifest.permission.POST_NOTIFICATIONS) }
    val bt = remember(key) { Build.VERSION.SDK_INT < 31 || granted(ctx, Manifest.permission.BLUETOOTH_CONNECT) }
    val battery = remember(key) {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    val devices = remember(key) { pairedDevices(ctx) }
    val running = remember(key) { TripService.isRunning }

    var odoText by remember { mutableStateOf(if (s.isSetUp) Store.odometerEstimate().toString() else "") }
    var regText by remember { mutableStateOf(s.regDate?.toString() ?: "") }
    val regParsed = runCatching { LocalDate.parse(regText.trim()) }.getOrNull()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Panel("1 · Permissões") {
                PermRow("Localização", fine) {
                    askMany.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    )
                }
                PermRow("Localização \"sempre\" (para gravar sem abrir a app)", background, enabled = fine) {
                    askOne.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    PermRow("Notificações", notif) { askOne.launch(Manifest.permission.POST_NOTIFICATIONS) }
                }
                if (Build.VERSION.SDK_INT >= 31) {
                    PermRow("Aparelhos próximos (Bluetooth)", bt) {
                        askOne.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                }
                PermRow("Sem restrição de bateria (recomendado)", battery) {
                    ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }
        item {
            Panel("2 · Bluetooth do carro") {
                if (!bt) {
                    Muted("Dá a permissão de aparelhos próximos para ver a lista.")
                } else if (devices.isEmpty()) {
                    Muted("Nenhum aparelho emparelhado. Emparelha o telemóvel com o carro primeiro.")
                } else {
                    Muted("Escolhe o sistema multimédia do carro (ex.: \"MEDIA-NAV\", \"Renault\", \"My Car\").")
                    devices.forEach { d ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    Store.update {
                                        carAddress = d.address
                                        carName = d.name
                                    }
                                },
                        ) {
                            RadioButton(
                                selected = d.address.equals(s.carAddress, ignoreCase = true),
                                onClick = {
                                    Store.update {
                                        carAddress = d.address
                                        carName = d.name
                                    }
                                },
                            )
                            Text(d.name)
                        }
                    }
                }
            }
        }
        item {
            Panel("Ficha OBD-II (opcional)") {
                if (!bt) {
                    Muted("Dá a permissão de aparelhos próximos para ver a lista.")
                } else {
                    Muted(
                        "Emparelha a ficha nas definições de Bluetooth do telemóvel (PIN costuma ser 1234 ou 0000) " +
                            "e escolhe-a aqui. Usa uma ficha de Bluetooth clássico (ex.: OBDLink MX+).",
                    )
                    DeviceChoice("Nenhuma", s.obdAddress == null) {
                        Store.update {
                            obdAddress = null
                            obdName = null
                        }
                    }
                    devices.filterNot { it.address.equals(s.carAddress, ignoreCase = true) }.forEach { d ->
                        DeviceChoice(d.name, d.address.equals(s.obdAddress, ignoreCase = true)) {
                            Store.update {
                                obdAddress = d.address
                                obdName = d.name
                            }
                        }
                    }
                    Muted("A app só lê dados: nunca apaga avarias nem altera nada no carro.")
                }
            }
        }
        item {
            Panel("3 · Conta-quilómetros") {
                Muted(
                    if (s.isSetUp) {
                        "Atualiza de vez em quando com o valor do painel; a app aprende a corrigir o GPS " +
                            "(fator atual: ${String.format(PT, "%.3f", s.gpsFactor)})."
                    } else {
                        "Km que o painel mostra agora. Conta como ponto de partida do histórico."
                    },
                )
                OutlinedTextField(
                    value = odoText,
                    onValueChange = { odoText = it },
                    singleLine = true,
                    suffix = { Text("km") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                val odo = odoText.filter { it.isDigit() }.toIntOrNull()
                Button(enabled = odo != null, onClick = { odo?.let { Store.setOdometer(it) } }) {
                    Text("Guardar leitura")
                }
            }
        }
        item {
            Panel("4 · Data da primeira matrícula") {
                Muted("Para a inspeção (IPO) e o IUC. Formato AAAA-MM-DD (campo B do livrete).")
                OutlinedTextField(
                    value = regText,
                    onValueChange = { regText = it },
                    singleLine = true,
                    placeholder = { Text("2022-06-15") },
                    isError = regText.isNotBlank() && regParsed == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(enabled = regParsed != null, onClick = { Store.update { regDate = regParsed } }) {
                    Text("Guardar data")
                }
            }
        }
        item {
            Panel("Distância") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Afinar com o OpenStreetMap")
                        Muted("Encaixa o trajeto nas estradas reais (servidor público OSRM).")
                    }
                    Switch(checked = s.useOsm, onCheckedChange = { on -> Store.update { useOsm = on } })
                }
            }
        }
        item {
            Panel("Viagem manual") {
                Muted("Para testar, ou se o Bluetooth do carro falhar.")
                if (running) {
                    OutlinedButton(onClick = { TripService.stopNow() }) { Text("Terminar viagem") }
                } else {
                    Button(enabled = fine, onClick = { TripService.start(ctx) }) { Text("Iniciar viagem") }
                }
            }
        }
    }
}

@Composable
private fun DeviceChoice(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() },
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(label)
    }
}

@Composable
private fun PermRow(label: String, ok: Boolean, enabled: Boolean = true, onAsk: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Dot(if (ok) io.monco.garagem.rules.Level.OK else io.monco.garagem.rules.Level.DUE)
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (!ok) {
            OutlinedButton(enabled = enabled, onClick = onAsk, modifier = Modifier.padding(start = 8.dp)) {
                Text("Permitir")
            }
        }
    }
}
