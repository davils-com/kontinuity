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
import com.davils.kore.kheck.log
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlin.time.Duration.Companion.seconds

private const val MESSAGE: String = "Something happened"
private const val OTHER: String = "Something else happened"
private const val TEXT_KEY: String = "kontinuity.text"
private const val NUMBER_KEY: String = "kontinuity.number"
private const val DECIMAL_KEY: String = "kontinuity.decimal"
private const val DURATION_KEY: String = "kontinuity.duration"
private const val MISSING_KEY: String = "kontinuity.missing"
private const val TEXT: String = "payments"
private const val NUMBER: Long = 42L
private const val DECIMAL: Double = 12.5

private fun recorded(message: String = MESSAGE, failure: Throwable? = null): LoggedRecord {
    val logger = RecordingLogger()
    logger.log(LogLevel.Info) {
        field(name = TEXT_KEY, value = TEXT)
        field(name = NUMBER_KEY, value = NUMBER)
        field(name = DECIMAL_KEY, value = DECIMAL)
        duration(name = DURATION_KEY, value = 2.seconds)
        failure?.let { thrown -> cause(thrown) }
        message
    }
    return logger.records.single()
}

class LoggedRecordTest : FunSpec({
    test("a record reads every field by its type") {
        val record = recorded()
        record.level shouldBe LogLevel.Info
        record.logger shouldBe "kontinuity"
        record.message shouldBe MESSAGE
        record.fields.keys shouldBe setOf(TEXT_KEY, NUMBER_KEY, DECIMAL_KEY, DURATION_KEY)
        record.text(TEXT_KEY) shouldBe TEXT
        record.number(NUMBER_KEY) shouldBe NUMBER
        record.decimal(DECIMAL_KEY) shouldBe DECIMAL
        record.duration(DURATION_KEY) shouldBe 2.seconds
        record.cause.shouldBeNull()
    }

    test("a field of another type or a missing field reads as null") {
        val record = recorded()
        listOf(NUMBER_KEY, MISSING_KEY).forEach { key -> record.text(key).shouldBeNull() }
        listOf(TEXT_KEY, MISSING_KEY).forEach { key -> record.number(key).shouldBeNull() }
        listOf(TEXT_KEY, MISSING_KEY).forEach { key -> record.decimal(key).shouldBeNull() }
        listOf(TEXT_KEY, MISSING_KEY).forEach { key -> record.duration(key).shouldBeNull() }
    }

    test("a record keeps its cause") {
        val failure = IllegalStateException(MESSAGE)
        recorded(failure = failure).cause shouldBeSameInstanceAs failure
    }

    test("records are equal by level, logger and event and show only level, logger and message") {
        val record = recorded()
        val same = LoggedRecord(level = record.level, logger = record.logger, event = record.event)
        record shouldBe same
        record.hashCode() shouldBe same.hashCode()
        record shouldNotBe LoggedRecord(level = LogLevel.Warn, logger = record.logger, event = record.event)
        record shouldNotBe LoggedRecord(level = record.level, logger = OTHER, event = record.event)
        record shouldNotBe recorded(OTHER)
        record.equals(MESSAGE) shouldBe false
        record.toString() shouldBe "Info kontinuity: Something happened"
    }
})
