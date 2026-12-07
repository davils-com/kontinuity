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

import com.davils.konfetti.core.bus.Entropy
import com.davils.kontinuity.adaptive.fixture.ALWAYS_REJECT
import com.davils.kontinuity.adaptive.fixture.BROKEN
import com.davils.kontinuity.adaptive.fixture.NEVER_REJECT
import com.davils.kontinuity.adaptive.fixture.THROTTLE
import com.davils.kontinuity.adaptive.fixture.admitted
import com.davils.kontinuity.adaptive.fixture.refuse
import com.davils.kontinuity.adaptive.fixture.throttleOf
import com.davils.kontinuity.adaptive.fixture.virtualEnvironment
import com.davils.kontinuity.core.CallRejectedException
import com.davils.kontinuity.core.CallTimeoutException
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kontinuity.testing.TestRejection
import com.davils.kore.core.concurrency.Criticality
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.core.test.testCoroutineScheduler
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val ANSWER: Int = 42
private const val REJECTED: Int = 4
private const val CALLS: Int = 10
private const val MIXED_REQUESTS: Long = 8L
private const val MIXED_ACCEPTS: Int = 2
private const val FOUR_FIFTHS: Double = 0.8
private const val FIVE_SIXTHS: Double = 5.0 / 6.0
private const val FOUR_NINTHS: Double = 4.0 / 9.0

private suspend fun localRejection(throttle: AdaptiveThrottle): ThrottledException {
    var isRun = false
    val rejection = shouldThrow<ThrottledException> { throttle.execute(Criticality.Sheddable) { isRun = true } }
    isRun shouldBe false
    return rejection
}

