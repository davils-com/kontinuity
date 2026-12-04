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
import kotlin.math.floor

internal class AimdEstimator(private val algorithm: LimitAlgorithm.Aimd) : Estimator {
    private val timeout: Double = algorithm.timeout.inWholeNanoseconds.toDouble()

    override var estimate: Double = algorithm.initial.toDouble()
        private set

    override fun update(sample: WindowSample) {
        val latency = sample.latency ?: 0.0
        val isOverloaded = sample.isDropped || latency > timeout
        if (isOverloaded) {
            estimate = floor(estimate * algorithm.backoff).coerceAtLeast(algorithm.min.toDouble())
            return
        }
        val isUsed = sample.maxInFlight * 2.0 >= estimate
        if (isUsed) estimate = (estimate + 1.0).coerceAtMost(algorithm.max.toDouble())
    }
}
