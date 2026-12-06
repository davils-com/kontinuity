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

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kontinuity.retry.fixture.ANSWER
import com.davils.kontinuity.retry.fixture.RETRY
import com.davils.kontinuity.retry.fixture.WAIT
import com.davils.kontinuity.retry.fixture.broken
import com.davils.kontinuity.retry.fixture.quickRetry
import com.davils.kontinuity.retry.fixture.quietly
import com.davils.kontinuity.retry.fixture.virtualEnvironment
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kore.kheck.LogLevel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException

private const val INTERVAL_FAILED: String = "An interval function failed and the backoff took its place"
private const val HOOK_FAILED: String = "A discard hook failed and the result was discarded without it"
private const val ENTROPY_FAILED: String = "The entropy failed and secure randomness took its place"
private const val FILTER_FAILED: String = "A failure filter failed and the failure counted as recorded"
private const val CALLS: Int = 20
private const val FAILING: Int = -1

class RetryLoggingTest : FunSpec({
    coroutineTestScope = true

    test("retries, successes and exhausted calls write nothing") {
        val logger = RecordingLogger()
        val retry = quickRetry(virtualEnvironment { logging { this.logger = logger } })
        repeat(CALLS) {
            retry.execute { ANSWER }
            quietly { retry.execute { broken() } }
        }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }

    test("failing callbacks are logged once each per retry as warnings") {
        val logger = RecordingLogger()
        val retry = quickRetry(virtualEnvironment { logging { this.logger = logger } }) {
            interval { _, _, _ -> throw CancellationException("cancelled interval") }
            results { failIf<Int> { value -> value < 0 } }
            onDiscardedResult = { _ -> error("broken hook") }
            failures { recordIf { _ -> error("broken filter") } }
        }
        repeat(2) {
            val values = ArrayDeque(listOf(FAILING, ANSWER))
            retry.execute { values.removeFirst() } shouldBe ANSWER
            quietly { retry.execute { broken() } }
        }
        logger.messages shouldContainExactly listOf(INTERVAL_FAILED, HOOK_FAILED, FILTER_FAILED)
        logger.records.forEach { record ->
            record.level shouldBe LogLevel.Warn
            record.logger shouldBe "kontinuity.retry"
            record.text("kontinuity.instance") shouldBe RETRY
        }
        logger.records.map { record -> record.text("kontinuity.callback") } shouldContainExactly
            listOf("Interval", "DiscardHook", "FailureFilter")
    }

    test("a failing entropy of a jittered backoff is logged once") {
        val logger = RecordingLogger()
        val environment = virtualEnvironment {
            entropy = Entropy { error("broken entropy") }
            logging { this.logger = logger }
        }
        val retry = quickRetry(environment) { backoff = fixed(WAIT).jittered(Jitter.Full) }
        repeat(2) { quietly { retry.execute { broken() } } }
        logger.single(ENTROPY_FAILED).text("error.type") shouldBe "IllegalStateException"
    }
})
