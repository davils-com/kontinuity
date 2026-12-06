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

import com.davils.kontinuity.ratelimiter.fixture.LIMIT
import com.davils.kontinuity.ratelimiter.fixture.LIMITER
import com.davils.kontinuity.ratelimiter.fixture.PERIOD
import com.davils.kontinuity.ratelimiter.fixture.quietly
import com.davils.kontinuity.ratelimiter.fixture.smallLimiter
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import com.davils.kore.kheck.LogLevel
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
private const val INSTANCE_FIELD: String = "kontinuity.instance"
private const val CALLBACK_FIELD: String = "kontinuity.callback"
private const val DRAIN_FAILURES: String = "DrainFailures"
private const val BROKEN_FILTER: String = "broken filter"
private const val BROKEN_CALL: String = "broken call"
private val KEYS: List<String> = listOf("alice", "bob", "carol")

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
            record.text(INSTANCE_FIELD) shouldBe LIMITER
            record.number("kontinuity.rate_limiter.limit_for_period") shouldBe NEW_LIMIT.toLong()
        }
        changes.last().duration("kontinuity.rate_limiter.timeout") shouldBe Duration.ZERO
    }

    test("a failing drain filter is logged once") {
        val logger = RecordingLogger()
        val limiter = smallLimiter(
            testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } },
        ) {
            drainOnFailures { recordIf { _ -> error(BROKEN_FILTER) } }
        }
        repeat(2) { quietly { limiter.execute { error(BROKEN_CALL) } } }
        logger.single(FILTER_FAILED).level shouldBe LogLevel.Warn
        logger.single(FILTER_FAILED).text(CALLBACK_FIELD) shouldBe DRAIN_FAILURES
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
        full.text(INSTANCE_FIELD) shouldBe KEYED
        full.number("kontinuity.rate_limiter.max_keys") shouldBe 1L
    }

    test("a failing drain rule of a keyed limiter is logged once through the keyed limiter, whichever key met it") {
        val logger = RecordingLogger()
        val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
        val limiter = keyedRateLimiter<String>(
            name = KEYED,
            maxKeys = KEYS.size,
            idleTimeout = PERIOD,
            environment = environment,
        ) {
            limitForPeriod = LIMIT
            limitRefreshPeriod = PERIOD
            drainOnFailures { recordIf { _ -> error(BROKEN_FILTER) } }
        }
        KEYS.forEach { key -> quietly { limiter.execute(key) { error(BROKEN_CALL) } } }
        val failed = logger.single(FILTER_FAILED)
        failed.text(INSTANCE_FIELD) shouldBe KEYED
        failed.text(CALLBACK_FIELD) shouldBe DRAIN_FAILURES
        logger.records.size shouldBe 1
    }
})
