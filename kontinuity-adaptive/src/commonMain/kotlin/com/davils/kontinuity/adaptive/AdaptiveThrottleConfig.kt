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
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SUBJECT: String = "adaptive throttle configuration"

/**
 * How an [AdaptiveThrottle] decides to reject calls locally, after the client-side throttling of Google's book on
 * site reliability engineering, chapter "Handling Overload".
 *
 * A configuration is an immutable value, validated when it is built and safe to share between throttles and threads.
 * Every value has a hard ceiling that no configuration exceeds, so the window holds a bounded number of buckets.
 *
 * @since 1.4.0
 */
public class AdaptiveThrottleConfig internal constructor(builder: AdaptiveThrottleConfigBuilder) : Validatable {
    /**
     * The multiplier K of the accepts: the throttle rejects locally once the requests of the window exceed K times
     * its accepts. 2.0 by default, from [MIN_MULTIPLIER] to [HARD_MULTIPLIER]; a smaller K throttles sooner.
     *
     * @since 1.4.0
     */
    public val multiplier: Double = builder.multiplier

    /**
     * How long the throttle remembers requests and accepts: two minutes by default, from [MIN_WINDOW] to
     * [HARD_WINDOW], measured with the time source of the environment.
     *
     * @since 1.4.0
     */
    public val window: Duration = builder.window

    /**
     * How many buckets the window slides by: 10 by default, from 1 to [HARD_BUCKETS]; the oldest bucket leaves the
     * window as a whole.
     *
     * @since 1.4.0
     */
    public val buckets: Int = builder.buckets

    /**
     * Which failures of a call [AdaptiveThrottle.execute] counts as rejected by the service, such as an answer that
     * it is overloaded: those this filter records, and every call refused by another component of kontinuity. Every
     * other failure counts as accepted, because the service handled the call. By default only a
     * [CallTimeoutException] counts as rejected.
     *
     * @since 1.4.0
     */
    public val rejections: FailureFilter = builder.rejections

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
        inRange(property = ::multiplier, value = multiplier, range = MIN_MULTIPLIER..HARD_MULTIPLIER)
        inRange(property = ::window, value = window, range = MIN_WINDOW..HARD_WINDOW)
        inRange(property = ::buckets, value = buckets, range = 1..HARD_BUCKETS)
    }

    /**
     * Shows every value.
     *
     * @return the configuration as text.
     * @since 1.4.0
     */
    override fun toString(): String = "AdaptiveThrottleConfig(multiplier=$multiplier, window=$window, " +
        "buckets=$buckets, rejections=$rejections)"

    /**
     * The bounds and the default configuration.
     *
     * @since 1.4.0
     */
    public companion object {
        /**
         * The smallest multiplier: 1, below which the throttle would reject calls of a healthy service.
         *
         * @since 1.4.0
         */
        public const val MIN_MULTIPLIER: Double = 1.0

        /**
         * The largest multiplier: 10.
         *
         * @since 1.4.0
         */
        public const val HARD_MULTIPLIER: Double = 10.0

        /**
         * The shortest window: one second.
         *
         * @since 1.4.0
         */
        public val MIN_WINDOW: Duration = 1.seconds

        /**
         * The longest window: one hour.
         *
         * @since 1.4.0
         */
        public val HARD_WINDOW: Duration = 1.hours

        /**
         * The most buckets of a window: 120.
         *
         * @since 1.4.0
         */
        public const val HARD_BUCKETS: Int = 120

        internal const val DEFAULT_MULTIPLIER: Double = 2.0
        internal const val DEFAULT_BUCKETS: Int = 10
        internal val DEFAULT_WINDOW: Duration = 2.minutes
        internal val DEFAULT_REJECTIONS: FailureFilter = failures { record<CallTimeoutException>() }

        /**
         * The default configuration: K of 2, a window of two minutes in 10 buckets and timeouts as rejections.
         *
         * @since 1.4.0
         */
        public val Default: AdaptiveThrottleConfig = AdaptiveThrottleConfig(AdaptiveThrottleConfigBuilder())
    }
}
