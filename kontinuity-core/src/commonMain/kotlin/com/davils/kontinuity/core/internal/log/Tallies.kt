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

@file:OptIn(DavilsInternal::class)

package com.davils.kontinuity.core.internal.log

import com.davils.kontinuity.core.ResilienceKind
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.Guard
import com.davils.kore.core.concurrency.guard

private const val SEPARATOR: Char = '|'
private const val SHARED: String = "*"

internal class Tallies(private val limit: Int) {
    private val guard: Guard = guard()
    private val counts: HashMap<String, Long> = HashMap()

    val size: Int get() = guard.locked { counts.size }

    fun next(kind: ResilienceKind, record: String, instance: String): Long {
        val own = keyOf(kind, record, instance)
        val shared = keyOf(kind, record, SHARED)
        return guard.locked {
            val key = own.takeIf { counts.containsKey(own) || counts.size < limit } ?: shared
            val count = counts.getOrElse(key) { 0L } + 1L
            counts[key] = count
            count
        }
    }

    private fun keyOf(kind: ResilienceKind, record: String, instance: String): String = buildString {
        append(kind.id)
        append(SEPARATOR)
        append(record)
        append(SEPARATOR)
        append(instance)
    }
}
