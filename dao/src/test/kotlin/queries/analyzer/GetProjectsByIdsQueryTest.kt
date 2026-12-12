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
package org.eclipse.apoapsis.ortserver.dao.queries.analyzer

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.maps.beEmpty
import io.kotest.matchers.maps.containExactly
import io.kotest.matchers.should

import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectDao
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select

class GetProjectsByIdsQueryTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    lateinit var db: Database
    lateinit var fixtures: Fixtures

    beforeEach {
        db = dbExtension.db
        fixtures = dbExtension.fixtures
    }

    /** Return the ID of the project with the given [identifier]. */
    suspend fun projectIdOf(identifier: Identifier): Long =
        db.transaction {
            ProjectsTable.innerJoin(IdentifiersTable)
                .select(ProjectsTable.id)
                .where { IdentifiersTable.name eq identifier.name }
                .single()[ProjectsTable.id].value
        }

    "execute" should {
        "return the projects with the given IDs" {
            val project1 = fixtures.getProject(Identifier("Maven", "com.example", "project1", "1.0")).copy(
                cpe = "cpe:2.3:a:example:project1:1.0",
                definitionFilePath = "project1/pom.xml",
                authors = setOf("Author 1", "Author 2"),
                declaredLicenses = setOf("Apache-2.0", "LicenseRef-custom", "MIT"),
                processedDeclaredLicense = ProcessedDeclaredLicense(
                    spdxExpression = "Apache-2.0 AND MIT",
                    mappedLicenses = mapOf("MIT" to "MIT"),
                    unmappedLicenses = setOf("LicenseRef-custom")
                ),
                vcs = VcsInfo(RepositoryType.GIT, "https://example.com/project1.git", "main", "project1"),
                vcsProcessed = VcsInfo(RepositoryType.GIT, "https://example.com/project1.git", "abcdef", "project1"),
                description = "A description.",
                homepageUrl = "https://example.com/project1",
                scopeNames = setOf("compile", "test")
            )
            val project2 = fixtures.getProject(Identifier("NPM", "", "project2", "2.0"))
            val project3 = fixtures.getProject(Identifier("NPM", "", "project3", "3.0"))

            fixtures.createAnalyzerRun(projects = setOf(project1, project2, project3))

            val project1Id = projectIdOf(project1.identifier)
            val project2Id = projectIdOf(project2.identifier)

            val projects = db.transaction { GetProjectsByIdsQuery(listOf(project1Id, project2Id)).execute() }

            projects should containExactly(project1Id to project1, project2Id to project2)
        }

        "return the same projects as the DAO" {
            val project = fixtures.getProject(Identifier("Maven", "com.example", "project", "1.0")).copy(
                authors = setOf("Author"),
                declaredLicenses = setOf("MIT"),
                scopeNames = setOf("compile")
            )

            fixtures.createAnalyzerRun(projects = setOf(project))

            val projectId = projectIdOf(project.identifier)

            val projects = db.transaction { GetProjectsByIdsQuery(listOf(projectId)).execute() }
            val daoProject = db.transaction { ProjectDao[projectId].mapToModel() }

            projects should containExactly(projectId to daoProject)
        }

        "return an empty map for no IDs" {
            val projects = db.transaction { GetProjectsByIdsQuery(emptyList()).execute() }

            projects should beEmpty()
        }
    }
})
