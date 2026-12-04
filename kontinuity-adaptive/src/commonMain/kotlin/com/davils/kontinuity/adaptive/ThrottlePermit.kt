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

import com.davils.kontinuity.adaptive.internal.ThrottleCore
import com.davils.kontinuity.adaptive.internal.Verdict
import com.davils.kore.core.concurrency.Criticality
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * The admission of one call by an [AdaptiveThrottle], for callers that send the call themselves and tell the throttle
 * how the service answered; [AdaptiveThrottle.execute] uses it, too.
 *
 * A permit ends exactly once, with the first of [accepted], [rejected] or [ignored]; every later call is ignored. A
 * permit that never ends is never counted, as if the call had not been made.
 *
 * @since 1.4.0
 */
public class ThrottlePermit internal constructor(
    private val core: ThrottleCore,
    criticality: Criticality,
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
     * Counts a request the service accepted, whatever its answer, as long as it was no refusal for overload.
     *
     * @since 1.4.0
     */
    public fun accepted() {
        end(Verdict.Accepted)
    }

    /**
     * Counts a request the service refused for overload, such as a timeout or an answer that it is overloaded.
     *
     * @since 1.4.0
     */
    public fun rejected() {
        end(Verdict.Rejected)
    }

    /**
     * Counts nothing, for a call that never reached the service, such as one its caller cancelled first.
     *
     * @since 1.4.0
     */
    public fun ignored() {
        end(Verdict.Ignored)
    }

    /**
     * Shows the criticality and whether the permit has ended.
     *
     * @return the permit as text.
     * @since 1.4.0
     */
    override fun toString(): String = "ThrottlePermit(${core.name}, ${criticality.token}, released=$isReleased)"

    private fun end(verdict: Verdict) {
        if (ended.compareAndSet(expectedValue = false, newValue = true)) core.settle(verdict)
    }
}
