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

import com.davils.kontinuity.adaptive.internal.LimiterCore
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
 * An adaptive concurrency limiter: it lets at most [limit] calls run at once and finds the limit from the latency
 * and the drops of the calls, after Netflix's concurrency-limits library, and it sheds the calls of the least
 * important criticality first.
 *
 * Create one with `concurrencyLimiter("api") { algorithm = gradient2Limit(initial = 64, min = 16, max = 1024) }`.
 * [tryAcquire] decides at once, without a lock and without ever waiting: a call of a criticality is admitted while
 * the calls in flight stay below `limit × share` of [ConcurrencyLimiterConfig.shares]; a refused call never queues.
 * A call ends with [LimiterPermit.succeeded], [LimiterPermit.dropped] or [LimiterPermit.ignored]; the latencies and
 * drops of a window of [ConcurrencyLimiterConfig.window] go to the [LimitAlgorithm] under a short lock, at the end of
 * the window, so the limiter needs no timer and starts no coroutine. The limit always stays within the bounds of its
 * algorithm.
 *
 * Every request is counted exactly once in [snapshot]. The cancellation of a caller of [execute] is rethrown and ends
 * its permit as ignored, never as a drop. A limiter is safe to use from many coroutines and threads at once and works
 * the same on the JVM and on WebAssembly. Reading [limit], [inFlight] or [snapshot] changes nothing.
 *
 * @property name the name of the limiter.
 * @property config the configuration.
 * @param environment the environment of the limiter.
 * @since 1.4.0
 */
public class ConcurrencyLimiter internal constructor(
    override val name: InstanceName,
    public val config: ConcurrencyLimiterConfig,
    environment: Environment,
) : Stage {
    private val core: LimiterCore = LimiterCore(name, config, environment)

    override val kind: ResilienceKind get() = ResilienceKind.ConcurrencyLimiter

    /**
     * The current limit of the calls in flight, from the lowest to the highest limit of the algorithm.
     *
     * @since 1.4.0
     */
    public val limit: Int get() = core.limit

    /**
     * The calls that hold a permit right now; never below zero.
     *
     * @since 1.4.0
     */
    public val inFlight: Int get() = core.inFlight

    /**
     * The events of the limiter, hot and without replay; a slow collector loses the oldest events.
     *
     * @since 1.4.0
     */
    public val events: Flow<ConcurrencyLimiterEvent> get() = core.events

    /**
     * Returns the limit, the calls in flight and the totals of the limiter at this moment.
     *
     * @return the snapshot.
     * @since 1.4.0
     */
    public fun snapshot(): ConcurrencyLimiterSnapshot = core.snapshot()

    /**
     * Asks for a permit for a call of [criticality]; never waits and never locks.
     *
     * @param criticality the criticality of the call; [Criticality.Critical] by default.
     * @return the permit, which must be ended, or null if the calls in flight reached the share of the limit of
     *   [criticality]; a refusal counts as rejected.
     * @since 1.4.0
     */
    public fun tryAcquire(criticality: Criticality = Criticality.Critical): LimiterPermit? =
        core.tryAcquire(criticality)

    /**
     * Runs [block] as a call of [Criticality.Critical]; see the other [execute].
     *
     * @param T the type of the result.
     * @param block the protected call.
     * @return the result of [block].
     * @throws ConcurrencyLimitExceededException if the limiter refuses the call.
     * @throws Throwable what [block] throws.
     * @since 1.4.0
     */
    override suspend fun <T> execute(block: suspend () -> T): T = execute(Criticality.Critical, block)

    /**
     * Runs [block] while it holds a permit for a call of [criticality] and ends the permit however [block] ends: a
     * result is a latency sample of the whole call, a failure that [ConcurrencyLimiterConfig.drops] records or that
     * another component of kontinuity refused is a drop, and any other failure or the cancellation of the caller is
     * ignored.
     *
     * @param T the type of the result.
     * @param criticality the criticality of the call.
     * @param block the protected call.
     * @return the result of [block].
     * @throws ConcurrencyLimitExceededException if the limiter refuses the call.
     * @throws Throwable what [block] throws.
     * @since 1.4.0
     */
    public suspend fun <T> execute(criticality: Criticality, block: suspend () -> T): T {
        val permit = core.tryAcquire(criticality) ?: throw ConcurrencyLimitExceededException(name, criticality)
        try {
            val result = attempted { block() }
            settle(permit, result.exceptionOrNull())
            return result.getOrThrow()
        } finally {
            permit.ignored()
        }
    }

    /**
     * Shows the name and the current limit.
     *
     * @return the limiter as text.
     * @since 1.4.0
     */
    override fun toString(): String = "ConcurrencyLimiter($name, limit=$limit)"

    private fun settle(permit: LimiterPermit, failure: Throwable?) {
        if (failure == null) {
            permit.succeeded(permit.held)
            return
        }
        val isRejection = failure.rejectionOrNull() != null
        val isDrop = isRejection || config.drops.verdictOf(failure, core.reporter.log) == FailureVerdict.Recorded
        if (isDrop) permit.dropped()
    }
}
