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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.atMost
import com.davils.kore.core.validation.inRange
import com.davils.kore.core.validation.positive
import com.davils.kore.core.validation.validateOrThrow
import kotlin.reflect.KProperty0
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

private const val SUBJECT: String = "limit algorithm"
private const val HASH_FACTOR: Int = 31

/**
 * How a [ConcurrencyLimiter] finds its limit: a fixed number, or an estimate that follows the latency and the drops
 * of the protected service, after the limits of Netflix's concurrency-limits library.
 *
 * An adaptive algorithm learns from samples: every call that ends with [LimiterPermit.succeeded] gives its latency,
 * every call that ends with [LimiterPermit.dropped] tells of overload. The limiter collects the samples of a window,
 * see [ConcurrencyLimiterConfig.window], and hands the window to the algorithm once it is over; an algorithm never
 * runs a timer. The limit always stays within [min] and [max], which never exceed [HARD_LIMIT], whatever the samples
 * say, so neither a slow nor a lying service can drive it out of its bounds.
 *
 * An algorithm is an immutable value, validated when it is created and safe to share; each limiter keeps the state
 * of its own estimate.
 *
 * @since 1.4.0
 */
public sealed interface LimitAlgorithm : Validatable {
    /**
     * The limit the limiter starts with, from [min] to [max].
     *
     * @since 1.4.0
     */
    public val initial: Int

    /**
     * The lowest limit, at least 1.
     *
     * @since 1.4.0
     */
    public val min: Int

    /**
     * The highest limit, at most [HARD_LIMIT].
     *
     * @since 1.4.0
     */
    public val max: Int

    /**
     * A limit that never changes; samples are counted but never move it.
     *
     * @property limit the limit, from 1 to [HARD_LIMIT].
     * @since 1.4.0
     */
    public class Fixed internal constructor(public val limit: Int) : LimitAlgorithm {
        override val initial: Int get() = limit
        override val min: Int get() = limit
        override val max: Int get() = limit

        init {
            validateOrThrow(SUBJECT)
        }

        /**
         * Checks that [limit] is from 1 to [HARD_LIMIT].
         *
         * @receiver the validation that collects the violations.
         * @since 1.4.0
         */
        override fun ValidationScope.validate() {
            inRange(property = ::limit, value = limit, range = 1..HARD_LIMIT)
        }

        /**
         * Tells whether [other] is a fixed limit of the same size.
         *
         * @param other the object to compare with.
         * @return true if [other] is equal.
         * @since 1.4.0
         */
        override fun equals(other: Any?): Boolean = other is Fixed && other.limit == limit

        /**
         * Returns a hash of the limit.
         *
         * @return the hash.
         * @since 1.4.0
         */
        override fun hashCode(): Int = limit

        /**
         * Shows the limit.
         *
         * @return the algorithm as text.
         * @since 1.4.0
         */
        override fun toString(): String = "Fixed($limit)"
    }

    /**
     * Additive increase, multiplicative decrease: a window without a drop whose average latency stays within
     * [timeout] raises the limit by one while the calls in flight used at least half of it; a window with a drop or a
     * slower average multiplies the limit by [backoff].
     *
     * @property initial the first limit, from [min] to [max].
     * @property min the lowest limit, at least 1.
     * @property max the highest limit, at most [HARD_LIMIT].
     * @property backoff the factor of a decrease, from [MIN_BACKOFF] to [MAX_BACKOFF].
     * @property timeout the average latency above which a window counts as overloaded, positive and at most
     *   [HARD_TIMEOUT].
     * @since 1.4.0
     */
    public class Aimd internal constructor(
        override val initial: Int,
        override val min: Int,
        override val max: Int,
        public val backoff: Double,
        public val timeout: Duration,
    ) : LimitAlgorithm {
        init {
            validateOrThrow(SUBJECT)
        }

        /**
         * Checks the bounds of every value.
         *
         * @receiver the validation that collects the violations.
         * @since 1.4.0
         */
        override fun ValidationScope.validate() {
            bounds(initial = ::initial, min = ::min, max = ::max)
            inRange(property = ::backoff, value = backoff, range = MIN_BACKOFF..MAX_BACKOFF)
            positive(::timeout, timeout)
            atMost(property = ::timeout, value = timeout, maximum = HARD_TIMEOUT)
        }

        /**
         * Tells whether [other] is an AIMD algorithm with the same values.
         *
         * @param other the object to compare with.
         * @return true if [other] is equal.
         * @since 1.4.0
         */
        override fun equals(other: Any?): Boolean = other is Aimd &&
            sameBounds(other) &&
            other.backoff == backoff &&
            other.timeout == timeout

        /**
         * Returns a hash of the values.
         *
         * @return the hash.
         * @since 1.4.0
         */
        override fun hashCode(): Int {
            val head = boundsHash() * HASH_FACTOR + backoff.hashCode()
            return head * HASH_FACTOR + timeout.hashCode()
        }

        /**
         * Shows the values.
         *
         * @return the algorithm as text.
         * @since 1.4.0
         */
        override fun toString(): String =
            "Aimd(initial=$initial, min=$min, max=$max, backoff=$backoff, timeout=$timeout)"
    }

