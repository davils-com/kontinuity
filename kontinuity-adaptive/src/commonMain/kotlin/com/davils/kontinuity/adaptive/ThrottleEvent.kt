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
 * An event of an [AdaptiveThrottle]: a call rejected locally, or the start or the end of local rejections.
 *
 * Events show only the name of the throttle, criticalities and probabilities, never anything of the protected call.
 *
 * @since 1.4.0
 */
public sealed interface ThrottleEvent : ResilienceEvent {
    override val kind: ResilienceKind get() = ResilienceKind.Throttle

    /**
     * The throttle rejected a call locally.
     *
     * @property instance the name of the throttle.
     * @property criticality the criticality of the call.
     * @property probability the probability of a local rejection at that moment.
     * @since 1.4.0
     */
    public class Throttled internal constructor(
        override val instance: InstanceName,
        public val criticality: Criticality,
        public val probability: Double,
    ) : ThrottleEvent {
        /**
         * Shows the throttle, the criticality and the probability.
         *
         * @return the event as text.
         * @since 1.4.0
         */
        override fun toString(): String = "Throttled($instance, ${criticality.token}, probability=$probability)"
    }

    /**
     * The probability of a local rejection rose above zero, seen by a request for a permit.
     *
     * @property instance the name of the throttle.
     * @property probability the probability at that moment.
     * @since 1.4.0
     */
    public class Started internal constructor(
        override val instance: InstanceName,
        public val probability: Double,
    ) : ThrottleEvent {
        /**
         * Shows the throttle and the probability.
         *
         * @return the event as text.
         * @since 1.4.0
         */
        override fun toString(): String = "Started($instance, probability=$probability)"
    }

    /**
     * The probability of a local rejection fell back to zero, seen by a request for a permit.
     *
     * @property instance the name of the throttle.
     * @since 1.4.0
     */
    public class Stopped internal constructor(override val instance: InstanceName) : ThrottleEvent {
        /**
         * Shows the throttle.
         *
         * @return the event as text.
         * @since 1.4.0
         */
        override fun toString(): String = "Stopped($instance)"
    }

    /**
     * The topic of the events of every adaptive throttle.
     *
     * @since 1.4.0
     */
    public companion object {
        /**
         * The topic `kontinuity.throttle`, declared on the event bus of the environment by the first throttle.
         *
         * @since 1.4.0
         */
        public val TOPIC: TopicKey<ThrottleEvent> = TopicKey("kontinuity.throttle")
    }
}
