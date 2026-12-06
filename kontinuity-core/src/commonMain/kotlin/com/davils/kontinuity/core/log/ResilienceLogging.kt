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

package com.davils.kontinuity.core.log

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.kheck.Logger

/**
 * The validated logging settings of an environment, built by the `logging { }` block of
 * [com.davils.kontinuity.core.EnvironmentBuilder].
 *
 * Every instance of an environment writes what happens to it to a child of [logger] named after its kind, such as
 * `circuit_breaker`, `rate_limiter` or `cache`, with its name as the field `kontinuity.instance`; the registries write
 * to the child `registry`. The children are made once per environment and kind, when the first record of that kind
 * is written, never when an instance is created and never under a lock.
 *
 * Only what changes the behaviour of an instance is logged: transitions of a circuit breaker, changed limits and
 * sizes, failed loads, the clearing and sweeping of a cache, failed or refused detached work, a new key that a full
 * keyed rate limiter refuses, registry changes and the first failure of every callback of an instance that
 * kontinuity contains and goes on without. Nothing is logged per call on a path a call takes when it is permitted,
 * hit, retried or succeeds, or when a breaker, a limit or a bulkhead rejects it; the events and meters of an instance
 * carry those. The two refusals that are logged, a call that a time limiter refuses because its detached calls are
 * at their limit and a new key of a full keyed rate limiter, are bounded: the first at its occurrences that are a
 * power of two, the second once. Keys of a cache, results and the messages of failures are never logged unless [failures]
 * is [FailureLogging.Full], which shows the failures; cache keys are never logged at all.
 *
 * Settings are immutable and safe to share between threads.
 *
 * @property logger the logger of the environment; [Logger.None] writes nothing.
 * @property failures how much of failures the log shows.
 * @since 1.3.0
 */
public class ResilienceLogging internal constructor(
    public val logger: Logger,
    public val failures: FailureLogging,
) : Validatable {
    private val fields: List<Any>
        get() = listOf(logger, failures)

    private val loggerName: String
        get() = isolated { logger.name.toString() }.getOrDefault(UNNAMED)

    /**
     * Checks nothing: every logger and every choice of [failures] is valid.
     *
     * @receiver the validation that collects the violations.
     * @since 1.3.0
     */
    override fun ValidationScope.validate(): Unit = Unit

    /**
     * Tells whether [other] holds the same logger and the same choice of [failures].
     *
     * @param other the object to compare with.
     * @return true if [other] holds the same settings.
     * @since 1.3.0
     */
    override fun equals(other: Any?): Boolean = other is ResilienceLogging && fields == other.fields

    /**
     * Returns a hash consistent with [equals].
     *
     * @return the hash.
     * @since 1.3.0
     */
    override fun hashCode(): Int = fields.hashCode()

    /**
     * Shows the escaped name of the logger, or `?` if the logger cannot tell it, and the choice of [failures].
     *
     * @return the settings as text.
     * @since 1.3.0
     */
    override fun toString(): String = "ResilienceLogging(logger=$loggerName, failures=$failures)"

    /**
     * The settings of an environment that sets none.
     *
     * @since 1.3.0
     */
    public companion object {
        private const val UNNAMED: String = "?"

        /**
         * The most characters of the type of a failure that a record shows as `error.type`; a longer type name is
         * cut to this length. Instance names are bounded by [com.davils.kontinuity.core.InstanceName.MAXIMUM_LENGTH],
         * and the messages and keys of kontinuity are constants, so no text of a record is unbounded but what the
         * logger itself bounds in the failure that [FailureLogging.Full] adds.
         *
         * @since 1.3.0
         */
        public const val MAXIMUM_TYPE_LENGTH: Int = 128

        /**
         * The most instance names an environment tracks for the records it writes only once or only at the
         * occurrences that are a power of two, per kind and record. An instance whose name is not tracked yet once
         * the limit is reached shares one count per kind and record with every other such instance, so the memory of
         * the tracking stays bounded however many names callers bring.
         *
         * @since 1.3.0
         */
        public const val MAXIMUM_TRACKED_INSTANCES: Int = 4_096

        /**
         * The settings that write nothing: [Logger.None] and [FailureLogging.Type].
         *
         * @since 1.3.0
         */
        public val None: ResilienceLogging = ResilienceLogging(logger = Logger.None, failures = FailureLogging.Type)
    }
}
