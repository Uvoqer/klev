package ru.klev.diary

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.klev.core.*
import java.util.UUID

fun LazyListScope.albumPage(cards: List<SpeciesCard>, onEdit: (UUID?) -> Unit,
                           selected: String?, send: (JournalAction) -> Unit) {
    val unlocked = cards.count { it.count > 0 && it.name in starterSpecies }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Коллекция  ·  $unlocked из ${starterSpecies.size}", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(progress = { unlocked.toFloat() / starterSpecies.size },
                modifier = Modifier.fillMaxWidth(), color = Mint, trackColor = Panel)
            Text("Добавьте улов, чтобы раскрасить рыбу. Другие виды тоже появятся в альбоме.",
                fontSize = 14.sp, color = Muted)
        }
    }
    items(cards.chunked(2)) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { card ->
                key(card.name) { SpeciesTile(card, Modifier.weight(1f), onEdit, selected == card.name, send) }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SpeciesTile(card: SpeciesCard, modifier: Modifier, onEdit: (UUID?) -> Unit,
                        details: Boolean, send: (JournalAction) -> Unit) {
    val caught = card.count > 0
    Surface(onClick = { send(JournalAction.Species(card.name)) }, modifier = modifier,
        color = if (caught) Color(0xFF173738) else Panel, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(card.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (caught) Foam else Muted)
            FishArt(card.name, caught)
            Text(when {
                !caught -> "Ещё не поймана"
                else -> "Поймано — ${card.count}"
            }, fontSize = 13.sp, color = if (caught) Mint else Muted)
            Text(card.record?.let { "★  " + weight(it.grams.toLong()) } ?: "Рекорд  —",
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (card.record != null) Orange else Muted)
        }
    }
    if (details) {
        val record = card.record
        AlertDialog(onDismissRequest = { send(JournalAction.Species(null)) }, title = { Text(card.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FishArt(card.name, caught)
                    if (caught) {
                        Text("Всего поймано — ${card.count} шт.")
                        Text("Первая поимка — ${card.firstDate?.format(dayFormat)}")
                        if (record != null) {
                            Text("Личный рекорд  ·  " + weight(record.grams.toLong()),
                                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Orange)
                            Text("${record.place}  ·  ${record.date.format(dayFormat)}")
                        } else Text("Для рекорда укажите вес одной рыбы или самой крупной в группе.")
                        card.favoriteBait?.let { (bait, count) ->
                            Text("Больше всего поймано на «$bait» — $count шт.", color = Mint)
                        }
                    } else Text("Когда добавите этот вид в улов, здесь появятся ваши результаты.")
                }
            },
            confirmButton = {
                if (record != null) TextButton(onClick = { send(JournalAction.Species(null)); onEdit(record.tripId) }) {
                    Text("К рыбалке")
                } else TextButton(onClick = { send(JournalAction.Species(null)); onEdit(null) }) { Text("Новая рыбалка") }
            },
            dismissButton = { TextButton(onClick = { send(JournalAction.Species(null)) }) { Text("Закрыть") } })
    }
}
