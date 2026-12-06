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
package com.davils.kontinuity.timelimiter

import com.davils.kontinuity.core.CallTimeoutException
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import com.davils.kontinuity.timelimiter.fixture.LIMITER
import com.davils.kontinuity.timelimiter.fixture.LONG
import com.davils.kontinuity.timelimiter.fixture.RESULT
import com.davils.kontinuity.timelimiter.fixture.hardLimiter
import com.davils.kontinuity.timelimiter.fixture.quick
import com.davils.kontinuity.timelimiter.fixture.quietly
import com.davils.kontinuity.timelimiter.fixture.slow
import com.davils.kontinuity.timelimiter.fixture.softLimiter
import com.davils.kontinuity.timelimiter.fixture.withScope
import com.davils.kore.kheck.LogLevel
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay

private const val REJECTED: String =
    "The time limiter refused a call because its detached calls are at their limit"
private const val DETACHED_FAILED: String =
    "A detached call of the time limiter failed after its caller stopped waiting"
private const val BROKEN: String = "broken call"
private const val CALLS: Int = 20
private const val REFUSALS: Int = 9
private const val DOUBLINGS: Int = 4
private const val OCCURRENCES: String = "kontinuity.occurrences"

class TimeLimiterLoggingTest : FunSpec({
    coroutineTestScope = true

    test("calls in time and calls that time out write nothing") {
        val logger = RecordingLogger()
        val limiter = hardLimiter(
            testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } },
        )
        repeat(CALLS) {
            limiter.quick() shouldBe RESULT
            shouldThrow<CallTimeoutException> { limiter.slow() }
        }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }

    test("refusals at the limit of detached calls are logged at their occurrences that are a power of two") {
        withScope { scope ->
            val logger = RecordingLogger()
            val environment = testEnvironment(testCoroutineScheduler.timeSource, scope) {
                logging { this.logger = logger }
            }
            val limiter = softLimiter(environment, isCancellingOnTimeout = false, maxDetached = 1)
            quietly { limiter.slow() }
            repeat(REFUSALS) { shouldThrow<DetachedLimitExceededException> { limiter.quick() } }
            val records = logger.of(REJECTED)
            val occurrences = records.map { record -> record.number(OCCURRENCES) }
            occurrences shouldContainExactly List(DOUBLINGS) { exponent -> 1L shl exponent }
            val record = records.first()
            record.level shouldBe LogLevel.Warn
            record.logger shouldBe "kontinuity.time_limiter"
            record.text("kontinuity.instance") shouldBe LIMITER
            record.number("kontinuity.time_limiter.max_detached") shouldBe 1L
        }
    }

    test("a detached call that fails after its caller stopped waiting is logged by its type") {
        withScope { scope ->
            val logger = RecordingLogger()
            val environment = testEnvironment(testCoroutineScheduler.timeSource, scope) {
                logging { this.logger = logger }
            }
            val limiter = softLimiter(environment, isCancellingOnTimeout = false)
            shouldThrow<CallTimeoutException> {
                limiter.execute {
                    delay(LONG)
                    error(BROKEN)
                }
            }
            delay(LONG)
            val record = logger.single(DETACHED_FAILED)
            record.level shouldBe LogLevel.Warn
            record.text("error.type") shouldBe "IllegalStateException"
            record.number(OCCURRENCES) shouldBe 1L
        }
    }

    test("time limiters made per call under one name continue one count of refusals") {
        withScope { scope ->
            val logger = RecordingLogger()
            val environment = testEnvironment(testCoroutineScheduler.timeSource, scope) {
                logging { this.logger = logger }
            }
            repeat(REFUSALS) {
                val limiter = softLimiter(environment, isCancellingOnTimeout = false, maxDetached = 1)
                quietly { limiter.slow() }
                shouldThrow<DetachedLimitExceededException> { limiter.quick() }
            }
            val occurrences = logger.of(REJECTED).map { record -> record.number(OCCURRENCES) }
            occurrences shouldContainExactly List(DOUBLINGS) { exponent -> 1L shl exponent }
        }
    }
})
