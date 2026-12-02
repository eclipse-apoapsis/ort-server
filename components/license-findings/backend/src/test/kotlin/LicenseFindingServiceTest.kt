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

package org.eclipse.apoapsis.ortserver.components.licensefindings

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsPackageProvenancesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.PackageProvenanceDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultPackageProvenancesTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.RemoteArtifactDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.VcsInfoDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.PackageCurationProviderConfig
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedPackageCurations
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCurationData
import org.eclipse.apoapsis.ortserver.model.util.ComparisonOperator
import org.eclipse.apoapsis.ortserver.model.util.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.shared.apimappings.mapToApi
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.Database

class LicenseFindingServiceTest : WordSpec() {
    private val dbExtension = extension(DatabaseTestExtension())

    private lateinit var db: Database
    private lateinit var fixtures: Fixtures
    private lateinit var service: LicenseFindingService
    private lateinit var seed: SeedResult

    init {
        tags(Integration)

        beforeEach { testCase ->
            db = dbExtension.db
            fixtures = dbExtension.fixtures
            service = LicenseFindingService(db)
            seed = seedData(
                fixtures,
                db,
                duplicatePackageEntries = testCase.name.name ==
                    "count each package only once even with duplicate package rows",
                resolvedArtifactPurl = RESOLVED_ARTIFACT_PURL.takeIf {
                    testCase.name.name == "return and filter by the purl of the resolved package"
                }
            )
        }

        "getDetectedLicensesForRun" should {
            "return empty list when no junction table rows exist" {
                val result = service.getDetectedLicensesForRun(
                    seed.otherOrtRunId + 999L,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.totalCount shouldBe 0
                result.data.shouldBeEmpty()
            }

            "return all licenses with package counts sorted by license ascending" {
                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.totalCount shouldBe 3
                result.data should containExactly(
                    DetectedLicense("Apache-2.0", 2),
                    DetectedLicense("BSD-3-Clause", 1),
                    DetectedLicense("MIT", 1)
                )
            }

            "filter by one exact license" {
                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    FilterOperatorAndValue(ComparisonOperator.IN, setOf("MIT")),
                    null
                )

                result.data should containExactly(DetectedLicense("MIT", 1))
            }

            "filter by multiple exact licenses" {
                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    FilterOperatorAndValue(ComparisonOperator.IN, setOf("MIT", "Apache-2.0")),
                    null
                )

                result.totalCount shouldBe 2
                result.data should containExactly(
                    DetectedLicense("Apache-2.0", 2),
                    DetectedLicense("MIT", 1)
                )
            }

            "search licenses by a case-insensitive substring" {
                addLicenseFindings(
                    db,
                    seed.scannerRunId,
                    Identifier("Maven", "com.example", "mit-or-apache", "1.0"),
                    listOf("MIT OR Apache-2.0")
                )

                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    null,
                    "mit"
                )

                result.data should containExactly(
                    DetectedLicense("MIT", 1),
                    DetectedLicense("MIT OR Apache-2.0", 1)
                )
            }

            "combine exact filtering and substring search" {
                addLicenseFindings(
                    db,
                    seed.scannerRunId,
                    Identifier("Maven", "com.example", "mit-or-apache", "1.0"),
                    listOf("MIT OR Apache-2.0")
                )

                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    FilterOperatorAndValue(ComparisonOperator.IN, setOf("MIT", "MIT OR Apache-2.0")),
                    "apache"
                )

