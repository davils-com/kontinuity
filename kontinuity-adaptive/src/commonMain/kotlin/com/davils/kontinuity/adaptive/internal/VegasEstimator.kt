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

import com.davils.kontinuity.adaptive.LimitAlgorithm
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.min

private const val ALPHA: Double = 3.0
private const val BETA: Double = 6.0

internal class VegasEstimator(private val algorithm: LimitAlgorithm.Vegas) : Estimator {
    private var lowest: Double = Double.POSITIVE_INFINITY
    private var windows: Long = 0L

    override var estimate: Double = algorithm.initial.toDouble()
        private set

    override fun update(sample: WindowSample) {
        val target = when (sample.isDropped) {
            true -> estimate - step()
            false -> measured(sample)
        }
        val bounded = target.coerceIn(minimumValue = algorithm.min.toDouble(), maximumValue = algorithm.max.toDouble())
        estimate = estimate * (1.0 - algorithm.smoothing) + bounded * algorithm.smoothing
    }

    private fun measured(sample: WindowSample): Double {
        val latency = sample.latency ?: return estimate
        val isProbing = probed(latency)
        val isUsed = !isProbing && sample.maxInFlight * 2.0 >= estimate
        val target = estimate + change(latency)
        return target.takeIf { isUsed } ?: estimate
    }

    private fun probed(latency: Double): Boolean {
        windows += 1L
        lowest = min(a = lowest, b = latency)
        val isProbing = windows >= algorithm.probeMultiplier * estimate
        if (isProbing) {
            windows = 0L
            lowest = latency
        }
        return isProbing
    }

    private fun change(latency: Double): Double {
        val step = step()
        val queue = ceil(estimate * (1.0 - lowest / latency))
        return when (queue <= step) {
            true -> step * BETA
            false -> moderateChange(queue, step)
        }
    }

    private fun moderateChange(queue: Double, step: Double): Double = when (queue < step * ALPHA) {
        true -> step
        false -> longChange(queue, step)
    }

    private fun longChange(queue: Double, step: Double): Double = when (queue > step * BETA) {
        true -> -step
        false -> 0.0
    }

    private fun step(): Double = log10(estimate).coerceAtLeast(1.0)
}
