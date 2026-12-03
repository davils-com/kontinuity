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

package com.davils.kontinuity.ratelimiter

import com.davils.kheck.api.LogLevel
import com.davils.kontinuity.ratelimiter.fixture.LIMIT
import com.davils.kontinuity.ratelimiter.fixture.LIMITER
import com.davils.kontinuity.ratelimiter.fixture.PERIOD
import com.davils.kontinuity.ratelimiter.fixture.quietly
import com.davils.kontinuity.ratelimiter.fixture.smallLimiter
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val LIMIT_CHANGED: String = "The limits of the rate limiter changed"
private const val KEYS_FULL: String = "The keyed rate limiter is full of keys in use and refuses new keys"
private const val FILTER_FAILED: String = "A drain filter failed and the failure drained the rate limiter"
private const val CALLS: Int = 20
private const val KEYED: String = "tenants"
private const val NEW_LIMIT: Int = 5

class RateLimiterLoggingTest : FunSpec({
    coroutineTestScope = true

    test("acquired and refused permits write nothing") {
        val logger = RecordingLogger()
        val limiter = smallLimiter(
            testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } },
        )
        repeat(CALLS) {
            limiter.tryAcquire()
            quietly { limiter.execute { } }
        }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }

    test("a change of the limits is logged with the new limits") {
        val logger = RecordingLogger()
        val limiter = smallLimiter(
            testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } },
        )
        limiter.changeLimitForPeriod(NEW_LIMIT)
        limiter.changeTimeout(Duration.ZERO)
        val changes = logger.of(LIMIT_CHANGED)
        changes.size shouldBe 2
        changes.forEach { record ->
            record.level shouldBe LogLevel.Info
            record.logger shouldBe "kontinuity.rate_limiter"
            record.text("kontinuity.instance") shouldBe LIMITER
            record.number("kontinuity.rate_limiter.limit_for_period") shouldBe NEW_LIMIT.toLong()
        }
        changes.last().duration("kontinuity.rate_limiter.timeout") shouldBe Duration.ZERO
    }

    test("a failing drain filter is logged once") {
        val logger = RecordingLogger()
        val limiter = smallLimiter(
            testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } },
        ) {
            drainOnFailures { recordIf { _ -> error("broken filter") } }
        }
        repeat(2) { quietly { limiter.execute { error("broken call") } } }
        logger.single(FILTER_FAILED).level shouldBe LogLevel.Warn
        logger.single(FILTER_FAILED).text("kontinuity.callback") shouldBe "DrainFailures"
    }

    test("a keyed limiter full of keys logs its refusal of new keys once") {
        val logger = RecordingLogger()
        val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
        val limiter = keyedRateLimiter<String>(
            name = KEYED,
            maxKeys = 1,
            idleTimeout = PERIOD,
            environment = environment,
        ) {
            limitForPeriod = LIMIT
            limitRefreshPeriod = PERIOD
            timeout = 1.seconds
        }
        limiter.tryAcquire("alice") shouldBe true
        repeat(2) { limiter.tryAcquire("bob") shouldBe false }
        shouldThrow<RequestNotPermittedException> { limiter.execute("carol") { } }
        val full = logger.single(KEYS_FULL)
        full.level shouldBe LogLevel.Warn
        full.text("kontinuity.instance") shouldBe KEYED
        full.number("kontinuity.rate_limiter.max_keys") shouldBe 1L
    }
})
