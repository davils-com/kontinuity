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
package com.davils.kontinuity.hedge

import com.davils.kontinuity.hedge.fixture.HEDGE
import com.davils.kontinuity.hedge.fixture.Script
import com.davils.kontinuity.hedge.fixture.fail
import com.davils.kontinuity.hedge.fixture.pass
import com.davils.kontinuity.hedge.fixture.quickHedge
import com.davils.kontinuity.hedge.fixture.quietly
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import com.davils.kore.kheck.LogLevel
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val FILTER_FAILED: String = "A failure filter failed and the failure counted as recorded"
private const val BROKEN: String = "broken"
private const val CALLS: Int = 20
private val QUICK = 10.milliseconds

class HedgeLoggingTest : FunSpec({
    coroutineTestScope = true

    test("hedged calls write nothing") {
        val logger = RecordingLogger()
        val hedge = quickHedge(testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } })
        repeat(CALLS) {
            val script = Script(pass(1.seconds), pass(QUICK))
            hedge.execute { script.run() } shouldBe 1
        }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }

    test("a failing failure filter is logged once per hedge") {
        val logger = RecordingLogger()
        val hedge = quickHedge(
            testEnvironment(testCoroutineScheduler.timeSource) { logging { this.logger = logger } },
        ) {
            failures { ignoreIf { _ -> error(BROKEN) } }
        }
        repeat(CALLS) {
            val script = Script(fail(QUICK, IllegalArgumentException(BROKEN)), pass(QUICK))
            quietly { hedge.execute { script.run() } }
        }
        val record = logger.single(FILTER_FAILED)
        record.level shouldBe LogLevel.Warn
        record.logger shouldBe "kontinuity.hedge"
        record.text("kontinuity.instance") shouldBe HEDGE
        record.text("kontinuity.callback") shouldBe "FailureFilter"
        record.text("error.type") shouldBe "IllegalStateException"
    }
})
