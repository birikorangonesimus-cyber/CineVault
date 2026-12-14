package com.onel.bazooka.session

import android.content.Context
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Serves the host's current movie to guests over plain HTTP with Range support,
 * so a guest's player asks only for the bytes it is about to show. Nothing is
 * downloaded up front, seeking is instant, and the file never lands on the guest.
 *
 * Only requests that carry a per-guest key (given out through the room) AND
 * identify themselves as Bazooka are answered, so a browser or another app that
 * finds the port gets a 403.
 */
class StreamServer(
    private val context: Context,
    private val port: Int,
    private val isAllowed: (String) -> Boolean,
    private val resolveMedia: (Long) -> Uri?,
) {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

    fun start() {
        val s = ServerSocket()
        s.reuseAddress = true
        s.bind(InetSocketAddress(port))
        server = s
        thread(isDaemon = true, name = "bazooka-stream") {
            while (!s.isClosed) {
                val client = try { s.accept() } catch (_: Exception) { break }
                pool.execute { runCatching { handle(client) } }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        pool.shutdownNow()
    }

    private fun handle(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 20_000
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.ISO_8859_1))
            val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)

            val requestLine = reader.readLine() ?: return
            val headers = HashMap<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val i = line.indexOf(':')
                if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
            }

            val parts = requestLine.split(' ')
            if (parts.size < 2 || (parts[0] != "GET" && parts[0] != "HEAD")) { reply(out, 405, "Method Not Allowed"); return }

            val query = Uri.parse("http://host" + parts[1])
            val key = query.getQueryParameter("k").orEmpty()
            val mediaId = query.getQueryParameter("m")?.toLongOrNull()
            val agent = headers["user-agent"].orEmpty()
            if (key.isEmpty() || !agent.startsWith("Bazooka", ignoreCase = true) || !isAllowed(key)) {
                reply(out, 403, "Forbidden"); return
            }

            val media = mediaId?.let(resolveMedia) ?: run { reply(out, 404, "Not Found"); return }
            val pfd = context.contentResolver.openFileDescriptor(media, "r") ?: run { reply(out, 404, "Not Found"); return }
            pfd.use {
                FileInputStream(it.fileDescriptor).use { input ->
                    val channel = input.channel
                    val size = channel.size()

                    var start = 0L
                    var end = size - 1
                    var partial = false
                    val range = headers["range"]
                    if (range != null && range.startsWith("bytes=")) {
                        val spec = range.removePrefix("bytes=").substringBefore(',')
                        val a = spec.substringBefore('-')
                        val b = spec.substringAfter('-', "")
                        if (a.isEmpty()) {
                            // "bytes=-500": the last 500 bytes
                            start = (size - (b.toLongOrNull() ?: 0L)).coerceAtLeast(0L)
                        } else {
                            start = a.toLongOrNull() ?: 0L
                            if (b.isNotEmpty()) end = (b.toLongOrNull() ?: end).coerceAtMost(size - 1)
                        }
                        partial = true
                    }
                    if (start > end || start >= size) {
                        out.write(
                            ("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$size\r\n" +
                                "Content-Length: 0\r\nConnection: close\r\n\r\n").toByteArray()
                        )
                        out.flush(); return
                    }

                    val length = end - start + 1
                    val head = StringBuilder()
                        .append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                        .append("Content-Type: application/octet-stream\r\n")
                        .append("Accept-Ranges: bytes\r\n")
                        .append("Content-Length: $length\r\n")
                    if (partial) head.append("Content-Range: bytes $start-$end/$size\r\n")
                    head.append("Connection: close\r\n\r\n")
                    out.write(head.toString().toByteArray())

                    if (parts[0] == "GET") {
                        channel.position(start)
                        val buffer = ByteBuffer.allocate(64 * 1024)
                        var remaining = length
                        while (remaining > 0) {
                            buffer.clear()
                            if (remaining < buffer.capacity()) buffer.limit(remaining.toInt())
                            val n = channel.read(buffer)
                            if (n < 0) break
                            out.write(buffer.array(), 0, n)
                            remaining -= n
                        }
                    }
                    out.flush()
                }
            }
        }
    }

    private fun reply(out: OutputStream, code: Int, text: String) {
        out.write("HTTP/1.1 $code $text\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        out.flush()
    }
}
