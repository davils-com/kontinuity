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

package com.davils.kontinuity.adaptive

import com.davils.kontinuity.core.CallTimeoutException
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.filter.FailureFilter
import com.davils.kontinuity.core.filter.FailureVerdict
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_SAMPLES: Int = 10
private const val BROKEN: String = "broken"
private const val SAMPLES: Int = 5
private const val HALF: Double = 0.5

class ConcurrencyLimiterConfigTest : FunSpec({
    test("the default configuration uses Gradient2, the default shares and timeouts as drops") {
        val config = ConcurrencyLimiterConfig.Default
        config.shares shouldBe CriticalityShares.Default
        config.window shouldBe 100.milliseconds
        config.minWindowSamples shouldBe DEFAULT_SAMPLES
        config.drops.verdictOf(CallTimeoutException(InstanceName.of("slow"), 1.seconds)) shouldBe
            FailureVerdict.Recorded
        config.drops.verdictOf(IllegalStateException(BROKEN)) shouldBe FailureVerdict.Passed
        config.toString() shouldContain "ConcurrencyLimiterConfig(algorithm=Gradient2("
    }

    test("a configuration starts from its base") {
        val base = concurrencyLimiterConfig {
            algorithm = aimdLimit()
            window = 1.seconds
            minWindowSamples = SAMPLES
            shares { sheddable = HALF }
            drops { record<IllegalStateException>() }
        }
        val derived = concurrencyLimiterConfig(base) { }
        derived.algorithm shouldBe aimdLimit()
        derived.window shouldBe 1.seconds
        derived.minWindowSamples shouldBe SAMPLES
        derived.shares.sheddable shouldBe HALF
        derived.drops.verdictOf(IllegalStateException(BROKEN)) shouldBe FailureVerdict.Recorded
        concurrencyLimiterConfig { shares = criticalityShares { sheddable = HALF } }.shares.sheddable shouldBe HALF
        concurrencyLimiterConfig { drops = FailureFilter.RecordAll }.drops shouldBe FailureFilter.RecordAll
    }

    test("the window and its samples are checked at their bounds and past them") {
        concurrencyLimiterConfig { window = ConcurrencyLimiterConfig.MIN_WINDOW }.window shouldBe
            ConcurrencyLimiterConfig.MIN_WINDOW
        concurrencyLimiterConfig { window = ConcurrencyLimiterConfig.HARD_WINDOW }.window shouldBe
            ConcurrencyLimiterConfig.HARD_WINDOW
        concurrencyLimiterConfig { minWindowSamples = ConcurrencyLimiterConfig.HARD_WINDOW_SAMPLES }
            .minWindowSamples shouldBe ConcurrencyLimiterConfig.HARD_WINDOW_SAMPLES
        shouldThrow<ValidationException> { concurrencyLimiterConfig { window = 0.milliseconds } }
        shouldThrow<ValidationException> {
            concurrencyLimiterConfig { window = ConcurrencyLimiterConfig.HARD_WINDOW + 1.milliseconds }
        }
        shouldThrow<ValidationException> { concurrencyLimiterConfig { minWindowSamples = 0 } }
        shouldThrow<ValidationException> {
            concurrencyLimiterConfig { minWindowSamples = ConcurrencyLimiterConfig.HARD_WINDOW_SAMPLES + 1 }
        }
    }

    test("invalid shares and a second block of shares are reported") {
        shouldThrow<ValidationException> { concurrencyLimiterConfig { shares { sheddable = 0.0 } } }
        shouldThrow<ValidationException> {
            concurrencyLimiterConfig {
                shares { sheddable = HALF }
                shares { sheddable = HALF }
            }
        }
    }

    test("a builder cannot change after it was evaluated") {
        val builder = ConcurrencyLimiterConfigBuilder()
        builder.build()
        shouldThrow<IllegalStateException> { builder.algorithm = aimdLimit() }
        shouldThrow<IllegalStateException> { builder.shares = CriticalityShares.Default }
        shouldThrow<IllegalStateException> { builder.window = 1.seconds }
        shouldThrow<IllegalStateException> { builder.minWindowSamples = 1 }
        shouldThrow<IllegalStateException> { builder.drops = FailureFilter.RecordAll }
        shouldThrow<IllegalStateException> { builder.shares { sheddable = HALF } }
    }
})
