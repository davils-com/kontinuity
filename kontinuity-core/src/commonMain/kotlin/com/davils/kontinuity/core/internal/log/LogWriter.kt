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
package com.davils.kontinuity.core.internal.log

import com.davils.kheck.api.LogLevel
import com.davils.kheck.api.Logger
import com.davils.kheck.api.log
import com.davils.kheck.api.record.LogEventBuilder
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.log.FailureLogging
import com.davils.kontinuity.core.log.ResilienceLogging
import com.davils.kore.core.failure.isolated

private const val REGISTRY: String = "registry"
private const val DASH: Char = '-'
private const val UNDERSCORE: Char = '_'

internal class LogWriter(val settings: ResilienceLogging) {
    private val failures: Striped = stripedCounter()
    private val skips: Striped = stripedCounter()
    private val reentry: Reentry = threadReentry()
    private val names: List<String> = ResilienceKind.entries.map { kind ->
        kind.id.replace(oldChar = DASH, newChar = UNDERSCORE)
    } +
        REGISTRY
    private val children: List<Lazy<Logger>> = names.map { name ->
        lazy(LazyThreadSafetyMode.PUBLICATION) { created(name) }
    }

    val isActive: Boolean = settings.logger !== Logger.None

    val failureCount: Long get() = failures.sum

    val skipCount: Long get() = skips.sum

    fun failed() {
        failures.add(1L)
    }

    fun enter(): Boolean {
        if (!isActive) return false
        val isEntered = reentry.enter()
        if (!isEntered) skips.add(1L)
        return isEntered
    }

    fun leave() {
        reentry.leave()
    }

    fun loggerOf(kind: ResilienceKind): Logger = children[kind.ordinal].value

    fun writeToRegistry(level: LogLevel, event: LogEventBuilder.() -> String) {
        if (!enter()) return
        try {
            val logger = children[ResilienceKind.entries.size].value
            val written = isolated { logger.log(level, event) }
            if (written.isFailure) failed()
        } finally {
            leave()
        }
    }

    fun failure(event: LogEventBuilder, cause: Throwable) {
        event.field(name = FAILURE_TYPE_KEY, value = boundedType(cause::class.simpleName))
        if (settings.failures == FailureLogging.Full) event.cause(cause)
    }

    private fun created(name: String): Logger {
        val made = isolated { settings.logger.child(name) }
        made.onFailure { failed() }
        return made.getOrDefault(Logger.None)
    }
}
