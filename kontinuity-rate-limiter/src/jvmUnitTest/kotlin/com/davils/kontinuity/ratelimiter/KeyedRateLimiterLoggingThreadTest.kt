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
import com.davils.kontinuity.ratelimiter.fixture.PERIOD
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
import kotlin.time.Duration

private const val KEYS_FULL: String = "The keyed rate limiter is full of keys in use and refuses new keys"
private const val TIMEOUT_SECONDS: Long = 10L

private fun <T> fromAnotherThread(read: () -> T): T =
    CompletableFuture.supplyAsync { read() }.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)

class KeyedRateLimiterLoggingThreadTest : FunSpec({
    coroutineTestScope = true

    test("a full keyed limiter writes its refusal while another thread can read its keys") {
        val held = AtomicReference<KeyedRateLimiter<String>?>(null)
        val seen = ConcurrentLinkedQueue<Int>()
        val logger = RecordingLogger(
            onRecord = { record ->
                val isFull = record.message == KEYS_FULL
                if (isFull) fromAnotherThread { held.get()?.keys }?.let { keys -> seen += keys }
            },
        )
        val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
        val limiter = keyedRateLimiter<String>(
            name = "tenants",
            maxKeys = 1,
            idleTimeout = PERIOD,
            environment = environment,
        ) {
            limitForPeriod = LIMIT
            limitRefreshPeriod = PERIOD
            timeout = Duration.ZERO
        }
        held.set(limiter)
        limiter.tryAcquire("alice") shouldBe true
        limiter.tryAcquire("bob") shouldBe false
        seen.toList() shouldContainExactly listOf(1)
        environment.loggingFailures shouldBe 0L
    }
})
