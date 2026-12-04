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

import com.davils.kontinuity.adaptive.fixture.LIMITER
import com.davils.kontinuity.testing.SaturatingService
import com.davils.kontinuity.testing.ServiceSaturatedException
import com.davils.kontinuity.testing.testEnvironment
import com.davils.kore.core.failure.attempted
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.longs.shouldBeGreaterThan
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val CAPACITY: Int = 40
private const val QUEUE: Int = 4
private const val INITIAL: Int = 5
private val LATENCY: Duration = 50.milliseconds
private val ARRIVAL: Duration = 1.milliseconds
private val RUN: Duration = 30.seconds
private val SETTLED: Duration = 20.seconds
private val PROBE: Duration = 100.milliseconds
private val BAND: IntRange = CAPACITY * 3 / 4..CAPACITY * 5 / 4

class ConvergenceTest : FunSpec({
    coroutineTestScope = true

    test("Gradient2 converges to within a quarter of the capacity in 30 seconds") {
        val limits = limitsUnderLoad(gradient2Limit(initial = INITIAL), testCoroutineScheduler.timeSource)
        limits.forEach { limit -> limit shouldBeInRange BAND }
    }

    test("AIMD converges to within a quarter of the capacity in 30 seconds") {
        val limits = limitsUnderLoad(aimdLimit(initial = INITIAL), testCoroutineScheduler.timeSource)
        limits.forEach { limit -> limit shouldBeInRange BAND }
    }

    test("Vegas converges to within a quarter of the capacity in 30 seconds") {
        val limits = limitsUnderLoad(vegasLimit(initial = INITIAL), testCoroutineScheduler.timeSource)
        limits.forEach { limit -> limit shouldBeInRange BAND }
    }
})

private suspend fun limitsUnderLoad(algorithm: LimitAlgorithm, timeSource: TimeSource.WithComparableMarks): List<Int> =
    coroutineScope {
        val environment = testEnvironment(timeSource)
        val limiter = concurrencyLimiter(LIMITER, environment) {
            this.algorithm = algorithm
            drops { record<ServiceSaturatedException>() }
        }
        val service = SaturatingService(capacity = CAPACITY, baseLatency = LATENCY, queueCapacity = QUEUE)
        val start = timeSource.markNow()
        val limits = mutableListOf<Int>()
        val load = launch {
            while (start.elapsedNow() < RUN) {
                launch { attempted { limiter.execute { service.call() } } }
                delay(ARRIVAL)
            }
        }
        val probe = launch {
            while (start.elapsedNow() < RUN) {
                delay(PROBE)
                if (start.elapsedNow() >= SETTLED) limits += limiter.limit
            }
        }
        load.join()
        probe.join()
        limits.shouldNotBeEmpty()
        service.served shouldBeGreaterThan 0L
        limits
    }
