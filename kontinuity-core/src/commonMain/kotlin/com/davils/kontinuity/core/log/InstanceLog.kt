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

import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.internal.log.CALLBACK_KEY
import com.davils.kontinuity.core.internal.log.LogWriter
import com.davils.kontinuity.core.internal.log.Notes
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.isolated
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.log
import com.davils.kore.kheck.record.LogEventBuilder

@PublishedApi
internal const val INSTANCE_KEY: String = "kontinuity.instance"

@PublishedApi
internal const val OCCURRENCES_KEY: String = "kontinuity.occurrences"

private const val CALLBACK_RECORD: String = "callback."
private const val ENTROPY_FAILED: String = "The entropy failed and secure randomness took its place"
private const val FILTER_FAILED: String = "A failure filter failed and the failure counted as recorded"
private const val OPENING_FAILURES_FAILED: String =
    "An opening failure filter failed and the failure opened the breaker"
private const val DRAIN_FAILED: String = "A drain filter failed and the failure drained the rate limiter"
private const val OPENING_FAILED: String = "An opening result filter failed and the result did not open the breaker"
private const val INTERVAL_FAILED: String = "An interval function failed and the backoff took its place"
private const val HOOK_FAILED: String = "A discard hook failed and the result was discarded without it"
private const val WEIGHER_FAILED: String = "A weigher failed and the write was refused"
private const val LIFETIME_FAILED: String = "A lifetime function failed and the entry expired at once"
private const val REMAINING_FAILED: String =
    "A supplier of the remaining time failed and the retry went on as if no time were known"

/**
 * The log of one instance: it writes to the child of the logger of its environment named after the kind of the
 * instance, with the name of the instance as the field `kontinuity.instance`.
 *
 * Creating a log asks the logger for nothing: the child of a kind is made once per environment, at the first record of
 * that kind, by one thread while records of that kind on other threads are skipped. A child the logger fails to make is
 * asked for again at the next record of its kind, and every failure is counted. Every write runs inside `isolated` of
 * Kore, so a logger that throws, even a cancellation, never changes a call; its failure is counted in
 * [Environment.loggingFailures]. A `VirtualMachineError` or an `InterruptedException` of the logger is not contained,
 * as everywhere `isolated` is used. A record written while the same thread is already inside a logger of kontinuity, of
 * any environment, such as by a logger that calls an instance, is skipped and counted in [Environment.loggingSkipped].
 * A logger that hands records to another thread is outside this guard. A disabled level costs one check of the level
 * and allocates nothing. A log is safe to use from any thread; it never writes under a lock of its own.
 *
 * @param environment the environment whose logger and failure count the log uses.
 * @param kind the kind of the instance, which names the child logger.
 * @param name the name of the instance.
 * @since 1.3.0
 */
@DavilsInternal
public class InstanceLog(environment: Environment, private val kind: ResilienceKind, name: InstanceName) {
    private val writer: LogWriter = environment.writer
    private val notes: Notes? = writer.notesOrNull()

    @PublishedApi
    internal val instance: String = name.value

    @PublishedApi
    internal val isActive: Boolean get() = writer.isActive

    /**
     * Writes a record at [level] if the logger of the kind is enabled for it, with the name of the instance as a
     * field; [event] adds the other fields and returns the message, a constant sentence.
     *
     * @param level the level of the record.
     * @param event adds the fields and returns the message; it runs only if the level is enabled.
     * @since 1.3.0
     */
    public inline fun write(level: LogLevel, crossinline event: LogEventBuilder.() -> String) {
        if (!entered()) return
        try {
            val logger = activeLogger() ?: return
            val name = instance
            val written = isolated {
                logger.log(level) {
                    field(name = INSTANCE_KEY, value = name)
                    event()
                }
            }
            if (written.isFailure) failed()
        } finally {
            left()
        }
    }

