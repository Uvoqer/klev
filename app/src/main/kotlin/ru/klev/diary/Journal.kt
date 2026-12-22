package ru.klev.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import ru.klev.core.*

val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))
val Method.title get() = when (this) {
    Method.SPINNING -> "Спиннинг"
    Method.FLOAT -> "Поплавок"
    Method.FEEDER -> "Фидер"
}

internal fun weight(grams: Long): String = when {
    grams == 0L -> "—"
    grams < 1000 -> "$grams г"
    else -> (grams.toBigDecimal().movePointLeft(3).stripTrailingZeros()
        .toPlainString().replace('.', ',')) + " кг"
}

@Composable
fun Journal(
    state: JournalState, onEdit: (UUID?) -> Unit, onDelete: (UUID) -> Unit, onRepeat: (UUID) -> Unit,
    send: (JournalAction) -> Unit
) {
    val sections = listOf("Дневник", "Места", "Статистика", "Альбом")
    val tab = state.tab
    val place = state.place
    val search = state.search
    val archive = state.archive
    val trips = state.trips
    val day = LocalDate.now()
    val groups = remember(trips) { trips.groupBy { it.place.trim().lowercase() } }
    val activePlace = place?.takeIf { it in groups }
    val byPlace = groups[activePlace] ?: trips
    val archived = byPlace.count { it.archivedOn(day) }
    val showArchive = archive && archived > 0
    val shown = remember(byPlace, search, day, showArchive) {
        byPlace.filter { it.archivedOn(day) == showArchive && (search.isBlank() || it.matches(search)) }
    }
    val cards = remember(trips) { trips.album() }
    val summary = remember(trips) { trips.summary() }
    val listState = key(tab, activePlace) { rememberLazyListState() }

    Scaffold(
        contentWindowInsets = WindowInsets(0,0,0,0),
        bottomBar = {
            NavigationBar(windowInsets = WindowInsets(0,0,0,0), containerColor = Panel) {
                sections.forEachIndexed { index, text ->
                    NavigationBarItem(selected = tab == index, onClick = {
                        send(JournalAction.Section(index))
                    }, icon = { TabIcon(index, if (tab == index) Mint else Muted) },
                        label = { Text(text, fontSize = 11.sp, maxLines = 1) })
                }
            }
        },
        floatingActionButton = {
            if (tab == 0 && trips.isNotEmpty()) ExtendedFloatingActionButton(
                onClick = { onEdit(null) }, containerColor = Orange, contentColor = Ink
            ) { Text("＋  Рыбалка", fontWeight = FontWeight.Bold) }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState, modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 100.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    LakeHeader(sections[tab], when (tab) {
                        0 -> "Выездов  ·  ${trips.size}"
                        1 -> "Водоёмов  ·  ${groups.size}"
                        3 -> "Видов  ·  ${summary.species.size}"
                        else -> "За всё время"
                    })
                }
                if (tab == 2) item {
                    OutlinedButton(onClick = { send(JournalAction.SyncDialog(true)) }) {
                        Text(when (state.sync) {
                            SyncStatus.LOCAL -> "Синхронизация"
                            SyncStatus.CURRENT -> "Синхронизировано"
                            SyncStatus.SYNCING -> "Синхронизация…"
                            SyncStatus.RETRYING -> "Повторяем синхронизацию"
                            SyncStatus.SIGN_IN -> "Войти повторно"
                        })
                    }
                }
                if (state.skipped > 0) item {
                    Text("Пропущено повреждённых записей — ${state.skipped}. Исходный файл сохранён в trips.json.bak.",
                        color = Orange)
                }
                if (tab == 3) albumPage(cards, onEdit, state.species, send)
                else if (trips.isEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(when (tab) {
                                1 -> "Здесь появятся ваши водоёмы"
                                2 -> "Пока нет данных об улове"
                                else -> "Первая рыбалка"
                            }, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text("Для начала достаточно указать место.", color = Muted)
                            Text("Можно записать выезд без улова.", color = Muted)
                            Spacer(Modifier.height(20.dp))
                            Button(onClick = { onEdit(null) },
                                colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Ink)) {
                                Text("＋  Добавить рыбалку")
                            }
                        }
                    }
                } else when (tab) {
                    0 -> {
                        item {
                            OutlinedTextField(
                                value = search, onValueChange = { send(JournalAction.Search(it)) },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                placeholder = { Text("Место, рыба, приманка или заметка", fontSize = 14.sp) },
                                trailingIcon = {
                                    if (search.isNotEmpty()) TextButton(onClick = { send(JournalAction.Search("")) }) { Text("Сброс") }
                                }
                            )
                        }
                        if (archived > 0) item {
                            FilterChip(selected = showArchive, onClick = { send(JournalAction.Archive(!showArchive)) },
                                label = { Text(if (showArchive) "К текущим рыбалкам" else "Архив · $archived") })
                        }
                        if (shown.isEmpty()) item {
                            Text(if (search.isBlank()) "Все рыбалки в архиве."
                                else "Нет совпадений. Попробуйте другое слово.", color = Muted)
                        }
                        if (activePlace != null) item {
                            InputChip(selected = true, onClick = { send(JournalAction.Section(0)) },
                                label = { Text(byPlace.first().place + "   ×") })
                        }
                        items(shown, key = { it.uid.toString() }) { trip ->
                            TripRow(trip, { onEdit(trip.uid) }, { send(JournalAction.Confirm(trip.uid)) },
                                { onRepeat(trip.uid) }, state, send)
                        }
                    }
                    1 -> items(groups.keys.sorted(), key = { it }) { name ->
                        val group = groups.getValue(name)
                        val result = group.summary()
                        Surface(onClick = { send(JournalAction.Section(0, name)) }, color = Panel,
                            shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(group.first().place, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                                Text("Выездов — ${group.size}   ·   Улов — ${result.fish} шт.", color = Mint)
                                Text("Последний выезд — " + group.maxOf { it.date }.format(dayFormat), color = Muted)
                            }
                        }
                    }
                    else -> {
                        item { Totals(summary) }
                        item { BaitPanel(trips, state.baitPlace, send) }
                        if (summary.species.isNotEmpty()) item {
                            Text("По видам рыбы", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        }
                        items(summary.species) { (name, count) ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Row {
                                    Text(name, Modifier.weight(1f))
                                    Text("$count шт.", color = Mint)
                                }
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { count.toFloat() / summary.fish },
                                    modifier = Modifier.fillMaxWidth(), color = Mint, trackColor = Panel
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    trips.find { it.uid == state.deleting }?.let { trip ->
        AlertDialog(
            onDismissRequest = { send(JournalAction.Confirm(null)) },
            title = { Text("Удалить рыбалку?") },
            text = { Text("${trip.place}, ${trip.date.format(dayFormat)}. Запись и весь улов будут удалены.") },
            confirmButton = {
                TextButton(onClick = { onDelete(trip.uid) }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { send(JournalAction.Confirm(null)) }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun Totals(summary: Summary) {
    Surface(shape = RoundedCornerShape(20.dp), color = Panel) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                "Всего поймано" to "${summary.fish} шт.",
                "Видов рыбы" to summary.species.size.toString(),
                "Учтённый вес" to weight(summary.knownGrams)
            ).forEach { (label, value) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), color = Muted)
                    Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (summary.missingWeights) Text("Часть улова без взвешивания", color = Orange)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripRow(trip: FishingTrip, edit: () -> Unit, delete: () -> Unit, repeatTrip: () -> Unit,
                    state: JournalState, send: (JournalAction) -> Unit) {
    val swipe = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(state = swipe, enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(Color(0xFF843A32), RoundedCornerShape(20.dp))
                .padding(12.dp), contentAlignment = Alignment.CenterEnd) {
                if (swipe.currentValue == SwipeToDismissBoxValue.EndToStart) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { scope.launch { swipe.reset() } }) { Text("Закрыть") }
                        Button(onClick = {
                            scope.launch { swipe.reset() }
                            delete()
                        }) { Text("Удалить") }
                    }
                }
            }
        }) {
        Surface(shape = RoundedCornerShape(20.dp), color = if (trip.finished) Color(0xFF1E2B2C) else Panel) {
            Column(Modifier.fillMaxWidth().clickable(onClick = edit).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).background(Color(trip.color), CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(trip.place, Modifier.weight(1f), fontSize = 21.sp,
                        fontWeight = FontWeight.Bold, color = if (trip.finished) Muted else Foam)
                    Text(if (trip.finished) "Завершена" else "На рыбалке",
                        fontSize = 12.sp, color = if (trip.finished) Muted else Mint)
                }
                Text("${trip.date.format(dayFormat)}  ·  ${trip.method.title}", color = Muted, fontSize = 14.sp)
                if (trip.note.isNotEmpty()) Text(trip.note, fontSize = 15.sp)
                HorizontalDivider()
                if (trip.catches.isEmpty()) Text(if (trip.finished) "Без улова" else "Пока без улова", color = Muted)
                trip.catches.forEach { fish ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(Color(fish.color), CircleShape))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${fish.species} × ${fish.count}", fontWeight = FontWeight.Medium)
                            fish.largestGrams?.let { Text("Крупнейшая · " + weight(it.toLong()), color = Mint, fontSize = 13.sp) }
                            if (fish.bait.isNotEmpty()) Text(fish.bait, color = Muted, fontSize = 13.sp)
                        }
                        fish.totalGrams?.let { Text(weight(it.toLong()), color = Orange) }
                    }
                }
                TripActions(trip, repeatTrip, state, send)
            }
        }
    }
}

@Preview(showBackground = true, locale = "ru", widthDp = 390, heightDp = 800)
@Composable
private fun PreviewJournal() {
    val trip = FishingTrip("Шарташ", LocalDate.of(2026, 6, 14), Method.SPINNING,
        note = "На рассвете у камышей", catches = listOf(CatchEntry("Окунь", 3, 840, "Виброхвост", 0xFF83CC62.toInt())))
    KlevTheme { Journal(JournalState(listOf(trip), Phase.READY), {}, {}, {}, {}) }
}
