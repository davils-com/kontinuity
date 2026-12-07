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

import com.davils.konfetti.testing.SeededEntropy
import com.davils.kontinuity.adaptive.fixture.LIMITER
import com.davils.kontinuity.adaptive.fixture.virtualEnvironment
import com.davils.kontinuity.testing.ServiceSaturatedException
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.core.failure.attempted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.time.Duration.Companion.milliseconds

private const val COROUTINES: Int = 10_000
private const val SEED: Long = 7L
private const val SPREAD_MILLIS: Int = 2_000
private const val HOLD_MILLIS: Int = 50
private const val CANCEL_ONE_IN: Int = 3
private const val DROP_ONE_IN: Int = 5

private suspend fun attemptsOfRandomCallers(limiter: ConcurrencyLimiter): Long = coroutineScope {
    val random = SeededEntropy(SEED)
    var attempts = 0L
    var lowest = Int.MAX_VALUE
    val callers = List(COROUTINES) { _ ->
        val criticality = Criticality.entries[random.nextInt(Criticality.entries.size)]
        val start = random.nextInt(SPREAD_MILLIS).milliseconds
        val hold = random.nextInt(HOLD_MILLIS).milliseconds
        val isDropped = random.nextInt(DROP_ONE_IN) == 0
        val caller = launch {
            delay(start)
            attempts += 1L
            attempted {
                limiter.execute(criticality) {
                    val threshold = ceil(limiter.limit * limiter.config.shares.shareOf(criticality)).toInt()
                    limiter.inFlight shouldBeLessThanOrEqual threshold
                    lowest = minOf(a = lowest, b = limiter.inFlight)
                    delay(hold)
                    if (isDropped) throw ServiceSaturatedException()
                }
            }
            lowest = minOf(a = lowest, b = limiter.inFlight)
        }
        val isCancelled = random.nextInt(CANCEL_ONE_IN) == 0
        if (isCancelled) {
            val after = random.nextInt(SPREAD_MILLIS + HOLD_MILLIS).milliseconds
            launch {
                delay(after)
                caller.cancel()
            }
        }
        caller
    }
    callers.joinAll()
    lowest shouldBeGreaterThanOrEqual 0
    attempts
}

class AdmissionPropertyTest : FunSpec({
    coroutineTestScope = true

    test("10,000 coroutines with random cancellation keep the calls in flight within the shares") {
        val limiter = concurrencyLimiter(LIMITER, virtualEnvironment()) {
            algorithm = gradient2Limit(initial = 10, min = 2, max = 40)
            window = 10.milliseconds
            minWindowSamples = 1
            drops { record<ServiceSaturatedException>() }
        }
        val attempts = attemptsOfRandomCallers(limiter)
        limiter.inFlight shouldBe 0
        val snapshot = limiter.snapshot()
        snapshot.admitted + snapshot.rejected shouldBe attempts
        snapshot.admitted shouldBe snapshot.succeeded + snapshot.dropped + snapshot.ignored
        snapshot.rejected shouldBeGreaterThan 0L
        snapshot.ignored shouldBeGreaterThan 0L
    }
})
