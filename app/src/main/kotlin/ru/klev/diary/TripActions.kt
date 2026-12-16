package ru.klev.diary

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.klev.core.*

@Composable
fun TripActions(trip: FishingTrip, repeatTrip: () -> Unit, state: JournalState, send: (JournalAction) -> Unit) {
    val sharing = state.report == trip.uid
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = repeatTrip, modifier = Modifier.weight(1f)) { Text("Снова сюда") }
        TextButton(onClick = { send(JournalAction.Report(trip.uid)) }, modifier = Modifier.weight(1f)) { Text("Поделиться") }
    }
    if (sharing) {
        val includePlace = state.includePlace
        val text = trip.report(includePlace)
        AlertDialog(onDismissRequest = { send(JournalAction.Report(null)) }, title = { Text("Отчёт о рыбалке") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(text, color = Foam, lineHeight = 24.sp)
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Указать место", Modifier.weight(1f))
                        Switch(includePlace, { send(JournalAction.IncludePlace(it)) })
                    }
                    Text("Заметки и приманки останутся в дневнике.", color = Muted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    try {
                        context.startActivity(Intent.createChooser(send, "Поделиться отчётом"))
                        send(JournalAction.Report(null))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "Нет приложения для отправки", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Выбрать приложение") }
            },
            dismissButton = { TextButton(onClick = { send(JournalAction.Report(null)) }) { Text("Назад") } }
        )
    }
}

@Composable
fun BaitPanel(trips: List<FishingTrip>, chosen: String?, send: (JournalAction) -> Unit) {
    val places = remember(trips) { trips.groupBy { it.place.trim().lowercase() } }
    val active = chosen?.takeIf { it in places }
    val ranking = remember(active, trips) { (places[active] ?: trips).flatMap { it.catches }.baitRanking() }
    Surface(shape = RoundedCornerShape(20.dp), color = Panel) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("На что клевало", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = active == null, onClick = { send(JournalAction.BaitPlace(null)) }, label = { Text("Все места") })
                for ((key, group) in places) {
                    FilterChip(selected = active == key, onClick = { send(JournalAction.BaitPlace(key)) }, label = { Text(group.first().place) })
                }
            }
            if (ranking.isEmpty()) Text("Укажите приманку в улове, чтобы сравнить результаты.", color = Muted)
            else {
                ranking.take(5).forEachIndexed { index, (bait, count) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}   ", color = if (index == 0) Orange else Muted)
                        Text(bait, Modifier.weight(1f))
                        Text("$count шт.", color = Mint, fontWeight = FontWeight.Bold)
                    }
                }
                Text("До пяти приманок по числу пойманных рыб.", color = Muted, fontSize = 13.sp)
            }
        }
    }
}
