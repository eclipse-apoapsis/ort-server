/*
 * Copyright (C) 2023 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.contain

import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.DaoAnalyzerRunRepository
import org.eclipse.apoapsis.ortserver.dao.tables.AdditionalScanResultData
import org.eclipse.apoapsis.ortserver.dao.tables.NestedProvenanceDao
import org.eclipse.apoapsis.ortserver.dao.tables.NestedProvenanceSubRepositoryDao
import org.eclipse.apoapsis.ortserver.dao.tables.PackageProvenanceDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.RemoteArtifactDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.VcsInfoDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.dao.utils.toDatabasePrecision
import org.eclipse.apoapsis.ortserver.model.PluginConfig
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerRun
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.Project
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ArtifactProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ProvenanceResolutionResult
import org.eclipse.apoapsis.ortserver.model.runs.scanner.RepositoryProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerRun
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class DaoScannerRunRepositoryTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    lateinit var scannerRunRepository: DaoScannerRunRepository
    lateinit var analyzerRunRepository: DaoAnalyzerRunRepository
    lateinit var fixtures: Fixtures

    var scannerJobId = -1L

    beforeEach {
        scannerRunRepository = dbExtension.fixtures.scannerRunRepository
        analyzerRunRepository = dbExtension.fixtures.analyzerRunRepository
        fixtures = dbExtension.fixtures

        scannerJobId = dbExtension.fixtures.scannerJob.id
    }

    "create" should {
        "create an entry in the database" {
            val createdScannerRun = scannerRunRepository.create(scannerJobId)

            val dbEntry = scannerRunRepository.get(createdScannerRun.id)

            dbEntry shouldBe scannerRun.copy(
                id = createdScannerRun.id,
                scannerJobId = scannerJobId,
                startTime = null,
                endTime = null,
                environment = null,
                config = null
            )
        }
    }

    "update" should {
        "store the provided values" {
            val scanners = mapOf(pkg.identifier to setOf(SCANNER_NAME))

            val createdScannerRun = scannerRunRepository.create(scannerJobId)

            scannerRunRepository.update(
                createdScannerRun.id,
                scannerRun.startTime!!,
                scannerRun.endTime!!,
                scannerRun.environment!!,
                scannerRun.config!!,
                scanners,
                scannerRun.issues
            )

            val dbEntry = scannerRunRepository.get(createdScannerRun.id)

            dbEntry shouldBe scannerRun.copy(
                id = createdScannerRun.id,
                scannerJobId = scannerJobId,
                scanners = scanners
            )
        }

        "fail if it is called twice" {
            val createdScannerRun = scannerRunRepository.create(scannerJobId)

            scannerRunRepository.update(
                createdScannerRun.id,
                scannerRun.startTime!!,
                scannerRun.endTime!!,
                scannerRun.environment!!,
                scannerRun.config!!,
                scannerRun.scanners,
                scannerRun.issues
            )

            shouldThrow<IllegalArgumentException> {
                scannerRunRepository.update(
                    createdScannerRun.id,
                    scannerRun.startTime!!,
                    scannerRun.endTime!!,
                    scannerRun.environment!!,
                    scannerRun.config!!,
                    scannerRun.scanners,
                    scannerRun.issues
                )
            }
        }

        "store and retrieve issues correctly" {
            val testIssue = Issue(
                timestamp = Clock.System.now().toDatabasePrecision(),
                source = "test-scanner",
                message = "Test issue message",
                severity = Severity.WARNING,
                affectedPath = "/path/to/file.kt",
                identifier = pkg.identifier,
                worker = "scanner"
            )

            val issues = mapOf(
                pkg.identifier to setOf(testIssue)
            )

            val createdScannerRun = scannerRunRepository.create(scannerJobId)

            scannerRunRepository.update(
                createdScannerRun.id,
                scannerRun.startTime!!,
                scannerRun.endTime!!,
                scannerRun.environment!!,
                scannerRun.config!!,
                scannerRun.scanners,
                issues
            )

            scannerRunRepository.get(createdScannerRun.id) shouldNotBeNull {
                this.issues shouldBe issues
                issues[pkg.identifier]?.shouldBeSingleton { retrievedIssue ->
                    retrievedIssue.source shouldBe testIssue.source
                    retrievedIssue.message shouldBe testIssue.message
                    retrievedIssue.severity shouldBe testIssue.severity
                    retrievedIssue.affectedPath shouldBe testIssue.affectedPath
                    retrievedIssue.identifier shouldBe testIssue.identifier
                    retrievedIssue.worker shouldBe testIssue.worker
                }
            }
        }
    }

    "get" should {
        "return null if the scanner run does not exist" {
            scannerRunRepository.get(1L).shouldBeNull()
        }

        "return a scanner run with scan results" {
            val pkg1 = pkg.copy(
                identifier = pkg.identifier.copy(name = "package-1"),
                vcs = pkg.vcs.copy(url = "https://example.com/package-1.git"),
                vcsProcessed = pkg.vcsProcessed.copy(url = "https://example.com/package-1.git"),
                sourceArtifact = pkg.sourceArtifact.copy("https://example.com/package-1-sources.zip")
            )
            val pkg2 = pkg.copy(
                identifier = pkg.identifier.copy(name = "package-2"),
                vcs = pkg.vcs.copy(url = "https://example.com/package-2.git"),
                vcsProcessed = pkg.vcsProcessed.copy(url = "https://example.com/package-2.git"),
                sourceArtifact = pkg.sourceArtifact.copy("https://example.com/package-2-sources.zip")
            )
            val pkg3 = pkg.copy(
                identifier = pkg.identifier.copy(name = "package-3"),
                vcs = pkg.vcs.copy(url = "https://example.com/package-3.git"),
                vcsProcessed = pkg.vcsProcessed.copy(url = "https://example.com/package-3.git"),
                sourceArtifact = pkg.sourceArtifact.copy("https://example.com/package-3-sources.zip")
            )
            val pkg4 = pkg.copy(
                identifier = pkg.identifier.copy(name = "package-4"),
                vcs = pkg.vcs.copy(url = "https://example.com/package-4.git"),
                vcsProcessed = pkg.vcsProcessed.copy(url = "https://example.com/package-4.git"),
                sourceArtifact = pkg.sourceArtifact.copy("https://example.com/package-4-sources.zip")
            )

            val packageProvenance1 = createPackageProvenance(id = pkg1.identifier, sourceArtifact = pkg1.sourceArtifact)
            val packageProvenance2 = createPackageProvenance(id = pkg2.identifier, vcsProcessed = pkg2.vcsProcessed)
            val nestedProvenance2 = createNestedProvenance(pkg2.vcsProcessed, mapOf("sub-repo" to pkg3.vcsProcessed))
            associatePackageProvenanceWithNestedProvenance(packageProvenance2, nestedProvenance2)

            val packageProvenance4 = createPackageProvenance(pkg4.identifier, vcsProcessed = pkg4.vcsProcessed)
            val nestedProvenance4 = createNestedProvenance(pkg4.vcsProcessed, emptyMap())
            associatePackageProvenanceWithNestedProvenance(packageProvenance4, nestedProvenance4)

            val otherScanner = "SomeOtherScanner"
            val scanResultPkg1 = createScanResult(artifact = pkg1.sourceArtifact)
            val scanResultPkg2 = createScanResult(vcs = pkg2.vcsProcessed)
            val scanResultPkg3 = createScanResult(vcs = pkg3.vcsProcessed, scanner = otherScanner)
            val scanners = mapOf(
                pkg1.identifier to setOf(SCANNER_NAME),
                pkg2.identifier to setOf(SCANNER_NAME, otherScanner),
                pkg3.identifier to setOf(otherScanner)
            )

            analyzerRunRepository.create(fixtures.analyzerJob.id, analyzerRun.copy(packages = setOf(pkg1, pkg2)))
            val createdScannerRun = scannerRunRepository.create(scannerJobId, scannerRun.copy(scanners = scanners))
            associateScannerRunWithScanResult(createdScannerRun, scanResultPkg1)
            associateScannerRunWithScanResult(createdScannerRun, scanResultPkg2)
            associateScannerRunWithScanResult(createdScannerRun, scanResultPkg3)
            associateScannerRunWithPackageProvenance(createdScannerRun, packageProvenance1)
            associateScannerRunWithPackageProvenance(createdScannerRun, packageProvenance2)

            val newOrtRun = fixtures.createOrtRun()
            val newAnalyzerJobId = fixtures.createAnalyzerJob(newOrtRun.id).id
            val newScannerJobId = fixtures.createScannerJob(newOrtRun.id).id
            analyzerRunRepository.create(newAnalyzerJobId, analyzerRun.copy(packages = setOf(pkg4)))
            val newCreatedScannerRun = scannerRunRepository.create(newScannerJobId, scannerRun)
            associateScannerRunWithPackageProvenance(newCreatedScannerRun, packageProvenance4)

            val scannerRun = scannerRunRepository.get(scannerJobId)

            scannerRun.shouldNotBeNull()

            scannerRun.provenances should containExactlyInAnyOrder(
                ProvenanceResolutionResult(
                    id = pkg1.identifier,
                    packageProvenance = ArtifactProvenance(sourceArtifact = pkg1.sourceArtifact)
                ),
                ProvenanceResolutionResult(
                    id = pkg2.identifier,
                    packageProvenance = RepositoryProvenance(vcsInfo = pkg2.vcsProcessed, resolvedRevision = "main"),
                    subRepositories = mapOf("sub-repo" to pkg3.vcsProcessed)
                )
            )

            scannerRun.scanners shouldBe scanners

            transaction {
                scannerRun.scanResults should containExactlyInAnyOrder(
                    scanResultPkg1.mapToModel().copy(provenance = ArtifactProvenance(pkg1.sourceArtifact)),
                    scanResultPkg2.mapToModel()
                        .copy(provenance = RepositoryProvenance(pkg2.vcsProcessed, pkg2.vcsProcessed.revision)),
                    scanResultPkg3.mapToModel()
                        .copy(provenance = RepositoryProvenance(pkg3.vcsProcessed, pkg3.vcsProcessed.revision))
                )
            }
        }

        "return only the newest scan result for the same provenance and scanner" {
            val endTime = Instant.parse("2026-01-01T12:00:00Z")
            val artifact = pkg.sourceArtifact
            val vcs = pkg.vcsProcessed

            // Scan results for the same provenance and scanner can only be stored if their additional data differs.
            val newestArtifactResult =
                createScanResult(artifact = artifact, endTime = endTime, additionalData = mapOf("key" to "newest"))
            val olderArtifactResult =
                createScanResult(artifact = artifact, endTime = endTime - 1.days, additionalData = mapOf("key" to "1"))
            val otherScannerResult =
                createScanResult(artifact = artifact, endTime = endTime - 2.days, scanner = "Other")

            // If the scans ended at the same time, the result that was stored last is the newest one.
            val firstVcsResult = createScanResult(vcs = vcs, endTime = endTime, additionalData = mapOf("key" to "1"))
            val lastVcsResult = createScanResult(vcs = vcs, endTime = endTime, additionalData = mapOf("key" to "2"))

            val createdScannerRun = scannerRunRepository.create(scannerJobId, scannerRun)
            listOf(newestArtifactResult, olderArtifactResult, otherScannerResult, firstVcsResult, lastVcsResult)
                .forEach { associateScannerRunWithScanResult(createdScannerRun, it) }

            val scannerRun = scannerRunRepository.get(scannerJobId)

            scannerRun.shouldNotBeNull()

            transaction {
                scannerRun.scanResults should containExactlyInAnyOrder(
                    newestArtifactResult.mapToModel(),
                    otherScannerResult.mapToModel(),
                    lastVcsResult.mapToModel()
                )
            }
        }

        "remove duplicate issues for provenance resolution results" {
            val scanResult = createScanResult(artifact = pkg.sourceArtifact)
            val scanners = mapOf(pkg.identifier to setOf(SCANNER_NAME))

            val resolutionIssue = Issue(
                timestamp = Instant.parse("2026-05-27T05:42:02Z"),
                source = "scanner",
                message = "Could not resolve provenance for package " +
                        "'Identifier(type=type, namespace=namespace, name=package, version=version)':\n" +
                        "Could not resolve provenance.",
                severity = Severity.ERROR,
                identifier = pkg.identifier,
                worker = "scanner"
            )
            val nestedResolutionIssue = Issue(
                timestamp = Instant.parse("2026-05-27T05:43:27Z"),
                source = "scanner",
                message = "Could not resolve provenance for package " +
                        "'Identifier(type=type, namespace=namespace, name=package, version=version)':\n" +
                        "Could not resolve provenance.",
                severity = Severity.ERROR,
                identifier = pkg.identifier,
                worker = "scanner"
            )
            val scannerIssue = Issue(
                timestamp = Instant.parse("2026-05-27T05:44:11Z"),
                source = "scanner",
                message = "Some trouble with the scanner.",
                severity = Severity.ERROR,
                identifier = pkg.identifier,
                worker = "scanner"
            )
            val issues = mapOf(pkg.identifier to setOf(resolutionIssue, nestedResolutionIssue, scannerIssue))

            analyzerRunRepository.create(fixtures.analyzerJob.id, analyzerRun.copy(packages = setOf(pkg)))
            val createdScannerRun = scannerRunRepository.create(
                scannerJobId,
                scannerRun.copy(scanners = scanners, issues = issues)
            )
            associateScannerRunWithScanResult(createdScannerRun, scanResult)

            val newOrtRun = fixtures.createOrtRun()
            val newAnalyzerJobId = fixtures.createAnalyzerJob(newOrtRun.id).id
            analyzerRunRepository.create(newAnalyzerJobId, analyzerRun.copy(packages = setOf(pkg)))

            transaction {
                val provenanceDao = PackageProvenanceDao.new {
                    identifier = IdentifierDao.getOrPut(pkg.identifier)
                    artifact = RemoteArtifactDao.getOrPut(pkg.sourceArtifact)
                    errorMessage = "Could not resolve provenance."
                }
                associateScannerRunWithPackageProvenance(createdScannerRun, provenanceDao)
            }

            val scannerRun = scannerRunRepository.get(scannerJobId)

            scannerRun.shouldNotBeNull()

            scannerRun.issues[pkg.identifier].orEmpty().shouldBeSingleton { issue ->
                issue shouldBe scannerIssue
            }
        }
    }

    "getProvenanceResolutionResults" should {
        "convert artifact provenances to resolution results" {
            transaction {
                val provenances = listOf(
                    PackageProvenanceDao.new {
                        identifier = IdentifierDao.getOrPut(pkg.identifier)
                        artifact = RemoteArtifactDao.getOrPut(pkg.sourceArtifact)
                    }
                )

                scannerRunRepository.getProvenanceResolutionResults(provenances) should
                        containExactlyInAnyOrder(
                            ProvenanceResolutionResult(
                                id = pkg.identifier,
                                packageProvenance = ArtifactProvenance(sourceArtifact = pkg.sourceArtifact)
                            )
                        )
            }
        }

        "convert repository provenances to resolution results" {
            transaction {
                val provenances = listOf(
                    PackageProvenanceDao.new {
                        identifier = IdentifierDao.getOrPut(pkg.identifier)
                        vcs = VcsInfoDao.getOrPut(pkg.vcsProcessed)
                        resolvedRevision = pkg.vcsProcessed.revision
                        nestedProvenance = NestedProvenanceDao.new {
                            rootVcs = VcsInfoDao.getOrPut(pkg.vcsProcessed)
                            rootResolvedRevision = pkg.vcsProcessed.revision
                            hasOnlyFixedRevisions = false
                        }
                    }
                )

                scannerRunRepository.getProvenanceResolutionResults(provenances) should
                        containExactlyInAnyOrder(
                            ProvenanceResolutionResult(
                                id = pkg.identifier,
                                packageProvenance = RepositoryProvenance(
                                    vcsInfo = pkg.vcsProcessed,
                                    resolvedRevision = pkg.vcsProcessed.revision
                                )
                            )
                        )
            }
        }

        "create errors for failed resolutions" {
            transaction {
                val provenances = listOf(
                    PackageProvenanceDao.new {
                        identifier = IdentifierDao.getOrPut(pkg.identifier)
                        artifact = RemoteArtifactDao.getOrPut(pkg.sourceArtifact)
                        errorMessage = "Failed to resolve artifact provenance"
                    },
                    PackageProvenanceDao.new {
                        identifier = IdentifierDao.getOrPut(pkg.identifier)
                        vcs = VcsInfoDao.getOrPut(pkg.vcsProcessed)
                        errorMessage = "Failed to resolve repository provenance"
                    }
                )

                scannerRunRepository.getProvenanceResolutionResults(provenances).shouldBeSingleton {
                    it.packageProvenanceResolutionIssue shouldNotBeNull {
                        message should contain("Failed to resolve artifact provenance")
                        message should contain("Failed to resolve repository provenance")
                    }
                }
            }
        }

        "create errors for missing nested provenances" {
            transaction {
                val provenances = listOf(
                    PackageProvenanceDao.new {
                        identifier = IdentifierDao.getOrPut(pkg.identifier)
                        vcs = VcsInfoDao.getOrPut(pkg.vcsProcessed)
                        resolvedRevision = pkg.vcsProcessed.revision
                    }
                )

                scannerRunRepository.getProvenanceResolutionResults(provenances).shouldBeSingleton {
                    it.nestedProvenanceResolutionIssue shouldNotBeNull {
                        message should contain("Could not resolve nested provenance")
                    }
                }
            }
        }

        "ignore recovered failures" {
            transaction {
                val provenances = listOf(
                    PackageProvenanceDao.new {
                        identifier = IdentifierDao.getOrPut(pkg.identifier)
                        vcs = VcsInfoDao.getOrPut(pkg.vcsProcessed)
                        errorMessage = "Failed to resolve provenance"
                    },
                    PackageProvenanceDao.new {
                        identifier = IdentifierDao.getOrPut(pkg.identifier)
                        artifact = RemoteArtifactDao.getOrPut(pkg.sourceArtifact)
                    }
                )

                scannerRunRepository.getProvenanceResolutionResults(provenances) should
                        containExactlyInAnyOrder(
                            ProvenanceResolutionResult(
                                id = pkg.identifier,
                                packageProvenance = ArtifactProvenance(sourceArtifact = pkg.sourceArtifact)
                            )
                        )
            }
        }
    }
})

private const val SCANNER_NAME = "TestScanner"

private suspend fun DaoScannerRunRepository.create(scannerJobId: Long, scannerRun: ScannerRun): ScannerRun {
    val createdScannerRun = create(scannerJobId = scannerJobId)
    return update(
        id = createdScannerRun.id,
        startTime = scannerRun.startTime!!,
        endTime = scannerRun.endTime!!,
        environment = scannerRun.environment!!,
        config = scannerRun.config!!,
        scanners = scannerRun.scanners,
        issues = scannerRun.issues
    )
}

private fun createPackageProvenance(
    id: Identifier,
    vcsProcessed: VcsInfo? = null,
    sourceArtifact: RemoteArtifact? = null
): PackageProvenanceDao = transaction {
    PackageProvenanceDao.new {
        this.identifier = IdentifierDao.getOrPut(id)
        this.vcs = vcsProcessed?.let { VcsInfoDao.getOrPut(it) }
        this.resolvedRevision = this.vcs?.revision
        this.artifact = sourceArtifact?.let { RemoteArtifactDao.getOrPut(it) }
    }
}

private fun createNestedProvenance(
    root: VcsInfo,
    subRepositories: Map<String, VcsInfo>
): NestedProvenanceDao = transaction {
    val nestedProvenance = NestedProvenanceDao.new {
        this.rootVcs = VcsInfoDao.getOrPut(root)
        this.rootResolvedRevision = root.revision
        this.hasOnlyFixedRevisions = true
    }

    subRepositories.forEach { (path, vcs) ->
        NestedProvenanceSubRepositoryDao.new {
            this.nestedProvenance = nestedProvenance
            this.vcs = VcsInfoDao.getOrPut(vcs)
            this.resolvedRevision = vcs.revision
            this.path = path
        }
    }

    nestedProvenance
}

private fun createScanResult(
    vcs: VcsInfo? = null,
    artifact: RemoteArtifact? = null,
    scanner: String = SCANNER_NAME,
    endTime: Instant = Clock.System.now(),
    additionalData: Map<String, String>? = null
): ScanResultDao = transaction {
    val scanSummary = ScanSummaryDao.new {
        this.startTime = endTime
        this.endTime = endTime
        this.hash = "42"
    }

    ScanResultDao.new {
        this.scanSummary = scanSummary
        this.scannerName = scanner
        this.scannerVersion = "scanner-version"
        this.scannerConfiguration = "scanner-configuration"
        this.artifactUrl = artifact?.url
        this.artifactHash = artifact?.hashValue
        this.artifactHashAlgorithm = artifact?.hashAlgorithm
        this.vcsType = vcs?.type?.name
        this.vcsUrl = vcs?.url
        this.vcsRevision = vcs?.revision
        this.additionalScanResultData = additionalData?.let { AdditionalScanResultData(it) }
    }
}

private val scannerConfiguration = ScannerConfiguration(
    skipConcluded = false,
    skipExcluded = false,
    detectedLicenseMappings = mapOf(
        "license-1" to "spdx-license-1",
        "license-2" to "spdx-license-2"
    ),
    config = mapOf(
        "scanner-1" to PluginConfig(
            options = mapOf("option-key-1" to "option-value-1"),
            secrets = mapOf("secret-key-1" to "secret-value-1")
        ),
        "scanner-2" to PluginConfig(
            options = mapOf("option-key-1" to "option-value-1", "option-key-2" to "option-value-2"),
            secrets = mapOf("secret-key-1" to "secret-value-1", "secret-key-2" to "secret-value-2")
        )
    ),
    ignorePatterns = listOf("pattern-1", "pattern-2")
)

private fun associateScannerRunWithPackageProvenance(scannerRun: ScannerRun, packageProvenance: PackageProvenanceDao) {
    transaction {
        ScannerRunsPackageProvenancesTable.insertIfNotExists(scannerRun.id, packageProvenance.id.value)
    }
}

private fun associatePackageProvenanceWithNestedProvenance(
    packageProvenance: PackageProvenanceDao,
    nestedProvenance: NestedProvenanceDao
) {
    transaction {
        packageProvenance.nestedProvenance = nestedProvenance
    }
}

private fun associateScannerRunWithScanResult(scannerRun: ScannerRun, scanResult: ScanResultDao) {
    transaction {
        ScannerRunsScanResultsTable.insertIfNotExists(scannerRun.id, scanResult.id.value)
    }
}

private val variables = mapOf(
    "SHELL" to "/bin/bash",
    "TERM" to "xterm-256color"
)

private val environment = Environment(
    ortVersion = "1.0",
    javaVersion = "11.0.16",
    os = "Linux",
    processors = 8,
    maxMemory = 8321499136,
    variables = variables
)

private val scannerRun = ScannerRun(
    id = -1L,
    scannerJobId = -1L,
    startTime = Clock.System.now().toDatabasePrecision(),
    endTime = Clock.System.now().toDatabasePrecision(),
    environment = environment,
    config = scannerConfiguration,
    provenances = emptySet(),
    scanResults = emptySet(),
    scanners = emptyMap(),
    issues = emptyMap()
)

private val project = Project(
    identifier = Identifier(
        type = "type",
        namespace = "namespace",
        name = "project",
        version = "version"
    ),
    cpe = "cpe",
    definitionFilePath = "definitionFilePath",
    authors = emptySet(),
    declaredLicenses = emptySet(),
    processedDeclaredLicense = ProcessedDeclaredLicense(
        spdxExpression = null,
        mappedLicenses = emptyMap(),
        unmappedLicenses = emptySet()
    ),
    vcs = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/project.git",
        revision = "",
        path = ""
    ),
    vcsProcessed = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/project.git",
        revision = "main",
        path = ""
    ),
    description = "description",
    homepageUrl = "https://example.com",
    scopeNames = emptySet()
)

private val pkg = Package(
    identifier = Identifier(
        type = "type",
        namespace = "namespace",
        name = "package",
        version = "version"
    ),
    purl = "purl",
    cpe = "cpe",
    authors = emptySet(),
    declaredLicenses = emptySet(),
    processedDeclaredLicense = ProcessedDeclaredLicense(
        spdxExpression = null,
        mappedLicenses = emptyMap(),
        unmappedLicenses = emptySet()
    ),
    description = "description",
    homepageUrl = "https://example.com",
    binaryArtifact = RemoteArtifact(
        url = "https://example.com/binary.zip",
        hashValue = "",
        hashAlgorithm = ""
    ),
    sourceArtifact = RemoteArtifact(
        url = "https://example.com/source.zip",
        hashValue = "0123456789abcdef0123456789abcdef01234567",
        hashAlgorithm = "SHA-1"
    ),
    vcs = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/package.git",
        revision = "",
        path = ""
    ),
    vcsProcessed = VcsInfo(
        type = RepositoryType.GIT,
        url = "https://example.com/package.git",
        revision = "main",
        path = ""
    )
)

private val analyzerRun = AnalyzerRun(
    id = -1L,
    analyzerJobId = -1L,
    startTime = Clock.System.now().toDatabasePrecision(),
    endTime = Clock.System.now().toDatabasePrecision(),
    environment = environment,
    config = AnalyzerConfiguration(
        allowDynamicVersions = true,
        enabledPackageManagers = emptyList(),
        disabledPackageManagers = null,
        packageManagers = null,
        skipExcluded = true
    ),
    projects = setOf(project),
    packages = setOf(pkg),
    issues = emptyList(),
    dependencyGraphs = emptyMap()
)

private suspend fun DaoAnalyzerRunRepository.create(analyzerJobId: Long, analyzerRun: AnalyzerRun) = create(
    analyzerJobId = analyzerJobId,
    startTime = analyzerRun.startTime,
    endTime = analyzerRun.endTime,
    environment = analyzerRun.environment,
    config = analyzerRun.config,
    projects = analyzerRun.projects,
    packages = analyzerRun.packages,
    issues = analyzerRun.issues,
    dependencyGraphs = analyzerRun.dependencyGraphs
)