                result.data should containExactly(DetectedLicense("MIT OR Apache-2.0", 1))
            }

            "not include scan results from a different scanner run sharing the same package provenance" {
                val cross = seedCrossRunData(fixtures, db)

                val result = service.getDetectedLicensesForRun(
                    cross.ortRunId2,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.data.map { it.license } should containExactly("MIT")
            }

            "sort by packageCount descending without throwing" {
                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(sortFields = listOf(OrderField("packageCount", OrderDirection.DESCENDING))),
                    null,
                    null
                )

                result.data.first() shouldBe DetectedLicense("Apache-2.0", 2)
            }

            "exclude findings from other ORT runs" {
                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.data.map { it.license } should containExactly("Apache-2.0", "BSD-3-Clause", "MIT")
            }

            "count each package only once even with duplicate package rows" {
                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(sortFields = listOf(OrderField("license", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.data should containExactly(
                    DetectedLicense("Apache-2.0", 2),
                    DetectedLicense("BSD-3-Clause", 1),
                    DetectedLicense("MIT", 1)
                )
            }

            "respect limit and offset" {
                val result = service.getDetectedLicensesForRun(
                    seed.ortRunId,
                    ListQueryParameters(
                        sortFields = listOf(OrderField("license", OrderDirection.ASCENDING)),
                        limit = 1,
                        offset = 1
                    ),
                    null,
                    null
                )

                result.totalCount shouldBe 3
                result.data should containExactly(
                    DetectedLicense("BSD-3-Clause", 1)
                )
            }
        }

        "getPackagesWithDetectedLicenseForRun" should {
            "return empty list when no junction table rows exist" {
                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.otherOrtRunId + 999L,
                    "Apache-2.0",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.totalCount shouldBe 0
                result.data.shouldBeEmpty()
            }

            "return the package that has the given license" {
                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "MIT",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.totalCount shouldBe 1
                result.data should containExactly(
                    PackageIdentifier(seed.vcsIdentifier.mapToApi(), seed.vcsPurl)
                )
            }

            "return empty list for a license not found in this run" {
                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Zlib",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.totalCount shouldBe 0
                result.data.shouldBeEmpty()
            }

            "apply identifierFilter ILIKE" {
                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    FilterOperatorAndValue(ComparisonOperator.ILIKE, "ARTIFACT-package"),
                    null
                )

                result.totalCount shouldBe 1
                result.data should containExactly(
                    PackageIdentifier(seed.artifactIdentifier.mapToApi(), seed.artifactPurl)
                )
            }

            "return empty list when identifierFilter matches nothing" {
                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    FilterOperatorAndValue(ComparisonOperator.ILIKE, "does-not-exist"),
                    null
                )

                result.totalCount shouldBe 0
                result.data.shouldBeEmpty()
            }

            "apply an EQUALS identifierFilter" {
                val similarIdentifier = seed.artifactIdentifier.copy(name = "artifact-package-extra")
                addLicenseFindings(db, seed.scannerRunId, similarIdentifier, listOf("Apache-2.0"))

                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    FilterOperatorAndValue(
                        ComparisonOperator.EQUALS,
                        seed.artifactIdentifier.toCoordinates()
                    ),
                    null
                )

                result.data should containExactly(
                    PackageIdentifier(seed.artifactIdentifier.mapToApi(), seed.artifactPurl)
                )
            }

            "respect limit and offset" {
                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    ListQueryParameters(
                        sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING)),
                        limit = 1,
                        offset = 1
                    ),
                    null,
                    null
                )

                result.totalCount shouldBe 2
                result.data should containExactly(
                    PackageIdentifier(seed.vcsIdentifier.mapToApi(), seed.vcsPurl)
                )
            }

            "apply purlFilter ILIKE" {
                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    null,
                    "artifact-package@1.0"
                )

                result.totalCount shouldBe 1
                result.data should containExactly(
                    PackageIdentifier(seed.artifactIdentifier.mapToApi(), seed.artifactPurl)
                )
            }

            "not include packages whose scan result belongs to a different scanner run" {
                val cross = seedCrossRunData(fixtures, db)

                val apacheResult = service.getPackagesWithDetectedLicenseForRun(
                    cross.ortRunId2,
                    "Apache-2.0",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                apacheResult.totalCount shouldBe 0
                apacheResult.data.shouldBeEmpty()
            }

            "sort by purl" {
                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    ListQueryParameters(sortFields = listOf(OrderField("purl", OrderDirection.DESCENDING))),
                    null,
                    null
                )

                result.totalCount shouldBe 2
                result.data should containExactly(
                    PackageIdentifier(seed.vcsIdentifier.mapToApi(), seed.vcsPurl),
                    PackageIdentifier(seed.artifactIdentifier.mapToApi(), seed.artifactPurl)
                )
            }

            "return and filter by the purl of the resolved package" {
                val parameters = ListQueryParameters(
                    sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))
                )

                val result =
                    service.getPackagesWithDetectedLicenseForRun(seed.ortRunId, "Apache-2.0", parameters, null, null)
                val filteredResult = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    parameters,
                    null,
                    "package-resolved"
                )

                result.data should containExactly(
                    PackageIdentifier(seed.artifactIdentifier.mapToApi(), RESOLVED_ARTIFACT_PURL),
                    PackageIdentifier(seed.vcsIdentifier.mapToApi(), seed.vcsPurl)
                )
                filteredResult.data should containExactly(
                    PackageIdentifier(seed.artifactIdentifier.mapToApi(), RESOLVED_ARTIFACT_PURL)
                )
            }

            "keep the purl of the analyzed package for ORT runs without resolved packages" {
                fixtures.resolvedConfigurationRepository.addPackageCurations(
                    seed.ortRunId,
                    listOf(
                        ResolvedPackageCurations(
                            provider = PackageCurationProviderConfig("provider"),
                            curations = listOf(
                                PackageCuration(
                                    id = seed.artifactIdentifier,
                                    data = PackageCurationData(purl = RESOLVED_ARTIFACT_PURL)
                                )
                            )
                        )
                    )
                )

                val result = service.getPackagesWithDetectedLicenseForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    ListQueryParameters(sortFields = listOf(OrderField("identifier", OrderDirection.ASCENDING))),
                    null,
                    null
                )

                result.data should containExactly(
                    PackageIdentifier(seed.artifactIdentifier.mapToApi(), seed.artifactPurl),
                    PackageIdentifier(seed.vcsIdentifier.mapToApi(), seed.vcsPurl)
                )
            }
        }

        "getDetectedLicensesForIdentifier" should {
            "return one compound expression unchanged" {
                val identifier = Identifier("Maven", "com.example", "single-license", "1.0")
                addLicenseFindings(db, seed.scannerRunId, identifier, listOf("MIT OR Apache-2.0"))

                service.getDetectedLicensesForIdentifier(
                    seed.ortRunId,
                    identifier.toCoordinates()
                ) should containExactly("MIT OR Apache-2.0")
            }

            "return distinct raw expressions sorted alphabetically" {
                val identifier = Identifier("Maven", "com.example", "multiple-licenses", "1.0")
                addLicenseFindings(
                    db,
                    seed.scannerRunId,
                    identifier,
                    listOf(
                        "MIT OR Apache-2.0",
                        "MIT AND Apache-2.0",
                        "Apache-2.0 AND MIT",
                        "Apache-2.0 AND MIT"
                    )
                )

                service.getDetectedLicensesForIdentifier(
                    seed.ortRunId,
                    identifier.toCoordinates()
                ) should containExactly(
                    "Apache-2.0 AND MIT",
                    "MIT AND Apache-2.0",
                    "MIT OR Apache-2.0"
                )
            }

            "return an empty list for an unknown identifier" {
                service.getDetectedLicensesForIdentifier(
                    seed.ortRunId,
                    "Maven:com.example:unknown:1.0"
                ).shouldBeEmpty()
            }

            "not return findings from another ORT run" {
                service.getDetectedLicensesForIdentifier(
                    seed.ortRunId,
                    seed.otherIdentifier.toCoordinates()
                ).shouldBeEmpty()
            }

            "return findings for a scanned project" {
                addLicenseFindings(db, seed.scannerRunId, seed.projectIdentifier, listOf("Apache-2.0"))

                service.getDetectedLicensesForIdentifier(
                    seed.ortRunId,
                    seed.projectIdentifier.toCoordinates()
                ) should containExactly("Apache-2.0")
            }
        }

        "getLicenseFindingsForRun" should {
            "return empty list with zero totalCount when no junction table rows exist" {
                val result = service.getLicenseFindingsForRun(
                    seed.otherOrtRunId + 999L,
                    "Apache-2.0",
                    seed.artifactIdentifier.toCoordinates(),
                    ListQueryParameters(sortFields = listOf(OrderField("path", OrderDirection.ASCENDING)))
                )

                result.totalCount shouldBe 0
                result.data.shouldBeEmpty()
            }

            "return findings for the given license and package sorted by path" {
                val result = service.getLicenseFindingsForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    seed.artifactIdentifier.toCoordinates(),
                    ListQueryParameters(sortFields = listOf(OrderField("path", OrderDirection.ASCENDING)))
                )

                result.totalCount shouldBe 2
                result.data should containExactly(
                    LicenseFinding("docs/NOTICE.Apache", 11, 18, 87.5f, "LicenseScanner 1.0.0"),
                    LicenseFinding("LICENSE", 1, 10, 99f, "LicenseScanner 1.0.0")
                )
            }

            "return findings with null score when score is absent" {
                val result = service.getLicenseFindingsForRun(
                    seed.ortRunId,
                    "BSD-3-Clause",
                    seed.artifactIdentifier.toCoordinates(),
                    ListQueryParameters(sortFields = listOf(OrderField("path", OrderDirection.ASCENDING)))
                )

                result.totalCount shouldBe 1
                result.data should containExactly(
                    LicenseFinding("NOTICE", 2, 3, null, "LicenseScanner 1.0.0")
                )
            }

            "respect limit and offset" {
                val result = service.getLicenseFindingsForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    seed.artifactIdentifier.toCoordinates(),
                    ListQueryParameters(
                        sortFields = listOf(OrderField("path", OrderDirection.ASCENDING)),
                        limit = 1,
                        offset = 1
                    )
                )

                result.totalCount shouldBe 2
                result.data should containExactly(
                    LicenseFinding("LICENSE", 1, 10, 99f, "LicenseScanner 1.0.0")
                )
            }

            "return empty list for an unknown license" {
                service.getLicenseFindingsForRun(
                    seed.ortRunId,
                    "NOASSERTION",
                    seed.artifactIdentifier.toCoordinates(),
                    ListQueryParameters(sortFields = listOf(OrderField("path", OrderDirection.ASCENDING)))
                ).data.shouldBeEmpty()
            }

            "return empty list for an unknown identifier" {
                service.getLicenseFindingsForRun(
                    seed.ortRunId,
                    "Apache-2.0",
                    "Maven:com.example:missing:1.0",
                    ListQueryParameters(sortFields = listOf(OrderField("path", OrderDirection.ASCENDING)))
                ).data.shouldBeEmpty()
            }

            "not return findings from a different scanner run sharing the same package provenance" {
                val cross = seedCrossRunData(fixtures, db)

                val result = service.getLicenseFindingsForRun(
                    cross.ortRunId2,
                    "Apache-2.0",
                    cross.identifier.toCoordinates(),
                    ListQueryParameters(sortFields = listOf(OrderField("path", OrderDirection.ASCENDING)))
                )

                result.totalCount shouldBe 0
                result.data.shouldBeEmpty()
            }

            "not return findings from other ORT runs" {
                service.getLicenseFindingsForRun(
                    seed.ortRunId,
                    "Zlib",
                    seed.otherIdentifier.toCoordinates(),
                    ListQueryParameters(sortFields = listOf(OrderField("path", OrderDirection.ASCENDING)))
                ).data.shouldBeEmpty()
            }
        }
    }
}

