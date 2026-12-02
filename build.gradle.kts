/*
 * Copyright (C) 2022 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 * License-Filename: LICENSE
 */

import git.semver.plugin.gradle.PrintTask

val dockerBaseBuildArgs = project.property("dockerBaseBuildArgs") as String
val dockerBaseImageTag = project.property("dockerBaseImageTag") as String
val dockerImageTag = project.property("dockerImageTag") as String
val containerEngineCommand = project.property("containerEngineCommand") as String
val javaLanguageVersion = project.property("javaLanguageVersion") as String

plugins {
    alias(libs.plugins.gitSemver)
}

dependencyAnalysis {
    issues {
        all {
            onUnusedDependencies {
                severity("fail")

                // Exclude modules which are automatically added by the "ort-server-kotlin-jvm-conventions".
                exclude(projects.utils.logging)
                exclude(projects.utils.test)
            }
            onUsedTransitiveDependencies {
                // Ignore this rule for now as it creates a massive amount of findings.
                severity("ignore")
            }
            onIncorrectConfiguration { severity("fail") }
            onCompileOnly { severity("fail") }
            onRuntimeOnly { severity("ignore") }
            onUnusedAnnotationProcessors { severity("fail") }
            onRedundantPlugins { severity("fail") }
            onDuplicateClassWarnings { severity("ignore") }
        }

        project(projects.components.authorization.authorizationBackend) {
            onIncorrectConfiguration {
                exclude(libs.aedile)
            }
        }

        project(projects.api.v1.apiV1Client) {
            onUnusedDependencies {
                // The dependency is wrongly reported as unused.
                exclude(libs.okio)
            }
        }
    }

    reporting {
        printBuildHealth(true)
    }

    useTypesafeProjectAccessors(true)
}

semver {
    // Do not create an empty release commit when running the "releaseVersion" task.
    createReleaseCommit = false

    // Use "RC" instead of "SNAPSHOT" as the default pre-release identifier.
    defaultPreRelease = "RC"

    // Do not let untracked files bump the version or add a "-SNAPSHOT" suffix.
    noDirtyCheck = true
}

// Only override a default version (which usually is "unspecified"), but not a custom version.
if (version == Project.DEFAULT_VERSION) {
    val semVersion = semver.semVersion

    // Set the version based on the following rules:
    // - If the current commit is tagged as a release (e.g., 1.2.3) or pre-release (e.g., 1.2.3-RC1), the version equals
    //   the tag.
    // - If the current commit is ahead of the last release or pre-release tag, the version is the tag plus the
    //   pre-release identifier, the commit count, and the SHA. For example, "1.2.3-RC1.001.sha.0123456". Note that
    //   semantic versions would use a "+" instead of a "." in front of the commit count, but this version is also used
    //   as a Docker tag and Docker does not allow "+" in tags.
    val shaLength = if (semVersion.commitCount > 0) 7 else 0
    version = semVersion.toInfoVersionString(shaLength = shaLength).replace('+', '.')
}

logger.lifecycle("Building ORT Server version $version.")

// Gradle's "dependencies" task selector only executes on a single / the current project [1]. However, sometimes viewing
// all dependencies at once is beneficial, e.g., for debugging version conflict resolution.
// [1]: https://docs.gradle.org/current/userguide/viewing_debugging_dependencies.html#sec:listing_dependencies
tasks.register("allDependencies") {
    group = "Help"
    description = "Displays all dependencies declared in all projects."

    val dependenciesTasks = getTasksByName("dependencies", /* recursive = */ true).sorted()
    dependsOn(dependenciesTasks)

    // Ensure deterministic output by requiring to run tasks after each other in always the same order.
    dependenciesTasks.zipWithNext().forEach { (a, b) ->
        b.mustRunAfter(a)
    }
}

open class OrtServerPrintTask : PrintTask({ "" }, "Prints the current project version", "") {
    private val projectVersion = project.version.toString()

    @TaskAction
    fun printVersion() = println(projectVersion)
}

tasks.replace("printVersion", OrtServerPrintTask::class.java)

rootDir.walk().maxDepth(4).filter { it.isFile && it.extension == "Dockerfile" }.forEach { dockerfile ->
    val name = dockerfile.name.substringBeforeLast('.')

    val buildArgs = dockerBaseBuildArgs.takeUnless { it.isBlank() }
        ?.split(',')
        ?.flatMap { listOf("--build-arg", it.trim()) }
        .orEmpty()

    if (name == "UI") {
        tasks.register<Exec>("build${name}Image") {
            val context = dockerfile.parentFile.parent

            dependsOn(":core:generateOpenApiSpec")

            group = "Docker"
            description = "Builds the $name Docker image."

            inputs.file(dockerfile)
            inputs.dir(context)

            commandLine = listOf(
                containerEngineCommand, "build",
                "-f", dockerfile.path,
                *buildArgs.toTypedArray(),
                "-t", "ort-server-${name.lowercase()}:$dockerImageTag",
                "-q",
                context
            )
        }
    } else {
        tasks.register<Exec>("build${name}WorkerImage") {
            val context = dockerfile.parent

            group = "Docker"
            description = "Builds the $name worker Docker image."

            val imageName = if (name == "Base") {
                "ort-server-base-image:latest"
            } else {
                dependsOn(":buildBaseWorkerImage")
                "ort-server-${name.lowercase()}-worker-base-image:$dockerBaseImageTag"
            }

            inputs.file(dockerfile)
            inputs.dir(context)

            commandLine = listOf(
                containerEngineCommand, "build",
                "-f", dockerfile.path,
                *buildArgs.toTypedArray(),
                "-t", imageName,
                "-q",
                context
            )
        }
    }
}

val buildAllWorkerImages = tasks.register("buildAllWorkerImages") {
    group = "Docker"
    description = "Builds all worker Docker images."

    val workerImageTaskRegex = Regex("build[A-Z][a-z]+WorkerImage")
    val workerImageTasks = tasks.matching { it.name.matches(workerImageTaskRegex) }
    dependsOn(workerImageTasks)
}

tasks.register("buildAllImages") {
    group = "Docker"
    description = "Builds all Docker images for the backend and frontend."

    val tinyJibDocker = getTasksByName("tinyJibDocker", /* recursive = */ true).onEach {
        it.dependsOn(":buildBaseWorkerImage")
        it.mustRunAfter(buildAllWorkerImages)
    }

    tinyJibDocker.zipWithNext().forEach { (a, b) ->
        b.mustRunAfter(a)
    }

    val uiDockerBuild = getTasksByName("buildUIImage", /* recursive = */ false).single()

    dependsOn(buildAllWorkerImages, tinyJibDocker, uiDockerBuild)
}

tasks.named<UpdateDaemonJvm>("updateDaemonJvm") {
    languageVersion = JavaLanguageVersion.of(javaLanguageVersion)
    vendor = JvmVendorSpec.ADOPTIUM
}

// Automatically accept the Gradle Build Scan ToS when running in CI, to allow build scans to be published.
if (System.getenv("CI") == "true") {
    extensions.findByName("develocity")?.withGroovyBuilder {
        getProperty("buildScan")?.withGroovyBuilder {
            setProperty("termsOfUseUrl", "https://gradle.com/terms-of-service")
            setProperty("termsOfUseAgree", "yes")
        }
    }
}
