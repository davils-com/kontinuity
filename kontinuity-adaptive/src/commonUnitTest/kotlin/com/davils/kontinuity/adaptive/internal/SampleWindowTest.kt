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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val MILLIS: Double = 1_000_000.0
private const val FIVE: Int = 5

class SampleWindowTest : FunSpec({
    test("a window ends with the first sample after its length once it holds enough latencies") {
        val time = TestTimeSource()
        val window = SampleWindow(length = 1.seconds, minSamples = 2, timeSource = time)
        window.succeeded(1.milliseconds, inFlight = 1).shouldBeNull()
        time += 1.seconds
        window.succeeded(3.milliseconds, inFlight = 3) shouldBe
            WindowSample(latency = 2 * MILLIS, maxInFlight = 3, isDropped = false)
        window.succeeded(1.milliseconds, inFlight = 1).shouldBeNull()
        time += 1.seconds
        window.succeeded(1.milliseconds, inFlight = 1) shouldBe
            WindowSample(latency = MILLIS, maxInFlight = 1, isDropped = false)
    }

    test("a quiet window keeps collecting until it holds enough latencies") {
        val time = TestTimeSource()
        val window = SampleWindow(length = 1.seconds, minSamples = 2, timeSource = time)
        time += FIVE.seconds
        window.succeeded(1.milliseconds, inFlight = 1).shouldBeNull()
        window.succeeded(1.milliseconds, inFlight = 2)?.maxInFlight shouldBe 2
    }

    test("a drop ends a window once its length is over, with or without latencies") {
        val time = TestTimeSource()
        val window = SampleWindow(length = 1.seconds, minSamples = FIVE, timeSource = time)
        window.dropped(inFlight = FIVE).shouldBeNull()
        window.succeeded(1.milliseconds, inFlight = 1).shouldBeNull()
        time += 1.seconds
        window.dropped(inFlight = 2) shouldBe WindowSample(latency = MILLIS, maxInFlight = FIVE, isDropped = true)
        time += 1.seconds
        window.dropped(inFlight = 1) shouldBe WindowSample(latency = null, maxInFlight = 1, isDropped = true)
    }
})
