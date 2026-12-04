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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_BUCKETS: Int = 10
private const val BROKEN: String = "broken"
private const val BUCKETS: Int = 4
private const val STEP: Double = 0.01

class AdaptiveThrottleConfigTest : FunSpec({
    test("the default configuration follows the book: K of 2 and a window of two minutes") {
        val config = AdaptiveThrottleConfig.Default
        config.multiplier shouldBe 2.0
        config.window shouldBe 2.minutes
        config.buckets shouldBe DEFAULT_BUCKETS
        config.rejections.verdictOf(CallTimeoutException(InstanceName.of("slow"), 1.seconds)) shouldBe
            FailureVerdict.Recorded
        config.rejections.verdictOf(IllegalStateException(BROKEN)) shouldBe FailureVerdict.Passed
        config.toString() shouldBe "AdaptiveThrottleConfig(multiplier=2.0, window=2m, buckets=10, " +
            "rejections=FailureFilter(ignored=0, recorded=1, causes=true))"
    }

    test("a configuration starts from its base") {
        val base = adaptiveThrottleConfig {
            multiplier = 1.0
            window = 1.minutes
            buckets = BUCKETS
            rejections { record<IllegalStateException>() }
        }
        val derived = adaptiveThrottleConfig(base) { }
        derived.multiplier shouldBe 1.0
        derived.window shouldBe 1.minutes
        derived.buckets shouldBe BUCKETS
        derived.rejections.verdictOf(IllegalStateException(BROKEN)) shouldBe FailureVerdict.Recorded
        adaptiveThrottleConfig { rejections = FailureFilter.RecordAll }.rejections shouldBe FailureFilter.RecordAll
    }

    test("every value is checked at its bounds and past them") {
        adaptiveThrottleConfig { multiplier = AdaptiveThrottleConfig.HARD_MULTIPLIER }.multiplier shouldBe
            AdaptiveThrottleConfig.HARD_MULTIPLIER
        adaptiveThrottleConfig { window = AdaptiveThrottleConfig.MIN_WINDOW }.window shouldBe
            AdaptiveThrottleConfig.MIN_WINDOW
        adaptiveThrottleConfig { window = AdaptiveThrottleConfig.HARD_WINDOW }.window shouldBe
            AdaptiveThrottleConfig.HARD_WINDOW
        adaptiveThrottleConfig { buckets = AdaptiveThrottleConfig.HARD_BUCKETS }.buckets shouldBe
            AdaptiveThrottleConfig.HARD_BUCKETS
        adaptiveThrottleConfig { buckets = 1 }.buckets shouldBe 1
        shouldThrow<ValidationException> { adaptiveThrottleConfig { multiplier = 1.0 - STEP } }
        shouldThrow<ValidationException> {
            adaptiveThrottleConfig { multiplier = AdaptiveThrottleConfig.HARD_MULTIPLIER + STEP }
        }
        shouldThrow<ValidationException> { adaptiveThrottleConfig { multiplier = Double.NaN } }
        shouldThrow<ValidationException> {
            adaptiveThrottleConfig { window = AdaptiveThrottleConfig.MIN_WINDOW - 1.milliseconds }
        }
        shouldThrow<ValidationException> {
            adaptiveThrottleConfig { window = AdaptiveThrottleConfig.HARD_WINDOW + 1.milliseconds }
        }
        shouldThrow<ValidationException> { adaptiveThrottleConfig { buckets = 0 } }
        shouldThrow<ValidationException> {
            adaptiveThrottleConfig { buckets = AdaptiveThrottleConfig.HARD_BUCKETS + 1 }
        }
    }

    test("a builder cannot change after it was evaluated") {
        val builder = AdaptiveThrottleConfigBuilder()
        builder.build()
        shouldThrow<IllegalStateException> { builder.multiplier = 1.0 }
        shouldThrow<IllegalStateException> { builder.window = 1.minutes }
        shouldThrow<IllegalStateException> { builder.buckets = 1 }
        shouldThrow<IllegalStateException> { builder.rejections = FailureFilter.RecordAll }
    }
})
