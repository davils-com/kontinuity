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

import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val VIOLATIONS: Int = 3

class LimitAlgorithmTest : FunSpec({
    test("every algorithm has the defaults of Netflix's concurrency limits") {
        aimdLimit().toString() shouldBe "Aimd(initial=20, min=1, max=1000, backoff=0.9, timeout=5s)"
        vegasLimit().toString() shouldBe "Vegas(initial=20, min=1, max=1000, smoothing=1.0, probeMultiplier=30)"
        gradient2Limit().toString() shouldBe "Gradient2(initial=20, min=1, max=1000, tolerance=1.5, " +
            "smoothing=0.2, longWindow=600, queue=SquareRoot)"
        fixedLimit(LIMIT_OF_TEN).toString() shouldBe "Fixed(10)"
        ConcurrencyLimiterConfig.Default.algorithm shouldBe gradient2Limit()
    }

    test("a fixed limit is its own initial, lowest and highest limit") {
        val fixed = fixedLimit(LIMIT_OF_TEN)
        fixed.initial shouldBe LIMIT_OF_TEN
        fixed.min shouldBe LIMIT_OF_TEN
        fixed.max shouldBe LIMIT_OF_TEN
        fixedLimit(1).initial shouldBe 1
        fixedLimit(LimitAlgorithm.HARD_LIMIT).max shouldBe LimitAlgorithm.HARD_LIMIT
        shouldThrow<ValidationException> { fixedLimit(0) }
        shouldThrow<ValidationException> { fixedLimit(LimitAlgorithm.HARD_LIMIT + 1) }
    }

    test("the bounds of a limit are checked at the limit and past it") {
        aimdLimit(initial = 1, min = 1, max = LimitAlgorithm.HARD_LIMIT).max shouldBe LimitAlgorithm.HARD_LIMIT
        shouldThrow<ValidationException> { aimdLimit(min = 0) }
        shouldThrow<ValidationException> { aimdLimit(max = LimitAlgorithm.HARD_LIMIT + 1) }
        shouldThrow<ValidationException> { vegasLimit(initial = LIMIT_OF_TEN, min = LIMIT_OF_TEN + 1) }
        shouldThrow<ValidationException> { gradient2Limit(initial = LIMIT_OF_TEN, max = LIMIT_OF_TEN - 1) }
        val refusal = shouldThrow<ValidationException> {
            gradient2Limit(initial = -1, min = 0, max = LimitAlgorithm.HARD_LIMIT + 1)
        }
        refusal.report.violations.size shouldBe VIOLATIONS
    }

    test("the values of AIMD are checked at their bounds and past them") {
        aimdLimit(backoff = LimitAlgorithm.MIN_BACKOFF).backoff shouldBe LimitAlgorithm.MIN_BACKOFF
        aimdLimit(backoff = LimitAlgorithm.MAX_BACKOFF).backoff shouldBe LimitAlgorithm.MAX_BACKOFF
        aimdLimit(timeout = LimitAlgorithm.HARD_TIMEOUT).timeout shouldBe LimitAlgorithm.HARD_TIMEOUT
        shouldThrow<ValidationException> { aimdLimit(backoff = LimitAlgorithm.MIN_BACKOFF - STEP) }
        shouldThrow<ValidationException> { aimdLimit(backoff = LimitAlgorithm.MAX_BACKOFF + STEP) }
        shouldThrow<ValidationException> { aimdLimit(backoff = Double.NaN) }
        shouldThrow<ValidationException> { aimdLimit(timeout = Duration.ZERO) }
        shouldThrow<ValidationException> { aimdLimit(timeout = LimitAlgorithm.HARD_TIMEOUT + 1.milliseconds) }
    }

    test("the values of Vegas are checked at their bounds and past them") {
        vegasLimit(smoothing = LimitAlgorithm.MIN_SMOOTHING).smoothing shouldBe LimitAlgorithm.MIN_SMOOTHING
        vegasLimit(probeMultiplier = LimitAlgorithm.HARD_PROBE_MULTIPLIER).probeMultiplier shouldBe
            LimitAlgorithm.HARD_PROBE_MULTIPLIER
        vegasLimit(probeMultiplier = 1).probeMultiplier shouldBe 1
        shouldThrow<ValidationException> { vegasLimit(smoothing = LimitAlgorithm.MIN_SMOOTHING - STEP / 2) }
        shouldThrow<ValidationException> { vegasLimit(smoothing = 1.0 + STEP) }
        shouldThrow<ValidationException> { vegasLimit(probeMultiplier = 0) }
        shouldThrow<ValidationException> { vegasLimit(probeMultiplier = LimitAlgorithm.HARD_PROBE_MULTIPLIER + 1) }
    }

    test("the values of Gradient2 are checked at their bounds and past them") {
        gradient2Limit(tolerance = 1.0).tolerance shouldBe 1.0
        gradient2Limit(tolerance = LimitAlgorithm.HARD_TOLERANCE).tolerance shouldBe LimitAlgorithm.HARD_TOLERANCE
        gradient2Limit(longWindow = LimitAlgorithm.MIN_LONG_WINDOW).longWindow shouldBe LimitAlgorithm.MIN_LONG_WINDOW
        gradient2Limit(longWindow = LimitAlgorithm.HARD_LONG_WINDOW).longWindow shouldBe
            LimitAlgorithm.HARD_LONG_WINDOW
        gradient2Limit(smoothing = 1.0).smoothing shouldBe 1.0
        shouldThrow<ValidationException> { gradient2Limit(tolerance = 1.0 - STEP) }
        shouldThrow<ValidationException> { gradient2Limit(tolerance = LimitAlgorithm.HARD_TOLERANCE + STEP) }
        shouldThrow<ValidationException> { gradient2Limit(smoothing = 0.0) }
        shouldThrow<ValidationException> { gradient2Limit(longWindow = LimitAlgorithm.MIN_LONG_WINDOW - 1) }
        shouldThrow<ValidationException> { gradient2Limit(longWindow = LimitAlgorithm.HARD_LONG_WINDOW + 1) }
    }

    test("a headroom is square root, logarithm or a constant within its bounds") {
        Headroom.SquareRoot.toString() shouldBe "SquareRoot"
        Headroom.Logarithm.toString() shouldBe "Logarithm"
        constantHeadroom(0).calls shouldBe 0
        constantHeadroom(LimitAlgorithm.HARD_LIMIT).toString() shouldBe "Constant(100000)"
        constantHeadroom(LIMIT_OF_TEN) shouldBe constantHeadroom(LIMIT_OF_TEN)
        constantHeadroom(LIMIT_OF_TEN).hashCode() shouldBe LIMIT_OF_TEN
        constantHeadroom(LIMIT_OF_TEN) shouldNotBe constantHeadroom(1)
        constantHeadroom(LIMIT_OF_TEN) shouldNotBe Headroom.SquareRoot
        shouldThrow<ValidationException> { constantHeadroom(-1) }
        shouldThrow<ValidationException> { constantHeadroom(LimitAlgorithm.HARD_LIMIT + 1) }
    }

    test("algorithms with the same values are equal and hash alike") {
        val algorithms = listOf(
            fixedLimit(LIMIT_OF_TEN),
            aimdLimit(),
            vegasLimit(),
            gradient2Limit(),
        )
        val copies = listOf(
            fixedLimit(LIMIT_OF_TEN),
            aimdLimit(),
            vegasLimit(),
            gradient2Limit(),
        )
        algorithms shouldBe copies
        algorithms.map(LimitAlgorithm::hashCode) shouldBe copies.map(LimitAlgorithm::hashCode)
        algorithms.toSet().size shouldBe algorithms.size
    }

    test("algorithms that differ in one value are not equal") {
        fixedLimit(LIMIT_OF_TEN) shouldNotBe fixedLimit(1)
        fixedLimit(LIMIT_OF_TEN) shouldNotBe aimdLimit()
        aimdLimit() shouldNotBe aimdLimit(initial = LIMIT_OF_TEN)
        aimdLimit() shouldNotBe aimdLimit(min = 2)
        aimdLimit() shouldNotBe aimdLimit(max = LIMIT_OF_TEN * LIMIT_OF_TEN)
        aimdLimit() shouldNotBe aimdLimit(backoff = LimitAlgorithm.MIN_BACKOFF)
        aimdLimit() shouldNotBe aimdLimit(timeout = 1.seconds)
        aimdLimit() shouldNotBe vegasLimit()
        vegasLimit() shouldNotBe vegasLimit(initial = LIMIT_OF_TEN)
        vegasLimit() shouldNotBe vegasLimit(smoothing = LimitAlgorithm.MIN_SMOOTHING)
        vegasLimit() shouldNotBe vegasLimit(probeMultiplier = 1)
        vegasLimit() shouldNotBe gradient2Limit()
        gradient2Limit() shouldNotBe gradient2Limit(initial = LIMIT_OF_TEN)
        gradient2Limit() shouldNotBe gradient2Limit(tolerance = 1.0)
        gradient2Limit() shouldNotBe gradient2Limit(smoothing = 1.0)
        gradient2Limit() shouldNotBe gradient2Limit(longWindow = LimitAlgorithm.MIN_LONG_WINDOW)
        gradient2Limit() shouldNotBe gradient2Limit(queue = Headroom.Logarithm)
        gradient2Limit() shouldNotBe fixedLimit(LIMIT_OF_TEN)
    }
})

private const val LIMIT_OF_TEN: Int = 10
private const val STEP: Double = 0.01
