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

@file:OptIn(DavilsInternal::class)

package com.davils.kontinuity.core.log

import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.environment
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import java.lang.management.ManagementFactory
import com.sun.management.ThreadMXBean as AllocationBean

private const val WARM_UP: Int = 20_000
private const val CALLS: Int = 200_000
private const val BUDGET_BYTES: Long = 64L * 1024L
private const val RECORDS_PER_CALL: Long = 2L
private const val ROUNDS: Int = 3
private const val INSTANCE_BYTES: Long = 32L
private const val SLACK_BYTES: Long = 4096L
private val FAILURE = IllegalStateException("failed")

private fun allocatedBy(run: (Int) -> Unit): Long {
    val bean = ManagementFactory.getThreadMXBean() as AllocationBean
    val thread = Thread.currentThread().threadId()
    run(WARM_UP)
    return List(ROUNDS) {
        val before = bean.getThreadAllocatedBytes(thread)
        run(CALLS)
        bean.getThreadAllocatedBytes(thread) - before
    }.min()
}

class LoggingCostTest : FunSpec({
    test("a disabled level costs one level check per record and allocates nothing") {
        val logger = RecordingLogger(threshold = LogLevel.Off)
        val environment = environment { logging { this.logger = logger } }
        val log = InstanceLog(environment, ResilienceKind.CircuitBreaker, InstanceName.of("payments"))
        val cause = IllegalStateException("failed")
        val allocated = allocatedBy { calls ->
            repeat(calls) { call ->
                log.write(LogLevel.Warn) {
                    field(name = "kontinuity.call", value = call)
                    "A record that is never built"
                }
                log.write(LogLevel.Info) {
                    log.failure(this, cause)
                    "Another record that is never built"
                }
                log.flush()
            }
        }
        logger.checks shouldBe (WARM_UP + ROUNDS * CALLS) * RECORDS_PER_CALL
        allocated shouldBeLessThan BUDGET_BYTES
        environment.loggingFailures shouldBe 0L
    }

    test("an instance log of an environment without logging allocates nothing but itself") {
        val quiet = environment { }
        val name = InstanceName.of("payments")
        val allocated = allocatedBy { calls ->
            repeat(calls) {
                val log = InstanceLog(quiet, ResilienceKind.TimeLimiter, name)
                log.noted(Callback.Interval, FAILURE)
                log.flush()
            }
        }
        allocated shouldBeLessThan CALLS * INSTANCE_BYTES + SLACK_BYTES
    }
})