    /**
     * TCP Vegas: the limit follows the estimated queue, the share of the limit that waits because the average
     * latency of a window exceeds the lowest latency seen. A short queue raises the limit, a long queue or a drop
     * lowers it, each by a step that grows with the logarithm of the limit. Every [probeMultiplier] times the limit
     * windows, the lowest latency is measured anew, so that a service that became slower for good is learned.
     *
     * @property initial the first limit, from [min] to [max].
     * @property min the lowest limit, at least 1.
     * @property max the highest limit, at most [HARD_LIMIT].
     * @property smoothing how much of a new estimate is taken per window, from [MIN_SMOOTHING] to 1.
     * @property probeMultiplier how many windows per unit of the limit pass between two probes of the lowest
     *   latency, from 1 to [HARD_PROBE_MULTIPLIER].
     * @since 1.4.0
     */
    public class Vegas internal constructor(
        override val initial: Int,
        override val min: Int,
        override val max: Int,
        public val smoothing: Double,
        public val probeMultiplier: Int,
    ) : LimitAlgorithm {
        init {
            validateOrThrow(SUBJECT)
        }

        /**
         * Checks the bounds of every value.
         *
         * @receiver the validation that collects the violations.
         * @since 1.4.0
         */
        override fun ValidationScope.validate() {
            bounds(initial = ::initial, min = ::min, max = ::max)
            inRange(property = ::smoothing, value = smoothing, range = MIN_SMOOTHING..1.0)
            inRange(property = ::probeMultiplier, value = probeMultiplier, range = 1..HARD_PROBE_MULTIPLIER)
        }

        /**
         * Tells whether [other] is a Vegas algorithm with the same values.
         *
         * @param other the object to compare with.
         * @return true if [other] is equal.
         * @since 1.4.0
         */
        override fun equals(other: Any?): Boolean = other is Vegas &&
            sameBounds(other) &&
            other.smoothing == smoothing &&
            other.probeMultiplier == probeMultiplier

        /**
         * Returns a hash of the values.
         *
         * @return the hash.
         * @since 1.4.0
         */
        override fun hashCode(): Int {
            val head = boundsHash() * HASH_FACTOR + smoothing.hashCode()
            return head * HASH_FACTOR + probeMultiplier
        }

        /**
         * Shows the values.
         *
         * @return the algorithm as text.
         * @since 1.4.0
         */
        override fun toString(): String =
            "Vegas(initial=$initial, min=$min, max=$max, smoothing=$smoothing, probeMultiplier=$probeMultiplier)"
    }

