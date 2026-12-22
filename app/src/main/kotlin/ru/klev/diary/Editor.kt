package ru.klev.diary

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.draw.alpha
import java.io.Serializable
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.launch
import ru.klev.core.*

private data class Line(
    val key: String = UUID.randomUUID().toString(),
    val species: String = "", val count: String = "1", val grams: String = "",
    val bait: String = "", val color: Int = -1, val largest: String = ""
) : Serializable {
    val multiple get() = (count.toIntOrNull() ?: 0) > 1
    val recordValid get() = !multiple || largest.isEmpty() ||
        validLargest(count.toInt(), grams.toIntOrNull(), largest.toIntOrNull())
    val valid get() = recordValid && species.isNotBlank() && (count.toIntOrNull() ?: 0) > 0 &&
        (grams.isEmpty() || (grams.toIntOrNull() ?: 0) > 0)
    fun toEntry() = CatchEntry(species.trim(), count.toInt(), grams.toIntOrNull(), bait.trim(), color, if (multiple) largest.toIntOrNull() else null)
}

private data class Draft(
    val place: String,
    val date: LocalDate,
    val method: Method,
    val finished: Boolean,
    val note: String,
    val lines: List<Line>,
    val archiveOn: LocalDate?,
    val color: Int
) : Serializable {
    constructor(t: FishingTrip?) : this(t?.place.orEmpty(), t?.date ?: LocalDate.now(),
        t?.method ?: Method.SPINNING, t?.finished ?: false, t?.note.orEmpty(),
        t?.catches.orEmpty().map {
            Line(species = it.species, count = it.count.toString(), grams = it.totalGrams?.toString().orEmpty(),
                bait = it.bait, color = it.color, largest = it.largestGrams?.toString().orEmpty())
        }, t?.archiveOn, t?.color ?: -1)
    val valid get() = place.isNotBlank() && lines.all { it.valid }
    fun toTrip(id: UUID) = FishingTrip(place.trim(), date, method, id, finished,
        note.trim(), lines.map { it.toEntry() }, archiveOn, color)
}

private sealed interface DraftAction {
    data class Place(val value: String) : DraftAction
    data class Day(val value: LocalDate) : DraftAction
    data class Technique(val value: Method) : DraftAction
    data class Note(val value: String) : DraftAction
    data class Finished(val value: Boolean) : DraftAction
    data class Archive(val value: LocalDate?) : DraftAction
    data class Mark(val value: Int) : DraftAction
    data class Add(val line: Line) : DraftAction
    data class Update(val line: Line) : DraftAction
    data class Remove(val key: String) : DraftAction
}

private fun Draft.reduce(action: DraftAction): Draft = when (action) {
    is DraftAction.Place -> copy(place = action.value)
    is DraftAction.Day -> copy(date = action.value)
    is DraftAction.Technique -> copy(method = action.value)
    is DraftAction.Note -> copy(note = action.value)
    is DraftAction.Finished -> copy(finished = action.value)
    is DraftAction.Archive -> copy(archiveOn = action.value)
    is DraftAction.Mark -> copy(color = action.value)
    is DraftAction.Add -> copy(lines = lines + action.line)
    is DraftAction.Update -> copy(lines = lines.map { if (it.key == action.line.key) action.line else it })
    is DraftAction.Remove -> copy(lines = lines.filterNot { it.key == action.key })
}

