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

@file:OptIn(DavilsInternal::class)

package com.davils.kontinuity.adaptive.internal

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.adaptive.AdaptiveThrottleConfig
import com.davils.kontinuity.adaptive.ThrottleEvent
import com.davils.kontinuity.adaptive.ThrottlePermit
import com.davils.kontinuity.adaptive.ThrottleSnapshot
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kontinuity.core.telemetry.EventSink
import com.davils.kontinuity.core.telemetry.nextFraction
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import kotlinx.coroutines.flow.Flow

internal class ThrottleCore(
    val name: InstanceName,
    private val config: AdaptiveThrottleConfig,
    environment: Environment,
) {
    private val sink: EventSink<ThrottleEvent> = EventSink(environment, ThrottleEvent.TOPIC)
    private val guard: Guard = guard()
    private val entropy: Entropy = environment.entropy
    private val ledger: Ledger = Ledger(
        window = config.window,
        buckets = config.buckets,
        timeSource = environment.timeSource,
    )
    private val counts: ThrottleCounts = ThrottleCounts()
    private var isThrottling: Boolean = false
    val reporter: ThrottleReporter = ThrottleReporter(
        name = name,
        sink = sink,
        meters = environment.meters?.let { registry -> ThrottleMeters(registry, name) },
        log = InstanceLog(environment, ResilienceKind.Throttle, name),
    )

    val events: Flow<ThrottleEvent> get() = sink.events

    val probability: Double get() = guard.locked { ledger.totals() }.probability(config.multiplier)

    fun snapshot(): ThrottleSnapshot {
        val totals = guard.locked { ledger.totals() }
        return ThrottleSnapshot(
            requests = totals.requests,
            accepts = totals.accepts,
            probability = totals.probability(config.multiplier),
            throttled = counts.throttledCount,
            accepted = counts.of(Verdict.Accepted),
            rejected = counts.of(Verdict.Rejected),
            ignored = counts.of(Verdict.Ignored),
        )
    }

    fun tryAcquire(criticality: Criticality): ThrottlePermit? {
        val reading = guard.locked { observed() }
        reporter.read(reading)
        val isAdmitted = criticality == Criticality.CriticalPlus || !isDrawnBelow(reading.probability)
        if (isAdmitted) return ThrottlePermit(this, criticality)
        guard.locked { ledger.count(isAccepted = false) }
        counts.throttled()
        reporter.throttled(criticality, reading.probability)
        return null
    }

    fun settle(verdict: Verdict) {
        val isCounted = verdict != Verdict.Ignored
        if (isCounted) guard.locked { ledger.count(isAccepted = verdict == Verdict.Accepted) }
        counts.settled(verdict)
        reporter.settled(verdict)
    }

    private fun observed(): Reading {
        val probability = ledger.totals().probability(config.multiplier)
        val isNow = probability > 0.0
        val transition = when (isNow == isThrottling) {
            true -> Transition.None
            false -> Transition.Started.takeIf { isNow } ?: Transition.Stopped
        }
        isThrottling = isNow
        return Reading(probability, transition)
    }

    private fun isDrawnBelow(probability: Double): Boolean {
        if (probability <= 0.0) return false
        val draw = entropy.nextFraction(reporter.log)
        reporter.log.flush()
        return draw < probability
    }
}
