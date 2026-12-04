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

import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.core.validation.report.ValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private const val HALF: Double = 0.5
private const val ABOVE: Double = 0.95
private const val ABOVE_ONE: Double = 1.1
private const val ABOVE_CRITICAL_PLUS: Double = 1.3
private const val SHEDDABLE: Double = 0.75
private const val SHEDDABLE_PLUS: Double = 0.9
private const val CRITICAL_PLUS: Double = 1.25

class CriticalitySharesTest : FunSpec({
    test("the default shares shed the sheddable calls first") {
        val shares = CriticalityShares.Default
        Criticality.entries.map(shares::shareOf) shouldBe listOf(SHEDDABLE, SHEDDABLE_PLUS, 1.0, CRITICAL_PLUS)
        shares.toString() shouldBe
            "CriticalityShares(criticalPlus=1.25, critical=1.0, sheddablePlus=0.9, sheddable=0.75)"
    }

    test("shares start from their base and change what the block sets") {
        val base = criticalityShares { sheddable = HALF }
        val derived = criticalityShares(base) { criticalPlus = CriticalityShares.HARD_SHARE }
        derived.sheddable shouldBe HALF
        derived.criticalPlus shouldBe CriticalityShares.HARD_SHARE
        derived.critical shouldBe 1.0
        derived shouldBe criticalityShares {
            sheddable = HALF
            criticalPlus = CriticalityShares.HARD_SHARE
        }
        derived.hashCode() shouldBe criticalityShares(derived) { }.hashCode()
    }

    test("shares that differ in one class are not equal") {
        val shares = CriticalityShares.Default
        shares shouldNotBe criticalityShares { criticalPlus = 2.0 }
        shares shouldNotBe criticalityShares { critical = ABOVE_ONE }
        shares shouldNotBe criticalityShares { sheddablePlus = ABOVE }
        shares shouldNotBe criticalityShares { sheddable = HALF }
        shares.equals(Criticality.Critical) shouldBe false
    }

    test("every share is bounded and none falls as the criticality rises") {
        criticalityShares {
            sheddable = CriticalityShares.MIN_SHARE
            sheddablePlus = CriticalityShares.MIN_SHARE
            critical = CriticalityShares.MIN_SHARE
            criticalPlus = CriticalityShares.MIN_SHARE
        }.critical shouldBe CriticalityShares.MIN_SHARE
        shouldThrow<ValidationException> { criticalityShares { sheddable = 0.0 } }
        shouldThrow<ValidationException> { criticalityShares { criticalPlus = CriticalityShares.HARD_SHARE + 1.0 } }
        shouldThrow<ValidationException> { criticalityShares { sheddable = ABOVE } }
        shouldThrow<ValidationException> { criticalityShares { sheddablePlus = ABOVE_ONE } }
        shouldThrow<ValidationException> { criticalityShares { critical = ABOVE_CRITICAL_PLUS } }
        shouldThrow<ValidationException> { criticalityShares { critical = Double.NaN } }
    }

    test("a builder cannot change after it was evaluated") {
        val builder = CriticalitySharesBuilder()
        builder.build()
        shouldThrow<IllegalStateException> { builder.criticalPlus = 1.0 }
        shouldThrow<IllegalStateException> { builder.critical = 1.0 }
        shouldThrow<IllegalStateException> { builder.sheddablePlus = 1.0 }
        shouldThrow<IllegalStateException> { builder.sheddable = 1.0 }
    }
})