internal data class SeedResult(
    val ortRunId: Long,
    val otherOrtRunId: Long,
    val scannerRunId: Long,
    val artifactIdentifier: Identifier,
    val vcsIdentifier: Identifier,
    val otherIdentifier: Identifier,
    val projectIdentifier: Identifier,
    val artifactPurl: String,
    val vcsPurl: String,
    val otherPurl: String
)

internal suspend fun seedData(fixtures: Fixtures, db: Database): SeedResult =
    seedData(fixtures, db, duplicatePackageEntries = false)

private const val RESOLVED_ARTIFACT_PURL = "pkg:maven/com.example/artifact-package-resolved@1.0"

internal suspend fun seedData(
    fixtures: Fixtures,
    db: Database,
    duplicatePackageEntries: Boolean,
    resolvedArtifactPurl: String? = null
): SeedResult {
    val artifactIdentifier = Identifier("Maven", "com.example", "artifact-package", "1.0")
    val vcsIdentifier = Identifier("Maven", "com.example", "vcs-package", "2.0")
    val otherIdentifier = Identifier("NPM", "", "other-package", "3.0")
    val projectIdentifier = Identifier("Gradle", "com.example", "project", "1.0")

    val artifactPurl = "pkg:maven/com.example/artifact-package@1.0"
    val artifactDuplicatePurl = "pkg:maven/com.example/artifact-package@1.0?classifier=duplicate"
    val vcsPurl = "pkg:maven/com.example/vcs-package@2.0"
    val otherPurl = "pkg:npm/other-package@3.0"

    val artifactPackage = fixtures.generatePackage(artifactIdentifier).copy(purl = artifactPurl)
    val duplicateArtifactPackage = fixtures.generatePackage(artifactIdentifier).copy(purl = artifactDuplicatePurl)
    val vcsPackage = fixtures.generatePackage(vcsIdentifier).copy(purl = vcsPurl)
    val otherPackage = fixtures.generatePackage(otherIdentifier).copy(purl = otherPurl)

    val ortRun = fixtures.createOrtRun()
    val analyzerJob = fixtures.createAnalyzerJob(ortRun.id)
    fixtures.createAnalyzerRun(
        analyzerJobId = analyzerJob.id,
        projects = setOf(fixtures.getProject(projectIdentifier)),
        packages = buildSet {
            add(artifactPackage)
            add(vcsPackage)

            if (duplicatePackageEntries) {
                add(duplicateArtifactPackage)
            }
        },
        curatedPackages = resolvedArtifactPurl?.let { setOf(artifactPackage.copy(purl = it), vcsPackage) }.orEmpty()
    )

    val otherOrtRun = fixtures.createOrtRun()
    val otherAnalyzerJob = fixtures.createAnalyzerJob(otherOrtRun.id)
    fixtures.createAnalyzerRun(analyzerJobId = otherAnalyzerJob.id, packages = setOf(otherPackage))

    val artifactProvenance = RemoteArtifact(
        url = "https://example.com/files/artifact-package-1.0.tar.gz",
        hashValue = "1111111111111111111111111111111111111111",
        hashAlgorithm = "SHA-1"
    )
    val otherArtifactProvenance = RemoteArtifact(
        url = "https://example.com/files/other-package-3.0.tgz",
        hashValue = "2222222222222222222222222222222222222222",
        hashAlgorithm = "SHA-1"
    )
    val vcsProvenance = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/scm/vcs-package.git",
        revision = "deadbeef",
        path = ""
    )

    var scannerRunId = 0L

    db.transaction {
        val scannerJob = fixtures.createScannerJob(ortRun.id)
        val scannerRun = fixtures.scannerRunRepository.create(scannerJob.id)
        scannerRunId = scannerRun.id

        val otherScannerJob = fixtures.createScannerJob(otherOrtRun.id)
        val otherScannerRun = fixtures.scannerRunRepository.create(otherScannerJob.id)

        val artifactPackageProvenance =
            createPackageProvenance(scannerRun.id, artifactIdentifier, artifact = artifactProvenance)
        val vcsPackageProvenance =
            createPackageProvenance(scannerRun.id, vcsIdentifier, vcs = vcsProvenance)
        val otherPackageProvenance =
            createPackageProvenance(otherScannerRun.id, otherIdentifier, artifact = otherArtifactProvenance)

        createArtifactScanResult(
            scannerRun.id,
            artifactProvenance,
            artifactPackageProvenance.id.value,
            listOf(
                FindingSeed("Apache-2.0", "LICENSE", 1, 10, 99f),
                FindingSeed("Apache-2.0", "docs/NOTICE.Apache", 11, 18, 87.5f),
                FindingSeed("BSD-3-Clause", "NOTICE", 2, 3, null)
            )
        )
        createVcsScanResult(
            scannerRun.id,
            vcsProvenance,
            vcsPackageProvenance.id.value,
            listOf(
                FindingSeed("Apache-2.0", "THIRD-PARTY.txt", 4, 8, 90f),
                FindingSeed("MIT", "src/main/resources/license.txt", 5, 7, 91.5f)
            )
        )
        createArtifactScanResult(
            otherScannerRun.id,
            otherArtifactProvenance,
            otherPackageProvenance.id.value,
            listOf(FindingSeed("Zlib", "COPYING", 1, 20, 100f))
        )
    }

    return SeedResult(
        ortRunId = ortRun.id,
        otherOrtRunId = otherOrtRun.id,
        scannerRunId = scannerRunId,
        artifactIdentifier = artifactIdentifier,
        vcsIdentifier = vcsIdentifier,
        otherIdentifier = otherIdentifier,
        projectIdentifier = projectIdentifier,
        artifactPurl = artifactPurl,
        vcsPurl = vcsPurl,
        otherPurl = otherPurl
    )
}

