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

import com.davils.kontinuity.core.log.ResilienceLogging
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val TYPE: String = "IllegalStateException"

class TypeNamesTest : FunSpec({
    test("a type is shown as it is up to its limit") {
        boundedType(TYPE) shouldBe TYPE
    }

    test("a type without a name is shown as a throwable") {
        boundedType(null) shouldBe "Throwable"
    }

    test("a longer type is cut to the limit") {
        val long = TYPE.repeat(ResilienceLogging.MAXIMUM_TYPE_LENGTH)
        boundedType(long) shouldBe long.take(ResilienceLogging.MAXIMUM_TYPE_LENGTH)
    }
})
