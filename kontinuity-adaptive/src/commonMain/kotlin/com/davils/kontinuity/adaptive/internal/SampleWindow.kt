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

import kotlin.math.max
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class SampleWindow(
    private val length: Duration,
    private val minSamples: Int,
    private val timeSource: TimeSource.WithComparableMarks,
) {
    private var start: ComparableTimeMark = timeSource.markNow()
    private var total: Double = 0.0
    private var count: Int = 0
    private var maxInFlight: Int = 0
    private var isDropped: Boolean = false

    fun succeeded(latency: Duration, inFlight: Int): WindowSample? {
        total += latency.inWholeNanoseconds.toDouble()
        count += 1
        return closed(inFlight)
    }

    fun dropped(inFlight: Int): WindowSample? {
        isDropped = true
        return closed(inFlight)
    }

    private fun closed(inFlight: Int): WindowSample? {
        maxInFlight = max(a = maxInFlight, b = inFlight)
        val isReady = start.elapsedNow() >= length && (isDropped || count >= minSamples)
        if (!isReady) return null
        val average = total / count
        val sample = WindowSample(
            latency = average.takeIf { count > 0 },
            maxInFlight = maxInFlight,
            isDropped = isDropped,
        )
        start = timeSource.markNow()
        total = 0.0
        count = 0
        maxInFlight = 0
        isDropped = false
        return sample
    }
}
