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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kontinuity.hedge

import com.davils.kore.core.failure.attempted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val CALLS: Int = 2_000
private const val FAILING_EVERY: Int = 3
private const val SLOW_EVERY: Int = 5
private const val CANCELLED_EVERY: Int = 7
private val PAUSE = 2.milliseconds
private val TIMEOUT = 60.seconds

class HedgeRaceTest : FunSpec({
    test("every call is counted exactly once while copies race on real threads") {
        val hedge = hedge("race") {
            delay = fixedDelay(1.milliseconds)
            maxHedgedAttempts = 2
        }
        val entered = AtomicInt(0)
        raceOnThreads(hedge, entered)
        val snapshot = hedge.snapshot()
        snapshot.calls shouldBe entered.load().toLong()
        (entered.load() > CALLS / 2) shouldBe true
        (snapshot.hedgesStarted <= snapshot.calls * 2) shouldBe true
    }
})

private suspend fun raceOnThreads(hedge: Hedge, entered: AtomicInt) = withContext(Dispatchers.Default) {
    val start = CompletableDeferred<Unit>()
    val calls = List(CALLS) { index ->
        async {
            start.await()
            entered += 1
            attempted {
                hedge.execute {
                    if (index % SLOW_EVERY == 0) delay(PAUSE)
                    check(index % FAILING_EVERY != 0) { "planned failure" }
                    index
                }
            }
        }
    }
    start.complete(Unit)
    calls.filterIndexed { index, _ -> index % CANCELLED_EVERY == 0 }.forEach { call -> call.cancel() }
    withTimeout(TIMEOUT) { attempted { calls.awaitAll() } }
}
