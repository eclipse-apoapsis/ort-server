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

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionRegistry
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedFiles
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedLicenseExpressions
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.createScanResult
import org.eclipse.apoapsis.ortserver.dao.test.toResolvedFileFindings
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.NotChosenLicense
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFinding
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCurationReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude

/** A file of a package or project with the licenses and copyright statements of its findings. */
internal data class TestFile(
    val identifier: Identifier,
    val path: String,
    val licenses: List<String> = emptyList(),
    val copyrights: List<String> = emptyList()
)

/** An ORT run created by [DetectedLicensesTestData] with the IDs of the findings of its resolved files. */
internal class TestRun(
    val ortRunId: Long,
    private val licenseFindingIds: Map<Triple<Identifier, String, String>, Long>,
    private val copyrightFindingIds: Map<Triple<Identifier, String, String>, Long>
) {
    /** Return the finding with the given [license] in the file with the given [path] of the [identifier]. */
    fun licenseFinding(identifier: Identifier, path: String, license: String) =
        ResolvedFinding(path, licenseFindingIds.getValue(Triple(identifier, path, license)))

    /** Return the finding with the given [statement] in the file with the given [path] of the [identifier]. */
    fun copyrightFinding(identifier: Identifier, path: String, statement: String) =
        ResolvedFinding(path, copyrightFindingIds.getValue(Triple(identifier, path, statement)))
}

/** A helper to create ORT runs with resolved findings as the workers store them. */
internal class DetectedLicensesTestData(private val dbExtension: DatabaseTestExtension) {
    /**
     * Create an ORT run with an analyzer run with the given [projects] and [packages], of which those in [excluded]
     * are excluded, and a scanner run with the resolved [files] and the single licenses of their findings.
     */
    suspend fun createRun(
        files: List<TestFile>,
        projects: Set<Identifier> = emptySet(),
        packages: Set<Identifier> = files.mapTo(mutableSetOf()) { it.identifier } - projects,
        excluded: Set<Identifier> = emptySet()
    ): TestRun {
        val fixtures = dbExtension.fixtures
        val ortRun = fixtures.createOrtRun()

        fixtures.createAnalyzerRun(
            analyzerJobId = fixtures.createAnalyzerJob(ortRun.id).id,
            projects = projects.mapTo(mutableSetOf()) { fixtures.getProject(it) },
            packages = packages.mapTo(mutableSetOf()) { fixtures.generatePackage(it) },
            excludedPackageIds = excluded,
            excludedProjectIds = excluded
        )

        fixtures.scannerRunRepository.create(fixtures.createScannerJob(ortRun.id).id)

        val licenseFindingIds = mutableMapOf<Triple<Identifier, String, String>, Long>()
        val copyrightFindingIds = mutableMapOf<Triple<Identifier, String, String>, Long>()

        dbExtension.db.transaction {
            val summary = ScanSummaryDao.new {
                startTime = Clock.System.now()
                endTime = Clock.System.now()
                hash = "hash-${ortRun.id}"
            }

            val scanResultId = createScanResult(summary)

            files.forEach { file ->
                file.licenses.forEachIndexed { index, findingLicense ->
                    val finding = LicenseFindingDao.new {
                        scanSummary = summary
                        license = findingLicense
                        path = file.path
                        startLine = index + 1
                        endLine = index + 2
                        score = 100f
                    }

                    licenseFindingIds[Triple(file.identifier, file.path, findingLicense)] = finding.id.value
                }

                file.copyrights.forEachIndexed { index, findingStatement ->
                    val finding = CopyrightFindingDao.new {
                        scanSummary = summary
                        statement = findingStatement
                        path = file.path
                        startLine = index + 1
                        endLine = index + 1
                    }

                    copyrightFindingIds[Triple(file.identifier, file.path, findingStatement)] = finding.id.value
                }
            }

            storeResolvedFiles(
                ortRun.id,
                files.map { file ->
                    ResolvedFile(
                        identifier = file.identifier,
                        subRepositoryPath = "",
                        path = file.path,
                        sha1 = null,
                        sha1git = null,
                        licenseFindings = file.licenses.map {
                            licenseFindingIds.getValue(Triple(file.identifier, file.path, it))
                        }.toResolvedFileFindings(scanResultId),
                        copyrightFindings = file.copyrights.map {
                            copyrightFindingIds.getValue(Triple(file.identifier, file.path, it))
                        }.toResolvedFileFindings(scanResultId)
                    )
                }
            )

            storeResolvedLicenseExpressions(ortRun.id, getSingleLicenses(files.flatMap { it.licenses }))
        }

        return TestRun(ortRun.id, licenseFindingIds, copyrightFindingIds)
    }

    /**
     * Store the given [configurations] and license [classifications] for the given [run] like the evaluator, with the
     * single licenses of the applied license finding curations.
     */
    suspend fun configure(
        run: TestRun,
        vararg configurations: ResolvedFindingConfigurations,
        classifications: ResolvedLicenseClassifications = ResolvedLicenseClassifications()
    ) {
        dbExtension.db.transaction {
            storeResolvedFindingConfigurations(run.ortRunId, configurations.asList())

            val curatedLicenses = configurations.flatMap { configuration ->
                configuration.licenseFindingCurations.values.map { it.concludedLicense }
            }

            storeResolvedLicenseExpressions(run.ortRunId, getSingleLicenses(curatedLicenses))
            storeResolvedLicenseClassifications(run.ortRunId, classifications)
        }
    }

