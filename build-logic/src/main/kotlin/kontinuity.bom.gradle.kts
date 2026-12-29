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
    `java-platform`
    id("kontinuity.base")
    id("kontinuity.dependency-locking")
    id("kontinuity.git-hooks")
    id("kontinuity.publish")
}

val jvmSuffix = "-jvm"
val bomName: String = name
val moduleNames: List<String> = rootProject.subprojects.map { module -> module.name }.filter { module -> module != bomName }

afterEvaluate {
    val declared = configurations.getByName("api").dependencyConstraints.map { constraint -> constraint.name }
    declared.forEach { module -> dependencies.constraints.add("api", "$group:$module$jvmSuffix:$version") }
}

val bomCheck: TaskProvider<BomCheck> = tasks.register<BomCheck>("kontinuityBomCheck") {
    val pom = tasks.named<GenerateMavenPom>("generatePomFileForMavenPublication")
    pomFile = layout.file(pom.map { task -> task.destination })
    expected = moduleNames.flatMap { module -> listOf(module, module + jvmSuffix) }
    dependsOn(pom)
}

tasks.named("check") {
    dependsOn(bomCheck)
}