    /**
     * Writes a record of something that may happen on every call, such as a failed load, only at its 1st, 2nd, 4th,
     * 8th and every later occurrence that is a power of two, with the count as the field `kontinuity.occurrences`; a
     * million occurrences write twenty records. Occurrences are counted only while logging is enabled, by the
     * environment per kind, [record] and name of the instance, so a new instance with the same name continues the
     * count. The environment tracks at most [ResilienceLogging.MAXIMUM_TRACKED_INSTANCES] such counts; beyond them
     * every further instance shares one count per kind and record.
     *
     * @param record a constant that names the record within its kind.
     * @param level the level of the record.
     * @param event adds the fields and returns the message; it runs only if the record is written.
     * @since 1.3.0
     */
    public inline fun writeRepeated(record: String, level: LogLevel, crossinline event: LogEventBuilder.() -> String) {
        if (!isActive) return
        val count = dueCount(record) ?: return
        write(level) {
            field(name = OCCURRENCES_KEY, value = count)
            event()
        }
    }

    /**
     * Adds [cause] to [event] as the settings of the environment ask: its type as `error.type`, and with
     * [FailureLogging.Full] the failure itself.
     *
     * @param event the record being built.
     * @param cause the failure to show.
     * @since 1.3.0
     */
    public fun failure(event: LogEventBuilder, cause: Throwable) {
        writer.failure(event, cause)
    }

    /**
     * Notes that [callback] failed with [cause] and logs it at once, the first time for this callback and name of an
     * instance of this kind in the environment only; it must not be called under a lock. A failure is marked as
     * logged only when its warning is enabled; one noted while warnings are disabled, or while the thread is inside
     * a logger already, is logged at the next failure of the callback.
     *
     * @param callback the callback that failed.
     * @param cause the failure of the callback.
     * @since 1.3.0
     */
    public fun contained(callback: Callback, cause: Throwable) {
        noted(callback, cause)
        flush()
    }

    /**
     * Notes that [callback] failed with [cause] without writing; [flush] writes it once no lock is held, the first
     * time for this callback and name of an instance of this kind in the environment only. It may be called under a
     * lock, and does nothing while logging is off.
     *
     * @param callback the callback that failed.
     * @param cause the failure of the callback.
     * @since 1.3.0
     */
    public fun noted(callback: Callback, cause: Throwable) {
        notes?.note(callback, cause)
    }

    /**
     * Writes what [noted] noted, as a warning per callback; while logging is off it costs nothing, and without a note
     * one atomic read, and it allocates nothing.
     *
     * @since 1.3.0
     */
    public fun flush() {
        val pending = notes ?: return
        if (pending.isPending) pending.drain(::warnOnce)
    }

    @PublishedApi
    internal fun activeLogger(): Logger? = writer.loggerOf(kind)

    @PublishedApi
    internal fun entered(): Boolean = writer.enter()

    @PublishedApi
    internal fun dueCount(record: String): Long? = writer.dueCount(kind = kind, record = record, instance = instance)

    @PublishedApi
    internal fun left() {
        writer.leave()
    }

    @PublishedApi
    internal fun failed() {
        writer.failed()
    }

    private fun warnOnce(callback: Callback, cause: Throwable) {
        val record = CALLBACK_RECORD + callback.name
        val isEnabled = writer.isEnabled(kind, LogLevel.Warn)
        if (!isEnabled || !writer.isFirst(kind = kind, record = record, instance = instance)) return
        write(LogLevel.Warn) {
            field(name = CALLBACK_KEY, value = callback.name)
            failure(this, cause)
            messageOf(callback)
        }
    }

    private fun messageOf(callback: Callback): String = when (callback) {
        Callback.Entropy -> ENTROPY_FAILED
        Callback.FailureFilter -> FILTER_FAILED
        Callback.OpeningFailures -> OPENING_FAILURES_FAILED
        Callback.DrainFailures -> DRAIN_FAILED
        Callback.OpeningResults -> OPENING_FAILED
        Callback.Interval -> INTERVAL_FAILED
        Callback.DiscardHook -> HOOK_FAILED
        Callback.Weigher -> WEIGHER_FAILED
        Callback.Lifetime -> LIFETIME_FAILED
        Callback.Remaining -> REMAINING_FAILED
    }
}
