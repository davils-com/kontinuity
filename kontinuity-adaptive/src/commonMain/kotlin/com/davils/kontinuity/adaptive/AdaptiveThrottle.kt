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

package com.davils.kontinuity.adaptive

import com.davils.kontinuity.adaptive.internal.ThrottleCore
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.Stage
import com.davils.kontinuity.core.filter.FailureVerdict
import com.davils.kontinuity.core.rejectionOrNull
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.core.failure.attempted
import kotlinx.coroutines.flow.Flow

/**
 * A client-side adaptive throttle after Google's book on site reliability engineering, chapter "Handling Overload":
 * it rejects calls locally with the probability `max(0, (requests - K × accepts) / (requests + 1))`, so that a client
 * of an overloaded service stops sending most of the calls the service would refuse anyway.
 *
 * Create one with `adaptiveThrottle("payments") { multiplier = 2.0; window = 2.minutes }`. Requests and accepts are
 * counted in a window that slides by buckets on the time source of the environment; a local rejection counts as a
 * request, so a client that rejects everything still lets a share of its calls through and learns when the service
 * recovers. A call of [Criticality.CriticalPlus] is never rejected locally but is counted like any other. The random
 * draw comes from the entropy of the environment, secure randomness by default, so no caller can predict which call
 * is rejected; a failing entropy is contained and secure randomness takes its place.
 *
 * A throttle never waits and starts no coroutine; its counts live under a short lock. Every request is counted exactly
 * once in [snapshot]. The cancellation of a caller of [execute] is rethrown and counts nothing. A throttle is safe to
 * use from many coroutines and threads at once and works the same on the JVM and on WebAssembly. Reading
 * [probability] or [snapshot] changes nothing.
 *
 * @property name the name of the throttle.
 * @property config the configuration.
 * @param environment the environment of the throttle.
 * @since 1.4.0
 */
public class AdaptiveThrottle internal constructor(
    override val name: InstanceName,
    public val config: AdaptiveThrottleConfig,
    environment: Environment,
) : Stage {
    private val core: ThrottleCore = ThrottleCore(name, config, environment)

    override val kind: ResilienceKind get() = ResilienceKind.Throttle

    /**
     * The probability with which the throttle would reject a call locally right now, from 0 to below 1.
     *
     * @since 1.4.0
     */
    public val probability: Double get() = core.probability

    /**
     * The events of the throttle, hot and without replay; a slow collector loses the oldest events.
     *
     * @since 1.4.0
     */
    public val events: Flow<ThrottleEvent> get() = core.events

    /**
     * Returns the window and the totals of the throttle at this moment.
     *
     * @return the snapshot.
     * @since 1.4.0
     */
    public fun snapshot(): ThrottleSnapshot = core.snapshot()

    /**
     * Asks for a permit for a call of [criticality]; never waits.
     *
     * @param criticality the criticality of the call; [Criticality.Critical] by default.
     * @return the permit, which should be ended with the answer of the service, or null if the throttle rejects the
     *   call locally; a local rejection counts as a request.
     * @since 1.4.0
     */
    public fun tryAcquire(criticality: Criticality = Criticality.Critical): ThrottlePermit? =
        core.tryAcquire(criticality)

    /**
     * Runs [block] as a call of [Criticality.Critical]; see the other [execute].
     *
     * @param T the type of the result.
     * @param block the protected call.
     * @return the result of [block].
     * @throws ThrottledException if the throttle rejects the call locally.
     * @throws Throwable what [block] throws.
     * @since 1.4.0
     */
    override suspend fun <T> execute(block: suspend () -> T): T = execute(Criticality.Critical, block)

    /**
     * Runs [block] unless the throttle rejects it locally and counts how the service answered: a result or a failure
     * of the call itself is accepted, a failure that [AdaptiveThrottleConfig.rejections] records or that another
     * component of kontinuity refused is rejected, and the cancellation of the caller counts nothing.
     *
     * @param T the type of the result.
     * @param criticality the criticality of the call.
     * @param block the protected call.
     * @return the result of [block].
     * @throws ThrottledException if the throttle rejects the call locally.
     * @throws Throwable what [block] throws.
     * @since 1.4.0
     */
    public suspend fun <T> execute(criticality: Criticality, block: suspend () -> T): T {
        val permit = core.tryAcquire(criticality) ?: throw ThrottledException(name, criticality)
        try {
            val result = attempted { block() }
            settle(permit, result.exceptionOrNull())
            return result.getOrThrow()
        } finally {
            permit.ignored()
        }
    }

    /**
     * Shows the name and the multiplier.
     *
     * @return the throttle as text.
     * @since 1.4.0
     */
    override fun toString(): String = "AdaptiveThrottle($name, multiplier=${config.multiplier})"

    private fun settle(permit: ThrottlePermit, failure: Throwable?) {
        if (failure == null) {
            permit.accepted()
            return
        }
        val isRejection = failure.rejectionOrNull() != null
        val isRefused = isRejection ||
            config.rejections.verdictOf(failure, core.reporter.log) == FailureVerdict.Recorded
        if (isRefused) permit.rejected()
        permit.accepted()
    }
}
