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

package com.davils.kontinuity.bulkhead

import com.davils.kontinuity.bulkhead.fixture.BULKHEAD
import com.davils.kontinuity.bulkhead.fixture.LONG_WAIT
import com.davils.kontinuity.bulkhead.fixture.waitingBulkhead
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import com.davils.kore.kheck.LogLevel
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

private const val RESIZED: String = "The bulkhead changed its limits"
private const val CALLS: Int = 20
private const val WIDE: Int = 4
private const val QUEUE: Int = 2

class BulkheadLoggingTest : FunSpec({
    coroutineTestScope = true

    test("permitted, rejected and finished calls write nothing") {
        val logger = RecordingLogger()
        val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
        val bulkhead = waitingBulkhead(environment)
        repeat(CALLS) {
            bulkhead.execute { }
            val permit = bulkhead.tryAcquirePermission()
            bulkhead.tryAcquirePermission() shouldBe null
            permit?.release()
        }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }

    test("a change of the configuration is logged with the new limits") {
        val logger = RecordingLogger()
        val environment = testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } }
        val bulkhead = waitingBulkhead(environment)
        bulkhead.changeConfig(
            bulkheadConfig(bulkhead.config) {
                maxConcurrentCalls = WIDE
                maxWaitingCalls = QUEUE
            },
        )
        val record = logger.single(RESIZED)
        record.level shouldBe LogLevel.Info
        record.logger shouldBe "kontinuity.bulkhead"
        record.text("kontinuity.instance") shouldBe BULKHEAD
        record.number("kontinuity.bulkhead.max_concurrent_calls") shouldBe WIDE.toLong()
        record.number("kontinuity.bulkhead.max_waiting_calls") shouldBe QUEUE.toLong()
        record.duration("kontinuity.bulkhead.max_wait_duration") shouldBe LONG_WAIT
    }
})
