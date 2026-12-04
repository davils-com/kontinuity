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

package com.davils.kontinuity.adaptive.internal

import com.davils.kontinuity.adaptive.Headroom
import com.davils.kontinuity.adaptive.aimdLimit
import com.davils.kontinuity.adaptive.constantHeadroom
import com.davils.kontinuity.adaptive.fixedLimit
import com.davils.kontinuity.adaptive.gradient2Limit
import com.davils.kontinuity.adaptive.vegasLimit
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.seconds

private const val MILLI: Double = 1_000_000.0
private const val TEN: Int = 10
private const val ELEVEN: Double = 11.0
private const val TOLERANCE: Double = 1e-9
private const val WINDOWS: Int = 30
private const val SIX: Int = 6
private const val FIVE: Double = 5.0
private const val SEVEN: Double = 7.0
private const val NINE: Double = 9.0
private const val NINE_AND_A_HALF: Double = 9.5
private const val TWELVE: Double = 12.0
private const val FOURTEEN: Double = 14.0
private const val SIXTEEN: Double = 16.0
private const val HUNDRED: Double = 100.0
private const val HALF: Double = 0.5
private const val KEPT: Double = 0.8
private const val TAKEN: Double = 0.2

private fun sample(latency: Double?, inFlight: Int, isDropped: Boolean = false): WindowSample =
    WindowSample(latency = latency, maxInFlight = inFlight, isDropped = isDropped)

