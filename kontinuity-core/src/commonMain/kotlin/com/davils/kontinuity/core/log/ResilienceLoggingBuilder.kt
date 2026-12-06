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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.kheck.Logger

/**
 * Builds the [ResilienceLogging] of an environment, in its `logging { }` block, such as
 * `environment { logging { logger = engine.logger("resilience") } }`.
 *
 * Everything is safe by default: the logger is [Logger.None] and failures are shown by their type only. In an
 * environment built from a base, the block starts from the logging of that base and changes only what it sets. A
 * builder is not thread-safe; it is used once, while the environment is built.
 *
 * @since 1.3.0
 */
@DavilsDsl
public class ResilienceLoggingBuilder internal constructor(
    base: ResilienceLogging,
) : ValidatingBuilder<ResilienceLogging>() {
    override val subject: String get() = "logging"

    /**
     * The logger every instance of the environment writes to, usually one the application takes from its kheck
     * engine: the logger of the base environment, [Logger.None] by default.
     *
     * kontinuity asks it for one child per kind of instance and calls it on the threads of its callers, never under a
     * lock of its own. A logger that throws, even a cancellation, is contained, never changes the outcome of a call
     * and is counted in [com.davils.kontinuity.core.Environment.loggingFailures]; a `VirtualMachineError` or an
     * `InterruptedException` of the logger is not contained, as everywhere kontinuity contains foreign code. A record
     * written while the same thread is inside a logger of kontinuity already, of any environment, is skipped and
     * counted in [com.davils.kontinuity.core.Environment.loggingSkipped], so a logger that calls an instance cannot
     * recurse; a logger that calls back on another thread, such as an asynchronous one, is outside that guard.
     *
     * @throws IllegalStateException if this builder was evaluated already.
     * @since 1.3.0
     */
    public var logger: Logger = base.logger
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How much of failures the log shows: that of the base environment, [FailureLogging.Type] by default.
     *
     * @throws IllegalStateException if this builder was evaluated already.
     * @since 1.3.0
     */
    public var failures: FailureLogging = base.failures
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): ResilienceLogging = ResilienceLogging(logger = logger, failures = failures)
}
