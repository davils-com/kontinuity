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

package com.davils.kontinuity.testing

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val CAPACITY: Int = 2
private const val QUEUE: Int = 1
private val LATENCY: Duration = 100.milliseconds

class SaturatingServiceTest : FunSpec({
    coroutineTestScope = true

    test("calls within the capacity take the base latency and later ones queue") {
        val service = SaturatingService(capacity = CAPACITY, baseLatency = LATENCY, queueCapacity = QUEUE)
        val start = testCoroutineScheduler.timeSource.markNow()
        val ends = mutableListOf<Duration>()
        repeat(CAPACITY + QUEUE) {
            launch {
                service.call()
                ends += start.elapsedNow()
            }
        }
        testCoroutineScheduler.runCurrent()
        service.occupied shouldBe CAPACITY + QUEUE
        shouldThrow<ServiceSaturatedException> { service.call() }.message shouldBe
            "The saturating service shed a call"
        testCoroutineScheduler.advanceUntilIdle()
        ends shouldBe listOf(LATENCY, LATENCY, LATENCY * 2)
        service.served shouldBe (CAPACITY + QUEUE).toLong()
        service.shed shouldBe 1L
        service.occupied shouldBe 0
    }

    test("a cancelled call frees its place") {
        val service = SaturatingService(capacity = 1, baseLatency = LATENCY)
        val call = launch { service.call() }
        testCoroutineScheduler.runCurrent()
        call.cancel()
        testCoroutineScheduler.runCurrent()
        service.occupied shouldBe 0
        service.served shouldBe 0L
    }

    test("the bounds are checked when the service is created") {
        SaturatingService(capacity = SaturatingService.HARD_CAPACITY, baseLatency = SaturatingService.HARD_LATENCY)
            .toString() shouldBe "SaturatingService(capacity=100000, baseLatency=1h, queueCapacity=0)"
        SaturatingService(capacity = 1, baseLatency = Duration.ZERO, queueCapacity = SaturatingService.HARD_CAPACITY)
            .queueCapacity shouldBe SaturatingService.HARD_CAPACITY
        shouldThrow<IllegalArgumentException> { SaturatingService(capacity = 0, baseLatency = LATENCY) }
        shouldThrow<IllegalArgumentException> {
            SaturatingService(capacity = SaturatingService.HARD_CAPACITY + 1, baseLatency = LATENCY)
        }
        shouldThrow<IllegalArgumentException> {
            SaturatingService(capacity = 1, baseLatency = LATENCY, queueCapacity = -1)
        }
        shouldThrow<IllegalArgumentException> {
            SaturatingService(capacity = 1, baseLatency = LATENCY, queueCapacity = SaturatingService.HARD_CAPACITY + 1)
        }
        shouldThrow<IllegalArgumentException> { SaturatingService(capacity = 1, baseLatency = -LATENCY) }
        shouldThrow<IllegalArgumentException> {
            SaturatingService(capacity = 1, baseLatency = SaturatingService.HARD_LATENCY + LATENCY)
        }
    }
})
