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

package com.davils.kontinuity.core.internal.log

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.withContext

private const val THREADS: Int = 8
private const val ADDITIONS: Int = 10_000

class LoggingThreadsTest : FunSpec({
    test("the logging flag of one thread leaves every other thread free") {
        enterLogging() shouldBe true
        try {
            onOtherThread { enterLogging().also { leaveLogging() } } shouldBe true
            enterLogging() shouldBe false
        } finally {
            leaveLogging()
        }
    }

    test("a striped counter sums every addition of racing threads") {
        val counter = stripedCounter()
        onThreads { repeat(ADDITIONS) { counter.add(1L) } }
        counter.sum shouldBe THREADS.toLong() * ADDITIONS
    }
})

@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
private suspend fun <T> onOtherThread(block: () -> T): T =
    newSingleThreadContext("kontinuity-logging-thread").use { context -> withContext(context) { block() } }

private suspend fun onThreads(work: () -> Unit) = withContext(Dispatchers.Default) {
    val start = CompletableDeferred<Unit>()
    val workers = List(THREADS) {
        launch {
            start.await()
            work()
        }
    }
    start.complete(Unit)
    workers.joinAll()
}
