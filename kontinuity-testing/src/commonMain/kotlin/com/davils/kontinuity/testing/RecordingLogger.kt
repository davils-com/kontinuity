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

package com.davils.kontinuity.testing

import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.LoggerName
import com.davils.kore.kheck.record.LogEvent

private const val ROOT: String = "kontinuity"

/**
 * A [Logger] of kore-kheck that keeps every record it and its children are given, for tests of what kontinuity logs,
 * such as `testEnvironment(timeSource) { logging { logger = recording } }`.
 *
 * The logger is named `kontinuity`; its children share its records and counters. It enables every level from
 * [threshold] on; [LogLevel.Off] enables none, so every record is only checked, never built. With `failure` every
 * record it is given throws what `failure` returns, and with `childFailure` every child it is asked for, to test that
 * a broken logger is contained. With `onRecord` every kept record is handed on, such as to call an instance of the
 * same environment again, to test that a logger that calls back does not recurse. A logger is safe to use from any
 * thread.
 *
 * @since 1.3.0
 */
public class RecordingLogger private constructor(
    override val name: LoggerName,
    private val threshold: LogLevel,
    private val journal: LogJournal,
) : Logger {
    /**
     * Every record so far, of this logger and its children, in order.
     *
     * @since 1.3.0
     */
    public val records: List<LoggedRecord> get() = journal.records

    /**
     * The messages of [records], in order.
     *
     * @since 1.3.0
     */
    public val messages: List<String> get() = records.map { record -> record.message }

    /**
     * How often this logger and its children were asked whether a level is enabled.
     *
     * @since 1.3.0
     */
    public val checks: Long get() = journal.checks

    /**
     * How often this logger and its children were asked for a child.
     *
     * @since 1.3.0
     */
    public val children: Long get() = journal.children

    /**
     * Makes a logger named `kontinuity` that records from [threshold] on.
     *
     * @param threshold the lowest level the logger records; [LogLevel.Trace] by default.
     * @param failure what a record throws, or null to keep every record.
     * @param childFailure what asking for a child throws, or null to make the child.
     * @param onRecord what runs with every kept record, on the thread that wrote it, or null.
     * @since 1.3.0
     */
    public constructor(
        threshold: LogLevel = LogLevel.Trace,
        failure: (() -> Throwable)? = null,
        childFailure: (() -> Throwable)? = null,
        onRecord: ((LoggedRecord) -> Unit)? = null,
    ) : this(
        name = LoggerName(ROOT),
        threshold = threshold,
        journal = LogJournal(failure = failure, childFailure = childFailure, onRecord = onRecord),
    )

    /**
     * Tells whether [level] is at least the threshold of the logger; [LogLevel.Off] is never enabled.
     *
     * @param level the level of a record.
     * @return true if a record of that level is kept.
     * @since 1.3.0
     */
    override fun isEnabled(level: LogLevel): Boolean {
        journal.checked()
        return level != LogLevel.Off && threshold != LogLevel.Off && level.isAtLeast(threshold)
    }

    /**
     * Keeps [event] as a record of this logger and hands it to the `onRecord` of the logger, or throws what the
     * failure of the logger returns.
     *
     * @param level the level of the record.
     * @param event the record.
     * @throws Throwable what the failure of the logger returns, if it has one, or what `onRecord` throws.
     * @since 1.3.0
     */
    override fun emit(level: LogLevel, event: LogEvent) {
        journal.failure?.let { failure -> throw failure() }
        val record = LoggedRecord(level = level, logger = name.value, event = event)
        journal.record(record)
        journal.onRecord?.invoke(record)
    }

    /**
     * Returns a child named [name] below this logger that shares its records and counters, or throws what the child
     * failure of the logger returns.
     *
     * @param name the name of the child.
     * @return the child.
     * @throws Throwable what the child failure of the logger returns, if it has one.
     * @since 1.3.0
     */
    override fun child(name: String): Logger {
        journal.asked()
        journal.childFailure?.let { failure -> throw failure() }
        return RecordingLogger(name = this.name.child(name), threshold = threshold, journal = journal)
    }

    /**
     * Returns the one record with [message].
     *
     * @param message the message of the record.
     * @return the record.
     * @throws NoSuchElementException if no record has [message].
     * @throws IllegalArgumentException if several records have [message].
     * @since 1.3.0
     */
    public fun single(message: String): LoggedRecord = records.single { record -> record.message == message }

    /**
     * Returns every record with [message], in order.
     *
     * @param message the message of the records.
     * @return the records.
     * @since 1.3.0
     */
    public fun of(message: String): List<LoggedRecord> = records.filter { record -> record.message == message }

    /**
     * Shows the escaped name, the threshold and the number of records.
     *
     * @return the logger as text.
     * @since 1.3.0
     */
    override fun toString(): String = "RecordingLogger($name, threshold=$threshold, records=${records.size})"
}
