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
import com.davils.kontinuity.adaptive.LimitAlgorithm
import kotlin.math.log10
import kotlin.math.sqrt

private const val MIN_GRADIENT: Double = 0.5
private const val WARMUP_WINDOWS: Int = 10
private const val DRIFT_RATIO: Double = 2.0
private const val DRIFT_DECAY: Double = 0.95
private const val SHORTEST_LATENCY: Double = 1.0

internal class Gradient2Estimator(private val algorithm: LimitAlgorithm.Gradient2) : Estimator {
    private val factor: Double = 2.0 / (algorithm.longWindow + 1)
    private var long: Double = 0.0
    private var windows: Int = 0

    override var estimate: Double = algorithm.initial.toDouble()
        private set

    override fun update(sample: WindowSample) {
        val gradient = when (sample.isDropped) {
            true -> MIN_GRADIENT
            false -> gradientOf(sample)
        } ?: return
        val target = estimate * gradient + headroomAt(estimate)
        val smoothed = estimate * (1.0 - algorithm.smoothing) + target * algorithm.smoothing
        estimate = smoothed.coerceIn(minimumValue = algorithm.min.toDouble(), maximumValue = algorithm.max.toDouble())
    }

    private fun gradientOf(sample: WindowSample): Double? {
        val latency = sample.latency?.coerceAtLeast(SHORTEST_LATENCY) ?: return null
        track(latency)
        val isUsed = sample.maxInFlight * 2.0 >= estimate
        val gradient = (algorithm.tolerance * long / latency).coerceIn(minimumValue = MIN_GRADIENT, maximumValue = 1.0)
        return gradient.takeIf { isUsed }
    }

    private fun track(latency: Double) {
        windows = (windows + 1).coerceAtMost(WARMUP_WINDOWS + 1)
        long = when (windows <= WARMUP_WINDOWS) {
            true -> long + (latency - long) / windows
            false -> long * (1.0 - factor) + latency * factor
        }
        if (long / latency > DRIFT_RATIO) long *= DRIFT_DECAY
    }

    private fun headroomAt(limit: Double): Double = when (val queue = algorithm.queue) {
        Headroom.SquareRoot -> sqrt(limit)
        Headroom.Logarithm -> log10(limit).coerceAtLeast(1.0)
        is Headroom.Constant -> queue.calls.toDouble()
    }
}
