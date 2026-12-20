package ru.klev.diary

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.yandex.authsdk.*
import ru.klev.core.SyncStatus

@Composable
fun SyncDialog(
    status: SyncStatus, close: () -> Unit, connect: (Scheme, String) -> Unit,
    disconnect: () -> Unit, refresh: () -> Unit
) {
    var token by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val signedIn = status != SyncStatus.LOCAL && status != SyncStatus.SIGN_IN
    AlertDialog(onDismissRequest = close, title = { Text("Синхронизация") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (signedIn) {
                    Text(when (status) {
                        SyncStatus.RETRYING -> "Нет связи. Повторим автоматически."
                        SyncStatus.SYNCING -> "Сверяем записи…"
                        else -> "Дневник синхронизирован"
                    })
                    TextButton(onClick = { disconnect(); close() }) { Text("Отключить") }
                } else {
                    Text("После входа дневник, включая места и заметки, будет синхронизироваться с сервером курса hive.mrdekk.ru.")
                    Text("Используйте один и тот же аккаунт. После перезапуска потребуется войти снова.", color = Muted)
                    OutlinedTextField(token, { token = it.trim() }, label = { Text("Токен курса") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    if (BuildConfig.HAS_YANDEX_ID) {
                        val context = LocalContext.current
                        val sdk = remember(context) { YandexAuthSdk.create(YandexAuthOptions(context)) }
                        val launcher = rememberLauncherForActivityResult(sdk.contract) { result ->
                            when (result) {
                                is YandexAuthResult.Success -> {
                                    connect(Scheme.OAuth, result.token.value)
                                    close()
                                }
                                is YandexAuthResult.Failure -> failed = true
                                YandexAuthResult.Cancelled -> Unit
                            }
                        }
                        OutlinedButton(onClick = { launcher.launch(YandexAuthLoginOptions()) }) {
                            Text("Войти с Яндекс ID")
                        }
                        if (failed) Text("Яндекс ID не подтвердил вход", color = Orange)
                    }
                }
            }
        },
        confirmButton = {
            if (signedIn) TextButton(onClick = { refresh(); close() }) { Text("Обновить") }
            else TextButton(enabled = token.isNotBlank() && token.all { it.code in 33..126 },
                onClick = { connect(Scheme.Bearer, token); close() }) { Text("Подключить") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Закрыть") } })
}
