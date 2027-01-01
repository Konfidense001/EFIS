package com.example.data.providers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

object UtcClock {
    fun nowIso(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }
}

enum class CircuitState {
    CLOSED,
    OPEN,
    HALF_OPEN
}

/**
 * Lightweight thread-safe circuit breaker guarding external football feeds.
 */
class ProviderCircuitBreaker(
    private val failureThreshold: Int = 3,
    private val openCooldownMs: Long = 30_000L
) {
    @Volatile private var consecutiveFailures = 0
    @Volatile private var openedAtMs = 0L
    @Volatile var state: CircuitState = CircuitState.CLOSED
        private set

    fun allowRequest(nowMs: Long = System.currentTimeMillis()): Boolean {
        return when (state) {
            CircuitState.CLOSED -> true
            CircuitState.OPEN -> {
                if (nowMs - openedAtMs >= openCooldownMs) {
                    state = CircuitState.HALF_OPEN
                    true
                } else false
            }
            CircuitState.HALF_OPEN -> true
        }
    }

    fun recordSuccess() {
        consecutiveFailures = 0
        state = CircuitState.CLOSED
    }

    fun recordFailure(nowMs: Long = System.currentTimeMillis()) {
        consecutiveFailures++
        if (consecutiveFailures >= failureThreshold) {
            state = CircuitState.OPEN
            openedAtMs = nowMs
        }
    }

    fun reset() {
        consecutiveFailures = 0
        openedAtMs = 0L
        state = CircuitState.CLOSED
    }
}

/**
 * Sliding-window token bucket rate limiter preventing API exhaustion.
 */
class ProviderRateLimiter(
    val quotaPerMinute: Int
) {
    private val timestamps = CopyOnWriteArrayList<Long>()

    @Synchronized
    fun tryAcquire(nowMs: Long = System.currentTimeMillis()): Boolean {
        prune(nowMs)
        if (timestamps.size >= quotaPerMinute) return false
        timestamps.add(nowMs)
        return true
    }

    @Synchronized
    fun remaining(nowMs: Long = System.currentTimeMillis()): Int {
        prune(nowMs)
        return (quotaPerMinute - timestamps.size).coerceAtLeast(0)
    }

    private fun prune(nowMs: Long) {
        val cutoff = nowMs - 60_000L
        timestamps.removeAll { it < cutoff }
    }
}

/**
 * Generic in-memory TTL cache for frequently requested fixtures & standings.
 */
class TtlCache<K : Any, V : Any>(private val ttlMs: Long) {
    private data class Entry<V>(val value: V, val expiresAtMs: Long)
    private val store = ConcurrentHashMap<K, Entry<V>>()

    fun get(key: K, nowMs: Long = System.currentTimeMillis()): V? {
        val entry = store[key] ?: return null
        if (nowMs > entry.expiresAtMs) {
            store.remove(key)
            return null
        }
        return entry.value
    }

    fun put(key: K, value: V, nowMs: Long = System.currentTimeMillis()) {
        store[key] = Entry(value, nowMs + ttlMs)
    }

    fun clear() = store.clear()
    fun size(): Int = store.size
}

/**
 * Bounded exponential-backoff retry helper (rethrows CancellationException).
 */
suspend fun <T> withBackoffRetry(
    attempts: Int = 2,
    initialDelayMs: Long = 300L,
    block: suspend () -> Result<T>
): Result<T> {
    var delayMs = initialDelayMs
    var lastResult: Result<T>? = null
    repeat(attempts) { attempt ->
        try {
            val res = block()
            if (res.isSuccess) return res
            lastResult = res
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastResult = Result.failure(e)
        }
        if (attempt < attempts - 1) {
            delay(delayMs)
            delayMs *= 2
        }
    }
    return lastResult ?: Result.failure(IllegalStateException("Provider retry exhausted"))
}

enum class SystemLogLevel {
    INFO,
    WARN,
    ERROR
}

data class SystemLogEntry(
    val timestampUtc: String,
    val level: SystemLogLevel,
    val component: String,
    val message: String
)

/**
 * Bounded in-memory structured event log surfaced inside the Admin Dashboard.
 */
object EfisSystemLogger {
    private const val MAX_ENTRIES = 80
    private val entries = CopyOnWriteArrayList<SystemLogEntry>()

    fun info(component: String, message: String) = append(SystemLogLevel.INFO, component, message)
    fun warn(component: String, message: String) = append(SystemLogLevel.WARN, component, message)
    fun error(component: String, message: String) = append(SystemLogLevel.ERROR, component, message)

    private fun append(level: SystemLogLevel, component: String, message: String) {
        entries.add(0, SystemLogEntry(UtcClock.nowIso(), level, component, message))
        while (entries.size > MAX_ENTRIES) {
            entries.removeAt(entries.size - 1)
        }
    }

    fun snapshot(): List<SystemLogEntry> = entries.toList()
    fun clear() = entries.clear()
}
