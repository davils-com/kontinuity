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

import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.inRange
import com.davils.kore.core.validation.validateOrThrow

private const val SUBJECT: String = "criticality shares"
private const val FALLING: String = "A share must be at least the share of the criticality below it"
private const val HASH_FACTOR: Int = 31

/**
 * How much of the limit of a [ConcurrencyLimiter] each criticality may fill: a call of a criticality is admitted
 * while the calls in flight, of every criticality, stay below `limit × share`.
 *
 * With the defaults a limiter at its limit still admits critical-plus calls up to a quarter above it, and refuses
 * sheddable calls once three quarters of it are in flight, so that the least important calls are shed first and the
 * most important ones last. A share never falls as the criticality rises, so no class of calls can be starved by a
 * less important one. Every class admits at least one call while nothing is in flight.
 *
 * Shares are an immutable value, validated when they are built and safe to share between limiters and threads.
 *
 * @since 1.4.0
 */
public class CriticalityShares internal constructor(builder: CriticalitySharesBuilder) : Validatable {
    /**
     * The share of [Criticality.CriticalPlus]: 1.25 by default, from [MIN_SHARE] to [HARD_SHARE].
     *
     * @since 1.4.0
     */
    public val criticalPlus: Double = builder.criticalPlus

    /**
     * The share of [Criticality.Critical]: 1.0 by default, from [MIN_SHARE] to [HARD_SHARE].
     *
     * @since 1.4.0
     */
    public val critical: Double = builder.critical

    /**
     * The share of [Criticality.SheddablePlus]: 0.9 by default, from [MIN_SHARE] to [HARD_SHARE].
     *
     * @since 1.4.0
     */
    public val sheddablePlus: Double = builder.sheddablePlus

    /**
     * The share of [Criticality.Sheddable]: 0.75 by default, from [MIN_SHARE] to [HARD_SHARE].
     *
     * @since 1.4.0
     */
    public val sheddable: Double = builder.sheddable

    init {
        validateOrThrow(SUBJECT)
    }

    /**
     * Returns the share of [criticality].
     *
     * @param criticality the criticality of a call.
     * @return its share of the limit.
     * @since 1.4.0
     */
    public fun shareOf(criticality: Criticality): Double = when (criticality) {
        Criticality.CriticalPlus -> criticalPlus
        Criticality.Critical -> critical
        Criticality.SheddablePlus -> sheddablePlus
        Criticality.Sheddable -> sheddable
    }

    /**
     * Checks that every share is within its bounds and that no share falls as the criticality rises.
     *
     * @receiver the validation that collects the violations.
     * @since 1.4.0
     */
    override fun ValidationScope.validate() {
        inRange(property = ::criticalPlus, value = criticalPlus, range = MIN_SHARE..HARD_SHARE)
        inRange(property = ::critical, value = critical, range = MIN_SHARE..HARD_SHARE)
        inRange(property = ::sheddablePlus, value = sheddablePlus, range = MIN_SHARE..HARD_SHARE)
        inRange(property = ::sheddable, value = sheddable, range = MIN_SHARE..HARD_SHARE)
        if (sheddablePlus < sheddable) fail(property = ::sheddablePlus, message = FALLING)
        if (critical < sheddablePlus) fail(property = ::critical, message = FALLING)
        if (criticalPlus < critical) fail(property = ::criticalPlus, message = FALLING)
    }

    /**
     * Tells whether [other] holds the same shares.
     *
     * @param other the object to compare with.
     * @return true if [other] is equal.
     * @since 1.4.0
     */
    override fun equals(other: Any?): Boolean = other is CriticalityShares &&
        other.criticalPlus == criticalPlus &&
        other.critical == critical &&
        other.sheddablePlus == sheddablePlus &&
        other.sheddable == sheddable

    /**
     * Returns a hash of the shares.
     *
     * @return the hash.
     * @since 1.4.0
     */
    override fun hashCode(): Int {
        val head = criticalPlus.hashCode() * HASH_FACTOR + critical.hashCode()
        return (head * HASH_FACTOR + sheddablePlus.hashCode()) * HASH_FACTOR + sheddable.hashCode()
    }

    /**
     * Shows every share.
     *
     * @return the shares as text.
     * @since 1.4.0
     */
    override fun toString(): String = "CriticalityShares(criticalPlus=$criticalPlus, critical=$critical, " +
        "sheddablePlus=$sheddablePlus, sheddable=$sheddable)"

    /**
     * The bounds and the default shares.
     *
     * @since 1.4.0
     */
    public companion object {
        /**
         * The smallest share: 0.01.
         *
         * @since 1.4.0
         */
        public const val MIN_SHARE: Double = 0.01

        /**
         * The largest share: 4, so that no class may fill more than four times the limit.
         *
         * @since 1.4.0
         */
        public const val HARD_SHARE: Double = 4.0

        internal const val DEFAULT_CRITICAL_PLUS: Double = 1.25
        internal const val DEFAULT_CRITICAL: Double = 1.0
        internal const val DEFAULT_SHEDDABLE_PLUS: Double = 0.9
        internal const val DEFAULT_SHEDDABLE: Double = 0.75

        /**
         * The default shares: critical-plus 1.25, critical 1.0, sheddable-plus 0.9 and sheddable 0.75.
         *
         * @since 1.4.0
         */
        public val Default: CriticalityShares = CriticalityShares(CriticalitySharesBuilder())
    }
}
