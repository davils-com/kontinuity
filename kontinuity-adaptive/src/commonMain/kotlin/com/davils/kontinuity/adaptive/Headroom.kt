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
import com.davils.kore.core.validation.inRange
import com.davils.kore.core.validation.validateOrThrow

/**
 * How many calls above its limit a [LimitAlgorithm.Gradient2] lets queue: the headroom its estimate adds to the limit
 * the gradient leaves, so that the limit can grow while the latency stays within the tolerance.
 *
 * A headroom is an immutable value and safe to share.
 *
 * @since 1.4.0
 */
public sealed interface Headroom {
    /**
     * The square root of the limit: 10 calls at a limit of 100. A large limit grows faster than a small one, and the
     * queue stays a small share of it.
     *
     * @since 1.4.0
     */
    public object SquareRoot : Headroom {
        /**
         * Shows the name of the headroom.
         *
         * @return `SquareRoot`.
         * @since 1.4.0
         */
        override fun toString(): String = "SquareRoot"
    }

    /**
     * The decimal logarithm of the limit, at least 1: 2 calls at a limit of 100. The limit grows slowly and the queue
     * stays short.
     *
     * @since 1.4.0
     */
    public object Logarithm : Headroom {
        /**
         * Shows the name of the headroom.
         *
         * @return `Logarithm`.
         * @since 1.4.0
         */
        override fun toString(): String = "Logarithm"
    }

    /**
     * The same number of calls at every limit.
     *
     * @property calls the calls, from 0 to [LimitAlgorithm.HARD_LIMIT].
     * @since 1.4.0
     */
    public class Constant internal constructor(public val calls: Int) : Headroom, Validatable {
        init {
            validateOrThrow("headroom")
        }

        /**
         * Checks that [calls] is from 0 to [LimitAlgorithm.HARD_LIMIT].
         *
         * @receiver the validation that collects the violations.
         * @since 1.4.0
         */
        override fun ValidationScope.validate() {
            inRange(property = ::calls, value = calls, range = 0..LimitAlgorithm.HARD_LIMIT)
        }

        /**
         * Tells whether [other] is a constant headroom of the same calls.
         *
         * @param other the object to compare with.
         * @return true if [other] is equal.
         * @since 1.4.0
         */
        override fun equals(other: Any?): Boolean = other is Constant && other.calls == calls

        /**
         * Returns a hash of the calls.
         *
         * @return the hash.
         * @since 1.4.0
         */
        override fun hashCode(): Int = calls

        /**
         * Shows the calls.
         *
         * @return the headroom as text.
         * @since 1.4.0
         */
        override fun toString(): String = "Constant($calls)"
    }
}