class EstimatorTest : FunSpec({
    test("every algorithm has an estimator of its own") {
        estimatorOf(fixedLimit(TEN)).shouldBeInstanceOf<FixedEstimator>()
        estimatorOf(aimdLimit()).shouldBeInstanceOf<AimdEstimator>()
        estimatorOf(vegasLimit()).shouldBeInstanceOf<VegasEstimator>()
        estimatorOf(gradient2Limit()).shouldBeInstanceOf<Gradient2Estimator>()
    }

    test("a fixed estimate never moves") {
        val estimator = FixedEstimator(TEN)
        estimator.update(sample(latency = null, inFlight = TEN, isDropped = true))
        estimator.estimate shouldBe TEN.toDouble()
    }

    test("AIMD adds one while the limit is used and multiplies on overload") {
        val algorithm = aimdLimit(initial = TEN, min = 2, max = ELEVEN.toInt(), backoff = 0.5, timeout = 1.seconds)
        val estimator = AimdEstimator(algorithm)
        estimator.update(sample(latency = MILLI, inFlight = TEN / 2))
        estimator.estimate shouldBe ELEVEN
        estimator.update(sample(latency = MILLI, inFlight = TEN))
        estimator.estimate shouldBe ELEVEN
        estimator.update(sample(latency = MILLI, inFlight = 1))
        estimator.estimate shouldBe ELEVEN
        estimator.update(sample(latency = null, inFlight = 1))
        estimator.estimate shouldBe ELEVEN
        estimator.update(sample(latency = 2 * MILLI * 1_000, inFlight = TEN))
        estimator.estimate shouldBe FIVE
        estimator.update(sample(latency = null, inFlight = 0, isDropped = true))
        estimator.estimate shouldBe 2.0
        estimator.update(sample(latency = null, inFlight = 0, isDropped = true))
        estimator.estimate shouldBe 2.0
    }

    test("Vegas grows on a short queue, steps on a moderate one and shrinks on a long one") {
        val estimator = VegasEstimator(vegasLimit(initial = TEN, max = TEN * TEN))
        estimator.update(sample(latency = MILLI, inFlight = TEN))
        estimator.estimate shouldBe SIXTEEN
        val step = log10(SIXTEEN)
        estimator.update(sample(latency = 2 * MILLI, inFlight = 16))
        estimator.estimate shouldBe (SIXTEEN - step plusOrMinus TOLERANCE)
        val moderate = estimator.estimate
        estimator.update(sample(latency = 1.25 * MILLI, inFlight = 16))
        estimator.estimate shouldBe (moderate + log10(moderate) plusOrMinus TOLERANCE)
        val steady = estimator.estimate
        estimator.update(sample(latency = 1.5 * MILLI, inFlight = 16))
        estimator.estimate shouldBe steady
    }

    test("Vegas keeps its limit when the limit is unused or no latency is known, and shrinks on a drop") {
        val estimator = VegasEstimator(vegasLimit(initial = TEN, smoothing = 0.5))
        estimator.update(sample(latency = MILLI, inFlight = 1))
        estimator.estimate shouldBe TEN.toDouble()
        estimator.update(sample(latency = null, inFlight = TEN))
        estimator.estimate shouldBe TEN.toDouble()
        estimator.update(sample(latency = null, inFlight = 0, isDropped = true))
        estimator.estimate shouldBe NINE_AND_A_HALF
        val floor = VegasEstimator(vegasLimit(initial = 1))
        floor.update(sample(latency = null, inFlight = 0, isDropped = true))
        floor.estimate shouldBe 1.0
    }

    test("Vegas probes the lowest latency anew and keeps its limit while it probes") {
        val estimator = VegasEstimator(vegasLimit(initial = 1, probeMultiplier = 1))
        estimator.update(sample(latency = MILLI, inFlight = 1))
        estimator.estimate shouldBe 1.0
        val growing = VegasEstimator(vegasLimit(initial = 1, probeMultiplier = 2))
        growing.update(sample(latency = MILLI, inFlight = 1))
        growing.estimate shouldBe SEVEN
    }

    test("Gradient2 grows by its headroom while the latency stays within the tolerance") {
        val algorithm = gradient2Limit(
            initial = TEN,
            max = TEN * 2,
            smoothing = 1.0,
            longWindow = TEN,
            queue = constantHeadroom(2),
        )
        val estimator = Gradient2Estimator(algorithm)
        estimator.update(sample(latency = MILLI, inFlight = TEN))
        estimator.estimate shouldBe TWELVE
        estimator.update(sample(latency = 3 * MILLI, inFlight = 12))
        estimator.estimate shouldBe FOURTEEN
        estimator.update(sample(latency = MILLI, inFlight = 0))
        estimator.estimate shouldBe FOURTEEN
        estimator.update(sample(latency = null, inFlight = TEN))
        estimator.estimate shouldBe FOURTEEN
        estimator.update(sample(latency = null, inFlight = 0, isDropped = true))
        estimator.estimate shouldBe NINE
    }

    test("Gradient2 shrinks when the latency exceeds the tolerance and stays within its bounds") {
        val algorithm = gradient2Limit(initial = TEN, min = SIX, max = TEN * 2, smoothing = 1.0, longWindow = TEN)
        val estimator = Gradient2Estimator(algorithm)
        repeat(WINDOWS) { estimator.update(sample(latency = MILLI, inFlight = TEN * 2)) }
        estimator.estimate shouldBe (TEN * 2).toDouble()
        estimator.update(sample(latency = MILLI * TEN * TEN, inFlight = TEN * 2))
        estimator.estimate shouldBe (TEN + sqrt(TEN * 2.0) plusOrMinus TOLERANCE)
        repeat(WINDOWS) { estimator.update(sample(latency = null, inFlight = 0, isDropped = true)) }
        estimator.estimate shouldBe SIX.toDouble()
        repeat(WINDOWS) { estimator.update(sample(latency = 0.0, inFlight = TEN * 2)) }
        estimator.estimate shouldBe (TEN * 2).toDouble()
    }

    test("Gradient2 adds the square root or the logarithm of the limit") {
        val root = Gradient2Estimator(gradient2Limit(initial = TEN * TEN, max = TEN * TEN * 2, smoothing = 1.0))
        root.update(sample(latency = null, inFlight = 0, isDropped = true))
        root.estimate shouldBe HUNDRED * HALF + sqrt(HUNDRED)
        val logarithm = Gradient2Estimator(
            gradient2Limit(initial = TEN * TEN, max = TEN * TEN * 2, smoothing = 1.0, queue = Headroom.Logarithm),
        )
        logarithm.update(sample(latency = null, inFlight = 0, isDropped = true))
        logarithm.estimate shouldBe HUNDRED * HALF + 2
        val smoothed = Gradient2Estimator(gradient2Limit(initial = TEN * TEN, max = TEN * TEN * 2))
        smoothed.update(sample(latency = null, inFlight = 0, isDropped = true))
        smoothed.estimate shouldBe (HUNDRED * KEPT + (HUNDRED * HALF + TEN) * TAKEN plusOrMinus TOLERANCE)
    }
})