    /**
     * Gradient2: the limit follows the gradient between a long-term average of the latency, over [longWindow]
     * windows, and the average latency of the last window. While the last window is at most [tolerance] times slower
     * than the long-term average, the limit grows by the [queue] it allows; a slower window shrinks it by the
     * gradient, at most by half, and a window with a drop shrinks it as the slowest gradient does. [smoothing] takes
     * only part of each new estimate. A window whose calls in flight used less than half of the limit never raises
     * it, so a quiet service keeps its limit.
     *
     * In a service whose latency only grows by queueing, the limit settles near the capacity of the service once the
     * queue of the service is short or bounded; [tolerance] decides how much queueing the limit accepts first.
     *
     * @property initial the first limit, from [min] to [max].
     * @property min the lowest limit, at least 1.
     * @property max the highest limit, at most [HARD_LIMIT].
     * @property tolerance how much slower than the long-term average a window may be before the limit shrinks, from 1
     *   to [HARD_TOLERANCE].
     * @property smoothing how much of a new estimate is taken per window, from [MIN_SMOOTHING] to 1.
     * @property longWindow how many windows the long-term average spans, from [MIN_LONG_WINDOW] to
     *   [HARD_LONG_WINDOW].
     * @property queue how many calls above the limit the estimate allows to queue.
     * @since 1.4.0
     */
    public class Gradient2 internal constructor(
        override val initial: Int,
        override val min: Int,
        override val max: Int,
        public val tolerance: Double,
        public val smoothing: Double,
        public val longWindow: Int,
        public val queue: Headroom,
    ) : LimitAlgorithm {
        init {
            validateOrThrow(SUBJECT)
        }

        /**
         * Checks the bounds of every value.
         *
         * @receiver the validation that collects the violations.
         * @since 1.4.0
         */
        override fun ValidationScope.validate() {
            bounds(initial = ::initial, min = ::min, max = ::max)
            inRange(property = ::tolerance, value = tolerance, range = 1.0..HARD_TOLERANCE)
            inRange(property = ::smoothing, value = smoothing, range = MIN_SMOOTHING..1.0)
            inRange(property = ::longWindow, value = longWindow, range = MIN_LONG_WINDOW..HARD_LONG_WINDOW)
        }

        /**
         * Tells whether [other] is a Gradient2 algorithm with the same values.
         *
         * @param other the object to compare with.
         * @return true if [other] is equal.
         * @since 1.4.0
         */
        override fun equals(other: Any?): Boolean = other is Gradient2 &&
            sameBounds(other) &&
            other.tolerance == tolerance &&
            other.smoothing == smoothing &&
            other.longWindow == longWindow &&
            other.queue == queue

        /**
         * Returns a hash of the values.
         *
         * @return the hash.
         * @since 1.4.0
         */
        override fun hashCode(): Int {
            val head = (boundsHash() * HASH_FACTOR + tolerance.hashCode()) * HASH_FACTOR + smoothing.hashCode()
            return (head * HASH_FACTOR + longWindow) * HASH_FACTOR + queue.hashCode()
        }

        /**
         * Shows the values.
         *
         * @return the algorithm as text.
         * @since 1.4.0
         */
        override fun toString(): String = "Gradient2(initial=$initial, min=$min, max=$max, tolerance=$tolerance, " +
            "smoothing=$smoothing, longWindow=$longWindow, queue=$queue)"
    }

    /**
     * The hard ceilings and the bounds of the algorithms.
     *
     * @since 1.4.0
     */
    public companion object {
        /**
         * The highest limit of any algorithm: 100,000 calls in flight.
         *
         * @since 1.4.0
         */
        public const val HARD_LIMIT: Int = 100_000

        /**
         * The smallest factor of a decrease of [Aimd]: 0.5.
         *
         * @since 1.4.0
         */
        public const val MIN_BACKOFF: Double = 0.5

        /**
         * The largest factor of a decrease of [Aimd]: 0.99.
         *
         * @since 1.4.0
         */
        public const val MAX_BACKOFF: Double = 0.99

        /**
         * The longest timeout of [Aimd]: one hour.
         *
         * @since 1.4.0
         */
        public val HARD_TIMEOUT: Duration = 1.hours

        /**
         * The smallest smoothing of [Vegas] and [Gradient2]: 0.01.
         *
         * @since 1.4.0
         */
        public const val MIN_SMOOTHING: Double = 0.01

        /**
         * The largest probe multiplier of [Vegas]: 1,000.
         *
         * @since 1.4.0
         */
        public const val HARD_PROBE_MULTIPLIER: Int = 1_000

        /**
         * The largest tolerance of [Gradient2]: 10.
         *
         * @since 1.4.0
         */
        public const val HARD_TOLERANCE: Double = 10.0

        /**
         * The shortest long-term window of [Gradient2]: 10 windows.
         *
         * @since 1.4.0
         */
        public const val MIN_LONG_WINDOW: Int = 10

        /**
         * The longest long-term window of [Gradient2]: 100,000 windows.
         *
         * @since 1.4.0
         */
        public const val HARD_LONG_WINDOW: Int = 100_000
    }
}

private fun ValidationScope.bounds(initial: KProperty0<Int>, min: KProperty0<Int>, max: KProperty0<Int>) {
    val lowest = min.get()
    val highest = max.get()
    inRange(property = min, value = lowest, range = 1..LimitAlgorithm.HARD_LIMIT)
    inRange(property = max, value = highest, range = lowest..LimitAlgorithm.HARD_LIMIT)
    inRange(property = initial, value = initial.get(), range = lowest..highest)
}

private fun LimitAlgorithm.sameBounds(other: LimitAlgorithm): Boolean =
    other.initial == initial && other.min == min && other.max == max

private fun LimitAlgorithm.boundsHash(): Int = (initial * HASH_FACTOR + min) * HASH_FACTOR + max
