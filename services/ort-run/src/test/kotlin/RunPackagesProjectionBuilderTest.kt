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

import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApi
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageCuration as ApiPackageCuration
import org.eclipse.apoapsis.ortserver.api.v1.model.SourceCodeOrigin as ApiSourceCodeOrigin
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionRegistry
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.SourceCodeOrigin
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.AppliedPackageCurationRef
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.PackageCurationProviderConfig
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedPackageCurations
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.Project
import org.eclipse.apoapsis.ortserver.model.runs.ShortestDependencyPath
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCurationData
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class RunPackagesProjectionBuilderTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())
    val builder = RunPackagesProjectionBuilder()

    val project = Identifier("Gradle", "", "project", "1.0")
    val lib1 = Identifier("Maven", "com.example", "lib1", "1.0")
    val lib2 = Identifier("Maven", "com.example", "lib2", "1.0")
    val lib3 = Identifier("Maven", "com.example", "lib3", "1.0")

    /** Create an ORT run with an analyzer run with the given properties and return its ID. */
    suspend fun createRun(
        packages: Set<Package>,
        curatedPackages: Set<Package> = emptySet(),
        projects: Set<Project> = emptySet(),
        shortestDependencyPaths: Map<Identifier, List<ShortestDependencyPath>> = emptyMap(),
        excludedPackageIds: Set<Identifier> = emptySet()
    ): Long {
        val fixtures = dbExtension.fixtures
        val ortRun = fixtures.createOrtRun()
        val analyzerJob = fixtures.createAnalyzerJob(ortRun.id)

        fixtures.createAnalyzerRun(
            analyzerJobId = analyzerJob.id,
            projects = projects,
            packages = packages,
            shortestDependencyPaths = shortestDependencyPaths,
            curatedPackages = curatedPackages,
            excludedPackageIds = excludedPackageIds
        )

        return ortRun.id
    }

    /**
     * Store the given [curations] in the resolved configuration of the ORT run with the given [ortRunId], with the
     * providers in the given order of priority, and associate each curation with the package it is for.
     */
    suspend fun storeCurations(ortRunId: Long, vararg curations: Pair<String, List<PackageCuration>>) {
        val repository = dbExtension.fixtures.resolvedConfigurationRepository

        repository.addPackageCurations(
            ortRunId,
            curations.map { (provider, providerCurations) ->
                ResolvedPackageCurations(PackageCurationProviderConfig(provider), providerCurations)
            }
        )

        val associations = curations.flatMap { (provider, providerCurations) ->
            providerCurations.mapIndexed { rank, curation -> curation.id to AppliedPackageCurationRef(provider, rank) }
        }.groupBy({ it.first }, { it.second })

        repository.addPackageCurationAssociations(ortRunId, associations)
    }

    suspend fun buildProjection(ortRunId: Long, projectionBuilder: RunPackagesProjectionBuilder = builder) {
        ProjectionRegistry(dbExtension.db).requestBuild(
            ProjectionKey(ortRunId, RunPackagesProjectionBuilder.TYPE),
            RunPackagesProjectionBuilder.SCHEMA_VERSION
        )

        dbExtension.db.transaction { projectionBuilder.build(ortRunId) }
    }

    /** Return the projected packages of the run with the given [ortRunId], sorted by the name of the package. */
    suspend fun projectedRows(ortRunId: Long): List<ResultRow> =
        dbExtension.db.transaction {
            ProjectedRunPackagesTable.selectAll()
                .where { ProjectedRunPackagesTable.ortRunId eq ortRunId }
                .orderBy(ProjectedRunPackagesTable.identifierName)
                .toList()
        }

    /** Return the names of the projected packages of the run with the given [ortRunId]. */
    suspend fun projectedNames(ortRunId: Long): List<String> =
        projectedRows(ortRunId).map { it[ProjectedRunPackagesTable.identifierName] }

    "build" should {
        "take the curated values from the resolved packages" {
            val analyzed = dbExtension.fixtures.generatePackage(lib1, declaredLicenses = setOf("MIT"))
            val curated = dbExtension.fixtures.generatePackage(
                lib1,
                authors = setOf("Curated Author"),
                declaredLicenses = setOf("MIT", "LicenseRef-unknown"),
                processedDeclaredLicense = ProcessedDeclaredLicense(
                    spdxExpression = "Apache-2.0",
                    mappedLicenses = mapOf("MIT" to "Apache-2.0"),
                    unmappedLicenses = setOf("LicenseRef-unknown", "LicenseRef-other")
                ),
                homepageUrl = "https://curated.example.org"
            ).copy(
                purl = "pkg:maven/com.example/curated@1.0",
                cpe = "cpe:2.3:a:example:curated:1.0",
                concludedLicense = "BSD-3-Clause",
                publishedAt = Instant.parse("2024-03-01T00:00:00Z"),
                isModified = true,
                sourceCodeOrigins = listOf(SourceCodeOrigin.VCS),
                labels = mapOf("label" to "value")
            )

            val ortRunId = createRun(packages = setOf(analyzed), curatedPackages = setOf(curated))

            // The curation is not applied again, as the curated values are taken from the resolved package. It is
            // only stored to show which curations were applied.
            val curation = PackageCuration(lib1, PackageCurationData(comment = "comment", purl = "pkg:ignored"))
            storeCurations(ortRunId, "provider" to listOf(curation))

            buildProjection(ortRunId)

            projectedRows(ortRunId).shouldBeSingleton { row ->
                row[ProjectedRunPackagesTable.identifierType] shouldBe "Maven"
                row[ProjectedRunPackagesTable.identifierNamespace] shouldBe "com.example"
                row[ProjectedRunPackagesTable.identifierName] shouldBe "lib1"
                row[ProjectedRunPackagesTable.identifierVersion] shouldBe "1.0"
                row[ProjectedRunPackagesTable.purl] shouldBe "pkg:maven/com.example/curated@1.0"
                row[ProjectedRunPackagesTable.cpe] shouldBe "cpe:2.3:a:example:curated:1.0"
                row[ProjectedRunPackagesTable.concludedLicense] shouldBe "BSD-3-Clause"
                row[ProjectedRunPackagesTable.processedDeclaredLicense] shouldBe "Apache-2.0"
                row[ProjectedRunPackagesTable.unmappedDeclaredLicenses] should
                    containExactly("LicenseRef-other", "LicenseRef-unknown")
                row[ProjectedRunPackagesTable.mappedDeclaredLicenses] should
                    containExactlyEntries("MIT" to "Apache-2.0")
                row[ProjectedRunPackagesTable.declaredLicenses] shouldBe setOf("MIT", "LicenseRef-unknown")
                row[ProjectedRunPackagesTable.authors] shouldBe setOf("Curated Author")
                row[ProjectedRunPackagesTable.homepageUrl] shouldBe "https://curated.example.org"
                row[ProjectedRunPackagesTable.binaryArtifact] shouldBe curated.binaryArtifact.mapToApi()
                row[ProjectedRunPackagesTable.vcsProcessed] shouldBe curated.vcsProcessed.mapToApi()
                row[ProjectedRunPackagesTable.isModified] shouldBe true
                row[ProjectedRunPackagesTable.sourceCodeOrigins] should containExactly(ApiSourceCodeOrigin.VCS)
                row[ProjectedRunPackagesTable.labels] should containExactlyEntries("label" to "value")
                row[ProjectedRunPackagesTable.publishedAt] shouldBe Instant.parse("2024-03-01T00:00:00Z")
                row[ProjectedRunPackagesTable.curations] should
                    containExactly(ApiPackageCuration("provider", curation.data.mapToApi()))
            }
        }

        "apply the curations for runs without resolved packages" {
            val pkg = dbExtension.fixtures.generatePackage(
                lib1,
                declaredLicenses = setOf("MIT", "invalid-license"),
                processedDeclaredLicense = ProcessedDeclaredLicense(
                    spdxExpression = "MIT",
                    mappedLicenses = emptyMap(),
                    unmappedLicenses = setOf("invalid-license")
                )
            ).copy(publishedAt = Instant.parse("2024-01-01T00:00:00Z"))

            val ortRunId = createRun(packages = setOf(pkg))

            val highPriorityCuration = PackageCuration(
                lib1,
                PackageCurationData(
                    purl = "pkg:maven/com.example/high@1.0",
                    declaredLicenseMapping = mapOf("invalid-license" to "Apache-2.0")
                )
            )
            val lowPriorityCuration = PackageCuration(
                lib1,
                PackageCurationData(
                    purl = "pkg:maven/com.example/low@1.0",
                    publishedAt = Instant.parse("2024-04-01T00:00:00Z")
                )
            )

            storeCurations(ortRunId, "high" to listOf(highPriorityCuration), "low" to listOf(lowPriorityCuration))

            buildProjection(ortRunId)

            projectedRows(ortRunId).shouldBeSingleton { row ->
                row[ProjectedRunPackagesTable.purl] shouldBe "pkg:maven/com.example/high@1.0"
                row[ProjectedRunPackagesTable.processedDeclaredLicense] shouldBe "MIT AND Apache-2.0"
                row[ProjectedRunPackagesTable.unmappedDeclaredLicenses] should beEmpty()
                row[ProjectedRunPackagesTable.publishedAt] shouldBe Instant.parse("2024-04-01T00:00:00Z")
                row[ProjectedRunPackagesTable.curations] should containExactly(
                    ApiPackageCuration("high", highPriorityCuration.data.mapToApi()),
                    ApiPackageCuration("low", lowPriorityCuration.data.mapToApi())
                )
            }
        }

        "take packages without a resolved package as analyzed" {
            val pkg1 = dbExtension.fixtures.generatePackage(lib1)
            val pkg2 = dbExtension.fixtures.generatePackage(lib2)
            val curatedPkg1 = pkg1.copy(purl = "pkg:maven/com.example/curated1@1.0")

            val ortRunId = createRun(packages = setOf(pkg1, pkg2), curatedPackages = setOf(curatedPkg1))

            // As the run has resolved packages, the curations of the resolved configuration are not applied.
            storeCurations(ortRunId, "provider" to listOf(PackageCuration(lib2, PackageCurationData(purl = "pkg:x"))))

            buildProjection(ortRunId)

            projectedRows(ortRunId).map { it[ProjectedRunPackagesTable.purl] } should
                containExactly("pkg:maven/com.example/curated1@1.0", pkg2.purl)
        }

        "store the shortest dependency paths and whether packages are direct dependencies" {
            val pkg1 = dbExtension.fixtures.generatePackage(lib1)
            val pkg2 = dbExtension.fixtures.generatePackage(lib2)
            val pkg3 = dbExtension.fixtures.generatePackage(lib3)

            val directPath = ShortestDependencyPath(project, "compile", emptyList())
            val transitivePath = ShortestDependencyPath(project, "test", listOf(lib1))

            val ortRunId = createRun(
                packages = setOf(pkg1, pkg2, pkg3),
                projects = setOf(dbExtension.fixtures.getProject(project)),
                shortestDependencyPaths = mapOf(
                    lib1 to listOf(directPath),
                    lib2 to listOf(transitivePath, directPath.copy(scope = "runtime")),
                    lib3 to listOf(transitivePath)
                )
            )

            buildProjection(ortRunId)

            val rows = projectedRows(ortRunId)

            rows.map { it[ProjectedRunPackagesTable.isDirectDependency] } should containExactly(true, true, false)
            rows.map { it[ProjectedRunPackagesTable.shortestDependencyPaths] } should containExactly(
                listOf(directPath.mapToApi()),
                listOf(transitivePath.mapToApi(), directPath.copy(scope = "runtime").mapToApi()),
                listOf(transitivePath.mapToApi())
            )
        }

        "store whether packages are excluded" {
            val ortRunId = createRun(
                packages = setOf(lib1, lib2).mapTo(mutableSetOf()) { dbExtension.fixtures.generatePackage(it) },
                excludedPackageIds = setOf(lib2)
            )

            buildProjection(ortRunId)

            projectedRows(ortRunId).map { it[ProjectedRunPackagesTable.excluded] } should containExactly(false, true)
        }

        "store packages without optional values" {
            val ortRunId = createRun(packages = setOf(dbExtension.fixtures.generatePackage(lib1)))

            buildProjection(ortRunId)

            projectedRows(ortRunId).shouldBeSingleton { row ->
                row[ProjectedRunPackagesTable.processedDeclaredLicense] should beNull()
                row[ProjectedRunPackagesTable.publishedAt] should beNull()
                row[ProjectedRunPackagesTable.sourceCodeOrigins] should beNull()
                row[ProjectedRunPackagesTable.curations] should beEmpty()
                row[ProjectedRunPackagesTable.shortestDependencyPaths] should beEmpty()
                row[ProjectedRunPackagesTable.isDirectDependency] shouldBe false
            }
        }

        "replace the existing data of the run" {
            val ortRunId = createRun(
                packages = setOf(dbExtension.fixtures.generatePackage(lib1), dbExtension.fixtures.generatePackage(lib2))
            )
            val otherOrtRunId = createRun(packages = setOf(dbExtension.fixtures.generatePackage(lib3)))

            buildProjection(ortRunId)
            buildProjection(otherOrtRunId)
            buildProjection(ortRunId)

            projectedNames(ortRunId) should containExactly("lib1", "lib2")
            projectedNames(otherOrtRunId) should containExactly("lib3")
        }

        "build the projection in chunks of packages" {
            val packages = listOf(lib1, lib2, lib3).mapTo(mutableSetOf()) { dbExtension.fixtures.generatePackage(it) }
            val ortRunId = createRun(
                packages = packages,
                curatedPackages = packages.mapTo(mutableSetOf()) { it.copy(description = "curated") }
            )

            buildProjection(ortRunId, RunPackagesProjectionBuilder(chunkSize = 2))

            val rows = projectedRows(ortRunId)
            rows.map { it[ProjectedRunPackagesTable.identifierName] } should containExactly("lib1", "lib2", "lib3")
            rows.map { it[ProjectedRunPackagesTable.description] }.toSet() should containExactly("curated")
        }

        "store nothing for runs without an analyzer run" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id

            buildProjection(ortRunId)

            projectedRows(ortRunId) should beEmpty()
        }

        "store data that is deleted together with the registry entry" {
            val ortRunId = createRun(packages = setOf(dbExtension.fixtures.generatePackage(lib1)))
            buildProjection(ortRunId)

            dbExtension.fixtures.ortRunRepository.delete(ortRunId)

            projectedRows(ortRunId) should beEmpty()
        }
    }
})
