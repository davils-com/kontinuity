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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kontinuity.adaptive

import com.davils.kontinuity.adaptive.internal.LimiterCore
import com.davils.kontinuity.adaptive.internal.Outcome
import com.davils.kore.core.concurrency.Criticality
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration

/**
 * The admission of one call by a [ConcurrencyLimiter], for callers that run the call themselves and tell the limiter
 * how it ended; [ConcurrencyLimiter.execute] uses it, too.
 *
 * A permit ends exactly once, with the first of [succeeded], [dropped] or [ignored]; every later call is ignored, so
 * a permit can be ended in a `finally` block and from several threads at once without ever freeing a place it does
 * not hold. A permit that never ends keeps its place for good; end every permit.
 *
 * @since 1.4.0
 */
public class LimiterPermit internal constructor(
    private val core: LimiterCore,
    criticality: Criticality,
    internal val admittedInFlight: Int,
    private val since: ComparableTimeMark,
) {
    private val ended = AtomicBoolean(false)

    /**
     * The criticality the call was admitted with.
     *
     * @since 1.4.0
     */
    public val criticality: Criticality = criticality

    /**
     * Whether the permit has ended.
     *
     * @since 1.4.0
     */
    public val isReleased: Boolean get() = ended.load()

    /**
     * How long the permit has been held so far, measured with the time source of the environment.
     *
     * @since 1.4.0
     */
    public val held: Duration get() = since.elapsedNow()

    /**
     * Ends the permit of a call that the service handled in [latency]; the latency is a sample of the algorithm.
     *
     * A negative or infinite [latency] is no sample: the permit then ends as [ignored], and never throws.
     *
     * @param latency how long the service took, such as the time of the handler alone.
     * @since 1.4.0
     */
    public fun succeeded(latency: Duration) {
        val isSample = latency >= Duration.ZERO && latency.isFinite()
        end(outcome = Outcome.Succeeded.takeIf { isSample } ?: Outcome.Ignored, latency = latency)
    }

    /**
     * Ends the permit of a call the service dropped or refused because it was overloaded, such as a timeout or an
     * answer that it is overloaded; the drop lowers the limit at the end of the window.
     *
     * @since 1.4.0
     */
    public fun dropped() {
        end(outcome = Outcome.Dropped, latency = held)
    }

    /**
     * Ends the permit of a call that tells nothing about the load of the service, such as a call its caller cancelled
     * or one that failed for its own reasons; it frees its place and is no sample.
     *
     * @since 1.4.0
     */
    public fun ignored() {
        end(outcome = Outcome.Ignored, latency = held)
    }

    /**
     * Shows the criticality and whether the permit has ended.
     *
     * @return the permit as text.
     * @since 1.4.0
     */
    override fun toString(): String = "LimiterPermit(${core.name}, ${criticality.token}, released=$isReleased)"

    private fun end(outcome: Outcome, latency: Duration) {
        if (ended.compareAndSet(expectedValue = false, newValue = true)) core.settle(this, outcome, latency)
    }
}
