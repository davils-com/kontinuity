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
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

private const val MESSAGE: String = "Something happened"
private const val OTHER: String = "Something else happened"
private const val BROKEN: String = "broken"
private const val CHILD: String = "cache"
private const val CHECKS: Long = 4L

class RecordingLoggerTest : FunSpec({
    test("a logger enables the levels from its threshold on and never off") {
        val logger = RecordingLogger(threshold = LogLevel.Info)
        logger.isEnabled(LogLevel.Debug) shouldBe false
        logger.isEnabled(LogLevel.Info) shouldBe true
        logger.isEnabled(LogLevel.Error) shouldBe true
        logger.isEnabled(LogLevel.Off) shouldBe false
        RecordingLogger(threshold = LogLevel.Off).isEnabled(LogLevel.Error) shouldBe false
        logger.checks shouldBe CHECKS
    }

    test("a child shares the records and counters of its parent") {
        val logger = RecordingLogger()
        val child = logger.child(CHILD)
        child.name.value shouldBe "kontinuity.cache"
        child.log(LogLevel.Warn) { MESSAGE }
        logger.log(LogLevel.Info) { OTHER }
        logger.messages shouldContainExactly listOf(MESSAGE, OTHER)
        logger.single(MESSAGE).logger shouldBe "kontinuity.cache"
        logger.of(OTHER).single().level shouldBe LogLevel.Info
        logger.children shouldBe 1L
        logger.toString() shouldBe "RecordingLogger(kontinuity, threshold=Trace, records=2)"
    }

    test("a failing logger throws on every record and every child") {
        val logger = RecordingLogger(
            failure = { IllegalStateException(BROKEN) },
            childFailure = { IllegalArgumentException(BROKEN) },
        )
        shouldThrow<IllegalStateException> { logger.log(LogLevel.Info) { MESSAGE } }
        shouldThrow<IllegalArgumentException> { logger.child(CHILD) }
        logger.records.shouldBeEmpty()
        logger.children shouldBe 1L
    }

    test("a logger hands every kept record on") {
        val handed = ArrayDeque<LoggedRecord>()
        val logger = RecordingLogger(onRecord = { record -> handed.addLast(record) })
        logger.log(LogLevel.Info) { MESSAGE }
        handed.single() shouldBe logger.records.single()
    }
})
