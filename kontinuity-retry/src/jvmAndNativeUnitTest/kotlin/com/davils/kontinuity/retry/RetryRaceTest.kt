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

package com.davils.kontinuity.retry

import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.failure.attempted
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val THREADS: Int = 8
private const val CALLS_PER_THREAD: Int = 2_000
private const val RESERVE: Int = 100
private const val FAILING_EVERY: Int = 3
private val TIMEOUT = 60.seconds

class RetryRaceTest : FunSpec({
    test("a shared budget never grants more retries than its reserve") {
        val budget = retryBudget {
            ratio = 0.0
            minRetriesPerSecond = 1.0
            window = RESERVE.seconds
        }
        val granted = AtomicInt(0)
        onThreads { repeat(CALLS_PER_THREAD) { if (budget.tryWithdraw()) granted += 1 } }
        granted.load() shouldBe RESERVE
        budget.balance shouldBe 0L
    }

    test("every call is counted exactly once while threads share a budget") {
        val budget = retryBudget {
            ratio = 0.0
            minRetriesPerSecond = 1.0
            window = RESERVE.seconds
        }
        val retry = retry("race") {
            backoff = fixed(Duration.ZERO)
            this.budget = budget
        }
        onThreads {
            repeat(CALLS_PER_THREAD) { index ->
                attempted { retry.execute { check(index % FAILING_EVERY != 0) { "planned failure" } } }
            }
        }
        val snapshot = retry.snapshot()
        snapshot.calls shouldBe (THREADS * CALLS_PER_THREAD).toLong()
        snapshot.retries shouldBeLessThanOrEqualTo RESERVE.toLong()
    }
})

private suspend fun onThreads(work: suspend () -> Unit) = withContext(Dispatchers.Default) {
    val start = CompletableDeferred<Unit>()
    val workers = List(THREADS) {
        launch {
            start.await()
            work()
        }
    }
    start.complete(Unit)
    withTimeout(TIMEOUT) { workers.joinAll() }
}
