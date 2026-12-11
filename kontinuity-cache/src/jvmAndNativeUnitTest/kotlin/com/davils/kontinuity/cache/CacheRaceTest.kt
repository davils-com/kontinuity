/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kontinuity.cache

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.concurrent.atomics.AtomicIntArray
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.updateAt
import kotlin.time.Duration.Companion.seconds

private const val THREADS: Int = 8
private const val KEYS: Int = 400
private const val ROUNDS: Int = 3
private const val PAUSES: Int = 20
private const val SMALL: Int = 16
private const val CALLS_PER_THREAD: Int = 5_000
private const val WRITE_EVERY: Int = 7
private val TIMEOUT = 60.seconds

class CacheRaceTest : FunSpec({
    test("callers on many threads load every key exactly once") {
        val cache = cache<Int, Int>("race.loads") { maximumSize = KEYS }
        val loads = AtomicIntArray(KEYS)
        val loader: suspend (Int) -> Int = { key ->
            loads.updateAt(key) { count -> count + 1 }
            repeat(PAUSES) { yield() }
            key * 2
        }
        onThreads { thread ->
            repeat(ROUNDS * KEYS) { step ->
                val key = (step + thread * KEYS / THREADS) % KEYS
                cache.getOrLoad(key, loader) shouldBe key * 2
            }
        }
        List(KEYS) { key -> loads.loadAt(key) } shouldBe List(KEYS) { 1 }
        val snapshot = cache.snapshot()
        snapshot.loads shouldBe KEYS.toLong()
        snapshot.hits + snapshot.misses shouldBe (THREADS * ROUNDS * KEYS).toLong()
    }

    test("every lookup is counted once while writes, removals and evictions race") {
        val cache = cache<Int, Int>("race.accounting") { maximumSize = SMALL }
        onThreads { thread ->
            repeat(CALLS_PER_THREAD) { step ->
                val key = step * (thread + 1) % (SMALL * 2)
                if (step % WRITE_EVERY == 0) cache.put(key = key, value = step)
                if (step % WRITE_EVERY == 1) cache.remove(key)
                cache.getOrLoad(key) { loaded -> loaded }
            }
        }
        val snapshot = cache.snapshot()
        snapshot.hits + snapshot.misses shouldBe (THREADS * CALLS_PER_THREAD).toLong()
        (cache.size <= SMALL) shouldBe true
        cache.cleanUp() shouldBe 0
    }
})

private suspend fun onThreads(work: suspend (Int) -> Unit) = withContext(Dispatchers.Default) {
    val start = CompletableDeferred<Unit>()
    val workers = List(THREADS) { thread ->
        launch {
            start.await()
            work(thread)
        }
    }
    start.complete(Unit)
    withTimeout(TIMEOUT) { workers.joinAll() }
}