class AdaptiveThrottleTest : FunSpec({
    coroutineTestScope = true

    test("a throttle rejects nothing while the service accepts its calls") {
        val throttle = throttleOf(ALWAYS_REJECT)
        repeat(CALLS) { throttle.execute { ANSWER } shouldBe ANSWER }
        throttle.probability shouldBe 0.0
        val snapshot = throttle.snapshot()
        snapshot.requests shouldBe CALLS.toLong()
        snapshot.accepts shouldBe CALLS.toLong()
        snapshot.accepted shouldBe CALLS.toLong()
        throttle.kind shouldBe ResilienceKind.Throttle
        throttle.toString() shouldBe "AdaptiveThrottle(payments, multiplier=2.0)"
    }

    test("refused requests raise the probability of a local rejection as the book says") {
        val throttle = throttleOf(ALWAYS_REJECT)
        throttle.refuse(REJECTED)
        throttle.probability shouldBe FOUR_FIFTHS
        throttle.tryAcquire().shouldBeNull()
        throttle.probability shouldBe FIVE_SIXTHS
        val snapshot = throttle.snapshot()
        snapshot.requests shouldBe (REJECTED + 1).toLong()
        snapshot.accepts shouldBe 0L
        snapshot.throttled shouldBe 1L
        snapshot.rejected shouldBe REJECTED.toLong()
        snapshot.toString() shouldBe "ThrottleSnapshot(requests=5, accepts=0, probability=$FIVE_SIXTHS, " +
            "throttled=1, accepted=0, rejected=4, ignored=0)"
    }

    test("the accepts count K times against the requests") {
        val throttle = throttleOf(NEVER_REJECT)
        repeat(MIXED_ACCEPTS) { throttle.admitted().accepted() }
        repeat((MIXED_REQUESTS - MIXED_ACCEPTS).toInt()) { throttle.admitted().rejected() }
        throttle.probability shouldBe FOUR_NINTHS
        val lenient = throttleOf(NEVER_REJECT) { multiplier = AdaptiveThrottleConfig.HARD_MULTIPLIER }
        repeat(MIXED_ACCEPTS) { lenient.admitted().accepted() }
        repeat((MIXED_REQUESTS - MIXED_ACCEPTS).toInt()) { lenient.admitted().rejected() }
        lenient.probability shouldBe 0.0
    }

    test("a draw above the probability lets the call through") {
        val throttle = throttleOf(NEVER_REJECT)
        throttle.refuse(REJECTED)
        throttle.tryAcquire().shouldNotBeNull().criticality shouldBe Criticality.Critical
    }

    test("a critical-plus call is never rejected locally but is counted") {
        val throttle = throttleOf(ALWAYS_REJECT)
        throttle.refuse(REJECTED)
        throttle.tryAcquire(Criticality.Sheddable).shouldBeNull()
        val permit = throttle.tryAcquire(Criticality.CriticalPlus).shouldNotBeNull()
        permit.accepted()
        val snapshot = throttle.snapshot()
        snapshot.requests shouldBe (REJECTED + 2).toLong()
        snapshot.accepts shouldBe 1L
    }

    test("the requests and accepts leave the window as it slides") {
        val throttle = throttleOf(ALWAYS_REJECT) {
            window = CALLS.seconds
            buckets = CALLS
        }
        throttle.refuse(REJECTED)
        delay((CALLS / 2).seconds)
        throttle.refuse(1)
        throttle.snapshot().requests shouldBe (REJECTED + 1).toLong()
        delay((CALLS / 2 + 1).seconds)
        throttle.snapshot().requests shouldBe 1L
        delay(CALLS.seconds)
        throttle.probability shouldBe 0.0
        throttle.admitted().accepted()
    }

    test("a permit ends once, and an ignored permit counts nothing") {
        val throttle = throttleOf(NEVER_REJECT)
        val permit = throttle.tryAcquire().shouldNotBeNull()
        permit.isReleased shouldBe false
        permit.toString() shouldBe "ThrottlePermit(payments, critical, released=false)"
        permit.ignored()
        permit.accepted()
        permit.rejected()
        permit.isReleased shouldBe true
        val snapshot = throttle.snapshot()
        snapshot.requests shouldBe 0L
        snapshot.ignored shouldBe 1L
    }

    test("a failure of the call itself is accepted, a timeout or a refusal is rejected") {
        val throttle = throttleOf(NEVER_REJECT)
        shouldThrow<IllegalStateException> { throttle.execute { error(BROKEN) } }
        shouldThrow<CallTimeoutException> {
            throttle.execute { throw CallTimeoutException(InstanceName.of("slow"), 1.seconds) }
        }
        shouldThrow<TestRejection> { throttle.execute(Criticality.SheddablePlus) { throw TestRejection() } }
        val snapshot = throttle.snapshot()
        snapshot.accepted shouldBe 1L
        snapshot.rejected shouldBe 2L
        val strict = throttleOf(NEVER_REJECT) { rejections { record<IllegalStateException>() } }
        shouldThrow<IllegalStateException> { strict.execute { error(BROKEN) } }
        strict.snapshot().rejected shouldBe 1L
    }

    test("the cancellation of the caller counts nothing") {
        val throttle = throttleOf(NEVER_REJECT)
        val caller = launch { throttle.execute { awaitCancellation() } }
        testCoroutineScheduler.runCurrent()
        caller.cancel()
        testCoroutineScheduler.runCurrent()
        val snapshot = throttle.snapshot()
        snapshot.ignored shouldBe 1L
        snapshot.requests shouldBe 0L
    }

    test("a local rejection names the throttle and the criticality and never runs the call") {
        val throttle = throttleOf(ALWAYS_REJECT)
        throttle.refuse(REJECTED)
        val rejection = localRejection(throttle)
        rejection.shouldBeInstanceOf<CallRejectedException>()
        rejection.kind shouldBe ResilienceKind.Throttle
        rejection.instance shouldBe throttle.name
        rejection.criticality shouldBe Criticality.Sheddable
        rejection.message shouldBe "The throttle payments rejected a sheddable call locally"
    }

    test("a failing entropy is replaced by secure randomness") {
        val throttle = throttleOf(Entropy { error(BROKEN) })
        throttle.refuse(REJECTED)
        val permit = throttle.tryAcquire()
        permit?.accepted()
        throttle.snapshot().requests shouldBe (REJECTED + 1).toLong()
    }

    test("a flow is collected through the throttle as one call") {
        val throttle = throttleOf(NEVER_REJECT)
        val collected = flowOf(1, 2).throttled(throttle)
        collected.toList() shouldBe listOf(1, 2)
        throttle.snapshot().accepted shouldBe 1L
    }

    test("a throttle from a configuration keeps it, and a hostile name is refused") {
        val config = adaptiveThrottleConfig { window = 1.minutes }
        val throttle = adaptiveThrottle(THROTTLE, config, virtualEnvironment())
        throttle.config shouldBe config
        adaptiveThrottle(THROTTLE, config).config shouldBe config
        adaptiveThrottle(THROTTLE).config.multiplier shouldBe 2.0
        shouldThrow<IllegalArgumentException> { adaptiveThrottle("a\nb") }
        shouldThrow<IllegalArgumentException> { adaptiveThrottle("<script>", config) }
    }
})
