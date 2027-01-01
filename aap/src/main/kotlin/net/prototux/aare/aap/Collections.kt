package net.prototux.aare.aap

import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** A set several threads can use at once. ConcurrentHashMap.newKeySet() is the same, but Android only has it from version 7. */
fun <T : Any> concurrentSet(): MutableSet<T> = Collections.newSetFromMap(ConcurrentHashMap<T, Boolean>())
