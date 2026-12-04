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

import com.davils.konfetti.core.TopicKey
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceEvent
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kore.core.concurrency.Criticality

/**
 * An event of a [ConcurrencyLimiter]: a call refused or a new limit.
 *
 * Events show only the name of the limiter, criticalities and counts, never anything of the protected call.
 *
 * @since 1.4.0
 */
public sealed interface ConcurrencyLimiterEvent : ResilienceEvent {
    override val kind: ResilienceKind get() = ResilienceKind.ConcurrencyLimiter

    /**
     * The limiter refused a call because the calls in flight reached the share of the limit of its criticality.
     *
     * @property instance the name of the limiter.
     * @property criticality the criticality of the refused call.
     * @property limit the limit at that moment.
     * @property inFlight the calls in flight at that moment.
     * @since 1.4.0
     */
    public class Rejected internal constructor(
        override val instance: InstanceName,
        public val criticality: Criticality,
        public val limit: Int,
        public val inFlight: Int,
    ) : ConcurrencyLimiterEvent {
        /**
         * Shows the limiter, the criticality, the limit and the calls in flight.
         *
         * @return the event as text.
         * @since 1.4.0
         */
        override fun toString(): String = "Rejected($instance, ${criticality.token}, limit=$limit, inFlight=$inFlight)"
    }

    /**
     * The algorithm moved the limit at the end of a window.
     *
     * @property instance the name of the limiter.
     * @property previous the limit before.
     * @property limit the new limit.
     * @since 1.4.0
     */
    public class LimitChanged internal constructor(
        override val instance: InstanceName,
        public val previous: Int,
        public val limit: Int,
    ) : ConcurrencyLimiterEvent {
        /**
         * Shows the limiter and both limits.
         *
         * @return the event as text.
         * @since 1.4.0
         */
        override fun toString(): String = "LimitChanged($instance, $previous -> $limit)"
    }

    /**
     * The topic of the events of every concurrency limiter.
     *
     * @since 1.4.0
     */
    public companion object {
        /**
         * The topic `kontinuity.concurrency-limiter`, declared on the event bus of the environment by the first
         * limiter.
         *
         * @since 1.4.0
         */
        public val TOPIC: TopicKey<ConcurrencyLimiterEvent> = TopicKey("kontinuity.concurrency-limiter")
    }
}
