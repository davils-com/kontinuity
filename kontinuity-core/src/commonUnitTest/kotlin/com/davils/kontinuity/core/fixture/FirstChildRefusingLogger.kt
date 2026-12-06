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

package com.davils.kontinuity.core.fixture

import com.davils.kontinuity.testing.RecordingLogger
import com.davils.kore.kheck.Logger

private const val REFUSED: String = "the first child is refused"

internal class FirstChildRefusingLogger(private val inner: RecordingLogger) : Logger by inner {
    private var isRefused: Boolean = false

    override fun child(name: String): Logger {
        val isFirst = !isRefused
        isRefused = true
        check(!isFirst) { REFUSED }
        return inner.child(name)
    }
}