    /**
     * Create an ORT run with these findings, and build both projections for it:
     * - The project has a finding for MIT.
     * - The first library has a finding for "Apache-2.0 OR MIT" of which Apache-2.0 was not chosen, a finding for
     *   GPL-2.0-only that was curated to BSD-3-Clause, a finding for LicenseRef-unknown that was removed, and an
     *   excluded finding for MIT.
     * - The second library is excluded, and has findings for MIT and "Apache-2.0 OR MIT".
     *
     * Each file has a copyright finding. Those of the project, of the curated finding, and of the excluded finding
     * are matched to the license finding of their file. The license file of the first library has another copyright
     * finding that is garbage.
     *
     * All licenses but GPL-2.0-only and LicenseRef-unknown are permissive, and GPL-2.0-only is copyleft.
     */
    suspend fun createSampleProjection(configured: Boolean = true): DetectedLicensesProjection {
        val run = createRun(
            files = listOf(
                TestFile(sampleProject, "LICENSE", listOf("MIT"), listOf("Copyright (C) Project")),
                TestFile(
                    lib1,
                    "LICENSE",
                    listOf("Apache-2.0 OR MIT"),
                    listOf("Copyright (C) Lib", "Copyright garbage")
                ),
                TestFile(lib1, "src/a.c", listOf("GPL-2.0-only"), listOf("Copyright (C) Author")),
                TestFile(lib1, "src/b.c", listOf("LicenseRef-unknown"), listOf("Copyright (C) Unknown")),
                TestFile(lib1, "src/test/t.c", listOf("MIT"), listOf("Copyright (C) Tester")),
                TestFile(lib2, "LICENSE", listOf("MIT", "Apache-2.0 OR MIT"), listOf("Copyright (C) Other"))
            ),
            projects = setOf(sampleProject),
            excluded = setOf(lib2)
        )

        configure(
            run,
            ResolvedFindingConfigurations(
                identifier = sampleProject,
                copyrightFindingMatches = mapOf(
                    run.copyrightFinding(sampleProject, "LICENSE", "Copyright (C) Project") to
                        setOf(run.licenseFinding(sampleProject, "LICENSE", "MIT"))
                )
            ),
            ResolvedFindingConfigurations(
                identifier = lib1,
                copyrightFindingMatches = mapOf(
                    run.copyrightFinding(lib1, "src/a.c", "Copyright (C) Author") to
                        setOf(run.licenseFinding(lib1, "src/a.c", "GPL-2.0-only")),
                    run.copyrightFinding(lib1, "src/test/t.c", "Copyright (C) Tester") to
                        setOf(run.licenseFinding(lib1, "src/test/t.c", "MIT"))
                ),
                garbageCopyrightFindings = setOf(run.copyrightFinding(lib1, "LICENSE", "Copyright garbage")),
                licenseFindingCurations = mapOf(
                    run.licenseFinding(lib1, "src/a.c", "GPL-2.0-only") to curate("BSD-3-Clause"),
                    run.licenseFinding(lib1, "src/b.c", "LicenseRef-unknown") to curate("NONE")
                ),
                pathExcludes = mapOf("src/test/t.c" to setOf(PathExclude("src/test/**", "TEST_OF"))),
                notChosenLicenses = setOf(NotChosenLicense("Apache-2.0", "Apache-2.0 OR MIT", "MIT"))
            ),
            classifications = ResolvedLicenseClassifications(
                categories = setOf(ResolvedLicenseCategory("permissive"), ResolvedLicenseCategory("copyleft")),
                categorizations = mapOf(
                    "Apache-2.0" to setOf("permissive"),
                    "BSD-3-Clause" to setOf("permissive"),
                    "MIT" to setOf("permissive"),
                    "GPL-2.0-only" to setOf("copyleft")
                )
            )
        )

        listOf(false, true).forEach {
            val builder = RunDetectedLicensesProjectionBuilder(it)
            val key = ProjectionKey(run.ortRunId, builder.type)
            ProjectionRegistry(dbExtension.db).requestBuild(key, builder.schemaVersion)
            dbExtension.db.transaction { builder.build(run.ortRunId) }
        }

        return DetectedLicensesProjection(run.ortRunId, configured)
    }
}

internal val sampleProject = Identifier("Gradle", "", "project", "1.0")
internal val lib1 = Identifier("Maven", "com.example", "lib1", "1.0")
internal val lib2 = Identifier("Maven", "com.example", "lib2", "1.0")

/**
 * Return the package URL that the fixtures generate for the package with the given [identifier], or null for the
 * project of the sample data, as projects have no package URL.
 */
internal fun testPurl(identifier: Identifier): String? =
    "pkg:${identifier.type}/${identifier.namespace}/${identifier.name}@${identifier.version}"
        .takeUnless { identifier == sampleProject }

internal fun curate(concludedLicense: String) =
    LicenseFindingCuration(
        path = "**",
        concludedLicense = concludedLicense,
        reason = LicenseFindingCurationReason.INCORRECT
    )
