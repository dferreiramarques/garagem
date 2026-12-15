package io.monco.garagem.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.monco.garagem.data.Done
import io.monco.garagem.data.Store
import io.monco.garagem.rules.Category
import io.monco.garagem.rules.Detect
import io.monco.garagem.rules.Issue
import io.monco.garagem.rules.Level
import io.monco.garagem.rules.Rules
import io.monco.garagem.rules.Special
import io.monco.garagem.rules.TaskStatus
import io.monco.garagem.trip.TripService
import kotlinx.coroutines.delay

// ---------- peças comuns ----------

@Composable
fun Panel(title: String? = null, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) {
                Text(
                    title.uppercase(),
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
fun Dot(level: Level) {
    val c = when (level) {
        Level.DUE -> Red
        Level.SOON -> Amber
        Level.OK -> Color(0xFF7FA38A)
    }
    Surface(Modifier.size(10.dp), shape = CircleShape, color = c) {}
}

@Composable
fun Muted(text: String) {
    Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Observa o Store e um relógio de 2 s (para o estado da viagem em curso). */
@Composable
internal fun rememberTick(): Int {
    val v by Store.version.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            tick++
        }
    }
    return v * 100_000 + tick
}

// ---------- Painel ----------

/** Uma ação no Painel: uma tarefa do plano ou a sugestão de volta longa. */
private data class ActionItem(
    val title: String,
    val detail: String,
    val note: String,
    val level: Level,
    val status: TaskStatus?,
    val tag: String,
    /** Para problemas detetados pelo OBD: permite "Ignorar". */
    val dismissKey: String? = null,
)

private fun Issue.toAction() = ActionItem(
    title = title,
    detail = detail,
    note = "",
    level = level,
    status = null,
    tag = "Detetado (OBD)",
    dismissKey = key,
)

private fun TaskStatus.toAction(): ActionItem {
    // A etiqueta já diz "Fazer agora"/"Em breve": tira esse prefixo do texto.
    val d = describe(this)
    return ActionItem(
        title = def.name,
        detail = if (level == Level.OK) d else d.substringAfter(" · ", d),
        note = def.note,
        level = level,
        status = this,
        tag = when {
            def.beforeTrip && level != Level.OK -> "Antes de arrancar"
            level == Level.DUE -> "Fazer agora"
            level == Level.SOON -> "Em breve"
            else -> "A seguir"
        },
    )
}

@Composable
fun DashboardScreen(goToSettings: () -> Unit, goToTasks: () -> Unit) {
    val key = rememberTick()
    val s = Store.settings
    var editOdo by remember { mutableStateOf(false) }
    var doing by remember { mutableStateOf<TaskStatus?>(null) }

    val statuses = remember(key) { Rules.statuses() }
    val usage = remember(key) { Rules.usage() }
    val odo = remember(key) { Store.odometerEstimate() }
    val running = remember(key) { TripService.isRunning }
    val issues = remember(key) { Detect.issues() }

    // Ordem: avarias → atrasadas → volta longa (se fizer falta) → avisos OBD → em breve → resto.
    val actions = remember(key) {
        val list = mutableListOf<ActionItem>()
        issues.filter { it.level == Level.DUE }.forEach { list += it.toAction() }
        statuses.filter { it.level == Level.DUE }.sortedBy { it.urgency }.forEach { list += it.toAction() }
        if (usage.needsLongRun) {
            list += ActionItem(
                title = "Volta longa",
                detail = "20–30 min em via rápida · ${usage.shortsSinceLongRun} viagens curtas seguidas",
                note = "Ajuda o filtro de partículas a limpar e carrega a bateria.",
                level = Level.SOON,
                status = null,
                tag = "Na próxima viagem",
            )
        }
        issues.filter { it.level != Level.DUE }.forEach { list += it.toAction() }
        statuses.filter { it.level == Level.SOON }.sortedBy { it.urgency }.forEach { list += it.toAction() }
        list
    }
    val hero = actions.take(2)
    val pending = actions.drop(2)
    val rest = (pending + statuses.filter { it.level == Level.OK }.sortedBy { it.urgency }.map { it.toAction() })
        .take(3)
    val more = pending.size - rest.count { it.level != Level.OK }

    // Tudo num só ecrã, sem scroll: no máximo 2 destaques + 3 linhas + rodapé.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!s.isSetUp || s.carAddress == null) {
            Panel("Começar") {
                Text("Escolhe o Bluetooth do carro e introduz os km do painel.", fontSize = 14.sp)
                Button(onClick = goToSettings) { Text("Configurar") }
            }
        }

        // Destaque (H2): 1–2 ações. A nota só aparece se houver um único destaque.
        if (hero.isEmpty()) {
            Panel {
                Text("Tudo em dia", fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Muted("Nada para fazer agora.")
            }
        }
        hero.forEach { a ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(a.level)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        a.tag.uppercase(),
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = if (a.level == Level.DUE) Red else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    a.title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    a.detail, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (hero.size == 1 && a.note.isNotEmpty()) {
                    Text(a.note, fontSize = 13.sp, color = Color(0xFF8A939B), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (a.status != null || a.dismissKey != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        a.status?.let { st -> Button(onClick = { doing = st }) { Text("Marcar como feito") } }
                        a.dismissKey?.let { k -> TextButton(onClick = { Store.dismiss(k) }) { Text("Ignorar") } }
                    }
                }
            }
        }

        // Restantes (H4): até 3 linhas; o resto está no separador Tarefas.
        if (rest.isNotEmpty()) {
            Panel(modifier = Modifier.weight(1f, fill = false)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "A SEGUIR",
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        if (more > 0) "+$more · ver todas" else "ver todas",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable { goToTasks() },
                    )
                }
                rest.forEach { a ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.padding(top = 6.dp)) { Dot(a.level) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                a.title, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                a.detail, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // Rodapé pequeno: viagem em curso ou conta-quilómetros e uso.
        Panel {
            if (running) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(Level.SOON)
                    Spacer(Modifier.width(8.dp))
                    Text("A gravar viagem", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { TripService.stopNow() }) { Text("Terminar") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("≈ ${fmtKm(odo)}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${fmtKm1(usage.km30)} em 30 dias · ${(usage.shortRatio60 * 100).toInt()}% curtas",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = { editOdo = true }) { Text("Corrigir") }
            }
        }
    }

    if (editOdo) {
        NumberDialog(
            title = "Km no painel",
            initial = odo,
            onDismiss = { editOdo = false },
            onConfirm = {
                Store.setOdometer(it)
                editOdo = false
            },
        )
    }
    doing?.let { st ->
        NumberDialog(
            title = "${st.def.name}\nKm em que foi feito",
            initial = odo,
            onDismiss = { doing = null },
            onConfirm = {
                Store.markDone(st.def.id, Done(System.currentTimeMillis(), it))
                doing = null
            },
        )
    }
}

/** "12,6 V · sem avarias · 88 °C · 48 912 km" */
fun obdSummary(r: io.monco.garagem.data.ObdReading): String {
    val parts = mutableListOf<String>()
    r.voltage?.let { parts += String.format(PT, "%.1f V", it) }
    val n = r.stored.size + r.pending.size
    parts += when (n) {
        0 -> "sem avarias"
        1 -> "1 avaria"
        else -> "$n avarias"
    }
    r.coolantC?.let { parts += "$it °C" }
    r.odometerKm?.let { parts += fmtKm(it) }
    return parts.joinToString(" · ")
}

// ---------- Viagens ----------

@Composable
fun TripsScreen() {
    val v by Store.version.collectAsState()
    val trips = remember(v) { Store.trips().sortedByDescending { it.start } }
    if (trips.isEmpty()) {
        Column(Modifier.padding(24.dp)) {
            Text("Ainda não há viagens.")
            Muted("Quando o telemóvel ligar ao Bluetooth do carro, a viagem começa a ser gravada sozinha.")
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(trips, key = { it.start }) { t ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(fmtDayTime(t.start), fontSize = 14.sp)
                        Muted(
                            "${t.minutes.toInt()} min · média ${t.avgKmh.toInt()} km/h" +
                                (if (t.fastMin >= 1) " · ${t.fastMin.toInt()} min em via rápida" else ""),
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(fmtKm1(t.km), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Muted(if (t.matched) "OSM" else "GPS")
                    }
                }
            }
        }
    }
}

// ---------- Tarefas ----------

@Composable
fun TasksScreen() {
    val v by Store.version.collectAsState()
    val statuses = remember(v) { Rules.statuses() }
    var doing by remember { mutableStateOf<TaskStatus?>(null) }
    val odo = remember(v) { Store.odometerEstimate() }

    val issues = remember(v) { Detect.issues() }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (issues.isNotEmpty()) {
            item(key = "obd") {
                Panel("Detetado (OBD)") {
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
        Category.entries.forEach { cat ->
            val list = statuses.filter { it.def.category == cat }
            item(key = cat.name) {
                Panel(cat.label) {
                    list.forEach { s ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.padding(top = 6.dp)) { Dot(s.level) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.def.name, fontSize = 15.sp)
                                val needsReg = s.def.special != Special.NONE && Store.settings.regDate == null
                                Muted(if (needsReg) "Define a data da matrícula nas definições" else describe(s))
                                s.last?.let { Muted("Feito: ${fmtDate(it.date)} · ${fmtKm(it.km)}") }
                                if (s.def.note.isNotEmpty()) {
                                    Text(s.def.note, fontSize = 12.sp, color = Color(0xFF8A939B))
                                }
                            }
                            TextButton(onClick = { doing = s }) { Text("Feito") }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }

    doing?.let { s ->
        NumberDialog(
            title = "${s.def.name}\nKm em que foi feito",
            initial = odo,
            onDismiss = { doing = null },
            onConfirm = {
                Store.markDone(s.def.id, Done(System.currentTimeMillis(), it))
                doing = null
            },
            onUndo = if (s.last != null) {
                {
                    Store.undoLast(s.def.id)
                    doing = null
                }
            } else {
                null
            },
        )
    }
}

// ---------- diálogo numérico ----------

@Composable
fun NumberDialog(
    title: String,
    initial: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    onUndo: (() -> Unit)? = null,
) {
    var text by remember { mutableStateOf(initial.toString()) }
    val value = text.filter { it.isDigit() }.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 18.sp) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    suffix = { Text("km") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (onUndo != null) {
                    TextButton(onClick = onUndo) { Text("Anular último registo") }
                }
            }
        },
        confirmButton = {
            Button(enabled = value != null, onClick = { value?.let(onConfirm) }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
