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

@file:OptIn(DavilsInternal::class)

package com.davils.kontinuity.testing

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.record.LogEvent
import com.davils.kore.kheck.record.LogValue
import kotlin.time.Duration

/**
 * One record a [RecordingLogger] was given.
 *
 * @property level the level of the record.
 * @property logger the name of the logger it was given to, such as `kontinuity.circuit_breaker`.
 * @property event the record itself.
 * @since 1.3.0
 */
public class LoggedRecord(public val level: LogLevel, public val logger: String, public val event: LogEvent) {
    /**
     * The message of the record.
     *
     * @since 1.3.0
     */
    public val message: String get() = event.message

    /**
     * The fields of the record by their keys.
     *
     * @since 1.3.0
     */
    public val fields: Map<String, LogValue> get() = event.fields

    /**
     * The failure the record carries, or null.
     *
     * @since 1.3.0
     */
    public val cause: Throwable? get() = event.cause

    /**
     * Returns the text of the field [key], or null if it has none or holds no text.
     *
     * @param key the key of the field.
     * @return the text.
     * @since 1.3.0
     */
    public fun text(key: String): String? = (fields[key] as? LogValue.Text)?.value

    /**
     * Returns the whole number of the field [key], or null if it has none or holds no whole number.
     *
     * @param key the key of the field.
     * @return the number.
     * @since 1.3.0
     */
    public fun number(key: String): Long? = (fields[key] as? LogValue.Integer)?.value

    /**
     * Returns the decimal of the field [key], or null if it has none or holds no decimal.
     *
     * @param key the key of the field.
     * @return the decimal.
     * @since 1.3.0
     */
    public fun decimal(key: String): Double? = (fields[key] as? LogValue.Decimal)?.value

    /**
     * Returns the duration of the field [key], or null if it has none or holds no duration.
     *
     * @param key the key of the field.
     * @return the duration.
     * @since 1.3.0
     */
    public fun duration(key: String): Duration? = (fields[key] as? LogValue.Elapsed)?.duration

    /**
     * Tells whether [other] is a record of the same level, logger and event.
     *
     * @param other the object to compare with.
     * @return true if [other] is the same record.
     * @since 1.3.0
     */
    override fun equals(other: Any?): Boolean =
        other is LoggedRecord && level == other.level && logger == other.logger && event == other.event

    /**
     * Returns a hash consistent with [equals].
     *
     * @return the hash.
     * @since 1.3.0
     */
    override fun hashCode(): Int = listOf(level, logger, event).hashCode()

    /**
     * Shows the level, the logger and the message, escaped.
     *
     * @return the record as text.
     * @since 1.3.0
     */
    override fun toString(): String = "$level ${SafeText.text(logger)}: ${SafeText.text(message)}"
}
