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

package com.davils.kontinuity.adaptive

import com.davils.kollect.core.meterRegistry
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kontinuity.adaptive.fixture.LIMIT
import com.davils.kontinuity.adaptive.fixture.LIMITER
import com.davils.kontinuity.adaptive.fixture.count
import com.davils.kontinuity.adaptive.fixture.fixedLimiter
import com.davils.kontinuity.adaptive.fixture.gauge
import com.davils.kontinuity.adaptive.fixture.sum
import com.davils.kontinuity.adaptive.fixture.virtualEnvironment
import com.davils.kontinuity.adaptive.fixture.withScope
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kontinuity.testing.recordEvents
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.kheck.LogLevel
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val CALLS: String = "kontinuity.concurrency_limiter.calls"
private const val LIMIT_GAUGE: String = "kontinuity.concurrency_limiter.limit"
private const val IN_FLIGHT: String = "kontinuity.concurrency_limiter.in_flight"
private const val CHANGED: String = "The concurrency limiter changed its limit"
private const val REPEATS: Int = 20
private const val CRITICAL: String = "critical"

class ConcurrencyLimiterTelemetryTest : FunSpec({
    coroutineTestScope = true

    test("the events tell every refusal and every new limit") {
        val limiter = concurrencyLimiter(LIMITER, virtualEnvironment()) {
            algorithm = aimdLimit(initial = 1, min = 1, max = 2)
            window = 1.seconds
            minWindowSamples = 1
        }
        val log = recordEvents(limiter.events)
        val permit = limiter.tryAcquire().shouldNotBeNull()
        limiter.tryAcquire(Criticality.Sheddable).shouldBeNull()
        delay(1.seconds)
        permit.succeeded(1.milliseconds)
        testCoroutineScheduler.runCurrent()
        log.stop()
        log.events.map(ConcurrencyLimiterEvent::toString) shouldContainExactly listOf(
            "Rejected(api, sheddable, limit=1, inFlight=1)",
            "LimitChanged(api, 1 -> 2)",
        )
        log.events.map(ConcurrencyLimiterEvent::kind).toSet() shouldBe setOf(ResilienceKind.ConcurrencyLimiter)
        val rejected = log.only<ConcurrencyLimiterEvent.Rejected>().single()
        rejected.criticality shouldBe Criticality.Sheddable
        rejected.limit shouldBe 1
        rejected.inFlight shouldBe 1
        val changed = log.only<ConcurrencyLimiterEvent.LimitChanged>().single()
        changed.previous shouldBe 1
        changed.limit shouldBe 2
    }

    test("the meters count every decision and show the limit and the calls in flight") {
        val registry = meterRegistry()
        val limiter = fixedLimiter(virtualEnvironment { meters(registry) })
        registry.gauge(LIMIT_GAUGE, LIMITER) shouldBe LIMIT.toDouble()
        val permits = List(LIMIT) { limiter.tryAcquire().shouldNotBeNull() }
        registry.gauge(IN_FLIGHT, LIMITER) shouldBe LIMIT.toDouble()
        limiter.tryAcquire().shouldBeNull()
        permits[0].succeeded(1.milliseconds)
        permits[1].dropped()
        permits.drop(2).forEach { permit -> permit.ignored() }
        registry.gauge(IN_FLIGHT, LIMITER) shouldBe 0.0
        registry.sum(CALLS, LIMITER, "admitted", CRITICAL) shouldBe LIMIT.toDouble()
        registry.sum(CALLS, LIMITER, "rejected", CRITICAL) shouldBe 1.0
        registry.sum(CALLS, LIMITER, "succeeded", CRITICAL) shouldBe 1.0
        registry.sum(CALLS, LIMITER, "dropped", CRITICAL) shouldBe 1.0
        registry.sum(CALLS, LIMITER, "ignored", CRITICAL) shouldBe (LIMIT - 2).toDouble()
        registry.count("kontinuity.concurrency_limiter.latency", LIMITER) shouldBe 1L
    }

    test("the meters follow a new limit") {
        val registry = meterRegistry()
        val limiter = concurrencyLimiter(LIMITER, virtualEnvironment { meters(registry) }) {
            algorithm = aimdLimit(initial = 1, min = 1, max = 2)
            window = 1.seconds
            minWindowSamples = 1
        }
        val permit = limiter.tryAcquire().shouldNotBeNull()
        delay(1.seconds)
        permit.succeeded(1.milliseconds)
        registry.gauge(LIMIT_GAUGE, LIMITER) shouldBe 2.0
    }

    test("the events reach the topic of the event bus") {
        withScope { scope ->
            val bus = testEventBus(scope)
            val limiter = fixedLimiter(virtualEnvironment { events(bus) })
            val recorder = EventRecorder<ConcurrencyLimiterEvent>()
            bus[ConcurrencyLimiterEvent.TOPIC].consume("recorder") { handle(recorder::record) }
            val permits = List(LIMIT) { limiter.tryAcquire().shouldNotBeNull() }
            limiter.tryAcquire().shouldBeNull()
            recorder.awaitCount(1)
            recorder.payloads.single().shouldBeInstanceOf<ConcurrencyLimiterEvent.Rejected>()
            permits.forEach { permit -> permit.ignored() }
        }
    }

    test("a new limit is logged at debug level with both limits") {
        val logger = RecordingLogger()
        val limiter = concurrencyLimiter(LIMITER, virtualEnvironment { logging { this.logger = logger } }) {
            algorithm = aimdLimit(initial = 1, min = 1, max = 2)
            window = 1.seconds
            minWindowSamples = 1
        }
        val permit = limiter.tryAcquire().shouldNotBeNull()
        delay(1.seconds)
        permit.succeeded(1.milliseconds)
        val record = logger.single(CHANGED)
        record.level shouldBe LogLevel.Debug
        record.logger shouldBe "kontinuity.concurrency_limiter"
        record.text("kontinuity.instance") shouldBe LIMITER
        record.number("kontinuity.concurrency_limiter.previous_limit") shouldBe 1L
        record.number("kontinuity.concurrency_limiter.limit") shouldBe 2L
    }

    test("admitted, refused and ended calls write nothing") {
        val logger = RecordingLogger()
        val limiter = fixedLimiter(virtualEnvironment { logging { this.logger = logger } })
        repeat(REPEATS) {
            limiter.execute { }
            val permits = List(LIMIT) { limiter.tryAcquire().shouldNotBeNull() }
            limiter.tryAcquire().shouldBeNull()
            permits.forEach { permit -> permit.dropped() }
        }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }
})
