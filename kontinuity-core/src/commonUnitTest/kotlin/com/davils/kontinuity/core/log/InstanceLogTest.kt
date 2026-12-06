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

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.core.backoff.Jitter
import com.davils.kontinuity.core.backoff.delayBefore
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kontinuity.core.backoff.jittered
import com.davils.kontinuity.core.environment
import com.davils.kontinuity.core.filter.FailureVerdict
import com.davils.kontinuity.core.filter.failures
import com.davils.kontinuity.core.fixture.FirstChildRefusingLogger
import com.davils.kontinuity.core.fixture.SwitchedLogger
import com.davils.kontinuity.core.telemetry.nextFraction
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.kheck.LogLevel
import com.davils.kore.kheck.Logger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val NAME: String = "payments"
private const val MESSAGE: String = "Something happened"
private const val BROKEN: String = "broken"
private const val INSTANCE: String = "kontinuity.instance"
private const val CALLBACK: String = "kontinuity.callback"
private const val FAILURE_TYPE: String = "error.type"
private const val COUNT: String = "kontinuity.count"
private const val FILTER_FAILED: String = "A failure filter failed and the failure counted as recorded"
private const val ENTROPY_FAILED: String = "The entropy failed and secure randomness took its place"
private const val MANY: Int = 1_000
private const val OCCURRENCES: String = "kontinuity.occurrences"
private const val REPEATED_CALLS: Int = 1_000
private const val NESTED: String = "A record written from inside the logger"
private const val OTHER_NAME: String = "orders"
private const val OTHER_MESSAGE: String = "Something else happened"
private const val RECORD: String = "something"
private const val OTHER_RECORD: String = "something_else"
private const val FILTER_RECORDS: Int = 3
private const val TRACKED_RECORDS: Int = 3
private const val BEYOND_LIMIT: Int = 4
private const val SHARED_RECORDS: Int = 3
private const val CHECKS_OF_TWO_WARNINGS: Long = 4L
private const val DOUBLINGS: Int = 10
private const val FILTER_AND_INTERVAL: Int = 4
private const val NESTED_SKIPS: Long = 4L

private fun environmentOf(logger: Logger, failures: FailureLogging = FailureLogging.Type): Environment = environment {
    logging {
        this.logger = logger
        this.failures = failures
    }
}

private fun logOf(environment: Environment, kind: ResilienceKind = ResilienceKind.CircuitBreaker): InstanceLog =
    InstanceLog(environment, kind, InstanceName.of(NAME))

