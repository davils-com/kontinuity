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

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.circuitbreaker.fixture.BREAKER
import com.davils.kontinuity.circuitbreaker.fixture.WAIT
import com.davils.kontinuity.circuitbreaker.fixture.WINDOW
import com.davils.kontinuity.circuitbreaker.fixture.fail
import com.davils.kontinuity.circuitbreaker.fixture.smallBreaker
import com.davils.kontinuity.circuitbreaker.fixture.succeed
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import com.davils.kore.kheck.LogLevel
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.TestScope
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private const val STATE_CHANGED: String = "The circuit breaker changed its state"
private const val RESET: String = "The circuit breaker was reset"
private const val FAILURE_RATE: String = "The failure rate of the circuit breaker reached its threshold"
private const val SLOW_CALL_RATE: String = "The slow call rate of the circuit breaker reached its threshold"
private const val ENTROPY_FAILED: String = "The entropy failed and secure randomness took its place"
private const val OPENING_FAILED: String = "An opening result filter failed and the result did not open the breaker"
private const val OPENING_FAILURES_FAILED: String =
    "An opening failure filter failed and the failure opened the breaker"
private const val FILTER_FAILED: String = "A failure filter failed and the failure counted as recorded"
private const val FROM: String = "kontinuity.circuit_breaker.from"
private const val TO: String = "kontinuity.circuit_breaker.to"
private const val RATE_KEY: String = "kontinuity.circuit_breaker.failure_rate"
private const val SLOW_KEY: String = "kontinuity.circuit_breaker.slow_call_rate"
private const val ALL: Double = 100.0
private const val CLOSED: String = "Closed"
private const val NONE: Double = 0.0
private const val CALLS: Int = 50
private const val CROSSINGS: Int = 9
private const val DOUBLINGS: Int = 4
private const val BROKEN: String = "broken"
private const val CALLBACK: String = "kontinuity.callback"
private const val GENERATION: String = "kontinuity.generation"
private val GENERATIONS: List<Long> = listOf(1L, 2L, 3L, 5L)

private fun TestScope.loggedEnvironment(logger: RecordingLogger, entropy: Entropy? = null): Environment =
    testEnvironment(testCoroutineScheduler.timeSource) {
        entropy?.let { chosen -> this.entropy = chosen }
        logging { this.logger = logger }
    }

