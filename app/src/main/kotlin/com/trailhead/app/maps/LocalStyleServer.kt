package com.trailhead.app.maps

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * MapLibre's offline downloader fetches a region's style over HTTP; it cannot read asset:// or file://
 * styles. So the two map styles are served from here, on this phone only (loopback, never the network).
 * The downloaded tiles themselves are keyed by their own URLs, so the map, which loads the same styles
 * from assets, finds them offline.
 */
object LocalStyleServer {
    private const val TAG = "OfflineMaps"

    /** A fixed port keeps a download resumable after the app restarts. */
    private const val PREFERRED_PORT = 28_463

    private val SERVED = setOf("usgs_topo.json", "usgs_imagery.json")

    private var socket: ServerSocket? = null

    /** Starts the server once and returns its base address, for example http://127.0.0.1:28463. */
    @Synchronized
    fun start(context: Context): String {
        val existing = socket
        if (existing != null && !existing.isClosed) return "http://127.0.0.1:${existing.localPort}"

        val loopback = InetAddress.getByName("127.0.0.1")
        val created = try {
            ServerSocket(PREFERRED_PORT, 8, loopback)
        } catch (e: IOException) {
            ServerSocket(0, 8, loopback)
        }
        socket = created
        val assets = context.applicationContext.assets
        thread(name = "style-server", isDaemon = true) {
            while (!created.isClosed) {
                val client = try {
                    created.accept()
                } catch (e: IOException) {
                    break
                }
                handle(client, assets)
            }
        }
        Log.i(TAG, "Style server listening on 127.0.0.1:${created.localPort}")
        return "http://127.0.0.1:${created.localPort}"
    }

    private fun handle(client: Socket, assets: AssetManager) {
        try {
            client.use { c ->
                c.soTimeout = 5_000
                val reader = c.getInputStream().bufferedReader()
                val requestLine = reader.readLine() ?: return
                while (true) { // skip the headers
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
                val name = requestLine.split(" ").getOrNull(1).orEmpty().substringBefore('?').removePrefix("/")
                val body = if (name in SERVED) runCatching { assets.open(name).use { it.readBytes() } }.getOrNull() else null

                val out = c.getOutputStream()
                if (body == null) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                } else {
                    out.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                            "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray()
                    )
                    out.write(body)
                }
                out.flush()
                Log.d(TAG, "Served /$name (${body?.size ?: 0} bytes)")
            }
        } catch (e: IOException) {
            Log.w(TAG, "Style request failed", e)
        }
    }
}
