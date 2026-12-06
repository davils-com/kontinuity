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
package com.davils.kontinuity.policy

import com.davils.kontinuity.bulkhead.bulkhead
import com.davils.kontinuity.cache.cache
import com.davils.kontinuity.circuitbreaker.circuitBreaker
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kontinuity.core.environment
import com.davils.kontinuity.ratelimiter.rateLimiter
import com.davils.kontinuity.retry.retry
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.timelimiter.timeLimiter
import com.davils.kore.kheck.LogLevel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import java.lang.management.ManagementFactory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import com.sun.management.ThreadMXBean as AllocationBean

private const val WARM_UP: Int = 20_000
private const val CALLS: Int = 100_000
private const val LIMIT: Int = 1_000_000
private const val SEATS: Int = 64
private const val KEY: String = "alice"
private const val VALUE: String = "Alice"
private const val ROUNDS: Int = 3
private const val BYTES_PER_CALL: Long = 16L

private fun workloadOf(environment: Environment): suspend (Int) -> Unit {
    val policy = resilience("checkout", environment) {
        retry(retry("checkout-retry", environment) { backoff = fixed(Duration.ZERO) })
        circuitBreaker(circuitBreaker("checkout-breaker", environment))
        rateLimiter(
            rateLimiter("checkout-rate", environment) {
                limitForPeriod = LIMIT
                limitRefreshPeriod = 1.hours
            },
        )
        bulkhead(bulkhead("checkout-seats", environment) { maxConcurrentCalls = SEATS })
        timeLimiter(timeLimiter("checkout-time", environment))
    }
    val users = cache<String, String>("users", environment)
    users.put(key = KEY, value = VALUE)
    return { calls ->
        repeat(calls) {
            policy.execute { users.getOrLoad(KEY) { VALUE } }
        }
    }
}

private fun warmed(workload: suspend (Int) -> Unit): suspend (Int) -> Unit {
    runBlocking { workload(WARM_UP) }
    return workload
}

private fun allocatedBy(workload: suspend (Int) -> Unit): Long = runBlocking {
    val bean = ManagementFactory.getThreadMXBean() as AllocationBean
    val thread = Thread.currentThread().threadId()
    val before = bean.getThreadAllocatedBytes(thread)
    workload(CALLS)
    bean.getThreadAllocatedBytes(thread) - before
}

private fun leastAllocatedBy(workload: suspend (Int) -> Unit): Long = (1..ROUNDS).minOf { allocatedBy(workload) }

class PolicyLoggingCostTest : FunSpec({
    test("the hot paths of every component ask an enabled logger nothing") {
        val logger = RecordingLogger(threshold = LogLevel.Trace)
        val logged = environment { logging { this.logger = logger } }
        val loud = warmed(workloadOf(logged))
        loud(CALLS)
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
        logged.loggingFailures shouldBe 0L
    }

    test("a disabled logger costs the hot paths at most a few bytes per call more than no logger") {
        val quiet = warmed(workloadOf(environment { }))
        val logger = RecordingLogger(threshold = LogLevel.Off)
        val disabled = warmed(workloadOf(environment { logging { this.logger = logger } }))
        val baseline = leastAllocatedBy(quiet)
        val allocated = leastAllocatedBy(disabled)
        logger.checks shouldBe 0L
        allocated shouldBeLessThan baseline + CALLS * BYTES_PER_CALL
    }
})
