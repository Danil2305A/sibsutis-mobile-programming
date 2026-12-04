package com.example.bugs.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.bugs.network.SimpleSocketTest
import kotlinx.coroutines.launch

@Composable
fun ConnectionTestScreen() {
    val scope = rememberCoroutineScope()
    val socketTest = remember { SimpleSocketTest() }

    var ipInput by remember { mutableStateOf("192.168.1.") }
    var statusLog by remember { mutableStateOf("Не подключено") }
    var isConnected by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { socketTest.close() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Статус: $statusLog",
            style = MaterialTheme.typography.titleMedium,
            color = if (isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                statusLog = "Ждем подключения на порту 8888..."
                scope.launch {
                    try {
                        socketTest.startHost(
                            onConnected = {
                                isConnected = true
                                statusLog = "Клиент подключился!"
                            },
                            onMessage = { msg -> statusLog = "От клиента: $msg" }
                        )
                    } catch (e: Exception) {
                        isConnected = false
                        statusLog = "Ошибка хоста: ${e.message}"
                    }
                }
            }
        ) {
            Text("1. Стать Хостом (Сервер)")
        }

        HorizontalDivider()

        OutlinedTextField(
            value = ipInput,
            onValueChange = { ipInput = it },
            label = { Text("IP адрес Хоста") },
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                statusLog = "Подключаемся к $ipInput..."
                scope.launch {
                    try {
                        socketTest.connectToHost(
                            ip = ipInput,
                            onConnected = {
                                isConnected = true
                                statusLog = "Подключено к Хосту!"
                            },
                            onMessage = { msg -> statusLog = "От хоста: $msg" }
                        )
                    } catch (e: Exception) {
                        isConnected = false
                        statusLog = "Ошибка клиента: ${e.message}"
                    }
                }
            }
        ) {
            Text("2. Подключиться (Клиент)")
        }

        HorizontalDivider()

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = isConnected,
            onClick = {
                scope.launch {
                    val time = System.currentTimeMillis() % 10000
                    socketTest.sendPing("Пинг! ($time)")
                    statusLog = "Отправлено: Пинг! ($time)"
                }
            }
        ) {
            Text("Отправить тестовый сигнал")
        }
    }
}
