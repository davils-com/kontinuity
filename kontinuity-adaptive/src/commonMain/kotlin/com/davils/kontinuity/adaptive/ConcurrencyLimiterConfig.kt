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

package com.davils.kontinuity.adaptive

import com.davils.kontinuity.core.CallTimeoutException
import com.davils.kontinuity.core.filter.FailureFilter
import com.davils.kontinuity.core.filter.failures
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.inRange
import com.davils.kore.core.validation.validateOrThrow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private const val SUBJECT: String = "concurrency limiter configuration"

/**
 * How a [ConcurrencyLimiter] finds its limit and divides it between the criticalities of its calls.
 *
 * A configuration is an immutable value, validated when it is built and safe to share between limiters and threads.
 * Every value has a hard ceiling that no configuration exceeds.
 *
 * @since 1.4.0
 */
public class ConcurrencyLimiterConfig internal constructor(builder: ConcurrencyLimiterConfigBuilder) : Validatable {
    /**
     * How the limit is found: [gradient2Limit] with its defaults by default.
     *
     * @since 1.4.0
     */
    public val algorithm: LimitAlgorithm = builder.algorithm

    /**
     * How much of the limit each criticality may fill: [CriticalityShares.Default] by default.
     *
     * @since 1.4.0
     */
    public val shares: CriticalityShares = builder.shares

    /**
     * How long the limiter collects samples before it hands them to [algorithm] as one window: 100 milliseconds by
     * default, from [MIN_WINDOW] to [HARD_WINDOW]. A window ends with the first sample after it is over, once it holds
     * [minWindowSamples] latencies or a drop, so a quiet limiter keeps collecting and needs no timer.
     *
     * @since 1.4.0
     */
    public val window: Duration = builder.window

    /**
     * How many latencies a window needs before it ends without a drop: 10 by default, from 1 to
     * [HARD_WINDOW_SAMPLES].
     *
     * @since 1.4.0
     */
    public val minWindowSamples: Int = builder.minWindowSamples

    /**
     * Which failures of a call [ConcurrencyLimiter.execute] reports as drops, the sign of an overloaded service:
     * those this filter records, and every call refused by another component of kontinuity. Every other failure ends
     * the call as ignored, without a sample. By default only a [CallTimeoutException] is a drop.
     *
     * @since 1.4.0
     */
    public val drops: FailureFilter = builder.drops

    init {
        validateOrThrow(SUBJECT)
    }

    /**
     * Checks every value against its bounds.
     *
     * @receiver the validation that collects the violations.
     * @since 1.4.0
     */
    override fun ValidationScope.validate() {
        inRange(property = ::window, value = window, range = MIN_WINDOW..HARD_WINDOW)
        inRange(property = ::minWindowSamples, value = minWindowSamples, range = 1..HARD_WINDOW_SAMPLES)
    }

    /**
     * Shows every value.
     *
     * @return the configuration as text.
     * @since 1.4.0
     */
    override fun toString(): String = "ConcurrencyLimiterConfig(algorithm=$algorithm, shares=$shares, " +
        "window=$window, minWindowSamples=$minWindowSamples, drops=$drops)"

    /**
     * The bounds and the default configuration.
     *
     * @since 1.4.0
     */
    public companion object {
        /**
         * The shortest window: one millisecond.
         *
         * @since 1.4.0
         */
        public val MIN_WINDOW: Duration = 1.milliseconds

        /**
         * The longest window: one minute.
         *
         * @since 1.4.0
         */
        public val HARD_WINDOW: Duration = 1.minutes

        /**
         * The most latencies a window may need: 10,000.
         *
         * @since 1.4.0
         */
        public const val HARD_WINDOW_SAMPLES: Int = 10_000

        internal const val DEFAULT_WINDOW_SAMPLES: Int = 10
        internal val DEFAULT_WINDOW: Duration = 100.milliseconds
        internal val DEFAULT_DROPS: FailureFilter = failures { record<CallTimeoutException>() }

        /**
         * The default configuration: Gradient2 with its defaults, the default shares, windows of 100 milliseconds and
         * 10 latencies, and timeouts as drops.
         *
         * @since 1.4.0
         */
        public val Default: ConcurrencyLimiterConfig = ConcurrencyLimiterConfig(ConcurrencyLimiterConfigBuilder())
    }
}
