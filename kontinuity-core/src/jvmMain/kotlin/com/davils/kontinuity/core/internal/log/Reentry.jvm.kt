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

internal actual fun threadReentry(): Reentry {
    val inside = ThreadLocal.withInitial { BooleanArray(1) }
    return object : Reentry {
        override fun enter(): Boolean {
            val flag = inside.get()
            val isFree = !flag[0]
            flag[0] = true
            return isFree
        }

        override fun leave() {
            inside.get()[0] = false
        }
    }
}
