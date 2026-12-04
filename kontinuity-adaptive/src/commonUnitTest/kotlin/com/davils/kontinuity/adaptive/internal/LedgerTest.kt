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

package com.davils.kontinuity.adaptive.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val BUCKETS: Int = 10
private const val MULTIPLIER: Double = 2.0
private const val TEN_ELEVENTHS: Double = 10.0 / 11.0
private const val ONE_ELEVENTH: Double = 1.0 / 11.0

class LedgerTest : FunSpec({
    test("the probability follows the book and is never negative") {
        LedgerTotals(requests = 10L, accepts = 0L).probability(MULTIPLIER) shouldBe TEN_ELEVENTHS
        LedgerTotals(requests = 10L, accepts = 5L).probability(MULTIPLIER) shouldBe 0.0
        LedgerTotals(requests = 0L, accepts = 0L).probability(MULTIPLIER) shouldBe 0.0
        LedgerTotals(requests = 10L, accepts = 9L).probability(1.0) shouldBe ONE_ELEVENTH
    }

    test("whole buckets leave the window as it slides") {
        val time = TestTimeSource()
        val ledger = Ledger(window = BUCKETS.seconds, buckets = BUCKETS, timeSource = time)
        ledger.count(isAccepted = true)
        ledger.count(isAccepted = true)
        ledger.count(isAccepted = false)
        ledger.totals() shouldBe LedgerTotals(requests = 3L, accepts = 2L)
        time += (BUCKETS / 2).seconds
        ledger.count(isAccepted = false)
        ledger.totals() shouldBe LedgerTotals(requests = 4L, accepts = 2L)
        time += (BUCKETS / 2).seconds
        ledger.totals() shouldBe LedgerTotals(requests = 1L, accepts = 0L)
        ledger.count(isAccepted = true)
        ledger.totals() shouldBe LedgerTotals(requests = 2L, accepts = 1L)
        time += (BUCKETS * BUCKETS).seconds
        ledger.totals() shouldBe LedgerTotals(requests = 0L, accepts = 0L)
    }
})
