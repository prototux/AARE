package net.prototux.aare.aap

import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask

// Stand-ins for two Java classes Android only has from version 7 on; AARE's legacy version runs on Android 6.

/** A set several threads can use at once: ConcurrentHashMap.newKeySet(). */
fun <T : Any> concurrentSet(): MutableSet<T> = Collections.newSetFromMap(ConcurrentHashMap<T, Boolean>())

/**
 * One value, or one failure, that a thread waits for ([get]) and another gives: CompletableFuture.
 * The first one given counts, later ones are ignored. [get] throws an ExecutionException around the
 * failure, or a TimeoutException.
 */
class Promise<T> : FutureTask<T>({ error("a promise is given its value, not run") }) {
    fun complete(value: T) = set(value)
    fun completeExceptionally(failure: Throwable) = setException(failure)
}
