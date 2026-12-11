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

package com.davils.kontinuity.bulkhead

import com.davils.kollect.core.meterRegistry
import com.davils.kontinuity.core.environment
import com.davils.kore.core.failure.attempted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.minusAssign
import kotlin.concurrent.atomics.update
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val THREADS: Int = 8
private const val CALLS_PER_THREAD: Int = 500
private const val LIMIT: Int = 3
private const val COROUTINES: Int = 2_000
private const val CANCELLED_EVERY: Int = 3
private val WAIT = 20.milliseconds
private val PATIENCE = 2.milliseconds
private val TIMEOUT = 60.seconds

class BulkheadRaceTest : FunSpec({
    test("real threads never run more calls at once than the bulkhead permits") {
        val registry = meterRegistry()
        val bulkhead = bulkhead("race.threads", environment { meters(registry) }) {
            maxConcurrentCalls = LIMIT
            maxWaitDuration = WAIT
            maxWaitingCalls = THREADS
        }
        val running = AtomicInt(0)
        val highest = AtomicInt(0)
        onThreads {
            repeat(CALLS_PER_THREAD) {
                attempted {
                    bulkhead.execute {
                        highest.raiseTo(running.incrementAndFetch())
                        yield()
                        running -= 1
                    }
                }
            }
        }
        highest.load() shouldBeLessThanOrEqual LIMIT
        val snapshot = bulkhead.snapshot()
        snapshot.permitted + snapshot.rejected + snapshot.cancelled shouldBe (THREADS * CALLS_PER_THREAD).toLong()
        snapshot.permitted shouldBe snapshot.finished
        snapshot.availableConcurrentCalls shouldBe LIMIT
        snapshot.waitingCalls shouldBe 0
    }

    test("coroutines on many threads lose no permit under timeouts and cancellations") {
        val bulkhead = bulkhead("race.coroutines", environment { meters(meterRegistry()) }) {
            maxConcurrentCalls = LIMIT
            maxWaitDuration = WAIT
            maxWaitingCalls = COROUTINES
        }
        val running = AtomicInt(0)
        val highest = AtomicInt(0)
        withContext(Dispatchers.Default) { race(bulkhead, running, highest) }
        highest.load() shouldBeLessThanOrEqual LIMIT
        val snapshot = bulkhead.snapshot()
        snapshot.permitted + snapshot.rejected + snapshot.cancelled shouldBe COROUTINES.toLong()
        snapshot.permitted shouldBe snapshot.finished
        snapshot.availableConcurrentCalls shouldBe LIMIT
        snapshot.waitingCalls shouldBe 0
    }

    test("a permit released by many threads at once is given back once") {
        val bulkhead = bulkhead("race.release") { maxConcurrentCalls = 2 }
        val permit = bulkhead.tryAcquirePermission() ?: error("a permit was free")
        onThreads { permit.release() }
        bulkhead.snapshot().finished shouldBe 1L
        bulkhead.snapshot().availableConcurrentCalls shouldBe 2
    }
})

private suspend fun race(bulkhead: Bulkhead, running: AtomicInt, highest: AtomicInt) {
    coroutineScope {
        repeat(COROUTINES) { index ->
            launch {
                withTimeoutOrNull(PATIENCE * (index % CANCELLED_EVERY + 1)) {
                    attempted { bulkhead.execute { holdCounted(running, highest) } }
                }
            }
        }
    }
}

private suspend fun holdCounted(running: AtomicInt, highest: AtomicInt) {
    highest.raiseTo(running.incrementAndFetch())
    try {
        delay(1.milliseconds)
    } finally {
        running -= 1
    }
}

private fun AtomicInt.raiseTo(value: Int) {
    update { current -> current.coerceAtLeast(value) }
}

private suspend fun onThreads(work: suspend () -> Unit) = withContext(Dispatchers.Default) {
    val start = CompletableDeferred<Unit>()
    val workers = List(THREADS) {
        launch {
            start.await()
            work()
        }
    }
    start.complete(Unit)
    withTimeout(TIMEOUT) { workers.joinAll() }
}
