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

package com.davils.kontinuity.adaptive

import com.davils.kore.core.concurrency.Criticality
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.time.Duration.Companion.microseconds

private const val THREADS: Int = 8
private const val ROUNDS: Int = 20_000
private const val LIMIT: Int = 16
private const val TIMEOUT_SECONDS: Long = 60L
private const val LATENCIES: Int = 100

class ConcurrencyLimiterRaceTest : FunSpec({
    test("threads racing for permits never exceed the share of a criticality and leave nothing in flight") {
        val limiter = concurrencyLimiter("race") {
            algorithm = gradient2Limit(initial = LIMIT, min = 2, max = LIMIT * 2)
            window = ConcurrencyLimiterConfig.MIN_WINDOW
            minWindowSamples = 1
        }
        val highest = AtomicInteger(0)
        val attempts = AtomicLong(0L)
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(THREADS)
        repeat(THREADS) { thread ->
            executor.execute {
                start.await()
                repeat(ROUNDS) { round ->
                    val criticality = Criticality.entries[(thread + round) % Criticality.entries.size]
                    attempts.incrementAndGet()
                    val permit = limiter.tryAcquire(criticality)
                    if (permit != null) {
                        highest.accumulateAndGet(limiter.inFlight, ::maxOf)
                        val endings = listOf(
                            { permit.succeeded((round % LATENCIES).microseconds) },
                            permit::dropped,
                            permit::ignored,
                        )
                        endings[round % endings.size]()
                    }
                }
            }
        }
        start.countDown()
        finished(executor) shouldBe true
        val ceiling = ceil(LIMIT * 2 * CriticalityShares.Default.criticalPlus).toInt()
        highest.get() shouldBeLessThanOrEqual ceiling
        limiter.inFlight shouldBe 0
        val snapshot = limiter.snapshot()
        snapshot.admitted + snapshot.rejected shouldBe attempts.get()
        snapshot.admitted shouldBe snapshot.succeeded + snapshot.dropped + snapshot.ignored
    }
})

private fun finished(executor: ExecutorService): Boolean {
    executor.shutdown()
    return executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS)
}
