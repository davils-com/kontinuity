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
@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kontinuity.core.internal.log

import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.log.FailureLogging
import com.davils.kontinuity.core.log.ResilienceLogging
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.log
import com.davils.kore.kheck.record.LogEventBuilder
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private const val REGISTRY: String = "registry"
private const val DASH: Char = '-'
private const val UNDERSCORE: Char = '_'

internal class LogWriter(val settings: ResilienceLogging) {
    private val failures: Striped = stripedCounter()
    private val skips: Striped = stripedCounter()
    private val names: List<String> = ResilienceKind.entries.map { kind ->
        kind.id.replace(oldChar = DASH, newChar = UNDERSCORE)
    } +
        REGISTRY
    private val children: List<AtomicReference<Logger?>> = names.map { AtomicReference(null) }
    private val claims: List<AtomicBoolean> = names.map { AtomicBoolean(false) }
    private val tallies: Tallies = Tallies(ResilienceLogging.MAXIMUM_TRACKED_INSTANCES)

    val isActive: Boolean = settings.logger !== Logger.None

    val failureCount: Long get() = failures.sum

    val skipCount: Long get() = skips.sum

    val trackedCount: Int get() = tallies.size

    fun failed() {
        failures.add(1L)
    }

    fun enter(): Boolean {
        if (!isActive) return false
        val isEntered = enterLogging()
        if (!isEntered) skips.add(1L)
        return isEntered
    }

    fun leave() {
        leaveLogging()
    }

    fun loggerOf(kind: ResilienceKind): Logger? = childAt(kind.ordinal)

    fun isEnabled(kind: ResilienceKind, level: LogLevel): Boolean {
        if (!enter()) return false
        try {
            return isChildEnabled(kind, level)
        } finally {
            leave()
        }
    }

    fun notesOrNull(): Notes? {
        if (!isActive) return null
        return Notes()
    }

    fun isFirst(kind: ResilienceKind, record: String, instance: String): Boolean =
        tallies.next(kind = kind, record = record, instance = instance) == 1L

    fun dueCount(kind: ResilienceKind, record: String, instance: String): Long? {
        val count = tallies.next(kind = kind, record = record, instance = instance)
        return count.takeIf { count and count - 1L == 0L }
    }

    fun writeToRegistry(level: LogLevel, event: LogEventBuilder.() -> String) {
        if (!enter()) return
        try {
            val logger = childAt(ResilienceKind.entries.size) ?: return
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

    private fun isChildEnabled(kind: ResilienceKind, level: LogLevel): Boolean {
        val logger = childAt(kind.ordinal) ?: return false
        val enabled = isolated { logger.isEnabled(level) }
        enabled.onFailure { failed() }
        return enabled.getOrDefault(false)
    }

    private fun childAt(index: Int): Logger? = children[index].load() ?: claimedChild(index)

    private fun claimedChild(index: Int): Logger? {
        val claim = claims[index]
        if (!claim.compareAndSet(expectedValue = false, newValue = true)) return contended()
        val made = isolated { settings.logger.child(names[index]) }
        made.onFailure { failed() }
        val child = made.getOrNull()
        child?.let { logger -> children[index].store(logger) }
        claim.store(child != null)
        return child
    }

    private fun contended(): Logger? {
        skips.add(1L)
        return null
    }
}
