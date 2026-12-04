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
import com.davils.kollect.core.meter.Timer
import com.davils.kontinuity.core.InstanceName
import com.davils.kore.core.concurrency.Criticality
import kotlin.time.Duration

private const val NAME: String = "name"
private const val KIND: String = "kind"
private const val CRITICALITY: String = "criticality"
private const val ADMITTED: String = "admitted"
private const val REJECTED: String = "rejected"

internal class LimiterMeters(registry: MeterRegistry, name: InstanceName) {
    private val label: String = name.value
    private val calls: Family<Counter> = callsOf(registry)
    private val admitted: List<Counter> = countersOf(ADMITTED)
    private val rejected: List<Counter> = countersOf(REJECTED)
    private val settled: List<List<Counter>> = Outcome.entries.map { outcome -> countersOf(outcome.label) }
    private val latency: Timer = latencyOf(registry).with(label)
    private val limit: Gauge = gaugeOf(
        registry = registry,
        metric = "kontinuity.concurrency_limiter.limit",
        text = "The current limit of the calls in flight of a concurrency limiter.",
    ).with(label)
    private val inFlight: Gauge = gaugeOf(
        registry = registry,
        metric = "kontinuity.concurrency_limiter.in_flight",
        text = "The calls in flight of a concurrency limiter.",
    ).with(label)

    fun admitted(criticality: Criticality) {
        admitted[criticality.ordinal].increment()
    }

    fun rejected(criticality: Criticality) {
        rejected[criticality.ordinal].increment()
    }

    fun settled(outcome: Outcome, criticality: Criticality, duration: Duration) {
        settled[outcome.ordinal][criticality.ordinal].increment()
        if (outcome == Outcome.Succeeded) latency.record(duration)
    }

    fun limit(value: Int) {
        limit.set(value.toDouble())
    }

    fun inFlight(read: () -> Int) {
        var seen = read()
        inFlight.set(seen.toDouble())
        var now = read()
        while (now != seen) {
            seen = now
            inFlight.set(seen.toDouble())
            now = read()
        }
    }

    private fun countersOf(kind: String): List<Counter> = Criticality.entries.map { criticality ->
        calls.with(label, kind, criticality.token)
    }

    private companion object {
        fun callsOf(registry: MeterRegistry): Family<Counter> {
            val registration = registry.counter("kontinuity.concurrency_limiter.calls") {
                description = "The calls of a concurrency limiter by how they were decided and ended."
                labelKeys(NAME, KIND, CRITICALITY)
            }
            return registration.family
        }

        fun latencyOf(registry: MeterRegistry): Family<Timer> {
            val registration = registry.timer("kontinuity.concurrency_limiter.latency") {
                description = "The latency of the successful calls of a concurrency limiter, as its samples."
                labelKeys(NAME)
            }
            return registration.family
        }

        fun gaugeOf(registry: MeterRegistry, metric: String, text: String): Family<Gauge> {
            val registration = registry.gauge(metric) {
                description = text
                labelKeys(NAME)
            }
            return registration.family
        }
    }
}
