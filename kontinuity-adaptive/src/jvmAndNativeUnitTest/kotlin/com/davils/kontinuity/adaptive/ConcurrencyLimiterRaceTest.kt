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

package com.davils.kontinuity.adaptive

import com.davils.kore.core.concurrency.Criticality
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.concurrent.atomics.update
import kotlin.math.ceil
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.seconds

private const val THREADS: Int = 8
private const val ROUNDS: Int = 20_000
private const val LIMIT: Int = 16
private const val LATENCIES: Int = 100
private val TIMEOUT = 60.seconds

class ConcurrencyLimiterRaceTest : FunSpec({
    test("threads racing for permits never exceed the share of a criticality and leave nothing in flight") {
        val limiter = concurrencyLimiter("race") {
            algorithm = gradient2Limit(initial = LIMIT, min = 2, max = LIMIT * 2)
            window = ConcurrencyLimiterConfig.MIN_WINDOW
            minWindowSamples = 1
        }
        val highest = AtomicInt(0)
        val attempts = AtomicLong(0L)
        onThreads { thread ->
            repeat(ROUNDS) { round ->
                val criticality = Criticality.entries[(thread + round) % Criticality.entries.size]
                attempts += 1L
                val permit = limiter.tryAcquire(criticality)
                if (permit != null) {
                    val inFlight = limiter.inFlight
                    highest.update { current -> current.coerceAtLeast(inFlight) }
                    val endings = listOf(
                        { permit.succeeded((round % LATENCIES).microseconds) },
                        permit::dropped,
                        permit::ignored,
                    )
                    endings[round % endings.size]()
                }
            }
        }
        val ceiling = ceil(LIMIT * 2 * CriticalityShares.Default.criticalPlus).toInt()
        highest.load() shouldBeLessThanOrEqual ceiling
        limiter.inFlight shouldBe 0
        val snapshot = limiter.snapshot()
        snapshot.admitted + snapshot.rejected shouldBe attempts.load()
        snapshot.admitted shouldBe snapshot.succeeded + snapshot.dropped + snapshot.ignored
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