internal data class CrossRunSeedResult(
    val ortRunId1: Long,
    val ortRunId2: Long,
    val identifier: Identifier
)

/**
 * Seeds two ORT runs that share the same package provenance but use different scanners. Used to verify that
 * results from the first run's scanner do not bleed into the second run's results.
 *
 * Run 1 uses "ScanCode" and finds "Apache-2.0". Run 2 uses "Licensee" and finds "MIT".
 */
internal suspend fun seedCrossRunData(fixtures: Fixtures, db: Database): CrossRunSeedResult {
    val identifier = Identifier("Maven", "com.example", "shared-package", "1.0")
    val artifact = RemoteArtifact(
        url = "https://example.com/shared-package-1.0.jar",
        hashValue = "abcdef1234567890abcdef1234567890abcdef12",
        hashAlgorithm = "SHA-1"
    )

    val ortRun1 = fixtures.createOrtRun()
    val ortRun2 = fixtures.createOrtRun()

    db.transaction {
        val scannerJob1 = fixtures.createScannerJob(ortRun1.id)
        val scannerRun1 = fixtures.scannerRunRepository.create(scannerJob1.id)
        val scannerJob2 = fixtures.createScannerJob(ortRun2.id)
        val scannerRun2 = fixtures.scannerRunRepository.create(scannerJob2.id)

        val packageProvenance = PackageProvenanceDao.new {
            this.identifier = IdentifierDao.getOrPut(identifier)
            this.artifact = RemoteArtifactDao.getOrPut(artifact)
            this.vcs = null
            this.resolvedRevision = null
            this.clonedRevision = null
            this.isFixedRevision = null
            this.errorMessage = null
        }
        ScannerRunsPackageProvenancesTable.insertIfNotExists(scannerRun1.id, packageProvenance.id.value)
        ScannerRunsPackageProvenancesTable.insertIfNotExists(scannerRun2.id, packageProvenance.id.value)

        // Run 1: ScanCode finds Apache-2.0.
        val scanResult1 = ScanResultDao.new {
            artifactUrl = artifact.url
            artifactHash = artifact.hashValue
            artifactHashAlgorithm = artifact.hashAlgorithm
            vcsType = null
            vcsUrl = null
            vcsRevision = null
            this.scanSummary = createScanSummary(listOf(FindingSeed("Apache-2.0", "LICENSE", 1, 10, 99f)))
            scannerName = "ScanCode"
            scannerVersion = "32.0"
            scannerConfiguration = ""
            additionalScanResultData = null
        }
        ScannerRunsScanResultsTable.insertIfNotExists(scannerRun1.id, scanResult1.id.value)
        ScanResultPackageProvenancesTable.insertIfNotExists(scanResult1.id.value, packageProvenance.id.value)

        // Run 2: Licensee finds MIT on the same package provenance.
        val scanResult2 = ScanResultDao.new {
            artifactUrl = artifact.url
            artifactHash = artifact.hashValue
            artifactHashAlgorithm = artifact.hashAlgorithm
            vcsType = null
            vcsUrl = null
            vcsRevision = null
            this.scanSummary = createScanSummary(listOf(FindingSeed("MIT", "LICENSE", 1, 10, 98f)))
            scannerName = "Licensee"
            scannerVersion = "9.14"
            scannerConfiguration = ""
            additionalScanResultData = null
        }
        ScannerRunsScanResultsTable.insertIfNotExists(scannerRun2.id, scanResult2.id.value)
        ScanResultPackageProvenancesTable.insertIfNotExists(scanResult2.id.value, packageProvenance.id.value)
    }

    return CrossRunSeedResult(ortRun1.id, ortRun2.id, identifier)
}

