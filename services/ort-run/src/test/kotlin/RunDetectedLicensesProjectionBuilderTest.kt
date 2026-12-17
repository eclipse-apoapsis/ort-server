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
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.should

import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionRegistry
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.LicenseFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.NotChosenLicense
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class RunDetectedLicensesProjectionBuilderTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())
    val testData = DetectedLicensesTestData(dbExtension)

    /** Build the projection for the given [ortRunId] with or without the configuration and return its rows. */
    suspend fun build(ortRunId: Long, configured: Boolean): List<Row> {
        val builder = RunDetectedLicensesProjectionBuilder(configured)
        ProjectionRegistry(dbExtension.db).requestBuild(ProjectionKey(ortRunId, builder.type), builder.schemaVersion)

        return dbExtension.db.transaction {
            builder.build(ortRunId)

            val table = ProjectedRunDetectedLicensesTable
            table.selectAll()
                .where { (table.ortRunId eq ortRunId) and (table.projectionType eq builder.type) }
                .map { row ->
                    Row(
                        identifier = Identifier(
                            row[table.identifierType],
                            row[table.identifierNamespace],
                            row[table.identifierName],
                            row[table.identifierVersion]
                        ),
                        expression = row[table.expression],
                        status = row[table.status],
                        findingCount = row[table.findingCount],
                        licenses = row[table.licenses],
                        notChosenLicenses = row[table.notChosenLicenses],
                        isProject = row[table.isProject],
                        purl = row[table.purl],
                        excluded = row[table.excluded],
                        scanner = row[table.scannerName]
                    )
                }
        }
    }

    "build" should {
        "aggregate the findings by package, expression, and status" {
            val run = testData.createRun(
                listOf(
                    TestFile(lib1, "LICENSE", listOf("MIT")),
                    TestFile(lib1, "src/a.c", listOf("MIT", "Apache-2.0 OR MIT")),
                    TestFile(lib2, "LICENSE", listOf("MIT"))
                )
            )

            build(run.ortRunId, configured = false) should containExactlyInAnyOrder(
                Row(lib1, "MIT", LicenseFindingStatus.INCLUDED, 2, listOf("MIT")),
                Row(lib1, "Apache-2.0 OR MIT", LicenseFindingStatus.INCLUDED, 1, listOf("Apache-2.0", "MIT")),
                Row(lib2, "MIT", LicenseFindingStatus.INCLUDED, 1, listOf("MIT"))
            )
        }

        "aggregate the findings by scanner" {
            val run = testData.createRun(
                listOf(
                    TestFile(lib1, "LICENSE", listOf("MIT")),
                    TestFile(lib1, "LICENSE", listOf("MIT", "Apache-2.0"), scanner = "Provenant"),
                    TestFile(lib1, "src/a.c", listOf("MIT"), scanner = "Provenant")
                )
            )
            testData.configure(run)

            val expectedRows = listOf(
                Row(lib1, "MIT", LicenseFindingStatus.INCLUDED, 1, listOf("MIT")),
                Row(lib1, "MIT", LicenseFindingStatus.INCLUDED, 2, listOf("MIT"), scanner = "Provenant"),
                Row(lib1, "Apache-2.0", LicenseFindingStatus.INCLUDED, 1, listOf("Apache-2.0"), scanner = "Provenant")
            )

            build(run.ortRunId, configured = false) should containExactlyInAnyOrder(expectedRows)
            build(run.ortRunId, configured = true) should containExactlyInAnyOrder(expectedRows)
        }

        "tell projects from packages, which have a package URL, and whether they are excluded" {
            val run = testData.createRun(
                files = listOf(
                    TestFile(sampleProject, "LICENSE", listOf("MIT")),
                    TestFile(lib1, "LICENSE", listOf("MIT")),
                    TestFile(lib2, "LICENSE", listOf("MIT"))
                ),
                projects = setOf(sampleProject),
                excluded = setOf(lib2)
            )

            build(run.ortRunId, configured = false) should containExactlyInAnyOrder(
                Row(sampleProject, "MIT", LicenseFindingStatus.INCLUDED, 1, listOf("MIT"), isProject = true),
                Row(lib1, "MIT", LicenseFindingStatus.INCLUDED, 1, listOf("MIT")),
                Row(lib2, "MIT", LicenseFindingStatus.INCLUDED, 1, listOf("MIT"), excluded = true)
            )
        }

        "apply the configuration to the findings" {
            val run = testData.createRun(
                listOf(
                    TestFile(lib1, "LICENSE", listOf("MIT")),
                    TestFile(lib1, "src/a.c", listOf("GPL-2.0-only", "BSD-2-Clause", "LicenseRef-unknown")),
                    TestFile(lib1, "src/test/a.c", listOf("MIT", "BSD-2-Clause", "LicenseRef-unknown"))
                )
            )

            testData.configure(
                run,
                ResolvedFindingConfigurations(
                    identifier = lib1,
                    licenseFindingCurations = mapOf(
                        run.licenseFinding(lib1, "src/a.c", "GPL-2.0-only") to curate("Apache-2.0 OR MIT"),
                        run.licenseFinding(lib1, "src/a.c", "BSD-2-Clause") to curate("Apache-2.0 OR MIT"),
                        run.licenseFinding(lib1, "src/a.c", "LicenseRef-unknown") to curate("NONE"),
                        run.licenseFinding(lib1, "src/test/a.c", "BSD-2-Clause") to curate("BSD-3-Clause"),
                        run.licenseFinding(lib1, "src/test/a.c", "LicenseRef-unknown") to curate("NONE")
                    ),
                    pathExcludes = mapOf("src/test/a.c" to setOf(PathExclude("src/test/**", "TEST_OF")))
                )
            )

            build(run.ortRunId, configured = true) should containExactlyInAnyOrder(
                Row(lib1, "MIT", LicenseFindingStatus.INCLUDED, 1, listOf("MIT")),
                Row(lib1, "Apache-2.0 OR MIT", LicenseFindingStatus.CURATED, 2, listOf("Apache-2.0", "MIT")),
                Row(lib1, "LicenseRef-unknown", LicenseFindingStatus.REMOVED, 2, listOf("LicenseRef-unknown")),
                Row(lib1, "MIT", LicenseFindingStatus.EXCLUDED, 1, listOf("MIT")),
                Row(lib1, "BSD-3-Clause", LicenseFindingStatus.EXCLUDED, 1, listOf("BSD-3-Clause"))
            )
        }

        "set the licenses that were not chosen for findings that are not excluded or removed" {
            val run = testData.createRun(
                listOf(
                    TestFile(lib1, "LICENSE", listOf("Apache-2.0 OR MIT", "MIT")),
                    TestFile(lib1, "src/test/a.c", listOf("Apache-2.0 OR MIT")),
                    TestFile(lib2, "LICENSE", listOf("Apache-2.0 OR MIT"))
                )
            )

            testData.configure(
                run,
                ResolvedFindingConfigurations(
                    identifier = lib1,
                    pathExcludes = mapOf("src/test/a.c" to setOf(PathExclude("src/test/**", "TEST_OF"))),
                    notChosenLicenses = setOf(NotChosenLicense("Apache-2.0", "Apache-2.0 OR MIT", "MIT"))
                )
            )

            build(run.ortRunId, configured = true) should containExactlyInAnyOrder(
                Row(
                    lib1,
                    "Apache-2.0 OR MIT",
                    LicenseFindingStatus.INCLUDED,
                    1,
                    listOf("Apache-2.0", "MIT"),
                    notChosenLicenses = listOf("Apache-2.0")
                ),
                Row(lib1, "MIT", LicenseFindingStatus.INCLUDED, 1, listOf("MIT")),
                Row(lib1, "Apache-2.0 OR MIT", LicenseFindingStatus.EXCLUDED, 1, listOf("Apache-2.0", "MIT")),
                Row(lib2, "Apache-2.0 OR MIT", LicenseFindingStatus.INCLUDED, 1, listOf("Apache-2.0", "MIT"))
            )
        }

        "ignore the configuration if the projection is built without it" {
            val run = testData.createRun(listOf(TestFile(lib1, "LICENSE", listOf("Apache-2.0 OR MIT"))))

            testData.configure(
                run,
                ResolvedFindingConfigurations(
                    identifier = lib1,
                    licenseFindingCurations = mapOf(
                        run.licenseFinding(lib1, "LICENSE", "Apache-2.0 OR MIT") to curate("MIT")
                    ),
                    pathExcludes = mapOf("LICENSE" to setOf(PathExclude("LICENSE", "OTHER"))),
                    notChosenLicenses = setOf(NotChosenLicense("Apache-2.0", null, "MIT"))
                )
            )

            build(run.ortRunId, configured = false) should containExactlyInAnyOrder(
                Row(lib1, "Apache-2.0 OR MIT", LicenseFindingStatus.INCLUDED, 1, listOf("Apache-2.0", "MIT"))
            )
        }

        "keep both types of the projection and replace existing rows" {
            val run = testData.createRun(listOf(TestFile(lib1, "LICENSE", listOf("MIT"))))
            testData.configure(run)

            val expectedRows = listOf(Row(lib1, "MIT", LicenseFindingStatus.INCLUDED, 1, listOf("MIT")))

            build(run.ortRunId, configured = false) should containExactlyInAnyOrder(expectedRows)
            build(run.ortRunId, configured = true) should containExactlyInAnyOrder(expectedRows)
            build(run.ortRunId, configured = false) should containExactlyInAnyOrder(expectedRows)
            build(run.ortRunId, configured = true) should containExactlyInAnyOrder(expectedRows)
        }

        "store expressions that are longer than an index entry allows" {
            val characters = ('a'..'z') + ('A'..'Z') + ('0'..'9')

            // Use random licenses, so that the expression cannot be compressed to less than the size of an index entry.
            val licenses = (1..500).map { _ -> "LicenseRef-" + (1..40).map { characters.random() }.joinToString("") }
            val expression = licenses.joinToString(" OR ")
            val run = testData.createRun(listOf(TestFile(lib1, "LICENSE", listOf(expression))))

            val rows = build(run.ortRunId, configured = false)

            rows.map { it.expression } should containExactly(expression)
            rows.single().licenses should containExactlyInAnyOrder(licenses)
        }

        "build an empty projection for a run without findings" {
            val run = testData.createRun(emptyList())

            build(run.ortRunId, configured = false) should beEmpty()
            build(run.ortRunId, configured = true) should beEmpty()
        }
    }
})

private data class Row(
    val identifier: Identifier,
    val expression: String,
    val status: LicenseFindingStatus,
    val findingCount: Long,
    val licenses: List<String>,
    val notChosenLicenses: List<String> = emptyList(),
    val isProject: Boolean = false,
    val excluded: Boolean = false,

    /** The package URL, which is by default the one that the fixtures generate for a package. */
    val purl: String? = "pkg:${identifier.type}/${identifier.namespace}/${identifier.name}@${identifier.version}"
        .takeUnless { isProject },

    val scanner: String = TEST_SCANNER
)
