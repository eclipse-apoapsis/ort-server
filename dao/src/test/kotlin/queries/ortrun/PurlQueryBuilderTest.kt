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

package org.eclipse.apoapsis.ortserver.dao.queries.ortrun

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.maps.beEmpty
import io.kotest.matchers.maps.containExactly
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PackageCurationDataTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PackageCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedPackageCurationsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.PackageCurationProviderConfig
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedPackageCurations
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCurationData
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.update

class PurlQueryBuilderTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    lateinit var db: Database
    lateinit var fixtures: Fixtures

    beforeEach {
        db = dbExtension.db
        fixtures = dbExtension.fixtures
    }

    /** Return the IDs of the given [identifiers] in the database. */
    suspend fun idsOf(vararg identifiers: Identifier): List<Long> =
        db.transaction { identifiers.map { IdentifierDao.getOrPut(it).id.value } }

    val lodash = Identifier("NPM", "", "lodash", "4.17.21")
    val lib = Identifier("Maven", "com.example", "lib", "1.5")
    val other = Identifier("Maven", "com.example", "other", "1.0")
    val project = Identifier("Gradle", "", "project", "1.0")

    /**
     * Create an ORT run with the [project], packages for [lodash], [lib], and [other], and curations for the packages
     * as ORT matches them: A curation without a version for [lodash], a curation with a version range for [lib], and an
     * exact curation for [other]. There is also a curation for the [project], which ORT does not apply, as it only
     * applies curations to packages. If [withResolvedPackages] is true, the packages with the curations applied are
     * stored as the resolved packages of the run.
     */
    suspend fun createRunWithCurations(withResolvedPackages: Boolean): Long {
        val ortRun = fixtures.createOrtRun(fixtures.repository.id)
        val analyzerJob = fixtures.createAnalyzerJob(ortRun.id)
        val packages = setOf(lodash, lib, other).mapTo(mutableSetOf()) { fixtures.generatePackage(it) }
        val curatedPackages = packages.mapTo(mutableSetOf()) { pkg ->
            pkg.copy(purl = "${pkg.purl}-curated")
        }

        fixtures.createAnalyzerRun(
            analyzerJob.id,
            projects = setOf(fixtures.getProject(project)),
            packages = packages,
            curatedPackages = if (withResolvedPackages) curatedPackages else emptySet()
        )

        fixtures.resolvedConfigurationRepository.addPackageCurations(
            ortRun.id,
            listOf(
                ResolvedPackageCurations(
                    provider = PackageCurationProviderConfig("provider"),
                    curations = listOf(
                        PackageCuration(
                            id = lodash.copy(version = ""),
                            data = PackageCurationData(purl = "pkg:NPM//lodash@4.17.21-curated")
                        ),
                        PackageCuration(
                            id = lib.copy(version = "[1.0,2.0)"),
                            data = PackageCurationData(purl = "pkg:Maven/com.example/lib@1.5-curated")
                        ),
                        PackageCuration(
                            id = other,
                            data = PackageCurationData(purl = "pkg:Maven/com.example/other@1.0-curated")
                        ),
                        // ORT does not apply curations to projects.
                        PackageCuration(
                            id = project,
                            data = PackageCurationData(purl = "pkg:Gradle//project@1.0-curated")
                        )
                    )
                )
            )
        )

        return ortRun.id
    }

    val relevantIdentifiers = setOf(lodash, lib, other, project)

    /** Return the PURLs computed by [buildPurlByRunIdentifier] for the [relevantIdentifiers] in the [ortRunIds]. */
    suspend fun purlsFor(vararg ortRunIds: Long): Map<Pair<Long, Identifier>, String?> = db.transaction {
        val riOrtRunId = OrtRunsTable.id.alias("ri_ort_run_id")
        val riIdentifierId = IdentifiersTable.id.alias("ri_identifier_id")
        val runIdPairs = OrtRunsTable.crossJoin(IdentifiersTable)
            .select(riOrtRunId, riIdentifierId)
            .where { OrtRunsTable.id inList ortRunIds.toList() }
            .alias("run_identifier_pairs")

        val purls = buildPurlByRunIdentifier(runIdPairs, runIdPairs[riOrtRunId], runIdPairs[riIdentifierId])

        purls.alias
            .innerJoin(IdentifiersTable, { purls.alias[purls.identifierId] }, { IdentifiersTable.id })
            .select(purls.alias[purls.ortRunId], purls.alias[purls.purl], *IdentifiersTable.columns.toTypedArray())
            .associate { row ->
                val identifier = Identifier(
                    type = row[IdentifiersTable.type],
                    namespace = row[IdentifiersTable.namespace],
                    name = row[IdentifiersTable.name],
                    version = row[IdentifiersTable.version]
                )

                (row[purls.alias[purls.ortRunId]].value to identifier) to row[purls.alias[purls.purl]]
            }
            .filterKeys { (_, identifier) -> identifier in relevantIdentifiers }
    }

    "buildPurlByRunIdentifier" should {
        "prefer the curated PURL of a higher-priority provider regardless of the curation rank" {
            val ortRun = fixtures.createOrtRun(fixtures.repository.id)
            val pkg = fixtures.generatePackage(Identifier("Maven", "com.example", "lib", "1.5"))

            fixtures.createAnalyzerRun(fixtures.createAnalyzerJob(ortRun.id).id, packages = setOf(pkg))
            fixtures.resolvedConfigurationRepository.addPackageCurations(
                ortRun.id,
                listOf(
                    ResolvedPackageCurations(
                        provider = PackageCurationProviderConfig("provider1"),
                        curations = listOf(PackageCuration(pkg.identifier, PackageCurationData(purl = "higher")))
                    ),
                    ResolvedPackageCurations(
                        provider = PackageCurationProviderConfig("provider2"),
                        curations = listOf(PackageCuration(pkg.identifier, PackageCurationData(purl = "lower")))
                    )
                )
            )

            // Simulate a higher-priority provider with many curations, as creating them would be too slow.
            db.transaction {
                ResolvedPackageCurationsTable.update({
                    ResolvedPackageCurationsTable.packageCurationId inSubQuery PackageCurationsTable
                        .innerJoin(PackageCurationDataTable)
                        .select(PackageCurationsTable.id)
                        .where { PackageCurationDataTable.purl eq "higher" }
                }) {
                    it[rank] = 10_001
                }
            }

            purlsFor(ortRun.id)[ortRun.id to pkg.identifier] shouldBe "higher"
        }

        "return the PURLs of the resolved packages for ORT runs with resolved packages" {
            val ortRunId = createRunWithCurations(withResolvedPackages = true)

            purlsFor(ortRunId) should containExactly(
                (ortRunId to lodash) to "pkg:NPM//lodash@4.17.21-curated",
                (ortRunId to lib) to "pkg:Maven/com.example/lib@1.5-curated",
                (ortRunId to other) to "pkg:Maven/com.example/other@1.0-curated",
                (ortRunId to project) to null
            )
        }

        "only apply exactly matching curations for ORT runs without resolved packages" {
            val ortRunId = createRunWithCurations(withResolvedPackages = false)

            purlsFor(ortRunId) should containExactly(
                (ortRunId to lodash) to "pkg:NPM//lodash@4.17.21",
                (ortRunId to lib) to "pkg:Maven/com.example/lib@1.5",
                (ortRunId to other) to "pkg:Maven/com.example/other@1.0-curated",
                (ortRunId to project) to null
            )
        }

        "determine the PURLs separately for each ORT run" {
            val resolvedRunId = createRunWithCurations(withResolvedPackages = true)
            val legacyRunId = createRunWithCurations(withResolvedPackages = false)

            val purls = purlsFor(resolvedRunId, legacyRunId)

            purls[resolvedRunId to lib] shouldBe "pkg:Maven/com.example/lib@1.5-curated"
            purls[legacyRunId to lib] shouldBe "pkg:Maven/com.example/lib@1.5"
        }
        "keep an empty PURL of a package to distinguish it from a project" {
            val pkg = fixtures.generatePackage(lodash).copy(purl = "")

            val runIds = listOf(true, false).map { withResolvedPackages ->
                val ortRun = fixtures.createOrtRun(fixtures.repository.id)
                fixtures.createAnalyzerRun(
                    fixtures.createAnalyzerJob(ortRun.id).id,
                    projects = setOf(fixtures.getProject(project)),
                    packages = setOf(pkg),
                    curatedPackages = if (withResolvedPackages) setOf(pkg) else emptySet()
                )

                ortRun.id
            }

            purlsFor(*runIds.toLongArray()) should containExactly(
                (runIds[0] to lodash) to "",
                (runIds[0] to project) to null,
                (runIds[1] to lodash) to "",
                (runIds[1] to project) to null
            )
        }
    }

    "getPurlsForAllPackages" should {
        "return the PURLs of all packages of the ORT run" {
            val ortRunId = createRunWithCurations(withResolvedPackages = true)

            val purls = db.transaction { getPurlsForAllPackages(ortRunId) }

            purls should containExactly(
                lodash to "pkg:NPM//lodash@4.17.21-curated",
                lib to "pkg:Maven/com.example/lib@1.5-curated",
                other to "pkg:Maven/com.example/other@1.0-curated"
            )
        }
    }

    "getPurlsForIdentifierIds" should {
        "return the base PURLs overridden by the highest-priority curated PURLs" {
            val ortRun = fixtures.createOrtRun(fixtures.createRepository().id)
            val analyzerJob = fixtures.createAnalyzerJob(ortRun.id)

            val pkg1 = fixtures.generatePackage(Identifier("Maven", "com.example", "base-lib", "1.0.0"))
            val pkg2 = fixtures.generatePackage(Identifier("Maven", "com.example", "curated-lib", "2.0.0"))
            val pkg3 = fixtures.generatePackage(Identifier("Maven", "com.example", "curated-only", "3.0.0"))

            fixtures.createAnalyzerRun(analyzerJob.id, packages = setOf(pkg1, pkg2, pkg3))

            fixtures.resolvedConfigurationRepository.addPackageCurations(
                ortRun.id,
                listOf(
                    ResolvedPackageCurations(
                        provider = PackageCurationProviderConfig("provider1"),
                        curations = listOf(
                            PackageCuration(id = pkg2.identifier, data = PackageCurationData(purl = "curated-high")),
                            PackageCuration(
                                id = pkg3.identifier,
                                data = PackageCurationData(purl = "curated-only-high")
                            )
                        )
                    ),
                    ResolvedPackageCurations(
                        provider = PackageCurationProviderConfig("provider2"),
                        curations = listOf(
                            PackageCuration(id = pkg2.identifier, data = PackageCurationData(purl = "curated-low")),
                            PackageCuration(
                                id = pkg3.identifier,
                                data = PackageCurationData(purl = "curated-only-low")
                            )
                        )
                    )
                )
            )

            val (id1, id2, id3) = idsOf(pkg1.identifier, pkg2.identifier, pkg3.identifier)

            val purls = db.transaction { getPurlsForIdentifierIds(ortRun.id, listOf(id1, id2, id3)) }

            purls should containExactly(
                id1 to pkg1.purl,
                id2 to "curated-high",
                id3 to "curated-only-high"
            )
        }

        "not contain identifiers without a PURL" {
            val ortRun = fixtures.createOrtRun(fixtures.createRepository().id)
            val analyzerJob = fixtures.createAnalyzerJob(ortRun.id)
            val project = fixtures.getProject()

            fixtures.createAnalyzerRun(analyzerJob.id, projects = setOf(project))

            val projectIds = idsOf(project.identifier)

            val purls = db.transaction { getPurlsForIdentifierIds(ortRun.id, projectIds) }

            purls should beEmpty()
        }

        "return an empty map for empty identifier IDs" {
            db.transaction { getPurlsForIdentifierIds(ortRunId = 1L, identifierIds = emptyList()) } should beEmpty()
        }
    }
})