internal suspend fun addLicenseFindings(
    db: Database,
    scannerRunId: Long,
    identifier: Identifier,
    licenses: List<String>
) {
    val vcs = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/scm/${identifier.name}.git",
        revision = "revision-${identifier.name}",
        path = ""
    )

    db.transaction {
        val packageProvenance = createPackageProvenance(scannerRunId, identifier, vcs = vcs)
        val findings = licenses.mapIndexed { index, license ->
            FindingSeed(license, "file-$index", index + 1, index + 1, 100f)
        }

        createVcsScanResult(scannerRunId, vcs, packageProvenance.id.value, findings)
    }
}

private data class FindingSeed(
    val license: String,
    val path: String,
    val startLine: Int,
    val endLine: Int,
    val score: Float?
)

private fun createPackageProvenance(
    scannerRunId: Long,
    identifier: Identifier,
    artifact: RemoteArtifact? = null,
    vcs: VcsInfo? = null
): PackageProvenanceDao {
    val provenance = PackageProvenanceDao.new {
        this.identifier = IdentifierDao.getOrPut(identifier)
        this.artifact = artifact?.let(RemoteArtifactDao::getOrPut)
        this.vcs = vcs?.let(VcsInfoDao::getOrPut)
        this.resolvedRevision = vcs?.revision
        this.clonedRevision = null
        this.isFixedRevision = null
        this.errorMessage = null
    }

    ScannerRunsPackageProvenancesTable.insertIfNotExists(scannerRunId, provenance.id.value)
    return provenance
}