class InstanceLogTest : FunSpec({
    test("a record goes to the child of its kind with the name of the instance") {
        val logger = RecordingLogger()
        val log = logOf(environmentOf(logger))
        log.write(LogLevel.Info) {
            field(name = COUNT, value = 1)
            MESSAGE
        }
        val record = logger.single(MESSAGE)
        record.level shouldBe LogLevel.Info
        record.logger shouldBe "kontinuity.circuit_breaker"
        record.text(INSTANCE) shouldBe NAME
        record.number(COUNT) shouldBe 1L
        record.toString() shouldBe "Info kontinuity.circuit_breaker: Something happened"
    }

    test("every kind writes to its own child, made once per environment and never per instance") {
        val logger = RecordingLogger()
        val environment = environmentOf(logger)
        val logs = List(MANY) { logOf(environment, ResilienceKind.DispatcherBulkhead) }
        logger.children shouldBe 0L
        logs.forEach { log -> log.write(LogLevel.Info) { MESSAGE } }
        logOf(environment, ResilienceKind.Cache).write(LogLevel.Info) { MESSAGE }
        logger.children shouldBe 2L
        logger.records.map { record -> record.logger }.toSet() shouldBe
            setOf("kontinuity.dispatcher_bulkhead", "kontinuity.cache")
    }

    test("a disabled level and the logger that writes nothing ask for nothing") {
        val logger = RecordingLogger(threshold = LogLevel.Warn)
        val log = logOf(environmentOf(logger))
        log.write(LogLevel.Info) { error(BROKEN) }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 1L
        val quiet = environment { }
        val none = logOf(quiet)
        none.write(LogLevel.Error) { error(BROKEN) }
        none.contained(Callback.Interval, IllegalStateException(BROKEN))
        none.flush()
        quiet.loggingFailures shouldBe 0L
        RecordingLogger(threshold = LogLevel.Off).isEnabled(LogLevel.Error) shouldBe false
        logger.isEnabled(LogLevel.Off) shouldBe false
    }

    test("a logger that throws, even a cancellation, is contained and counted") {
        listOf<() -> Throwable>(
            { IllegalStateException(BROKEN) },
            { CancellationException(BROKEN) },
        ).forEach { failure ->
            val environment = environmentOf(RecordingLogger(failure = failure))
            val log = logOf(environment)
            log.write(LogLevel.Warn) { MESSAGE }
            log.write(LogLevel.Warn) { MESSAGE }
            environment.loggingFailures shouldBe 2L
        }
    }

    test("a logger whose children cannot be made is asked again at every record and counted each time") {
        val logger = RecordingLogger(childFailure = { CancellationException(BROKEN) })
        val environment = environmentOf(logger)
        val log = logOf(environment)
        log.write(LogLevel.Warn) { MESSAGE }
        log.write(LogLevel.Warn) { MESSAGE }
        environment.loggingFailures shouldBe 2L
        logger.children shouldBe 2L
        logger.records.shouldBeEmpty()
    }

    test("a child that failed once is made at the next record and kept") {
        val recording = RecordingLogger()
        val environment = environmentOf(FirstChildRefusingLogger(recording))
        val log = logOf(environment)
        repeat(2) { log.write(LogLevel.Warn) { MESSAGE } }
        logOf(environment).write(LogLevel.Info) { MESSAGE }
        recording.records.size shouldBe 2
        recording.children shouldBe 1L
        environment.loggingFailures shouldBe 1L
    }

    test("a contained callback is logged once per name, kind and callback with the type of its failure") {
        val logger = RecordingLogger()
        val environment = environmentOf(logger)
        val log = logOf(environment)
        repeat(2) { log.contained(Callback.FailureFilter, IllegalArgumentException(BROKEN)) }
        logOf(environment).contained(Callback.FailureFilter, IllegalArgumentException(BROKEN))
        logOf(environment, ResilienceKind.Retry).contained(Callback.FailureFilter, IllegalArgumentException(BROKEN))
        InstanceLog(environment, ResilienceKind.CircuitBreaker, InstanceName.of(OTHER_NAME))
            .contained(Callback.FailureFilter, IllegalArgumentException(BROKEN))
        log.contained(Callback.Interval, IllegalArgumentException(BROKEN))
        val filtered = logger.of(FILTER_FAILED)
        filtered.size shouldBe FILTER_RECORDS
        val record = filtered.first()
        record.level shouldBe LogLevel.Warn
        record.text(CALLBACK) shouldBe "FailureFilter"
        record.text(FAILURE_TYPE) shouldBe "IllegalArgumentException"
        record.cause.shouldBeNull()
        logger.messages.size shouldBe FILTER_AND_INTERVAL
    }

    test("every callback has a sentence of its own") {
        val logger = RecordingLogger()
        val log = logOf(environmentOf(logger))
        Callback.entries.forEach { callback -> log.contained(callback, IllegalStateException(BROKEN)) }
        logger.messages.toSet().size shouldBe Callback.entries.size
        logger.records.map { record -> record.text(CALLBACK) } shouldContainExactly
            Callback.entries.map { callback -> callback.name }
    }

    test("the full failure logging shows the failure itself") {
        val logger = RecordingLogger()
        val log = logOf(environmentOf(logger, FailureLogging.Full))
        val failure = IllegalStateException(BROKEN)
        log.contained(Callback.Lifetime, failure)
        logger.records.single().cause shouldBeSameInstanceAs failure
    }

    test("a noted failure is written only once the log is flushed") {
        val logger = RecordingLogger()
        val log = logOf(environmentOf(logger))
        log.noted(Callback.Entropy, IllegalStateException(BROKEN))
        log.noted(Callback.Entropy, IllegalStateException(BROKEN))
        logger.records.shouldBeEmpty()
        log.flush()
        log.flush()
        logger.single(ENTROPY_FAILED).text(CALLBACK) shouldBe "Entropy"
    }

    test("a failing predicate of a failure filter is logged to the log that asks") {
        val logger = RecordingLogger()
        val log = logOf(environmentOf(logger))
        val filter = failures { ignoreIf { _ -> error(BROKEN) } }
        filter.verdictOf(IllegalArgumentException(BROKEN), log) shouldBe FailureVerdict.Recorded
        filter.verdictOf(IllegalArgumentException(BROKEN), log) shouldBe FailureVerdict.Recorded
        failures { record<IllegalArgumentException>() }.verdictOf(IllegalArgumentException(BROKEN), log) shouldBe
            FailureVerdict.Recorded
        logger.single(FILTER_FAILED).text(FAILURE_TYPE) shouldBe "IllegalStateException"
    }

    test("a failing entropy is noted by the fraction and the backoff and written on flush") {
        val logger = RecordingLogger()
        val log = logOf(environmentOf(logger))
        val failing = Entropy { throw CancellationException(BROKEN) }
        val fraction = failing.nextFraction(log)
        (fraction in 0.0..<1.0) shouldBe true
        Entropy { 0L }.nextFraction(log) shouldBe 0.0
        val backoff = fixed(2.seconds).jittered(Jitter.Decorrelated)
        val delay = backoff.delayBefore(attempt = 2, previous = Duration.ZERO, entropy = failing, log = log)
        (delay <= backoff.maximum) shouldBe true
        logger.records.shouldBeEmpty()
        log.flush()
        logger.single(ENTROPY_FAILED).text(FAILURE_TYPE) shouldBe "IllegalStateException"
    }

    test("a record written from inside the logger is skipped and counted instead of recursing") {
        val holder = ArrayDeque<InstanceLog>()
        val logger = RecordingLogger(
            onRecord = { _ ->
                holder.first().write(LogLevel.Warn) { NESTED }
                holder.first().contained(Callback.Weigher, IllegalStateException(BROKEN))
            },
        )
        val environment = environmentOf(logger)
        holder.addLast(logOf(environment))
        holder.first().write(LogLevel.Info) { MESSAGE }
        holder.first().write(LogLevel.Info) { MESSAGE }
        logger.messages shouldContainExactly listOf(MESSAGE, MESSAGE)
        environment.loggingSkipped shouldBe NESTED_SKIPS
        environment.loggingFailures shouldBe 0L
        environmentOf(RecordingLogger()).loggingSkipped shouldBe 0L
    }

    test("a logger that fails from inside a record leaves the log usable") {
        val holder = ArrayDeque<InstanceLog>()
        val logger = RecordingLogger(onRecord = { _ -> error(BROKEN) })
        val environment = environmentOf(logger)
        holder.addLast(logOf(environment))
        holder.first().write(LogLevel.Info) { MESSAGE }
        holder.first().write(LogLevel.Info) { MESSAGE }
        logger.messages.size shouldBe 2
        environment.loggingFailures shouldBe 2L
        environment.loggingSkipped shouldBe 0L
    }

    test("a repeated record is written at its occurrences that are a power of two, across instances of a name") {
        val logger = RecordingLogger()
        val environment = environmentOf(logger)
        repeat(REPEATED_CALLS) { logOf(environment).writeRepeated(RECORD, LogLevel.Warn) { MESSAGE } }
        logger.of(MESSAGE).map { record -> record.number(OCCURRENCES) } shouldContainExactly
            List(DOUBLINGS) { exponent -> 1L shl exponent }
        logger.records.first().text(INSTANCE) shouldBe NAME
        logOf(environment).writeRepeated(OTHER_RECORD, LogLevel.Warn) { OTHER_MESSAGE }
        logOf(environment, ResilienceKind.Cache).writeRepeated(RECORD, LogLevel.Warn) { OTHER_MESSAGE }
        logger.of(OTHER_MESSAGE).size shouldBe 2
        environment.writer.trackedCount shouldBe TRACKED_RECORDS
    }

    test("names beyond the tracking limit share one count per kind and record") {
        val logger = RecordingLogger()
        val environment = environmentOf(logger)
        val names = ResilienceLogging.MAXIMUM_TRACKED_INSTANCES + BEYOND_LIMIT
        repeat(names) { index ->
            InstanceLog(environment, ResilienceKind.Cache, InstanceName.of("cache-$index"))
                .writeRepeated(RECORD, LogLevel.Warn) { MESSAGE }
        }
        logger.records.size shouldBe ResilienceLogging.MAXIMUM_TRACKED_INSTANCES + SHARED_RECORDS
        environment.writer.trackedCount shouldBe ResilienceLogging.MAXIMUM_TRACKED_INSTANCES + 1
    }

    test("a repeated record and a contained callback track nothing while logging is off") {
        val quiet = environment { }
        val log = logOf(quiet)
        repeat(REPEATED_CALLS) {
            log.writeRepeated(RECORD, LogLevel.Warn) { error(BROKEN) }
            log.noted(Callback.Entropy, IllegalStateException(BROKEN))
            log.flush()
        }
        quiet.writer.trackedCount shouldBe 0
    }

    test("a logger that calls an instance of another environment from inside a record is skipped, too") {
        val holder = ArrayDeque<InstanceLog>()
        val logger = RecordingLogger(onRecord = { _ -> holder.first().write(LogLevel.Warn) { NESTED } })
        val base = environmentOf(logger)
        val derived = environment(base) { eventCapacity = 1 }
        holder.addLast(logOf(derived, ResilienceKind.Cache))
        logOf(base).write(LogLevel.Info) { MESSAGE }
        logger.messages shouldContainExactly listOf(MESSAGE)
        derived.loggingSkipped shouldBe 1L
        base.loggingSkipped shouldBe 0L
        holder.first().write(LogLevel.Info) { MESSAGE }
        logger.messages shouldContainExactly listOf(MESSAGE, MESSAGE)
        derived.loggingSkipped shouldBe 2L
    }

    test("a callback that fails while warnings are disabled is logged once they are enabled") {
        val recording = RecordingLogger()
        val switched = SwitchedLogger(recording)
        val log = logOf(environmentOf(switched))
        log.contained(Callback.Interval, IllegalStateException(BROKEN))
        recording.records.shouldBeEmpty()
        switched.isOn = true
        repeat(2) { log.contained(Callback.Interval, IllegalStateException(BROKEN)) }
        recording.records.size shouldBe 1
    }

    test("a flush without a note writes nothing and a note after a flush is written by the next one") {
        val logger = RecordingLogger()
        val log = logOf(environmentOf(logger))
        repeat(REPEATED_CALLS) { log.flush() }
        log.noted(Callback.Entropy, IllegalStateException(BROKEN))
        log.flush()
        log.flush()
        log.noted(Callback.Interval, IllegalStateException(BROKEN))
        logger.records.size shouldBe 1
        log.flush()
        logger.records.map { record -> record.text(CALLBACK) } shouldContainExactly listOf("Entropy", "Interval")
        logger.checks shouldBe CHECKS_OF_TWO_WARNINGS
    }
})
