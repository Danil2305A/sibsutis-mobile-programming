package com.example.bugs.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket

class SimpleSocketTest {
    private var serverSocket: ServerSocket? = null
    private var socket: Socket? = null
    private var writer: PrintWriter? = null
    private var reader: BufferedReader? = null

    suspend fun startHost(port: Int = 8888,
                          onConnected: () -> Unit,
                          onMessage: (String) -> Unit) =
        withContext(Dispatchers.IO) {
            serverSocket?.close()
            serverSocket = ServerSocket(port)
            socket = serverSocket?.accept()
            withContext(Dispatchers.Main) {onConnected()}
            setupStreams(onMessage)
        }

    suspend fun connectToHost(ip: String,
                              port: Int = 8888,
                              onConnected: () -> Unit,
                              onMessage: (String) -> Unit) = withContext(Dispatchers.IO) {
        socket?.close()
        socket = Socket(ip.trim(), port)
        withContext(Dispatchers.Main) { onConnected() }
        setupStreams(onMessage)
    }

    private suspend fun setupStreams(onMessage: (String) -> Unit) = withContext(Dispatchers.IO) {
        val s = socket ?: return@withContext
        writer = PrintWriter(s.getOutputStream(), true)
        reader = BufferedReader(InputStreamReader(s.getInputStream()))

        while (s.isConnected && !s.isClosed) {
            val line = reader?.readLine() ?: break
            withContext(Dispatchers.Main) {
                onMessage(line)
            }
        }
    }

    suspend fun sendPing(text: String) = withContext(Dispatchers.IO) {
        writer?.println(text)
    }

    fun close() {
        runCatching { socket?.close() }
        runCatching { serverSocket?.close() }
    }
}