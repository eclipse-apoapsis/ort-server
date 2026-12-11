/*
 * Copyright (C) 2026 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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
package org.eclipse.apoapsis.ortserver.services.ortrun

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.maps.containExactly as containExactlyEntries
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApi
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionRegistry
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.Project
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class RunProjectsProjectionBuilderTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())
    val builder = RunProjectsProjectionBuilder()

    val project1 = Identifier("Gradle", "com.example", "project1", "1.0")
    val project2 = Identifier("Gradle", "com.example", "project2", "1.0")
    val project3 = Identifier("Gradle", "com.example", "project3", "1.0")

    /** Create an ORT run with an analyzer run with the given properties and return its ID. */
    suspend fun createRun(projects: Set<Project>, excludedProjectIds: Set<Identifier> = emptySet()): Long {
        val fixtures = dbExtension.fixtures
        val ortRun = fixtures.createOrtRun()
        val analyzerJob = fixtures.createAnalyzerJob(ortRun.id)

        fixtures.createAnalyzerRun(
            analyzerJobId = analyzerJob.id,
            projects = projects,
            excludedProjectIds = excludedProjectIds
        )

        return ortRun.id
    }

    suspend fun createRun(vararg identifiers: Identifier): Long =
        createRun(identifiers.mapTo(mutableSetOf()) { dbExtension.fixtures.getProject(it) })

    suspend fun buildProjection(ortRunId: Long, projectionBuilder: RunProjectsProjectionBuilder = builder) {
        ProjectionRegistry(dbExtension.db).requestBuild(
            ProjectionKey(ortRunId, RunProjectsProjectionBuilder.TYPE),
            RunProjectsProjectionBuilder.SCHEMA_VERSION
        )

        dbExtension.db.transaction { projectionBuilder.build(ortRunId) }
    }

    /** Return the projected projects of the run with the given [ortRunId], sorted by the name of the project. */
    suspend fun projectedRows(ortRunId: Long): List<ResultRow> =
        dbExtension.db.transaction {
            ProjectedRunProjectsTable.selectAll()
                .where { ProjectedRunProjectsTable.ortRunId eq ortRunId }
                .orderBy(ProjectedRunProjectsTable.identifierName)
                .toList()
        }

    /** Return the names of the projected projects of the run with the given [ortRunId]. */
    suspend fun projectedNames(ortRunId: Long): List<String> =
        projectedRows(ortRunId).map { it[ProjectedRunProjectsTable.identifierName] }

    "build" should {
        "store the values of the projects" {
            val project = Project(
                identifier = project1,
                cpe = "cpe:2.3:a:example:project1:1.0",
                definitionFilePath = "module/build.gradle.kts",
                authors = setOf("Author One", "Author Two"),
                declaredLicenses = setOf("MIT", "LicenseRef-unknown"),
                processedDeclaredLicense = ProcessedDeclaredLicense(
                    spdxExpression = "Apache-2.0",
                    mappedLicenses = mapOf("MIT" to "Apache-2.0"),
                    unmappedLicenses = setOf("LicenseRef-unknown", "LicenseRef-other")
                ),
                vcs = VcsInfo(RepositoryType.GIT, "https://example.com/git", "main", "module"),
                vcsProcessed = VcsInfo(RepositoryType.GIT, "https://example.com/git.git", "revision", "module"),
                description = "A description.",
                homepageUrl = "https://example.com",
                scopeNames = setOf("compileClasspath", "runtimeClasspath")
            )

            val ortRunId = createRun(setOf(project))

            buildProjection(ortRunId)

            val identifierId = dbExtension.db.transaction {
                IdentifiersTable.selectAll()
                    .where { (IdentifiersTable.type eq "Gradle") and (IdentifiersTable.name eq "project1") }
                    .single()[IdentifiersTable.id].value
            }

            projectedRows(ortRunId).shouldBeSingleton { row ->
                row[ProjectedRunProjectsTable.identifierId] shouldBe identifierId
                row[ProjectedRunProjectsTable.identifierType] shouldBe "Gradle"
                row[ProjectedRunProjectsTable.identifierNamespace] shouldBe "com.example"
                row[ProjectedRunProjectsTable.identifierName] shouldBe "project1"
                row[ProjectedRunProjectsTable.identifierVersion] shouldBe "1.0"
                row[ProjectedRunProjectsTable.cpe] shouldBe "cpe:2.3:a:example:project1:1.0"
                row[ProjectedRunProjectsTable.definitionFilePath] shouldBe "module/build.gradle.kts"
                row[ProjectedRunProjectsTable.processedDeclaredLicense] shouldBe "Apache-2.0"
                row[ProjectedRunProjectsTable.unmappedDeclaredLicenses] should
                    containExactly("LicenseRef-other", "LicenseRef-unknown")
                row[ProjectedRunProjectsTable.mappedDeclaredLicenses] should
                    containExactlyEntries("MIT" to "Apache-2.0")
                row[ProjectedRunProjectsTable.declaredLicenses] shouldBe setOf("MIT", "LicenseRef-unknown")
                row[ProjectedRunProjectsTable.authors] shouldBe setOf("Author One", "Author Two")
                row[ProjectedRunProjectsTable.vcs] shouldBe project.vcs.mapToApi()
                row[ProjectedRunProjectsTable.vcsProcessed] shouldBe project.vcsProcessed.mapToApi()
                row[ProjectedRunProjectsTable.description] shouldBe "A description."
                row[ProjectedRunProjectsTable.homepageUrl] shouldBe "https://example.com"
                row[ProjectedRunProjectsTable.scopeNames] shouldBe setOf("compileClasspath", "runtimeClasspath")
                row[ProjectedRunProjectsTable.excluded] shouldBe false
            }
        }

        "store projects without optional values" {
            val ortRunId = createRun(project1)

            buildProjection(ortRunId)

            projectedRows(ortRunId).shouldBeSingleton { row ->
                row[ProjectedRunProjectsTable.cpe] should beNull()
                row[ProjectedRunProjectsTable.processedDeclaredLicense] should beNull()
                row[ProjectedRunProjectsTable.unmappedDeclaredLicenses] should beEmpty()
                row[ProjectedRunProjectsTable.authors] should beEmpty()
            }
        }

        "store whether projects are excluded" {
            val ortRunId = createRun(
                projects = setOf(project1, project2).mapTo(mutableSetOf()) { dbExtension.fixtures.getProject(it) },
                excludedProjectIds = setOf(project2)
            )

            buildProjection(ortRunId)

            projectedRows(ortRunId).map { it[ProjectedRunProjectsTable.excluded] } should containExactly(false, true)
        }

        "replace the existing data of the run" {
            val ortRunId = createRun(project1, project2)
            val otherOrtRunId = createRun(project3)

            buildProjection(ortRunId)
            buildProjection(otherOrtRunId)
            buildProjection(ortRunId)

            projectedNames(ortRunId) should containExactly("project1", "project2")
            projectedNames(otherOrtRunId) should containExactly("project3")
        }

        "store a project that is shared by several runs for each of them" {
            val ortRunId = createRun(project1)
            val otherOrtRunId = createRun(project1, project2)

            buildProjection(ortRunId)
            buildProjection(otherOrtRunId)

            projectedNames(ortRunId) should containExactly("project1")
            projectedNames(otherOrtRunId) should containExactly("project1", "project2")
        }

        "build the projection in chunks of projects" {
            val ortRunId = createRun(project1, project2, project3)

            buildProjection(ortRunId, RunProjectsProjectionBuilder(chunkSize = 2))

            projectedNames(ortRunId) should containExactly("project1", "project2", "project3")
        }

        "store nothing for runs without an analyzer run" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id

            buildProjection(ortRunId)

            projectedRows(ortRunId) should beEmpty()
        }

        "store data that is deleted together with the registry entry" {
            val ortRunId = createRun(project1)
            buildProjection(ortRunId)

            dbExtension.fixtures.ortRunRepository.delete(ortRunId)

            projectedRows(ortRunId) should beEmpty()
        }
    }
})