private fun createArtifactScanResult(
    scannerRunId: Long,
    artifact: RemoteArtifact,
    packageProvenanceId: Long,
    findings: List<FindingSeed>
) {
    val scanSummary = createScanSummary(findings)

    val scanResult = ScanResultDao.new {
        artifactUrl = artifact.url
        artifactHash = artifact.hashValue
        artifactHashAlgorithm = artifact.hashAlgorithm
        vcsType = null
        vcsUrl = null
        vcsRevision = null
        this.scanSummary = scanSummary
        scannerName = "LicenseScanner"
        scannerVersion = "1.0.0"
        scannerConfiguration = "default"
        additionalScanResultData = null
    }

    ScannerRunsScanResultsTable.insertIfNotExists(scannerRunId, scanResult.id.value)
    ScanResultPackageProvenancesTable.insertIfNotExists(scanResult.id.value, packageProvenanceId)
}

private fun createVcsScanResult(
    scannerRunId: Long,
    vcs: VcsInfo,
    packageProvenanceId: Long,
    findings: List<FindingSeed>
) {
    val scanSummary = createScanSummary(findings)

    val scanResult = ScanResultDao.new {
        artifactUrl = null
        artifactHash = null
        artifactHashAlgorithm = null
        vcsType = vcs.type.name
        vcsUrl = vcs.url
        vcsRevision = vcs.revision
        this.scanSummary = scanSummary
        scannerName = "LicenseScanner"
        scannerVersion = "1.0.0"
        scannerConfiguration = "default"
        additionalScanResultData = null
    }

    ScannerRunsScanResultsTable.insertIfNotExists(scannerRunId, scanResult.id.value)
    ScanResultPackageProvenancesTable.insertIfNotExists(scanResult.id.value, packageProvenanceId)
}

private fun createScanSummary(findings: List<FindingSeed>): ScanSummaryDao {
    val scanSummary = ScanSummaryDao.new {
        startTime = Clock.System.now()
        endTime = Clock.System.now()
        hash = "summary-hash-${Clock.System.now().toEpochMilliseconds()}-${findings.hashCode()}"
    }

    findings.forEach { finding ->
        LicenseFindingDao.new {
            license = finding.license
            path = finding.path
            startLine = finding.startLine
            endLine = finding.endLine
            score = finding.score
            this.scanSummary = scanSummary
        }
    }

    return scanSummary
}