@Composable
fun Editor(trip: FishingTrip?, template: FishingTrip?, saving: Boolean, onBack: () -> Unit, onSave: (FishingTrip) -> Unit) {
    val original = rememberSaveable { Draft(trip ?: template?.repeatAt(LocalDate.now())) }
    var draft by rememberSaveable { mutableStateOf(original) }
    fun dispatch(action: DraftAction) { draft = draft.reduce(action) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val back = { if (!saving) { if (draft != original) discard = true else onBack() } }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = back, enabled = !saving) { Text("Назад") }
            Spacer(Modifier.weight(1f))
            Button(enabled = draft.valid && !saving, onClick = {
                onSave(draft.toTrip(trip?.uid ?: UUID.randomUUID()))
            }) { Text(if (saving) "Сохранение…" else "Сохранить") }
        }
        LazyColumn(Modifier.widthIn(max = 680.dp).fillMaxWidth().weight(1f).alpha(if (draft.finished) .72f else 1f), state = list,
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 60.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (trip == null) "Новая рыбалка" else "Моя рыбалка",
                        fontSize = 26.sp, fontWeight = FontWeight.Bold,
                        color = if (draft.finished) Muted else Foam)
                    OutlinedTextField(draft.place, { dispatch(DraftAction.Place(it)) },
                        Modifier.fillMaxWidth(), label = { Text("Место рыбалки *") },
                        placeholder = { Text("Например, озеро Шарташ") }, singleLine = true)
                    OutlinedButton(onClick = {
                        val day = draft.date
                        DatePickerDialog(context, { _, y, m, d ->
                            dispatch(DraftAction.Day(LocalDate.of(y, m + 1, d)))
                        }, day.year, day.monthValue - 1, day.dayOfMonth).show()
                    }) { Text(draft.date.format(dayFormat) + "   ·   Изменить") }
                    Text("Способ ловли", color = Muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Method.entries.forEach { method ->
                            FilterChip(selected = draft.method == method, onClick = {
                                dispatch(DraftAction.Technique(method))
                            }, label = { Text(method.title) })
                        }
                    }
                    OutlinedTextField(draft.note, { dispatch(DraftAction.Note(it)) },
                        Modifier.fillMaxWidth(), minLines = 2,
                        label = { Text("Заметки") }, placeholder = { Text("Погода, глубина, время клёва…") })
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Рыбалка завершена", Modifier.weight(1f))
                        Switch(draft.finished, { dispatch(DraftAction.Finished(it)) })
                    }
                    Text("Метка рыбалки", color = Muted)
                    ColorPicker(draft.color, "Свой цвет рыбалки") { dispatch(DraftAction.Mark(it)) }
                    ArchiveDate(draft.archiveOn) { dispatch(DraftAction.Archive(it)) }
                    HorizontalDivider()
                    Text("Улов", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    if (draft.lines.isEmpty()) Text("Можно сохранить и без улова.", color = Muted)
                }
            }
            itemsIndexed(draft.lines, key = { _, row -> row.key }) { index, row ->
                CatchForm(index, row, change = { updated ->
                    dispatch(DraftAction.Update(updated))
                }, remove = {
                    dispatch(DraftAction.Remove(row.key))
                })
            }
            item {
                OutlinedButton(onClick = {
                    dispatch(DraftAction.Add(Line()))
                    val target = draft.lines.size
                    scope.launch { list.animateScrollToItem(target) }
                }, modifier = Modifier.fillMaxWidth()) { Text("＋  Добавить улов") }
                if (!draft.valid) Text(
                    if (draft.place.isBlank()) "Укажите место рыбалки."
                    else "Проверьте вид рыбы, количество и вес.",
                    Modifier.padding(top = 8.dp), color = Orange
                )
            }
        }
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false }, title = { Text("Выйти без сохранения?") },
        text = { Text("Изменения в этой записи будут потеряны.") },
        confirmButton = { TextButton(onClick = onBack) { Text("Выйти") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Остаться") } }
    )
}

@Composable
private fun CatchForm(index: Int, line: Line, change: (Line) -> Unit, remove: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(20.dp), color = Panel) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Улов №${index + 1}", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton(onClick = { confirm = true }) { Text("Убрать", color = Orange) }
            }
            OutlinedTextField(line.species, { change(line.copy(species = it)) },
                Modifier.fillMaxWidth(), singleLine = true, label = { Text("Вид рыбы *") })
            Row(Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                starterSpecies.forEach { fish ->
                    FilterChip(selected = line.species.equals(fish, true),
                        onClick = { change(line.copy(species = fish)) }, label = { Text(fish) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Штук *", line.count, 4, Modifier.weight(.42f)) { change(line.copy(count = it)) }
                NumberField("Общий вес, г", line.grams, 8, Modifier.weight(.58f)) { change(line.copy(grams = it)) }
            }
            Text("Вес всех рыб в этой строке. Можно не указывать.", fontSize = 13.sp, color = Muted)
            if (line.multiple) {
                NumberField("Самая крупная, г", line.largest, 8, Modifier.fillMaxWidth()) {
                    change(line.copy(largest = it))
                }
                Text(if (line.recordValid) "Для личного рекорда. Укажите вес одной рыбы, если знаете."
                    else "Проверьте вес. Самая крупная рыба должна весить не меньше среднего и меньше общего веса.",
                    color = if (line.recordValid) Muted else Orange, fontSize = 13.sp)
            }
            OutlinedTextField(line.bait, { change(line.copy(bait = it)) }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("Приманка или наживка") })
            Text("Цвет приманки", color = Muted)
            ColorPicker(line.color) { change(line.copy(color = it)) }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Убрать эту строку улова?") },
        confirmButton = { TextButton(onClick = { confirm = false; remove() }) { Text("Убрать") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } })
}

@Composable
private fun NumberField(label: String, value: String, length: Int, modifier: Modifier, set: (String) -> Unit) {
    OutlinedTextField(value, { text ->
        if (text.length <= length && text.all { it in '0'..'9' }) set(text)
    }, modifier, singleLine = true, label = { Text(label) },
        isError = (value.isNotEmpty() && value.toIntOrNull() == 0),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}


@Composable
private fun ArchiveDate(date: LocalDate?, select: (LocalDate?) -> Unit) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = {
            val day = date ?: LocalDate.now()
            DatePickerDialog(context, { _, y, m, d -> select(LocalDate.of(y, m + 1, d)) },
                day.year, day.monthValue - 1, day.dayOfMonth).show()
        }, modifier = Modifier.weight(1f, fill = false)) {
            Text(date?.let { "В архив с " + it.format(dayFormat) } ?: "Назначить дату архивации")
        }
        if (date != null) TextButton(onClick = { select(null) }) { Text("Убрать") }
    }
}

@Preview(widthDp = 360, heightDp = 740, locale = "ru")
@Preview(widthDp = 840, heightDp = 360, locale = "ru")
@Preview(widthDp = 1100, heightDp = 850, locale = "ru")
@Composable
private fun PreviewEditor() {
    KlevTheme {
        Editor(FishingTrip("Шарташ", LocalDate.of(2026, 6, 14), Method.FLOAT, finished = true,
            note = "Хорошо клевало в камышах. ".repeat(10)), null, false, {}, {})
    }
}
