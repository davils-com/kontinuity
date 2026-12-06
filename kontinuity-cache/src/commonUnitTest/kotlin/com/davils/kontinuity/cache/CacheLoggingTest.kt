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
package com.davils.kontinuity.cache

import com.davils.kontinuity.cache.fixture.CACHE
import com.davils.kontinuity.cache.fixture.Gate
import com.davils.kontinuity.cache.fixture.KEY
import com.davils.kontinuity.cache.fixture.OTHER_KEY
import com.davils.kontinuity.cache.fixture.VALUE
import com.davils.kontinuity.cache.fixture.failureOf
import com.davils.kontinuity.cache.fixture.smallCache
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.log.FailureLogging
import com.davils.kontinuity.testing.LoggedRecord
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.testEnvironment
import com.davils.kore.kheck.LogLevel
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val LOAD_FAILED: String = "A load of the cache failed"
private const val STALE_SERVED: String = "The cache served a stale value after a failed load"
private const val CLEARED: String = "The cache was cleared"
private const val SWEPT: String = "A sweep of the cache removed expired entries"
private const val WEIGHER_FAILED: String = "A weigher failed and the write was refused"
private const val LIFETIME_FAILED: String = "A lifetime function failed and the entry expired at once"
private const val BROKEN: String = "broken"
private const val CALLS: Int = 20
private const val DOUBLINGS: Int = 5
private const val RECORDS_WITHOUT_KEYS: Int = 3
private val LIFETIME = 10.seconds
private val GRACE = 30.seconds

private fun loggedEnvironment(
    logger: RecordingLogger,
    timeSource: TimeSource.WithComparableMarks,
    failures: FailureLogging = FailureLogging.Type,
): Environment = testEnvironment(timeSource) {
    logging {
        this.logger = logger
        this.failures = failures
    }
}

private fun LoggedRecord.shownText(): String = "$message ${fields.keys.mapNotNull(::text)}"

class CacheLoggingTest : FunSpec({
    coroutineTestScope = true

    test("hits, misses, writes and loads write nothing") {
        val logger = RecordingLogger()
        val cache = smallCache(loggedEnvironment(logger, testCoroutineScheduler.timeSource))
        repeat(CALLS) {
            cache.put(key = KEY, value = VALUE)
            cache[KEY] shouldBe VALUE
            cache[OTHER_KEY].shouldBeNull()
            cache.getOrLoad(OTHER_KEY) { VALUE } shouldBe VALUE
            cache.remove(OTHER_KEY)
        }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }

    test("a clear is logged with the number of entries it removed") {
        val logger = RecordingLogger()
        val cache = smallCache(loggedEnvironment(logger, testCoroutineScheduler.timeSource))
        cache.put(key = KEY, value = VALUE)
        cache.put(key = OTHER_KEY, value = VALUE)
        cache.clear()
        val record = logger.single(CLEARED)
        record.level shouldBe LogLevel.Info
        record.logger shouldBe "kontinuity.cache"
        record.text("kontinuity.instance") shouldBe CACHE
        record.number("kontinuity.cache.entries") shouldBe 2L
    }

    test("a failed load is logged by its type at its occurrences that are a power of two") {
        val logger = RecordingLogger()
        val cache = smallCache(loggedEnvironment(logger, testCoroutineScheduler.timeSource))
        repeat(CALLS) { failureOf { cache.getOrLoad(KEY) { error(BROKEN) } } }
        val records = logger.of(LOAD_FAILED)
        records.map { record -> record.number("kontinuity.occurrences") } shouldContainExactly
            List(DOUBLINGS) { exponent -> 1L shl exponent }
        val record = records.first()
        record.level shouldBe LogLevel.Warn
        record.text("error.type") shouldBe "IllegalStateException"
        record.cause.shouldBeNull()
    }

    test("the full failure logging shows the failure of a load") {
        val logger = RecordingLogger()
        val cache = smallCache(loggedEnvironment(logger, testCoroutineScheduler.timeSource, FailureLogging.Full))
        val failure = IllegalStateException(BROKEN)
        failureOf { cache.getOrLoad(KEY) { throw failure } }
        logger.single(LOAD_FAILED).cause shouldBeSameInstanceAs failure
    }

    test("a stale value served after a failed reload is logged at debug level") {
        val logger = RecordingLogger()
        val cache = smallCache(loggedEnvironment(logger, testCoroutineScheduler.timeSource)) {
            expireAfterWrite = LIFETIME
            staleOnFailure = GRACE
        }
        cache.put(key = KEY, value = VALUE)
        delay(LIFETIME)
        val gate = Gate<String>()
        val leader = async { cache.getOrLoad(KEY) { gate.pass() } }
        testCoroutineScheduler.runCurrent()
        gate.fail(IllegalStateException(BROKEN))
        leader.await() shouldBe VALUE
        val stale = logger.single(STALE_SERVED)
        stale.level shouldBe LogLevel.Debug
        stale.number("kontinuity.occurrences") shouldBe 1L
        logger.single(LOAD_FAILED).level shouldBe LogLevel.Warn
    }

    test("a sweep that removes expired entries is logged once with their number") {
        val logger = RecordingLogger()
        val cache = smallCache(loggedEnvironment(logger, testCoroutineScheduler.timeSource)) {
            expireAfterWrite = LIFETIME
        }
        cache.put(key = KEY, value = VALUE)
        cache.put(key = OTHER_KEY, value = VALUE)
        cache.cleanUp() shouldBe 0
        logger.records.shouldBeEmpty()
        delay(LIFETIME)
        cache.cleanUp() shouldBe 2
        val record = logger.single(SWEPT)
        record.level shouldBe LogLevel.Debug
        record.number("kontinuity.cache.expired") shouldBe 2L
    }

    test("a failing weigher and a failing lifetime are logged once each") {
        val logger = RecordingLogger()
        val cache = smallCache(loggedEnvironment(logger, testCoroutineScheduler.timeSource)) {
            maximumWeight = 1L
            weigher { key, _ -> 1.also { check(key != KEY) { BROKEN } } }
            expireAfter { key, _ -> 1.minutes.takeIf { key != OTHER_KEY } ?: error(BROKEN) }
        }
        repeat(CALLS) {
            failureOf { cache.put(key = KEY, value = VALUE) }
            cache.put(key = OTHER_KEY, value = VALUE)
        }
        logger.single(WEIGHER_FAILED).text("kontinuity.callback") shouldBe "Weigher"
        logger.single(LIFETIME_FAILED).text("kontinuity.callback") shouldBe "Lifetime"
    }

    test("no record shows a key of the cache") {
        val logger = RecordingLogger()
        val cache = smallCache(loggedEnvironment(logger, testCoroutineScheduler.timeSource)) {
            expireAfterWrite = LIFETIME
            isRecordingKeys = true
        }
        cache.put(key = KEY, value = VALUE)
        failureOf { cache.getOrLoad(OTHER_KEY) { error(BROKEN) } }
        delay(LIFETIME)
        cache.cleanUp()
        cache.put(key = KEY, value = VALUE)
        cache.clear()
        logger.records.size shouldBe RECORDS_WITHOUT_KEYS
        logger.records.forEach { record ->
            record.shownText() shouldNotContain KEY
            record.shownText() shouldNotContain OTHER_KEY
        }
    }
})
