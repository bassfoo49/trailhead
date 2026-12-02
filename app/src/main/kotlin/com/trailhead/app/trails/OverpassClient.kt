package com.trailhead.app.trails

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** No server could answer; [problems] says what happened at each one. */
class OverpassUnavailable(val problems: List<String>) : IOException(problems.joinToString("; ")) {
    /** True when the phone could not even look the servers up, which means no internet. */
    val looksOffline: Boolean get() = problems.isNotEmpty() && problems.all { it.contains("no internet") }
}

/**
 * Asks the public OpenStreetMap query service (Overpass) a question. It is a shared free service that is
 * often slow, so rather than wait on one server the app asks a second (and then a third) if the first has not
 * answered after a few seconds, takes whichever answers first, and drops the rest. It still only asks when the
 * user does, caches the nearby list, and identifies itself.
 */
object OverpassClient {
    private const val TAG = "TrailFinder"
    private val ENDPOINTS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
    )

    /** How long a server gets before the next one is asked as well. */
    private const val STAGGER_MS = 8_000L
    private const val READ_TIMEOUT_MS = 30_000

    private class Attempt(val host: String, val body: String?, val error: IOException?)

    /** The raw JSON reply. Throws [OverpassUnavailable] when no server could answer. */
    suspend fun query(ql: String): String = coroutineScope { race(ql) }

    private suspend fun CoroutineScope.race(ql: String): String {
        val outcomes = Channel<Attempt>(Channel.UNLIMITED)
        val running = mutableListOf<Job>()
        val problems = mutableListOf<String>()
        var started = 0
        var finished = 0

        fun startNext() {
            val endpoint = ENDPOINTS[started++]
            val host = URL(endpoint).host
            running += launch {
                val attempt = try {
                    Attempt(host, Http.postForm(endpoint, "data", ql, READ_TIMEOUT_MS), null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    Attempt(host, null, e)
                }
                outcomes.send(attempt)
            }
        }

        startNext()
        while (true) {
            // Until every server has been asked, wait only a few seconds for an answer before asking another.
            val outcome = if (started < ENDPOINTS.size) withTimeoutOrNull(STAGGER_MS) { outcomes.receive() } else outcomes.receive()
            if (outcome == null) {
                startNext()
                continue
            }
            finished++
            val body = outcome.body
            if (body != null) {
                running.forEach { it.cancel() }
                return body
            }
            problems += "${outcome.host}: ${describe(outcome.error)}"
            if (started < ENDPOINTS.size) {
                startNext()
            } else if (finished == ENDPOINTS.size) {
                Log.w(TAG, "Overpass unavailable: $problems")
                throw OverpassUnavailable(problems)
            }
        }
    }

    private fun describe(e: IOException?) = when (e) {
        null -> "unknown problem"
        is UnknownHostException -> "no internet"
        is SocketTimeoutException -> "timed out"
        is HttpStatusException -> if (e.code == 429 || e.code >= 500) "busy (HTTP ${e.code})" else "refused (HTTP ${e.code})"
        else -> e.javaClass.simpleName
    }
}
