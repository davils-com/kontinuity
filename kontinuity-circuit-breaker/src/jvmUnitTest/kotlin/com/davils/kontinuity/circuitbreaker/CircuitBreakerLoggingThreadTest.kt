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
package com.davils.kontinuity.circuitbreaker

import com.davils.kontinuity.circuitbreaker.fixture.WINDOW
import com.davils.kontinuity.circuitbreaker.fixture.fail
import com.davils.kontinuity.circuitbreaker.fixture.smallBreaker
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private const val STATE_CHANGED: String = "The circuit breaker changed its state"
private const val TIMEOUT_SECONDS: Long = 10L

private fun <T> fromAnotherThread(read: () -> T): T =
    CompletableFuture.supplyAsync { read() }.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)

class CircuitBreakerLoggingThreadTest : FunSpec({
    coroutineTestScope = true

    test("a transition is written while another thread can read the state of the breaker") {
        val held = AtomicReference<CircuitBreaker?>(null)
        val seen = ConcurrentLinkedQueue<CircuitState>()
        val logger = RecordingLogger(
            onRecord = { record ->
                val isTransition = record.message == STATE_CHANGED
                if (isTransition) fromAnotherThread { held.get()?.state }?.let { state -> seen += state }
            },
        )
        val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
        val breaker = smallBreaker(environment)
        held.set(breaker)
        breaker.fail(WINDOW)
        breaker.transitionTo(CircuitState.ForcedOpen)
        seen.toList() shouldContainExactly listOf(CircuitState.Open, CircuitState.ForcedOpen)
        environment.loggingFailures shouldBe 0L
    }
})
