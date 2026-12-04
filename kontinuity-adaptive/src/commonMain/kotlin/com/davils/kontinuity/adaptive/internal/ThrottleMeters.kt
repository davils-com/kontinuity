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

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.Gauge
import com.davils.kontinuity.core.InstanceName

private const val NAME: String = "name"
private const val KIND: String = "kind"
private const val THROTTLED: String = "throttled"

internal class ThrottleMeters(registry: MeterRegistry, name: InstanceName) {
    private val label: String = name.value
    private val calls: Family<Counter> = callsOf(registry)
    private val throttled: Counter = calls.with(label, THROTTLED)
    private val verdicts: List<Counter> = Verdict.entries.map { verdict -> calls.with(label, verdict.label) }
    private val probability: Gauge = probabilityOf(registry).with(label)

    fun throttled() {
        throttled.increment()
    }

    fun settled(verdict: Verdict) {
        verdicts[verdict.ordinal].increment()
    }

    fun probability(value: Double) {
        probability.set(value)
    }

    private companion object {
        fun callsOf(registry: MeterRegistry): Family<Counter> {
            val registration = registry.counter("kontinuity.throttle.calls") {
                description = "The calls of an adaptive throttle by how they were decided and ended."
                labelKeys(NAME, KIND)
            }
            return registration.family
        }

        fun probabilityOf(registry: MeterRegistry): Family<Gauge> {
            val registration = registry.gauge("kontinuity.throttle.probability") {
                description = "The probability with which an adaptive throttle rejects a call locally."
                labelKeys(NAME)
            }
            return registration.family
        }
    }
}
