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

import com.davils.kontinuity.adaptive.fixture.BROKEN
import com.davils.kontinuity.adaptive.fixture.LIMIT
import com.davils.kontinuity.adaptive.fixture.LIMITER
import com.davils.kontinuity.adaptive.fixture.fixedLimiter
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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val ANSWER: Int = 42
private const val SHEDDABLE: Int = 15
private const val SHEDDABLE_PLUS: Int = 18
private const val CRITICAL_PLUS: Int = 25
private const val CALLS: Int = 4
private const val ENDED: Int = 3
private const val HIGHEST: Int = 3

private suspend fun sheddableRefusal(limiter: ConcurrencyLimiter): ConcurrencyLimitExceededException {
    var isRun = false
    val refusal = shouldThrow<ConcurrencyLimitExceededException> {
        limiter.execute(Criticality.Sheddable) { isRun = true }
    }
    isRun shouldBe false
    return refusal
}

class ConcurrencyLimiterTest : FunSpec({
    coroutineTestScope = true

    test("each criticality is admitted while the calls in flight stay below its share of the limit") {
        val limiter = fixedLimiter(virtualEnvironment())
        val expected = mapOf(
            Criticality.Sheddable to SHEDDABLE,
            Criticality.SheddablePlus to SHEDDABLE_PLUS,
            Criticality.Critical to LIMIT,
            Criticality.CriticalPlus to CRITICAL_PLUS,
        )
        expected.forEach { (criticality, threshold) ->
            val permits = generateSequence { limiter.tryAcquire(criticality) }.toList()
            permits.size shouldBe threshold
            limiter.inFlight shouldBe threshold
            permits.forEach { permit -> permit.ignored() }
            limiter.inFlight shouldBe 0
        }
        limiter.limit shouldBe LIMIT
        limiter.kind shouldBe ResilienceKind.ConcurrencyLimiter
        limiter.toString() shouldBe "ConcurrencyLimiter(api, limit=20)"
    }

    test("a less important call is refused while a more important one is still admitted") {
        val limiter = fixedLimiter(virtualEnvironment())
        val held = List(SHEDDABLE) { limiter.tryAcquire(Criticality.Sheddable).shouldNotBeNull() }
        limiter.tryAcquire(Criticality.Sheddable).shouldBeNull()
        limiter.tryAcquire().shouldNotBeNull().criticality shouldBe Criticality.Critical
        held.forEach { permit -> permit.succeeded(1.milliseconds) }
        limiter.snapshot().rejected shouldBe 1L
    }

    test("a permit ends once, however often it is ended") {
        val limiter = fixedLimiter(virtualEnvironment())
        val permit = limiter.tryAcquire().shouldNotBeNull()
        permit.isReleased shouldBe false
        permit.toString() shouldBe "LimiterPermit(api, critical, released=false)"
        permit.succeeded(1.milliseconds)
        permit.dropped()
        permit.ignored()
        permit.isReleased shouldBe true
        limiter.inFlight shouldBe 0
        val snapshot = limiter.snapshot()
        snapshot.succeeded shouldBe 1L
        snapshot.dropped shouldBe 0L
        snapshot.ignored shouldBe 0L
    }

    test("a negative or infinite latency is no sample") {
        val limiter = fixedLimiter(virtualEnvironment())
        listOf((-1).milliseconds, Duration.INFINITE, Duration.ZERO).forEach { latency ->
            val permit = limiter.tryAcquire().shouldNotBeNull()
            permit.succeeded(latency)
        }
        val snapshot = limiter.snapshot()
        snapshot.ignored shouldBe 2L
        snapshot.succeeded shouldBe 1L
    }

    test("a permit measures how long it is held") {
        val limiter = fixedLimiter(virtualEnvironment())
        val permit = limiter.tryAcquire().shouldNotBeNull()
        delay(1.seconds)
        permit.held shouldBe 1.seconds
        permit.dropped()
        limiter.snapshot().dropped shouldBe 1L
    }

    test("every request is counted once in the snapshot") {
        val limiter = fixedLimiter(virtualEnvironment())
        val permits = List(LIMIT) { limiter.tryAcquire().shouldNotBeNull() }
        limiter.tryAcquire().shouldBeNull()
        permits[0].succeeded(1.milliseconds)
        permits[1].dropped()
        permits[2].ignored()
        val snapshot = limiter.snapshot()
        snapshot.limit shouldBe LIMIT
        snapshot.inFlight shouldBe LIMIT - ENDED
        snapshot.admitted shouldBe LIMIT.toLong()
        snapshot.rejected shouldBe 1L
        snapshot.admitted - snapshot.succeeded - snapshot.dropped - snapshot.ignored shouldBe snapshot.inFlight.toLong()
        snapshot.toString() shouldBe "ConcurrencyLimiterSnapshot(limit=20, inFlight=17, admitted=20, rejected=1, " +
            "succeeded=1, dropped=1, ignored=1)"
        permits.forEach { permit -> permit.ignored() }
    }

    test("a call that returns is a sample of its latency") {
        val limiter = fixedLimiter(virtualEnvironment())
        limiter.execute {
            delay(1.seconds)
            ANSWER
        } shouldBe ANSWER
        limiter.execute(Criticality.Sheddable) { ANSWER } shouldBe ANSWER
        limiter.snapshot().succeeded shouldBe 2L
        limiter.inFlight shouldBe 0
    }

    test("a timeout or a refusal of another component is a drop and any other failure is ignored") {
        val limiter = fixedLimiter(virtualEnvironment())
        shouldThrow<CallTimeoutException> {
            limiter.execute { throw CallTimeoutException(InstanceName.of("slow"), 1.seconds) }
        }
        shouldThrow<TestRejection> { limiter.execute { throw TestRejection() } }
        shouldThrow<IllegalStateException> { limiter.execute { error(BROKEN) } }
        val snapshot = limiter.snapshot()
        snapshot.dropped shouldBe 2L
        snapshot.ignored shouldBe 1L
        limiter.inFlight shouldBe 0
    }

    test("a configured drop is reported as one") {
        val limiter = fixedLimiter(virtualEnvironment()) { drops { record<IllegalStateException>() } }
        shouldThrow<IllegalStateException> { limiter.execute { error(BROKEN) } }
        limiter.snapshot().dropped shouldBe 1L
    }

    test("the cancellation of the caller ends its permit as ignored") {
        val limiter = fixedLimiter(virtualEnvironment())
        val caller = launch { limiter.execute { awaitCancellation() } }
        testCoroutineScheduler.runCurrent()
        limiter.inFlight shouldBe 1
        caller.cancel()
        testCoroutineScheduler.runCurrent()
        limiter.inFlight shouldBe 0
        limiter.snapshot().ignored shouldBe 1L
    }

    test("a refusal names the limiter and the criticality") {
        val limiter = fixedLimiter(virtualEnvironment())
        val held = List(SHEDDABLE) { limiter.tryAcquire(Criticality.Sheddable).shouldNotBeNull() }
        val refusal = sheddableRefusal(limiter)
        refusal.shouldBeInstanceOf<CallRejectedException>()
        refusal.instance shouldBe limiter.name
        refusal.kind shouldBe ResilienceKind.ConcurrencyLimiter
        refusal.criticality shouldBe Criticality.Sheddable
        refusal.message shouldBe "The concurrency limiter api is at its limit for sheddable calls"
        held.forEach { permit -> permit.ignored() }
    }

    test("a flow is collected through the limiter as one call") {
        val limiter = fixedLimiter(virtualEnvironment())
        val collected = flowOf(1, 2, CALLS).concurrencyLimited(limiter)
        collected.toList() shouldBe listOf(1, 2, CALLS)
        limiter.snapshot().succeeded shouldBe 1L
    }

    test("a limiter from a configuration keeps it, and a hostile name is refused") {
        val config = concurrencyLimiterConfig { algorithm = fixedLimit(CALLS) }
        val limiter = concurrencyLimiter(LIMITER, config, virtualEnvironment())
        limiter.config shouldBe config
        limiter.limit shouldBe CALLS
        concurrencyLimiter(LIMITER).limit shouldBe gradient2Limit().initial
        concurrencyLimiter(LIMITER, config).limit shouldBe CALLS
        shouldThrow<IllegalArgumentException> { concurrencyLimiter("a\nb") }
        shouldThrow<IllegalArgumentException> { concurrencyLimiter("<script>", config) }
    }

    test("an adaptive limit moves at the end of a window and stays within its bounds") {
        val limiter = concurrencyLimiter(LIMITER, virtualEnvironment()) {
            algorithm = aimdLimit(initial = 2, min = 1, max = HIGHEST)
            window = 1.seconds
            minWindowSamples = 1
        }

        suspend fun sample() {
            val permit = limiter.tryAcquire().shouldNotBeNull()
            delay(1.seconds)
            permit.succeeded(1.milliseconds)
        }
        sample()
        limiter.limit shouldBe HIGHEST
        sample()
        limiter.limit shouldBe HIGHEST
        val permit = limiter.tryAcquire().shouldNotBeNull()
        delay(1.seconds)
        permit.dropped()
        limiter.limit shouldBe 2
        repeat(CALLS) {
            val dropped = limiter.tryAcquire().shouldNotBeNull()
            delay(1.seconds)
            dropped.dropped()
        }
        limiter.limit shouldBe 1
    }
})
