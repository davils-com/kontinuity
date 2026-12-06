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

package com.davils.kontinuity.core.log

import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.environment
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.LoggerName
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

private const val BROKEN: String = "broken"
private const val INSTANCE: String = "payments"
private const val MESSAGE: String = "A record"

private fun loggingTo(logger: Logger, failures: FailureLogging = FailureLogging.Type): ResilienceLogging = environment {
    logging {
        this.logger = logger
        this.failures = failures
    }
}.logging

class ResilienceLoggingTest : FunSpec({
    test("an environment writes nothing by default") {
        Environment.Default.logging shouldBeSameInstanceAs ResilienceLogging.None
        ResilienceLogging.None.logger shouldBeSameInstanceAs Logger.None
        ResilienceLogging.None.failures shouldBe FailureLogging.Type
        Environment.Default.loggingFailures shouldBe 0L
        environment { }.logging shouldBe ResilienceLogging.None
    }

    test("the block sets the logger and how much of failures is shown") {
        val logger = RecordingLogger()
        val logging = loggingTo(logger, FailureLogging.Full)
        logging.logger shouldBeSameInstanceAs logger
        logging.failures shouldBe FailureLogging.Full
    }

    test("the settings compare by logger and failures and show the name of the logger") {
        val logger = RecordingLogger()
        val logging = loggingTo(logger)
        logging shouldBe loggingTo(logger)
        logging.hashCode() shouldBe loggingTo(logger).hashCode()
        logging shouldNotBe loggingTo(logger, FailureLogging.Full)
        logging shouldNotBe loggingTo(RecordingLogger())
        logging.equals(BROKEN) shouldBe false
        logging.toString() shouldBe "ResilienceLogging(logger=kontinuity, failures=Type)"
        ResilienceLogging.None.toString() shouldBe "ResilienceLogging(logger=, failures=Type)"
    }

    test("a logger that cannot tell its name is shown as a question mark") {
        val nameless = object : Logger by RecordingLogger() {
            override val name: LoggerName get() = error(BROKEN)
        }
        loggingTo(nameless).toString() shouldBe "ResilienceLogging(logger=?, failures=Type)"
    }

    test("a second logging block is a duplicate") {
        val refusal = shouldThrow<ValidationException> {
            environment {
                logging { logger = RecordingLogger() }
                logging { failures = FailureLogging.Full }
            }
        }
        refusal.report.violations
            .single()
            .code shouldBe ViolationCode.DUPLICATE
    }

    test("an environment keeps the logging of its base, a logging block changes only what it sets") {
        val logger = RecordingLogger()
        val base = environment { logging { this.logger = logger } }
        val derived = environment(base) { eventCapacity = 1 }
        derived.logging shouldBeSameInstanceAs base.logging
        val replaced = environment(base) { logging { failures = FailureLogging.Full } }
        replaced.logging.logger shouldBeSameInstanceAs logger
        replaced.logging.failures shouldBe FailureLogging.Full
    }

    test("an environment that shares the logger of its base counts the failures of that logger on its own") {
        val logger = RecordingLogger(failure = { IllegalStateException(BROKEN) })
        val base = environment { logging { this.logger = logger } }
        val derived = environment(base) { eventCapacity = 1 }
        val log = InstanceLog(derived, ResilienceKind.Retry, InstanceName.of(INSTANCE))
        repeat(2) { log.write(LogLevel.Warn) { MESSAGE } }
        derived.loggingFailures shouldBe 2L
        base.loggingFailures shouldBe 0L
        logger.records.shouldBeEmpty()
    }

    test("a logging block that sets the logger alone keeps how much of failures the base shows") {
        val base = environment { logging { failures = FailureLogging.Full } }
        val logger = RecordingLogger()
        val derived = environment(base) { logging { this.logger = logger } }
        derived.logging.logger shouldBeSameInstanceAs logger
        derived.logging.failures shouldBe FailureLogging.Full
    }

    test("a closed logging builder refuses every change") {
        val opened = ArrayDeque<ResilienceLoggingBuilder>()
        environment { logging { opened.addLast(this) } }
        val builder = opened.single()
        shouldThrow<IllegalStateException> { builder.logger = Logger.None }
        shouldThrow<IllegalStateException> { builder.failures = FailureLogging.Full }
        builder.validate().isValid shouldBe true
    }
})
