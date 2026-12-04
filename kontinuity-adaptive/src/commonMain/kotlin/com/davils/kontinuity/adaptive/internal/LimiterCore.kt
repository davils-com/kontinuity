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

@file:OptIn(DavilsInternal::class, ExperimentalAtomicApi::class)

package com.davils.kontinuity.adaptive.internal

import com.davils.kontinuity.adaptive.ConcurrencyLimiterConfig
import com.davils.kontinuity.adaptive.ConcurrencyLimiterEvent
import com.davils.kontinuity.adaptive.ConcurrencyLimiterSnapshot
import com.davils.kontinuity.adaptive.LimitAlgorithm
import com.davils.kontinuity.adaptive.LimiterPermit
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.log.InstanceLog
import com.davils.kontinuity.core.telemetry.EventSink
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard
import kotlinx.coroutines.flow.Flow
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class LimiterCore(
    val name: InstanceName,
    private val config: ConcurrencyLimiterConfig,
    environment: Environment,
) {
    private val sink: EventSink<ConcurrencyLimiterEvent> = EventSink(environment, ConcurrencyLimiterEvent.TOPIC)
    private val guard: Guard = guard()
    private val calls: AtomicInt = AtomicInt(0)
    private val estimator: Estimator = estimatorOf(config.algorithm)
    private val isAdaptive: Boolean = config.algorithm !is LimitAlgorithm.Fixed
    private val window: SampleWindow = SampleWindow(
        length = config.window,
        minSamples = config.minWindowSamples,
        timeSource = environment.timeSource,
    )
    private val thresholds: AtomicReference<Thresholds> =
        AtomicReference(Thresholds(config.algorithm.initial, config.shares))
    private val counts: LimiterCounts = LimiterCounts()
    val timeSource: TimeSource.WithComparableMarks = environment.timeSource
    val reporter: LimiterReporter = LimiterReporter(
        name = name,
        sink = sink,
        meters = environment.meters?.let { registry -> LimiterMeters(registry, name) },
        log = InstanceLog(environment, ResilienceKind.ConcurrencyLimiter, name),
        inFlight = calls::load,
    )

    val events: Flow<ConcurrencyLimiterEvent> get() = sink.events

    val limit: Int get() = thresholds.load().limit

    val inFlight: Int get() = calls.load()

    init {
        reporter.limit(limit)
    }

    fun snapshot(): ConcurrencyLimiterSnapshot = counts.snapshot(limit = limit, inFlight = inFlight)

    fun tryAcquire(criticality: Criticality): LimiterPermit? {
        val current = thresholds.load()
        val threshold = current.of(criticality)
        while (true) {
            val seen = calls.load()
            if (seen >= threshold) return rejected(criticality, current.limit, seen)
            if (calls.compareAndSet(expectedValue = seen, newValue = seen + 1)) return admitted(criticality, seen + 1)
        }
    }

    fun settle(permit: LimiterPermit, outcome: Outcome, latency: Duration) {
        calls.decrementAndFetch()
        counts.settled(outcome)
        val change = sampled(outcome = outcome, latency = latency, inFlight = permit.admittedInFlight)
        reporter.settled(outcome = outcome, criticality = permit.criticality, duration = latency)
        if (change != null) reporter.changed(change)
    }

    private fun rejected(criticality: Criticality, limit: Int, seen: Int): LimiterPermit? {
        counts.rejected()
        reporter.rejected(criticality = criticality, limit = limit, seen = seen)
        return null
    }

    private fun admitted(criticality: Criticality, admittedInFlight: Int): LimiterPermit {
        counts.admitted()
        reporter.admitted(criticality)
        return LimiterPermit(
            core = this,
            criticality = criticality,
            admittedInFlight = admittedInFlight,
            since = timeSource.markNow(),
        )
    }

    private fun sampled(outcome: Outcome, latency: Duration, inFlight: Int): LimitChange? {
        val isSample = isAdaptive && outcome != Outcome.Ignored
        if (!isSample) return null
        return guard.locked {
            val closed = when (outcome) {
                Outcome.Succeeded -> window.succeeded(latency, inFlight)
                Outcome.Dropped, Outcome.Ignored -> window.dropped(inFlight)
            }
            closed?.let(::estimated)
        }
    }

    private fun estimated(sample: WindowSample): LimitChange? {
        val previous = thresholds.load().limit
        estimator.update(sample)
        val estimate = estimator.estimate.toInt()
        val next = estimate.coerceIn(minimumValue = config.algorithm.min, maximumValue = config.algorithm.max)
        if (next == previous) return null
        thresholds.store(Thresholds(next, config.shares))
        return LimitChange(previous = previous, limit = next)
    }
}
