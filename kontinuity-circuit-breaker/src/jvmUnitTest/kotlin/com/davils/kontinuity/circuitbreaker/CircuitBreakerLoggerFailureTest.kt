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

import com.davils.kontinuity.circuitbreaker.fixture.WAIT
import com.davils.kontinuity.circuitbreaker.fixture.WINDOW
import com.davils.kontinuity.circuitbreaker.fixture.fail
import com.davils.kontinuity.circuitbreaker.fixture.smallBreaker
import com.davils.kontinuity.testing.LoggedRecord
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

private const val HALF_OPEN: String = "HalfOpen"
private const val TO: String = "kontinuity.circuit_breaker.to"
private const val FILTER_FAILED: String = "A failure filter failed and the failure counted as recorded"
private const val BROKEN: String = "broken"
private const val TRIALS: Int = 2

private val platformFailures: List<() -> Throwable> = listOf(
    { InterruptedException(BROKEN) },
    { StackOverflowError(BROKEN) },
)

@OptIn(ExperimentalAtomicApi::class)
private fun failingOnce(failure: () -> Throwable, isFailing: (LoggedRecord) -> Boolean): RecordingLogger {
    val thrown = AtomicInt(0)
    return RecordingLogger(
        onRecord = { record ->
            val isFirst = isFailing(record) && thrown.incrementAndFetch() == 1
            if (isFirst) throw failure()
        },
    )
}

private inline fun <reified T : Throwable> platformFailure(block: () -> Unit) {
    shouldThrow<T> { block() }
    Thread.interrupted()
}

class CircuitBreakerLoggerFailureTest : FunSpec({
    coroutineTestScope = true

    test("a logger that fails on the half-open record gives the admitted trial back") {
        platformFailures.forEach { failure ->
            val logger = failingOnce(failure) { record -> record.text(TO) == HALF_OPEN }
            val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
            val breaker = smallBreaker(environment)
            breaker.fail(WINDOW)
            delay(WAIT)
            platformFailure<Throwable> { breaker.tryAcquirePermission() }
            breaker.state shouldBe CircuitState.HalfOpen
            val trials = List(TRIALS) { breaker.tryAcquirePermission().shouldNotBeNull() }
            trials.forEach { permit -> permit.onSuccess() }
            breaker.state shouldBe CircuitState.Closed
        }
    }

    test("a logger that fails on a callback record settles the permit before the failure passes") {
        platformFailures.forEach { failure ->
            val logger = failingOnce(failure) { record -> record.message == FILTER_FAILED }
            val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
            val breaker = smallBreaker(environment) { failures { ignoreIf { _ -> error(BROKEN) } } }
            val permit = breaker.tryAcquirePermission().shouldNotBeNull()
            platformFailure<Throwable> { permit.onFailure(IllegalArgumentException(BROKEN)) }
            permit.isSettled shouldBe true
            breaker.snapshot().totals.released shouldBe 1L
        }
    }

    test("a result filter whose log fails settles the permit, too") {
        val logger = failingOnce({ StackOverflowError(BROKEN) }) { record -> record.message.startsWith("An opening") }
        val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
        val breaker = smallBreaker(environment) { openOnResults { failIf<String> { _ -> error(BROKEN) } } }
        val permit = breaker.tryAcquirePermission().shouldNotBeNull()
        platformFailure<StackOverflowError> { permit.onResult(BROKEN) }
        permit.isSettled shouldBe true
        breaker.snapshot().totals.released shouldBe 1L
    }

    test("a completion stage whose start fails fatally releases its permit") {
        val breaker = smallBreaker(testEnvironment(testCoroutineScheduler.timeSource)) {
            permittedCallsInHalfOpenState = 1
        }
        shouldThrow<StackOverflowError> {
            breaker.executeCompletionStage<Int> { throw StackOverflowError(BROKEN) }
        }
        breaker.snapshot().totals.released shouldBe 1L
        breaker.executeCompletionStage { CompletableFuture.completedFuture(1) }.await() shouldBe 1
    }
})
