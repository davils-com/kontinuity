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

plugins {
    id("kontinuity.kotlin-library")
}

kreate {
    project {
        description = "Test support for kontinuity: virtual time, deterministic entropy, fault injection, counting " +
            "and refusing stages, event recorders and stage contracts, for the JVM, WebAssembly and Kotlin/Native."
    }
}

dependencies {
    commonMainApi(project(":kontinuity-core"))
    commonMainApi(libs.kore.testing)
    commonMainApi(libs.konfetti.testing)
}
