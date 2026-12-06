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

package com.davils.kontinuity.retry

import com.davils.kontinuity.retry.fixture.ANSWER
import com.davils.kontinuity.retry.fixture.BROKEN
import com.davils.kontinuity.retry.fixture.broken
import com.davils.kontinuity.retry.fixture.quickRetry
import com.davils.kontinuity.retry.fixture.virtualEnvironment
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.recordEvents
import com.davils.kore.kheck.LogLevel
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val ATTEMPTS: Int = 5
private const val TRIED: Int = 3
private const val FAILING: Int = -1
private const val RESERVE: Long = 2L
private const val REMAINING_FAILED: String =
    "A supplier of the remaining time failed and the retry went on as if no time were known"
private val DEADLINE: Duration = 2500.milliseconds

class RetryRemainingTest : FunSpec({
    coroutineTestScope = true

    test("a retry whose wait reaches past the remaining time is not made") {
        val timeSource = testCoroutineScheduler.timeSource
        val deadline = timeSource.markNow() + DEADLINE
        val retry = quickRetry(virtualEnvironment()) {
            maxAttempts = ATTEMPTS
            remaining = { -deadline.elapsedNow() }
        }
        val log = recordEvents(retry.events)
        var calls = 0
        shouldThrow<IllegalStateException> {
            retry.execute {
                calls += 1
                broken()
            }
        }.message shouldBe BROKEN
        testCoroutineScheduler.runCurrent()
        log.stop()
        calls shouldBe TRIED
        log.events.map(RetryEvent::toString) shouldContainExactly listOf(
            "Retrying(payments, attempt=2, 1s, IllegalStateException)",
            "Retrying(payments, attempt=3, 1s, IllegalStateException)",
            "Abandoned(payments, attempt=4, 1s)",
            "Exhausted(payments, attempts=3, IllegalStateException)",
        )
        val snapshot = retry.snapshot()
        snapshot.failedWithRetry shouldBe 1L
        snapshot.retries shouldBe 2L
        snapshot.calls shouldBe 1L
    }

    test("a failing result whose retry would outlive the remaining time is returned") {
        val retry = quickRetry(virtualEnvironment()) {
            maxAttempts = ATTEMPTS
            remaining = { 1.seconds }
            results { failIf<Int> { value -> value == FAILING } }
        }
        retry.execute { FAILING } shouldBe FAILING
        retry.snapshot().failedWithoutRetry shouldBe 1L
    }

    test("a failing result is still thrown when the attempts run out with the remaining time known") {
        val retry = quickRetry(virtualEnvironment()) {
            maxAttempts = 2
            remaining = { 1.seconds }
            isFailingAfterMaxAttempts = true
            results { failIf<Int> { value -> value == FAILING } }
        }
        retry.execute { FAILING } shouldBe FAILING
        val longer = quickRetry(virtualEnvironment()) {
            maxAttempts = 2
            remaining = { 1.seconds + 1.milliseconds }
            isFailingAfterMaxAttempts = true
            results { failIf<Int> { value -> value == FAILING } }
        }
        shouldThrow<RetriesExhaustedException> { longer.execute { FAILING } }
    }

    test("a supplier that knows no time lets the retry go on") {
        val retry = quickRetry(virtualEnvironment()) {
            maxAttempts = TRIED
            remaining = { null }
        }
        var calls = 0
        shouldThrow<IllegalStateException> {
            retry.execute {
                calls += 1
                broken()
            }
        }
        calls shouldBe TRIED
    }

    test("a supplier is asked only for an attempt the retry would repeat") {
        var asked = 0
        val retry = quickRetry(virtualEnvironment()) {
            maxAttempts = 2
            remaining = {
                asked += 1
                1.seconds * ATTEMPTS
            }
        }
        retry.execute { ANSWER } shouldBe ANSWER
        shouldThrow<IllegalStateException> { retry.execute { broken() } }
        asked shouldBe 1
    }

    test("an abandoned retry spends nothing of the budget") {
        val budget = retryBudget(virtualEnvironment()) {
            ratio = 0.0
            minRetriesPerSecond = 1.0
            window = 2.seconds
        }
        val retry = quickRetry(virtualEnvironment()) {
            this.budget = budget
            remaining = { Duration.ZERO }
        }
        shouldThrow<IllegalStateException> { retry.execute { broken() } }
        budget.balance shouldBe RESERVE
    }

    test("a failing supplier is contained, logged once and counts as no answer") {
        val logger = RecordingLogger()
        val retry = quickRetry(virtualEnvironment { logging { this.logger = logger } }) {
            maxAttempts = TRIED
            remaining = { error(BROKEN) }
        }
        var calls = 0
        repeat(2) {
            shouldThrow<IllegalStateException> {
                retry.execute {
                    calls += 1
                    broken()
                }
            }
        }
        calls shouldBe TRIED * 2
        val record = logger.single(REMAINING_FAILED)
        record.level shouldBe LogLevel.Warn
        record.text("kontinuity.callback") shouldBe "Remaining"
    }

    test("the cancellation of the caller while the supplier runs is the caller's") {
        val retry = quickRetry(virtualEnvironment()) {
            remaining = { awaitCancellation() }
        }
        val caller = launch { retry.execute { broken() } }
        testCoroutineScheduler.runCurrent()
        caller.cancel()
        testCoroutineScheduler.runCurrent()
        retry.snapshot().cancelled shouldBe 1L
    }

    test("a configuration keeps the supplier of its base") {
        val supplier: suspend () -> Duration? = { null }
        val base = retryConfig { remaining = supplier }
        retryConfig(base) { maxAttempts = 2 }.remaining shouldBe supplier
        RetryConfig.Default.remaining shouldBe null
    }
})