class CircuitBreakerLoggingTest : FunSpec({
    coroutineTestScope = true

    test("calls that only succeed or fail below the threshold write nothing") {
        val logger = RecordingLogger()
        val breaker = smallBreaker(loggedEnvironment(logger))
        repeat(CALLS) {
            breaker.succeed()
            breaker.tryAcquirePermission()?.release()
        }
        breaker.fail()
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }

    test("every transition is logged with its states and rates, opening as a warning") {
        val logger = RecordingLogger()
        val breaker = smallBreaker(loggedEnvironment(logger))
        breaker.fail(WINDOW)
        delay(WAIT)
        breaker.succeed(2)
        breaker.reset()
        breaker.transitionTo(CircuitState.ForcedOpen)
        logger.messages shouldContainExactly listOf(
            FAILURE_RATE,
            STATE_CHANGED,
            STATE_CHANGED,
            STATE_CHANGED,
            RESET,
            STATE_CHANGED,
        )
        val records = logger.records
        records.map { record -> record.level } shouldContainExactly listOf(
            LogLevel.Warn,
            LogLevel.Warn,
            LogLevel.Info,
            LogLevel.Info,
            LogLevel.Info,
            LogLevel.Warn,
        )
        val (exceeded, opened, halfOpened) = records
        exceeded.decimal(RATE_KEY) shouldBe ALL
        val closed = records.first { record -> record.text(TO) == CLOSED }
        opened.logger shouldBe "kontinuity.circuit_breaker"
        opened.text("kontinuity.instance") shouldBe BREAKER
        opened.text(FROM) shouldBe CLOSED
        opened.text(TO) shouldBe "Open"
        opened.decimal(RATE_KEY) shouldBe ALL
        opened.decimal(SLOW_KEY) shouldBe NONE
        halfOpened.text(TO) shouldBe "HalfOpen"
        closed.text(TO) shouldBe CLOSED
        closed.decimal(RATE_KEY) shouldBe NONE
        records.last().text(TO) shouldBe "ForcedOpen"
        val generations = logger.of(STATE_CHANGED).map { record -> record.number(GENERATION) }
        generations shouldContainExactly GENERATIONS
    }

    test("a slow call rate over its threshold is logged as a warning") {
        val logger = RecordingLogger()
        val breaker = smallBreaker(loggedEnvironment(logger)) {
            slowCallDurationThreshold = 1.seconds
            slowCallRateThreshold = ALL / 2
        }
        repeat(WINDOW) { breaker.execute { delay(2.seconds) } }
        val slow = logger.single(SLOW_CALL_RATE)
        slow.level shouldBe LogLevel.Warn
        slow.decimal(SLOW_KEY) shouldBe ALL
        val changed = logger.single(STATE_CHANGED)
        changed.decimal(SLOW_KEY) shouldBe ALL
    }

    test("a failing entropy of the wait is logged once, after the breaker released its lock") {
        val logger = RecordingLogger()
        val failing = Entropy { throw CancellationException(BROKEN) }
        val breaker = smallBreaker(loggedEnvironment(logger, failing)) {
            waitInOpenState = fixed(WAIT).jittered(Jitter.Full)
        }
        breaker.fail(WINDOW)
        breaker.transitionTo(CircuitState.Closed)
        breaker.transitionTo(CircuitState.Open)
        breaker.state shouldBe CircuitState.Open
        logger.single(ENTROPY_FAILED).text("error.type") shouldBe "IllegalStateException"
    }

    test("failing filters are logged once each and the calls keep their outcomes") {
        val logger = RecordingLogger()
        val breaker = smallBreaker(loggedEnvironment(logger)) {
            openOnResults { failIf<Int> { _ -> error(BROKEN) } }
            failures { recordIf { _ -> error(BROKEN) } }
        }
        repeat(2) { breaker.execute { 1 } shouldBe 1 }
        breaker.fail(2)
        logger.single(OPENING_FAILED).level shouldBe LogLevel.Warn
        logger.single(FILTER_FAILED).text(CALLBACK) shouldBe "FailureFilter"
        breaker.snapshot().totals.successful shouldBe 2L
        breaker.snapshot().totals.failed shouldBe 2L
    }

    test("a logger that resets the breaker from inside a record does not recurse") {
        val breakers = ArrayDeque<CircuitBreaker>()
        val logger = RecordingLogger(onRecord = { _ -> breakers.first().reset() })
        val environment = loggedEnvironment(logger)
        breakers.addLast(smallBreaker(environment))
        breakers.first().reset()
        logger.messages shouldContainExactly listOf(RESET)
        environment.loggingSkipped shouldBe 1L
        environment.loggingFailures shouldBe 0L
        breakers.first().state shouldBe CircuitState.Closed
    }

    test("a failing opening failure filter and a failing failure filter are logged apart") {
        val logger = RecordingLogger()
        val breaker = smallBreaker(loggedEnvironment(logger)) {
            openOnFailures { recordIf { _ -> error(BROKEN) } }
            failures { recordIf { _ -> error(BROKEN) } }
        }
        breaker.fail(2)
        logger.single(OPENING_FAILURES_FAILED).text(CALLBACK) shouldBe "OpeningFailures"
        logger.single(FILTER_FAILED).text(CALLBACK) shouldBe "FailureFilter"
    }

    test("rates that cross their thresholds again and again are logged at the crossings that are a power of two") {
        val logger = RecordingLogger()
        val breaker = smallBreaker(loggedEnvironment(logger))
        breaker.transitionTo(CircuitState.MetricsOnly)
        repeat(CROSSINGS) {
            breaker.fail(WINDOW)
            breaker.succeed(WINDOW)
        }
        val occurrences = logger.of(FAILURE_RATE).map { record -> record.number("kontinuity.occurrences") }
        occurrences shouldContainExactly List(DOUBLINGS) { exponent -> 1L shl exponent }
        breaker.state shouldBe CircuitState.MetricsOnly
    }
})
