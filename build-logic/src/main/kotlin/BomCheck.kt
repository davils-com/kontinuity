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

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

private val ARTIFACT: Regex = Regex("<artifactId>([^<]+)</artifactId>")

@DisableCachingByDefault(because = "Reading one small file is faster than a cache lookup")
abstract class BomCheck : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pomFile: RegularFileProperty

    @get:Input
    abstract val expected: ListProperty<String>

    init {
        group = "verification"
        description = "Checks that the published bill of materials manages every module and its JVM artifact."
    }

    @TaskAction
    fun verify() {
        val managed = pomFile.get().asFile.readText().substringAfter("<dependencyManagement>", "")
        val artifacts = ARTIFACT.findAll(managed).map { match -> match.groupValues[1] }.toSet()
        val missing = expected.get() - artifacts
        if (missing.isNotEmpty()) throw GradleException("The bill of materials does not manage ${missing.joinToString()}.")
    }
}
