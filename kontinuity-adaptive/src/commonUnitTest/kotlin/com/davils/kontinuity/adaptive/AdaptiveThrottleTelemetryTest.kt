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
import com.davils.konfetti.core.bus.Entropy
import com.davils.konfetti.testing.EventRecorder
import com.davils.konfetti.testing.testEventBus
import com.davils.kontinuity.adaptive.fixture.ALWAYS_REJECT
import com.davils.kontinuity.adaptive.fixture.BROKEN
import com.davils.kontinuity.adaptive.fixture.NEVER_REJECT
import com.davils.kontinuity.adaptive.fixture.THROTTLE
import com.davils.kontinuity.adaptive.fixture.admitted
import com.davils.kontinuity.adaptive.fixture.gauge
import com.davils.kontinuity.adaptive.fixture.refuse
import com.davils.kontinuity.adaptive.fixture.sum
import com.davils.kontinuity.adaptive.fixture.throttleOf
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
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.minutes

private const val CALLS: String = "kontinuity.throttle.calls"
private const val PROBABILITY: String = "kontinuity.throttle.probability"
private const val STARTED: String = "The throttle started to reject calls locally"
private const val STOPPED: String = "The throttle stopped rejecting calls locally"
private const val ENTROPY_FAILED: String = "The entropy failed and secure randomness took its place"
private const val REJECTED: Int = 4
private const val REPEATS: Int = 20
private const val FOUR_FIFTHS: Double = 0.8
private const val HALF: Double = 0.5

class AdaptiveThrottleTelemetryTest : FunSpec({
    coroutineTestScope = true

    test("the events tell the start, every local rejection and the end of throttling") {
        val throttle = throttleOf(ALWAYS_REJECT)
        val log = recordEvents(throttle.events)
        throttle.refuse(REJECTED)
        throttle.tryAcquire(Criticality.Sheddable).shouldBeNull()
        delay(throttle.config.window + 1.minutes)
        throttle.admitted().accepted()
        testCoroutineScheduler.runCurrent()
        log.stop()
        log.events.map(ThrottleEvent::toString) shouldContainExactly listOf(
            "Started(payments, probability=0.5)",
            "Throttled(payments, sheddable, probability=0.8)",
            "Stopped(payments)",
        )
        log.events.map(ThrottleEvent::kind).toSet() shouldBe setOf(ResilienceKind.Throttle)
        log.only<ThrottleEvent.Started>().single().probability shouldBe HALF
        val throttled = log.only<ThrottleEvent.Throttled>().single()
        throttled.criticality shouldBe Criticality.Sheddable
        throttled.probability shouldBe FOUR_FIFTHS
    }

    test("the meters count every decision and show the probability") {
        val registry = meterRegistry()
        val throttle = throttleOf(ALWAYS_REJECT, configureEnvironment = { meters(registry) })
        throttle.admitted().accepted()
        throttle.admitted().ignored()
        throttle.refuse(REJECTED)
        throttle.tryAcquire().shouldBeNull()
        registry.sum(CALLS, THROTTLE, "accepted") shouldBe 1.0
        registry.sum(CALLS, THROTTLE, "ignored") shouldBe 1.0
        registry.sum(CALLS, THROTTLE, "rejected") shouldBe REJECTED.toDouble()
        registry.sum(CALLS, THROTTLE, "throttled") shouldBe 1.0
        registry.gauge(PROBABILITY, THROTTLE) shouldBe HALF
    }

    test("the events reach the topic of the event bus") {
        withScope { scope ->
            val bus = testEventBus(scope)
            val throttle = throttleOf(ALWAYS_REJECT, configureEnvironment = { events(bus) })
            val recorder = EventRecorder<ThrottleEvent>()
            bus[ThrottleEvent.TOPIC].consume("recorder") { handle(recorder::record) }
            throttle.refuse(REJECTED)
            throttle.tryAcquire().shouldBeNull()
            recorder.awaitCount(2)
            recorder.payloads.first().shouldBeInstanceOf<ThrottleEvent.Started>()
        }
    }

    test("the start and the end of throttling are logged with the probability") {
        val logger = RecordingLogger()
        val throttle = throttleOf(ALWAYS_REJECT, configureEnvironment = { logging { this.logger = logger } })
        throttle.refuse(REJECTED)
        throttle.tryAcquire().shouldBeNull()
        delay(throttle.config.window + 1.minutes)
        throttle.admitted().accepted()
        val started = logger.single(STARTED)
        started.level shouldBe LogLevel.Info
        started.logger shouldBe "kontinuity.throttle"
        started.text("kontinuity.instance") shouldBe THROTTLE
        started.decimal("kontinuity.throttle.probability") shouldBe HALF
        started.number("kontinuity.occurrences") shouldBe 1L
        val stopped = logger.single(STOPPED)
        stopped.level shouldBe LogLevel.Info
        stopped.number("kontinuity.occurrences") shouldBe 1L
    }

    test("a failing entropy is logged once") {
        val logger = RecordingLogger()
        val throttle = throttleOf(
            entropy = Entropy { error(BROKEN) },
            configureEnvironment = { logging { this.logger = logger } },
        )
        throttle.refuse(REJECTED)
        repeat(2) { throttle.tryAcquire()?.ignored() }
        logger.single(ENTROPY_FAILED).level shouldBe LogLevel.Warn
    }

    test("accepted, refused and ignored calls write nothing") {
        val logger = RecordingLogger()
        val throttle = throttleOf(NEVER_REJECT, configureEnvironment = { logging { this.logger = logger } })
        repeat(REPEATS) {
            throttle.execute { }
            throttle.admitted().ignored()
        }
        logger.records.shouldBeEmpty()
        logger.checks shouldBe 0L
    }
})
