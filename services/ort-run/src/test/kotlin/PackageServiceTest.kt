/*
 * Copyright (C) 2024 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.WordSpec
import io.kotest.inspectors.forAll
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.collections.containsInOrder
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.containExactly as containExactlyEntries
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApi
import org.eclipse.apoapsis.ortserver.api.v1.model.AppliedLicenseChoice as ApiAppliedLicenseChoice
import org.eclipse.apoapsis.ortserver.api.v1.model.LicenseChoiceSource as ApiLicenseChoiceSource
import org.eclipse.apoapsis.ortserver.api.v1.model.Licenses
import org.eclipse.apoapsis.ortserver.api.v1.model.Package as ApiPackage
import org.eclipse.apoapsis.ortserver.api.v1.model.ResolvedLicenses as ApiResolvedLicenses
import org.eclipse.apoapsis.ortserver.components.projections.PreparedResult
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionBuilder
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionConfig
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionRegistry
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionService
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedPackageLicenses
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.AnalyzerJobConfiguration
import org.eclipse.apoapsis.ortserver.model.JobConfigurations
import org.eclipse.apoapsis.ortserver.model.OrtRun
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.AppliedPackageCurationRef
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.PackageCurationProviderConfig
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedPackageCurations
import org.eclipse.apoapsis.ortserver.model.runs.AppliedLicenseChoice
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.LicenseChoiceSource
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.PackageFilters
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.Project
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.model.runs.ShortestDependencyPath
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCurationData
import org.eclipse.apoapsis.ortserver.model.runs.repository.SpdxLicenseChoice
import org.eclipse.apoapsis.ortserver.model.util.ComparisonOperator
import org.eclipse.apoapsis.ortserver.model.util.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.shared.apimappings.mapToApi
import org.eclipse.apoapsis.ortserver.shared.apimappings.mapToModel
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.Database

import org.ossreviewtoolkit.model.AnalyzerResult as OrtAnalyzerResult
import org.ossreviewtoolkit.model.AnalyzerRun as OrtAnalyzerRun
import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.ResolvedConfiguration as OrtResolvedConfiguration

@Suppress("LargeClass")
class PackageServiceTest : WordSpec() {
    private val dbExtension = extension(DatabaseTestExtension())

    private lateinit var db: Database
    private lateinit var fixtures: Fixtures
    private lateinit var projectionService: ProjectionService
    private lateinit var service: PackageService

    init {
        tags(Integration)

        beforeEach {
            db = dbExtension.db
            fixtures = dbExtension.fixtures

            projectionService = createProjectionService(RunPackagesProjectionBuilder())
            service = PackageService(db, projectionService)
        }

        afterEach {
            projectionService.stop()
        }

        "getForOrtRunId" should {
            "return no packages as long as the analyzer has not stored its run" {
                val ortRun = fixtures.createOrtRun()
                fixtures.createAnalyzerJob(ortRun.id)

                service.getForOrtRunId(ortRun.id) shouldBe
                        PreparedResult.Available(ListQueryResult(emptyList(), ListQueryParameters.DEFAULT, 0))

                ProjectionRegistry(db).get(ortRun.runPackagesProjectionKey()) should beNull()
            }

            "prepare the packages before returning them" {
                val pkg = fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0"))
                val ortRun = createAnalyzerRunWithPackages(setOf(pkg))

                service.getForOrtRunId(ortRun.id) shouldBe PreparedResult.Preparing

                eventually(10.seconds) {
                    val result = service.getForOrtRunId(ortRun.id)

                    result.shouldBeInstanceOf<PreparedResult.Available<ListQueryResult<ApiPackage>>>()
                    result.data.data should containExactly(pkg.mapToApi())
                }
            }

            "return the error if preparing the packages failed" {
                val ortRun = createAnalyzerRunWithPackages(
                    setOf(fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0")))
                )

                val failingProjectionService = createProjectionService(
                    object : ProjectionBuilder {
                        override val type = RunPackagesProjectionBuilder.TYPE
                        override val schemaVersion = RunPackagesProjectionBuilder.SCHEMA_VERSION

                        override suspend fun build(ortRunId: Long) = error("Something went wrong.")
                    }
                )
                val failingService = PackageService(db, failingProjectionService)

                try {
                    failingService.getForOrtRunId(ortRun.id)

                    eventually(10.seconds) {
                        failingService.getForOrtRunId(ortRun.id) shouldBe
                                PreparedResult.Failed("Something went wrong.")
                    }
                } finally {
                    failingProjectionService.stop()
                }
            }
        }

        "getLicensesForOrtRunId" should {
            "return no licenses as long as the analyzer has not stored its run" {
                val ortRun = fixtures.createOrtRun()
                fixtures.createAnalyzerJob(ortRun.id)

                service.getLicensesForOrtRunId(ortRun.id) shouldBe
                        PreparedResult.Available(Licenses(emptyList(), emptyList()))

                ProjectionRegistry(db).get(ortRun.runPackagesProjectionKey()) should beNull()
            }

            "prepare the licenses before returning them" {
                val pkg = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), setOf("unknown"))
                )
                val ortRun = createAnalyzerRunWithPackages(setOf(pkg))

                service.getLicensesForOrtRunId(ortRun.id) shouldBe PreparedResult.Preparing

                eventually(10.seconds) {
                    service.getLicensesForOrtRunId(ortRun.id) shouldBe
                            PreparedResult.Available(Licenses(listOf("MIT"), listOf("unknown")))
                }
            }
        }

        "listForOrtRunId" should {
            "return the packages for the given ORT run id" {
                val pkg1 = fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0"))

                val pkg2 = fixtures.generatePackage(
                    identifier = Identifier("Maven", "com.example", "example2", "1.0"),
                    description = "Another example package",
                    homepageUrl = "https://example2.com",
                    binaryArtifact = RemoteArtifact(
                        "https://example.com/example2-1.0.jar",
                        "0123456789abcdef0123456789abcdef01234567",
                        "SHA-1"
                    ),
                    sourceArtifact = RemoteArtifact(
                        "https://example.com/example2-1.0-sources.jar",
                        "0123456789abcdef0123456789abcdef01234567",
                        "SHA-1"
                    )
                )

                val ortRunId = createAnalyzerRunWithPackages(setOf(pkg1, pkg2)).id

                listForOrtRunId(ortRunId).data should containExactlyInAnyOrder(pkg1.mapToApi(), pkg2.mapToApi())
            }

            "return non-empty maps and sets for authors, declared licenses, and mapped and unmapped licenses" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(
                            identifier = Identifier("Maven", "com.example", "example", "1.0"),
                            authors = setOf("Author One", "Author Two", "Author Three"),
                            declaredLicenses = setOf("License 1", "License 2", "License 3", "License 4"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "LicenseRef-license",
                                mappedLicenses = mapOf(
                                    "License 1" to "LicenseRef-mapped-1",
                                    "License 2" to "LicenseRef-mapped-2"
                                ),
                                unmappedLicenses = setOf("License 3", "License 4")
                            )
                        )
                    )
                ).id

                val results = listForOrtRunId(ortRunId).data

                results shouldHaveSize 1

                with(results.first()) {
                    authors shouldHaveSize 3
                    authors shouldBe setOf("Author One", "Author Two", "Author Three")
                    declaredLicenses shouldHaveSize 4
                    declaredLicenses shouldBe setOf("License 1", "License 2", "License 3", "License 4")

                    with(processedDeclaredLicense) {
                        spdxExpression shouldBe "LicenseRef-license"
                        mappedLicenses shouldBe mapOf(
                            "License 1" to "LicenseRef-mapped-1",
                            "License 2" to "LicenseRef-mapped-2"
                        )
                        unmappedLicenses shouldHaveSize 2
                        unmappedLicenses shouldBe setOf("License 3", "License 4")
                    }
                }
            }

            "limit and sort the result based on query options" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0")),
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example2", "1.0")),
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example3", "1.0"))
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("purl", OrderDirection.DESCENDING)), limit = 2)
                )

                results.data shouldHaveSize 2
                results.totalCount shouldBe 3

                results.data.first().identifier.name shouldBe "example3"
                results.data.last().identifier.name shouldBe "example2"
            }

            "allow sorting by identifier" {
                val identifier1 = Identifier("NPM", "", "which", "2.0.2")
                val identifier2 = Identifier("Maven", "com.fasterxml.jackson.core", "jackson-databind", "2.9.6")
                val identifier3 = Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0")
                val identifier4 = Identifier("Maven", "com.fasterxml.jackson.core", "jackson-annotations", "2.17.1")
                val identifier5 = Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.5")

                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(identifier1),
                        fixtures.generatePackage(identifier2),
                        fixtures.generatePackage(identifier3),
                        fixtures.generatePackage(identifier4),
                        fixtures.generatePackage(identifier5)
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("identifier", OrderDirection.DESCENDING)))
                )

                results.data shouldHaveSize 5
                results.totalCount shouldBe 5

                results.data.map { it.identifier.mapToModel() } should containsInOrder(
                    identifier1,
                    identifier5,
                    identifier3,
                    identifier2,
                    identifier4
                )
            }

            "allow sorting by processed declared license" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "MIT",
                                emptyMap(),
                                emptySet()
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example2", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "Apache-2.0",
                                emptyMap(),
                                emptySet()
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example3", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "EPL-1.0 OR LGPL-2.1-or-later",
                                emptyMap(),
                                emptySet()
                            )
                        )
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("processedDeclaredLicense", OrderDirection.ASCENDING)))
                )

                results.data shouldHaveSize 3
                results.totalCount shouldBe 3

                results.data[0].processedDeclaredLicense.spdxExpression shouldBe "Apache-2.0"
                results.data[1].processedDeclaredLicense.spdxExpression shouldBe "EPL-1.0 OR LGPL-2.1-or-later"
                results.data[2].processedDeclaredLicense.spdxExpression shouldBe "MIT"
            }

            "allow sorting by publication date in both directions with unknown dates last" {
                val curated = createPackageWithPublicationDate("curated", null)
                val overridden = createPackageWithPublicationDate("overridden", "2024-12-01T00:00:00Z")
                val highPriority = createPackageWithPublicationDate("highPriority", null)
                val lowPriority = createPackageWithPublicationDate("lowPriority", null)
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        createPackageWithPublicationDate("march", "2024-03-01T00:00:00Z"),
                        createPackageWithPublicationDate("unknown", null),
                        createPackageWithPublicationDate("january", "2024-01-01T00:00:00Z"),
                        createPackageWithPublicationDate("february", "2024-02-01T00:00:00Z"),
                        curated,
                        overridden,
                        highPriority,
                        lowPriority
                    )
                ).id

                // Packages are sorted by the date of the curation with the highest priority that has one.
                addPublicationDateCurations(
                    ortRunId,
                    "high" to mapOf(
                        curated.identifier to "2024-02-15T00:00:00Z",
                        overridden.identifier to "2023-12-01T00:00:00Z",
                        highPriority.identifier to "2024-01-15T00:00:00Z",
                        lowPriority.identifier to null
                    ),
                    "low" to mapOf(
                        highPriority.identifier to "2024-05-01T00:00:00Z",
                        lowPriority.identifier to "2024-03-15T00:00:00Z"
                    )
                )

                suspend fun sortedNames(direction: OrderDirection) = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("publishedAt", direction)))
                ).data.map { it.identifier.name }

                val namesByAscendingDate =
                    listOf("overridden", "january", "highPriority", "february", "curated", "march", "lowPriority")

                sortedNames(OrderDirection.ASCENDING) should containExactly(namesByAscendingDate + "unknown")
                sortedNames(OrderDirection.DESCENDING) should
                        containExactly(namesByAscendingDate.reversed() + "unknown")
            }

            "sort by curated publication dates only in the ORT run the curations were applied in" {
                val early = createPackageWithPublicationDate("early", "2024-01-01T00:00:00Z")
                val late = createPackageWithPublicationDate("late", "2024-02-01T00:00:00Z")
                val repositoryId = fixtures.createRepository().id
                val curatedRunId = createAnalyzerRunWithPackages(setOf(early, late), repositoryId).id
                val otherRunId = createAnalyzerRunWithPackages(setOf(early, late), repositoryId).id

                addPublicationDateCurations(
                    curatedRunId,
                    "provider" to mapOf(early.identifier to "2024-03-01T00:00:00Z")
                )

                suspend fun sortedNames(ortRunId: Long) = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("publishedAt", OrderDirection.ASCENDING)))
                ).data.map { it.identifier.name }

                sortedNames(curatedRunId) should containExactly("late", "early")
                sortedNames(otherRunId) should containExactly("early", "late")
            }

            "keep the precedence of sort fields following the publication date" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        createPackageWithPublicationDate("a", "2024-01-01T00:00:00Z"),
                        createPackageWithPublicationDate("b", "2024-01-01T00:00:00Z"),
                        createPackageWithPublicationDate("c", "2023-01-01T00:00:00Z")
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(
                        listOf(
                            OrderField("publishedAt", OrderDirection.DESCENDING),
                            OrderField("identifier", OrderDirection.DESCENDING)
                        )
                    )
                )

                results.data.map { it.identifier.name } should containExactly("b", "a", "c")
            }

            "page through equal publication dates in a stable order" {
                val names = (1..5).map { "package$it" }
                val ortRunId = createAnalyzerRunWithPackages(
                    names.mapIndexedTo(mutableSetOf()) { index, name ->
                        createPackageWithPublicationDate(name, "2024-01-01T00:00:00Z".takeIf { index < 4 })
                    }
                ).id

                suspend fun page(direction: OrderDirection, offset: Long) = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("publishedAt", direction)), limit = 2, offset = offset)
                ).data.map { it.identifier.name }

                // Equal dates are ordered by the package ID, which follows the insertion order, in both directions.
                OrderDirection.entries.forAll { direction ->
                    listOf(0L, 2L, 4L).flatMap { page(direction, it) } should containExactly(names)
                }
            }

            "return an empty list if no packages were found in an ORT run" {
                val ortRun = createAnalyzerRunWithPackages(emptySet())

                val results = listForOrtRunId(ortRun.id).data

                results should beEmpty()
            }

            "return the shortest dependency paths for packages" {
                val project1 = fixtures.getProject()
                val project2 = fixtures.getProject(Identifier("Gradle", "", "project2", "1.0"))

                val identifier1 = Identifier("Maven", "com.example", "example", "1.0")
                val identifier2 = Identifier("Maven", "com.example", "example2", "1.0")

                val ortRunId = createAnalyzerRunWithPackages(
                    projects = setOf(project1, project2),
                    packages = setOf(
                        fixtures.generatePackage(identifier1),
                        fixtures.generatePackage(identifier2)
                    ),
                    shortestPaths = mapOf(
                        identifier1 to listOf(
                            ShortestDependencyPath(
                                project1.identifier,
                                "compileClassPath",
                                emptyList()
                            ),
                            ShortestDependencyPath(
                                project2.identifier,
                                "compileClassPath",
                                emptyList()
                            )
                        ),
                        identifier2 to listOf(
                            ShortestDependencyPath(
                                project1.identifier,
                                "compileClassPath",
                                listOf(identifier1)
                            )
                        )
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("purl", OrderDirection.DESCENDING)))
                )

                results.data shouldHaveSize 2

                with(results.data.first()) {
                    identifier shouldBe identifier2.mapToApi()
                    shortestDependencyPaths shouldBe listOf(
                        ShortestDependencyPath(
                            project1.identifier,
                            "compileClassPath",
                            listOf(identifier1)
                        )
                    ).map { it.mapToApi() }
                }

                with(results.data.last()) {
                    identifier shouldBe identifier1.mapToApi()
                    shortestDependencyPaths shouldBe listOf(
                        ShortestDependencyPath(
                            project1.identifier,
                            "compileClassPath",
                            emptyList()
                        ),
                        ShortestDependencyPath(
                            project2.identifier,
                            "compileClassPath",
                            emptyList()
                        )
                    ).map { it.mapToApi() }
                }
            }

            "allow filtering by identifier" {
                val idMavenEx = Identifier("Maven", "com.example", "example", "1.0")
                val idMavenEx2 = Identifier("Maven", "com.example", "example2", "1.0")
                val idNpmEx2 = Identifier("NPM", "com.example", "example2", "1.0")

                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(idMavenEx),
                        fixtures.generatePackage(idMavenEx2),
                        fixtures.generatePackage(idNpmEx2)
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("identifier", OrderDirection.DESCENDING))),
                    PackageFilters(
                        identifier = FilterOperatorAndValue(
                            ComparisonOperator.ILIKE,
                            "com.example:example2"
                        )
                    )
                )

                results.data shouldHaveSize 2
                results.totalCount shouldBe 2

                results.data.first().identifier shouldBe idNpmEx2.mapToApi()
                results.data.last().identifier shouldBe idMavenEx2.mapToApi()
            }

            "have a match when filtering by an identifier that doesn't have a namespace" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(Identifier("NPM", "", "example", "1.0")),
                        fixtures.generatePackage(Identifier("NPM", "com.example", "example", "1.0"))
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(
                        identifier = FilterOperatorAndValue(
                            ComparisonOperator.ILIKE,
                            "NPM::example:1.0"
                        )
                    )
                )

                results.data.shouldBeSingleton {
                    it.identifier shouldBe Identifier("NPM", "", "example", "1.0").mapToApi()
                }
            }

            "only match the full identifier when filtering by an exact identifier" {
                val target = Identifier("Maven", "com.example", "core", "1.0")
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(target),
                        fixtures.generatePackage(target.copy(version = "1.0.1")),
                        fixtures.generatePackage(target.copy(version = "1.0-SNAPSHOT"))
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(
                        identifier = FilterOperatorAndValue(
                            ComparisonOperator.EQUALS,
                            "Maven:com.example:core:1.0"
                        )
                    )
                )

                results.data.shouldBeSingleton { it.identifier shouldBe target.mapToApi() }
                results.totalCount shouldBe 1
            }

            "use case insensitive filtering for purl and identifier filtering" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0")),
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example2", "1.0")),
                        fixtures.generatePackage(Identifier("NPM", "com.example", "example2", "1.0"))
                    )
                ).id

                val results1 = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(
                        identifier = FilterOperatorAndValue(
                            ComparisonOperator.ILIKE,
                            "maven:com.example:Example2"
                        )
                    )
                )

                val results2 = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(
                        purl = FilterOperatorAndValue(
                            ComparisonOperator.ILIKE,
                            "pkg:maven/com.example/Example2"
                        )
                    )
                )

                results1.totalCount shouldBe 1
                results1.data.shouldBeSingleton {
                    it.identifier shouldBe Identifier("Maven", "com.example", "example2", "1.0").mapToApi()
                }

                results2 shouldBe results1
            }

            "allow filtering by purl" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0")),
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example2", "1.0")),
                        fixtures.generatePackage(Identifier("NPM", "com.example", "example2", "1.0"))
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("identifier", OrderDirection.DESCENDING))),
                    PackageFilters(
                        purl = FilterOperatorAndValue(
                            ComparisonOperator.ILIKE,
                            "pkg:NPM"
                        )
                    )
                )

                results.totalCount shouldBe 1
                results.data.shouldBeSingleton {
                    it.purl shouldBe "pkg:NPM/com.example/example2@1.0"
                }
            }

            "allow filtering by declared license" {
                val licenseUrl = "https://www.nuget.org/packages/CommandLineParser/2.9.1/license"
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "Apache-2.0 OR LGPL-2.1-or-later",
                                emptyMap(),
                                setOf(licenseUrl)
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example2", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "Apache-2.0",
                                emptyMap(),
                                emptySet()
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("NPM", "com.example", "example2", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "MIT",
                                emptyMap(),
                                emptySet()
                            )
                        )
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("processedDeclaredLicense", OrderDirection.ASCENDING))),
                    PackageFilters(
                        declaredLicense = FilterOperatorAndValue(
                            ComparisonOperator.IN,
                            setOf("MIT", licenseUrl)
                        )
                    )
                )

                results.data shouldHaveSize 2
                results.totalCount shouldBe 2

                with(results.data.first()) {
                    identifier shouldBe Identifier("Maven", "com.example", "example", "1.0").mapToApi()
                    processedDeclaredLicense.spdxExpression shouldBe "Apache-2.0 OR LGPL-2.1-or-later"
                }

                with(results.data.last()) {
                    identifier shouldBe Identifier("NPM", "com.example", "example2", "1.0").mapToApi()
                    processedDeclaredLicense.spdxExpression shouldBe "MIT"
                }
            }

            "allow excluding by declared license" {
                val licenseUrl = "https://www.nuget.org/packages/CommandLineParser/2.9.1/license"
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "processed", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "Apache-2.0",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = emptySet()
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "unmapped", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "MIT",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = setOf(licenseUrl)
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "other", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "BSD-2-Clause",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = emptySet()
                            )
                        )
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    PackageFilters(
                        declaredLicense = FilterOperatorAndValue(
                            ComparisonOperator.NOT_IN,
                            setOf("Apache-2.0", licenseUrl)
                        )
                    )
                )

                results.data.shouldBeSingleton {
                    it.identifier.name shouldBe "other"
                }
                results.totalCount shouldBe 1
            }

            "match curated declared licenses in declaredLicense IN filter" {
                val pkgMit = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "mit", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                )
                val pkgMapped = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "mapped", "1.0"),
                    declaredLicenses = setOf("custom-foo"),
                    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), setOf("custom-foo"))
                )

                val ortRunId = createAnalyzerRunWithPackages(setOf(pkgMit, pkgMapped)).id

                addLicenseMappingCuration(ortRunId, pkgMapped.identifier, mapOf("custom-foo" to "Apache-2.0"))

                val results = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(
                        declaredLicense = FilterOperatorAndValue(
                            ComparisonOperator.IN,
                            setOf("Apache-2.0")
                        )
                    )
                )

                results.data.map { it.identifier.name }.shouldContainExactly("mapped")
                results.totalCount shouldBe 1
            }

            "keep packages whose curations resolve a declaredLicense NOT_IN value" {
                val pkgMapped = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "mapped", "1.0"),
                    declaredLicenses = setOf("custom-foo"),
                    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), setOf("custom-foo"))
                )
                val pkgOther = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "other", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                )

                val ortRunId = createAnalyzerRunWithPackages(setOf(pkgMapped, pkgOther)).id

                addLicenseMappingCuration(ortRunId, pkgMapped.identifier, mapOf("custom-foo" to "Apache-2.0"))

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    PackageFilters(
                        declaredLicense = FilterOperatorAndValue(
                            ComparisonOperator.NOT_IN,
                            setOf("custom-foo")
                        )
                    )
                )

                results.data.map { it.identifier.name }.shouldContainExactly("mapped", "other")
                results.totalCount shouldBe 2
            }

            "allow filtering by direct dependencies" {
                val project = fixtures.getProject()
                val directIdentifier = Identifier("Maven", "com.example", "direct", "1.0")
                val transitiveIdentifier = Identifier("Maven", "com.example", "transitive", "1.0")

                val ortRunId = createAnalyzerRunWithPackages(
                    projects = setOf(project),
                    packages = setOf(
                        fixtures.generatePackage(directIdentifier),
                        fixtures.generatePackage(transitiveIdentifier)
                    ),
                    shortestPaths = mapOf(
                        directIdentifier to listOf(
                            ShortestDependencyPath(project.identifier, "compileClasspath", emptyList())
                        ),
                        transitiveIdentifier to listOf(
                            ShortestDependencyPath(project.identifier, "compileClasspath", listOf(directIdentifier))
                        )
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(isDirectDependency = true)
                )

                results.totalCount shouldBe 1
                results.data.shouldBeSingleton {
                    it.identifier shouldBe directIdentifier.mapToApi()
                }
            }

            "allow filtering by transitive dependencies" {
                val project = fixtures.getProject()
                val directIdentifier = Identifier("Maven", "com.example", "direct", "1.0")
                val transitiveIdentifier = Identifier("Maven", "com.example", "transitive", "1.0")

                val ortRunId = createAnalyzerRunWithPackages(
                    projects = setOf(project),
                    packages = setOf(
                        fixtures.generatePackage(directIdentifier),
                        fixtures.generatePackage(transitiveIdentifier)
                    ),
                    shortestPaths = mapOf(
                        directIdentifier to listOf(
                            ShortestDependencyPath(project.identifier, "compileClasspath", emptyList())
                        ),
                        transitiveIdentifier to listOf(
                            ShortestDependencyPath(project.identifier, "compileClasspath", listOf(directIdentifier))
                        )
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(isDirectDependency = false)
                )

                results.totalCount shouldBe 1
                results.data.shouldBeSingleton {
                    it.identifier shouldBe transitiveIdentifier.mapToApi()
                }
            }

            "return the licenses that ORT resolved for the packages" {
                val resolved = fixtures.generatePackage(Identifier("Maven", "com.example", "resolved", "1.0"))
                val unresolved = fixtures.generatePackage(Identifier("Maven", "com.example", "unresolved", "1.0"))
                val analyzed = fixtures.generatePackage(Identifier("Maven", "com.example", "analyzed", "1.0"))

                // Only packages with a curated package have a resolved package.
                val ortRunId = createAnalyzerRunWithPackages(
                    packages = setOf(resolved, unresolved, analyzed),
                    curatedPackages = setOf(resolved, unresolved)
                ).id

                db.transaction {
                    storeResolvedPackageLicenses(
                        ortRunId,
                        listOf(
                            ResolvedLicenses(
                                identifier = resolved.identifier,
                                concludedLicense = "MIT OR Apache-2.0",
                                declaredLicense = "MIT",
                                detectedLicense = "Apache-2.0 AND MIT",
                                effectiveLicense = "MIT",
                                appliedLicenseChoices = listOf(
                                    AppliedLicenseChoice(
                                        SpdxLicenseChoice("MIT OR Apache-2.0", "MIT", "A comment."),
                                        LicenseChoiceSource.PACKAGE
                                    ),
                                    AppliedLicenseChoice(SpdxLicenseChoice(null, "MIT"), LicenseChoiceSource.REPOSITORY)
                                )
                            )
                        )
                    )
                }

                val licenses = listForOrtRunId(ortRunId).data.associate { it.identifier.name to it.resolvedLicenses }

                licenses["resolved"] shouldBe ApiResolvedLicenses(
                    concludedLicense = "MIT OR Apache-2.0",
                    declaredLicense = "MIT",
                    detectedLicense = "Apache-2.0 AND MIT",
                    effectiveLicense = "MIT",
                    appliedLicenseChoices = listOf(
                        ApiAppliedLicenseChoice(
                            given = "MIT OR Apache-2.0",
                            choice = "MIT",
                            comment = "A comment.",
                            source = ApiLicenseChoiceSource.PACKAGE
                        ),
                        ApiAppliedLicenseChoice(null, "MIT", "", ApiLicenseChoiceSource.REPOSITORY)
                    )
                )
                licenses["unresolved"] should beNull()
                licenses["analyzed"] should beNull()
            }

            "sort packages by their effective license with packages without one last" {
                val packages = listOf("apache", "mit", "none", "unresolved").map {
                    fixtures.generatePackage(Identifier("Maven", "com.example", it, "1.0"))
                }
                val ortRunId = createAnalyzerRunWithPackages(
                    packages = packages.toSet(),
                    curatedPackages = packages.toSet()
                ).id

                fun licenses(name: String, effectiveLicense: String?) = ResolvedLicenses(
                    identifier = Identifier("Maven", "com.example", name, "1.0"),
                    concludedLicense = null,
                    declaredLicense = effectiveLicense,
                    detectedLicense = null,
                    effectiveLicense = effectiveLicense,
                    appliedLicenseChoices = emptyList()
                )

                db.transaction {
                    storeResolvedPackageLicenses(
                        ortRunId,
                        listOf(licenses("apache", "Apache-2.0"), licenses("mit", "MIT"), licenses("none", null))
                    )
                }

                suspend fun sortedNames(direction: OrderDirection) = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("effectiveLicense", direction)))
                ).data.map { it.identifier.name }

                sortedNames(OrderDirection.ASCENDING).take(2) should containExactly("apache", "mit")
                sortedNames(OrderDirection.DESCENDING).take(2) should containExactly("mit", "apache")
                sortedNames(OrderDirection.DESCENDING).drop(2) should containExactlyInAnyOrder("none", "unresolved")
            }

            "return whether packages are excluded" {
                val includedIdentifier = Identifier("Maven", "com.example", "included", "1.0")
                val excludedIdentifier = Identifier("Maven", "com.example", "excluded", "1.0")

                val ortRunId = createAnalyzerRunWithPackages(
                    packages = setOf(
                        fixtures.generatePackage(includedIdentifier),
                        fixtures.generatePackage(excludedIdentifier)
                    ),
                    excludedPackageIds = setOf(excludedIdentifier)
                ).id

                val results = listForOrtRunId(ortRunId)

                results.data.associate { it.identifier.name to it.excluded } should
                    containExactlyEntries("included" to false, "excluded" to true)
            }

            "filter packages by their excluded status" {
                val includedIdentifier = Identifier("Maven", "com.example", "included", "1.0")
                val excludedIdentifier = Identifier("Maven", "com.example", "excluded", "1.0")

                val ortRunId = createAnalyzerRunWithPackages(
                    packages = setOf(
                        fixtures.generatePackage(includedIdentifier),
                        fixtures.generatePackage(excludedIdentifier)
                    ),
                    excludedPackageIds = setOf(excludedIdentifier)
                ).id

                suspend fun names(excluded: Boolean?) =
                    listForOrtRunId(ortRunId, filters = PackageFilters(excluded = excluded))
                        .data.map { it.identifier.name }

                names(excluded = true) should containExactly("excluded")
                names(excluded = false) should containExactly("included")
                names(excluded = null) should containExactlyInAnyOrder("included", "excluded")
            }

            "not change results when isDirectDependency is null" {
                val project = fixtures.getProject()
                val directIdentifier = Identifier("Maven", "com.example", "direct", "1.0")
                val transitiveIdentifier = Identifier("Maven", "com.example", "transitive", "1.0")

                val ortRunId = createAnalyzerRunWithPackages(
                    projects = setOf(project),
                    packages = setOf(
                        fixtures.generatePackage(directIdentifier),
                        fixtures.generatePackage(transitiveIdentifier)
                    ),
                    shortestPaths = mapOf(
                        directIdentifier to listOf(
                            ShortestDependencyPath(project.identifier, "compileClasspath", emptyList())
                        ),
                        transitiveIdentifier to listOf(
                            ShortestDependencyPath(project.identifier, "compileClasspath", listOf(directIdentifier))
                        )
                    )
                ).id

                val results = listForOrtRunId(
                    ortRunId,
                    ListQueryParameters(listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    PackageFilters(isDirectDependency = null)
                )

                results.totalCount shouldBe 2
                results.data.map { it.identifier.mapToModel() } should containsInOrder(
                    directIdentifier,
                    transitiveIdentifier
                )
            }

            "apply curations lowest priority first and include them highest priority first" {
                val ownPublishedAt = Instant.parse("2024-01-01T00:00:00Z")

                val pkg1 = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example1", "1.0")
                ).copy(publishedAt = ownPublishedAt)

                val pkg2 = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example2", "1.0"),
                    declaredLicenses = setOf("LicenseRef-declared1", "invalid-license")
                ).copy(publishedAt = ownPublishedAt)

                val ortRunId = createAnalyzerRunWithPackages(setOf(pkg1, pkg2)).id

                val curation1 = PackageCuration(
                    id = pkg1.identifier,
                    data = PackageCurationData(
                        comment = "comment1",
                        homepageUrl = "https://high.example.org",
                        authors = setOf("author1", "author2"),
                        concludedLicense = "LicenseRef-concluded1",
                        publishedAt = Instant.parse("2024-03-01T00:00:00Z")
                    )
                )

                val curation2 = PackageCuration(
                    id = pkg2.identifier,
                    data = PackageCurationData(
                        comment = "comment2",
                        declaredLicenseMapping = mapOf("invalid-license" to "LicenseRef-mapped"),
                        concludedLicense = "LicenseRef-concluded2"
                    )
                )

                val lowPriorityCuration = PackageCuration(
                    pkg1.identifier,
                    PackageCurationData(
                        homepageUrl = "https://low.example.org",
                        publishedAt = Instant.parse("2024-04-01T00:00:00Z")
                    )
                )

                // The analyzer stores the providers in priority order, highest first.
                val resolvedPackageCurations = listOf(
                    ResolvedPackageCurations(PackageCurationProviderConfig("test"), listOf(curation1, curation2)),
                    ResolvedPackageCurations(PackageCurationProviderConfig("low"), listOf(lowPriorityCuration))
                )

                fixtures.resolvedConfigurationRepository.addPackageCurations(ortRunId, resolvedPackageCurations)

                fixtures.resolvedConfigurationRepository.addPackageCurationAssociations(
                    ortRunId,
                    mapOf(
                        pkg1.identifier to listOf(
                            AppliedPackageCurationRef(providerName = "low", curationRank = 0),
                            AppliedPackageCurationRef(providerName = "test", curationRank = 0)
                        ),
                        pkg2.identifier to listOf(
                            AppliedPackageCurationRef(providerName = "test", curationRank = 1)
                        )
                    )
                )

                val ortResult = OrtResult.EMPTY.copy(
                    analyzer = OrtAnalyzerRun.EMPTY.copy(
                        result = OrtAnalyzerResult.EMPTY.copy(packages = setOf(pkg1.mapToOrt()))
                    ),
                    resolvedConfiguration = OrtResolvedConfiguration(
                        packageCurations = resolvedPackageCurations.map { it.mapToOrt() }
                    )
                )

                val ortHomepageUrl = ortResult.getPackages().single().metadata.homepageUrl
                ortHomepageUrl shouldBe "https://high.example.org"

                val ortPublishedAt = ortResult.getPackages().single().metadata.publishedAt?.toKotlinInstant()
                ortPublishedAt shouldBe curation1.data.publishedAt

                val packages = listForOrtRunId(ortRunId)
                packages.data shouldHaveSize 2

                with(packages.data.single { it.identifier == pkg1.identifier.mapToApi() }) {
                    authors should containExactly(curation1.data.authors.orEmpty())
                    homepageUrl shouldBe ortHomepageUrl
                    publishedAt shouldBe ortPublishedAt
                    curations.map { it.providerName to it.data } should containExactly(
                        "test" to curation1.data.mapToApi(),
                        "low" to lowPriorityCuration.data.mapToApi()
                    )
                }

                with(packages.data.single { it.identifier == pkg2.identifier.mapToApi() }) {
                    processedDeclaredLicense.spdxExpression shouldBe "LicenseRef-declared1 AND LicenseRef-mapped"
                    processedDeclaredLicense.mappedLicenses should
                            containExactlyEntries("invalid-license" to "LicenseRef-mapped")
                    // A curation without a publication date keeps the date of the package.
                    publishedAt shouldBe ownPublishedAt
                    curations.shouldBeSingleton {
                        it.providerName shouldBe "test"
                        it.data shouldBe curation2.data.mapToApi()
                    }
                }
            }

            "filter by the curated purl in runs with resolved packages" {
                val pkg1 = fixtures.generatePackage(Identifier("Maven", "com.example", "example1", "1.0"))
                val pkg2 = fixtures.generatePackage(Identifier("Maven", "com.example", "example2", "1.0"))

                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(pkg1, pkg2),
                    curatedPackages = setOf(pkg1.copy(purl = "pkg:maven/org.curated/renamed@1.0"), pkg2)
                ).id

                val curatedMatches = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(purl = FilterOperatorAndValue(ComparisonOperator.ILIKE, "org.curated"))
                )
                val analyzedMatches = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(purl = FilterOperatorAndValue(ComparisonOperator.ILIKE, "example1"))
                )

                curatedMatches.data.map { it.identifier.name } should containExactly("example1")
                curatedMatches.totalCount shouldBe 1
                analyzedMatches.data should beEmpty()
                analyzedMatches.totalCount shouldBe 0
            }

            "filter by the curated declared licenses in runs with resolved packages" {
                val pkg1 = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example1", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                )
                val pkg2 = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example2", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), setOf("unknown"))
                )
                val pkg3 = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example3", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                )

                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(pkg1, pkg2, pkg3),
                    curatedPackages = setOf(
                        pkg1.copy(
                            processedDeclaredLicense = ProcessedDeclaredLicense("Apache-2.0", emptyMap(), emptySet())
                        ),
                        pkg2.copy(processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())),
                        pkg3
                    )
                ).id

                val included = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(
                        declaredLicense = FilterOperatorAndValue(ComparisonOperator.IN, setOf("MIT", "unknown"))
                    )
                )
                val excluded = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(
                        declaredLicense = FilterOperatorAndValue(ComparisonOperator.NOT_IN, setOf("MIT"))
                    )
                )

                included.data.map { it.identifier.name } should containExactly("example2", "example3")
                included.totalCount shouldBe 2
                excluded.data.map { it.identifier.name } should containExactly("example1")
                excluded.totalCount shouldBe 1
            }

            "keep packages without a declared license when excluding declared licenses" {
                val pkg1 = fixtures.generatePackage(Identifier("Maven", "com.example", "example1", "1.0"))
                val pkg2 = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example2", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                )

                val ortRunId = createAnalyzerRunWithPackages(setOf(pkg1, pkg2), curatedPackages = setOf(pkg1, pkg2)).id

                val results = listForOrtRunId(
                    ortRunId,
                    filters = PackageFilters(
                        declaredLicense = FilterOperatorAndValue(ComparisonOperator.NOT_IN, setOf("MIT"))
                    )
                )

                results.data.map { it.identifier.name } should containExactly("example1")
            }

            "sort by the curated values in runs with resolved packages" {
                val pkgA = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "a", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("Apache-2.0", emptyMap(), emptySet())
                ).copy(publishedAt = Instant.parse("2024-01-01T00:00:00Z"))
                val pkgB = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "b", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                ).copy(publishedAt = Instant.parse("2024-02-01T00:00:00Z"))

                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(pkgA, pkgB),
                    curatedPackages = setOf(
                        pkgA.copy(
                            purl = "pkg:maven/com.example/z@1.0",
                            processedDeclaredLicense = ProcessedDeclaredLicense("Zlib", emptyMap(), emptySet()),
                            publishedAt = Instant.parse("2024-03-01T00:00:00Z")
                        ),
                        pkgB
                    )
                ).id

                suspend fun namesSortedBy(field: String) =
                    listForOrtRunId(
                        ortRunId,
                        ListQueryParameters(sortFields = listOf(OrderField(field, OrderDirection.ASCENDING)))
                    ).data.map { it.identifier.name }

                namesSortedBy("purl") should containExactly("b", "a")
                namesSortedBy("processedDeclaredLicense") should containExactly("b", "a")
                namesSortedBy("publishedAt") should containExactly("b", "a")
            }
        }

        "countForOrtRunId" should {
            "return count for packages found in an ORT run" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0")),
                        fixtures.generatePackage(Identifier("NPM", "com.example", "example2", "1.0"))
                    )
                ).id

                service.countForOrtRunIds(ortRunId) shouldBe 2
            }

            "return count for packages found in ORT runs" {
                val repositoryId = fixtures.createRepository().id

                val pkg1 = fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0"))
                val pkg2 = fixtures.generatePackage(Identifier("NPM", "com.example", "example2", "1.0"))
                val pkg3 = fixtures.generatePackage(Identifier("Maven", "com.example", "example3", "1.0"))

                val ortRun1Id = createAnalyzerRunWithPackages(setOf(pkg1, pkg2), repositoryId).id
                val ortRun2Id = createAnalyzerRunWithPackages(setOf(pkg1, pkg3), repositoryId).id

                service.countForOrtRunIds(ortRun1Id, ortRun2Id) shouldBe 3
            }
        }

        "countEcosystemsForOrtRunIds" should {
            "list package types and counts for packages found in an ORT run" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0")),
                        fixtures.generatePackage(Identifier("NPM", "com.example", "example2", "1.0")),
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example3", "1.0"))
                    )
                ).id

                val ecosystems = service.countEcosystemsForOrtRunIds(ortRunId)

                ecosystems shouldHaveSize 2
                ecosystems.first().name shouldBe "Maven"
                ecosystems.first().count shouldBe 2
                ecosystems.last().name shouldBe "NPM"
                ecosystems.last().count shouldBe 1
            }

            "list package types and counts for packages found in ORT runs" {
                val repositoryId = fixtures.createRepository().id

                val ortRun1Id = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example", "1.0")),
                        fixtures.generatePackage(Identifier("NPM", "com.example", "example2", "1.0")),
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example3", "1.0"))
                    ),
                    repositoryId
                ).id

                val ortRun2Id = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example4", "1.0")),
                        fixtures.generatePackage(Identifier("NPM", "com.example", "example2", "1.0")),
                        fixtures.generatePackage(Identifier("Maven", "com.example", "example3", "1.0"))
                    ),
                    repositoryId
                ).id

                service.countForOrtRunIds(ortRun1Id, ortRun2Id) shouldBe 4

                val ecosystems = service.countEcosystemsForOrtRunIds(ortRun1Id, ortRun2Id)
                ecosystems shouldHaveSize 2
                ecosystems.first().name shouldBe "Maven"
                ecosystems.first().count shouldBe 3
                ecosystems.last().name shouldBe "NPM"
                ecosystems.last().count shouldBe 1
            }
        }

        "getProcessedDeclaredLicenses" should {
            "return the distinct processed declared SPDX licenses found in packages in the ORT run" {
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "Apache-2.0 OR LGPL-2.1-or-later",
                                emptyMap(),
                                emptySet()
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example2", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "Apache-2.0",
                                emptyMap(),
                                emptySet()
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("NPM", "com.example", "example3", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "MIT",
                                emptyMap(),
                                setOf("unknown-license")
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("NPM", "com.example", "example4", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "MIT",
                                emptyMap(),
                                emptySet()
                            )
                        )
                    )
                ).id

                val licenses = getProcessedDeclaredLicenses(ortRunId)

                licenses shouldBe listOf("Apache-2.0", "Apache-2.0 OR LGPL-2.1-or-later", "MIT")
            }

            "return the curated SPDX expressions of runs with resolved packages" {
                val pkg = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                )

                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(pkg),
                    curatedPackages = setOf(
                        pkg.copy(
                            processedDeclaredLicense = ProcessedDeclaredLicense("Apache-2.0", emptyMap(), emptySet())
                        )
                    )
                ).id

                getProcessedDeclaredLicenses(ortRunId) should containExactly("Apache-2.0")
            }

            "include curated SPDX expressions from declared license mappings" {
                val pkgMit = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "mit", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                )
                val pkgMapped = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "mapped", "1.0"),
                    declaredLicenses = setOf("custom-foo"),
                    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), setOf("custom-foo"))
                )

                val ortRunId = createAnalyzerRunWithPackages(setOf(pkgMit, pkgMapped)).id

                addLicenseMappingCuration(ortRunId, pkgMapped.identifier, mapOf("custom-foo" to "Apache-2.0"))

                getProcessedDeclaredLicenses(ortRunId).shouldContainExactly("Apache-2.0", "MIT")
            }
        }

        "getUnmappedDeclaredLicenses" should {
            "return the distinct unmapped declared licenses found in packages in the ORT run" {
                val licenseUrl = "https://www.nuget.org/packages/CommandLineParser/2.9.1/license"
                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "Apache-2.0",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = setOf(licenseUrl, "custom-license")
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example2", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "MIT",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = setOf(licenseUrl, "unknown-license")
                            )
                        ),
                        fixtures.generatePackage(
                            Identifier("NPM", "com.example", "example3", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "BSD-2-Clause",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = emptySet()
                            )
                        )
                    )
                ).id

                val licenses = getUnmappedDeclaredLicenses(ortRunId)

                licenses shouldBe listOf("custom-license", licenseUrl, "unknown-license")
            }

            "return the curated unmapped declared licenses of runs with resolved packages" {
                val pkg1 = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example1", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), setOf("custom-foo"))
                )
                val pkg2 = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "example2", "1.0"),
                    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), setOf("Other", "another"))
                )

                val ortRunId = createAnalyzerRunWithPackages(
                    setOf(pkg1, pkg2),
                    curatedPackages = setOf(
                        pkg1.copy(
                            processedDeclaredLicense = ProcessedDeclaredLicense("Apache-2.0", emptyMap(), emptySet())
                        ),
                        pkg2
                    )
                ).id

                getUnmappedDeclaredLicenses(ortRunId) should containExactly("another", "Other")
            }

            "exclude unmapped declared licenses that curations resolve" {
                val pkgMapped = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "mapped", "1.0"),
                    declaredLicenses = setOf("custom-foo"),
                    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), setOf("custom-foo"))
                )
                val pkgOther = fixtures.generatePackage(
                    Identifier("Maven", "com.example", "other", "1.0"),
                    declaredLicenses = setOf("other-unmapped"),
                    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), setOf("other-unmapped"))
                )

                val ortRunId = createAnalyzerRunWithPackages(setOf(pkgMapped, pkgOther)).id

                addLicenseMappingCuration(ortRunId, pkgMapped.identifier, mapOf("custom-foo" to "Apache-2.0"))

                getUnmappedDeclaredLicenses(ortRunId).shouldContainExactly("other-unmapped")
            }
        }
    }

    private fun createProjectionService(builder: ProjectionBuilder) =
        // Do not wait for builds, so that the tests can observe the state while a projection is being prepared.
        ProjectionService(
            db,
            ProjectionRegistry(db),
            listOf(builder),
            ProjectionConfig(asyncRequestWait = Duration.ZERO, syncRequestWait = Duration.ZERO)
        )

    private fun OrtRun.runPackagesProjectionKey() = ProjectionKey(id, RunPackagesProjectionBuilder.TYPE)

    /** Build the projection of the packages of the ORT run with the given [ortRunId]. */
    private suspend fun buildProjection(ortRunId: Long) {
        ProjectionRegistry(db).requestBuild(
            ProjectionKey(ortRunId, RunPackagesProjectionBuilder.TYPE),
            RunPackagesProjectionBuilder.SCHEMA_VERSION
        )

        db.transaction { RunPackagesProjectionBuilder().build(ortRunId) }
    }

    /** List the packages of the ORT run with the given [ortRunId] after building its projection. */
    private suspend fun listForOrtRunId(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: PackageFilters = PackageFilters()
    ): ListQueryResult<ApiPackage> {
        buildProjection(ortRunId)
        return service.listForOrtRunId(ortRunId, parameters, filters)
    }

    /** Get the processed declared licenses of the ORT run with the given [ortRunId] after building its projection. */
    private suspend fun getProcessedDeclaredLicenses(ortRunId: Long): List<String> {
        buildProjection(ortRunId)
        return db.transaction { queryProjectedProcessedDeclaredLicenses(ortRunId) }
    }

    /** Get the unmapped declared licenses of the ORT run with the given [ortRunId] after building its projection. */
    private suspend fun getUnmappedDeclaredLicenses(ortRunId: Long): List<String> {
        buildProjection(ortRunId)
        return db.transaction { queryProjectedUnmappedDeclaredLicenses(ortRunId) }
    }

    private suspend fun addLicenseMappingCuration(
        ortRunId: Long,
        identifier: Identifier,
        mapping: Map<String, String>
    ) {
        val curation = PackageCuration(
            id = identifier,
            data = PackageCurationData(declaredLicenseMapping = mapping)
        )
        val resolvedPackageCurations = ResolvedPackageCurations(
            provider = PackageCurationProviderConfig("test"),
            curations = listOf(curation)
        )
        fixtures.resolvedConfigurationRepository.addPackageCurations(ortRunId, listOf(resolvedPackageCurations))
        fixtures.resolvedConfigurationRepository.addPackageCurationAssociations(
            ortRunId,
            mapOf(identifier to listOf(AppliedPackageCurationRef(providerName = "test", curationRank = 0)))
        )
    }

    /**
     * Add curations of the publication dates of packages to the ORT run with the given [ortRunId] and mark them as
     * applied. Each of the [providers] maps package identifiers to the curated date; a `null` date creates a curation
     * that does not change the date. The providers are given in the order of their priority, highest first.
     */
    private suspend fun addPublicationDateCurations(
        ortRunId: Long,
        vararg providers: Pair<String, Map<Identifier, String?>>
    ) {
        val associations = mutableMapOf<Identifier, MutableList<AppliedPackageCurationRef>>()

        val resolvedPackageCurations = providers.map { (providerName, publicationDates) ->
            val curations = publicationDates.entries.mapIndexed { rank, (identifier, publishedAt) ->
                associations.getOrPut(identifier) { mutableListOf() } += AppliedPackageCurationRef(providerName, rank)

                PackageCuration(
                    identifier,
                    PackageCurationData(comment = "curation", publishedAt = publishedAt?.let(Instant::parse))
                )
            }

            ResolvedPackageCurations(PackageCurationProviderConfig(providerName), curations)
        }

        fixtures.resolvedConfigurationRepository.addPackageCurations(ortRunId, resolvedPackageCurations)
        fixtures.resolvedConfigurationRepository.addPackageCurationAssociations(ortRunId, associations)
    }

    private fun createPackageWithPublicationDate(name: String, publishedAt: String?) =
        fixtures.generatePackage(Identifier("Maven", "com.example", name, "1.0"))
            .copy(publishedAt = publishedAt?.let(Instant::parse))

    private suspend fun createAnalyzerRunWithPackages(
        packages: Set<Package>,
        repositoryId: Long = fixtures.repository.id,
        projects: Set<Project> = emptySet(),
        shortestPaths: Map<Identifier, List<ShortestDependencyPath>> = emptyMap(),
        curatedPackages: Set<Package> = emptySet(),
        excludedPackageIds: Set<Identifier> = emptySet()
    ): OrtRun {
        val ortRun = fixtures.createOrtRun(
            repositoryId = repositoryId,
            revision = "revision",
            jobConfigurations = JobConfigurations()
        )

        val analyzerJob = fixtures.createAnalyzerJob(
            ortRunId = ortRun.id,
            configuration = AnalyzerJobConfiguration()
        )

        fixtures.createAnalyzerRun(
            analyzerJobId = analyzerJob.id,
            projects = projects,
            packages = packages,
            shortestDependencyPaths = shortestPaths,
            curatedPackages = curatedPackages,
            excludedPackageIds = excludedPackageIds
        )

        return ortRun
    }
}
