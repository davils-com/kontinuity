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

package com.davils.kontinuity.hedge

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking

class HedgeFatalErrorTest : FunSpec({
    test("a fatal error of the platform passes through and counts as a failure") {
        val hedge = hedge("fatal")
        shouldThrow<StackOverflowError> { overflowBlocking(hedge) }
        hedge.snapshot().failed shouldBe 1L
        hedge.snapshot().calls shouldBe 1L
    }
})

private fun overflowBlocking(hedge: Hedge): Unit = runBlocking { hedge.execute { throw StackOverflowError("planned") } }
