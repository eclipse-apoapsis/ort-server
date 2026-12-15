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
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.should

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsPackageProvenancesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.NestedProvenanceDao
import org.eclipse.apoapsis.ortserver.dao.tables.NestedProvenanceSubRepositoryDao
import org.eclipse.apoapsis.ortserver.dao.tables.PackageProvenanceDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultPackageProvenancesTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.VcsInfoDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerConfiguration
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.Database

/**
 * A test that documents how [LicenseFindingService] assigns license findings to packages, compared to how ORT does
 * it. The service is known to differ from ORT in several cases; each test for such a case describes the result ORT
 * would return. This will be fixed by storing the assignment of the findings to the packages as resolved by ORT.
 *
 * The test data has the shape of the data written by the scanner worker. In particular, scan results are only
 * linked to package provenances if the scanner worker would link them, see `OrtServerScanResultStorageTest`.
 */
class LicenseFindingAssignmentTest : WordSpec() {
    private val dbExtension = extension(DatabaseTestExtension())

    private lateinit var service: LicenseFindingService
    private var ortRunId = -1L

    init {
        tags(Integration)

        beforeEach {
            service = LicenseFindingService(dbExtension.db)
            ortRunId = seedAssignmentData(dbExtension.fixtures, dbExtension.db)
        }

        "A package with a fixed revision and without a VCS path" should {
            "have the licenses found in its repository" {
                service.getDetectedLicensesForIdentifier(ortRunId, fixedId.toCoordinates()) should
                    containExactly("MIT")
            }
        }

        "A package with a tag revision" should {
            // ORT would return "BSD-3-Clause".
            "have no detected licenses" {
                service.getDetectedLicensesForIdentifier(ortRunId, taggedId.toCoordinates()) should beEmpty()
            }
        }

        "A package with a VCS path" should {
            // ORT would return the findings below the VCS path and the license files in the root of the repository:
            // "Apache-2.0" and "MIT" for the first module, and "Apache-2.0" and "GPL-2.0-only" for the second one.
            "have no detected licenses" {
                service.getDetectedLicensesForIdentifier(ortRunId, moduleAId.toCoordinates()) should beEmpty()
                service.getDetectedLicensesForIdentifier(ortRunId, moduleBId.toCoordinates()) should beEmpty()
            }
        }

        "A package with a sub-repository" should {
            // ORT would also return "Zlib", for the path "vendor/lib/zlib.h".
            "have only the licenses found in the root repository" {
                service.getDetectedLicensesForIdentifier(ortRunId, nestedId.toCoordinates()) should
                    containExactly("MIT")

                service.getLicenseFindingsForRun(ortRunId, "Zlib", nestedId.toCoordinates(), sortBy("path"))
                    .data should beEmpty()
            }
        }

        "A package with a finding matching an ignore pattern" should {
            // ORT would only return "MIT", as the path of the "Apache-2.0" finding matches an ignore pattern.
            "have the license of the ignored finding" {
                service.getDetectedLicensesForIdentifier(ortRunId, ignoredId.toCoordinates()) should
                    containExactly("Apache-2.0", "MIT")

                service.getLicenseFindingsForRun(ortRunId, "Apache-2.0", ignoredId.toCoordinates(), sortBy("path"))
                    .data should containExactly(
                        LicenseFinding("META-INF/DEPENDENCIES", 1, 5, 100f, "LicenseScanner 1.0.0")
                    )
            }
        }

        "The detected licenses of a run" should {
            // ORT would return "Apache-2.0" for 2 packages, "BSD-3-Clause" for 1 package, "GPL-2.0-only" for 1
            // package, "MIT" for 4 packages, and "Zlib" for 1 package.
            "count only the packages the findings are assigned to" {
                service.getDetectedLicensesForRun(ortRunId, sortBy("license"), null, null).data should
                    containExactly(
                        DetectedLicense("Apache-2.0", 1),
                        DetectedLicense("MIT", 3)
                    )
            }
        }
    }
}

private val fixedId = Identifier("Maven", "com.example", "fixed-revision", "1.0")
private val taggedId = Identifier("Maven", "com.example", "tag-revision", "1.0")
private val moduleAId = Identifier("Maven", "com.example", "module-a", "1.0")
private val moduleBId = Identifier("Maven", "com.example", "module-b", "1.0")
private val nestedId = Identifier("Maven", "com.example", "sub-repository", "1.0")
private val ignoredId = Identifier("Maven", "com.example", "ignored-path", "1.0")

private const val IGNORE_PATTERN = "**/META-INF/DEPENDENCIES"

private fun sortBy(field: String) =
    ListQueryParameters(sortFields = listOf(OrderField(field, OrderDirection.ASCENDING)))

private fun vcsInfo(name: String, revision: String, path: String = "") =
    VcsInfo(RepositoryType.GIT, "https://example.com/scm/$name.git", revision, path)

private data class AssignmentFinding(val license: String, val path: String, val startLine: Int, val endLine: Int)

/** Create the test data for an ORT run and return the ID of the run. */
private suspend fun seedAssignmentData(fixtures: Fixtures, db: Database): Long {
    val ortRun = fixtures.createOrtRun()
    val scannerJob = fixtures.createScannerJob(ortRun.id)
    val scannerRunId = fixtures.scannerRunRepository.create(scannerJob.id).id

    fixtures.scannerRunRepository.update(
        id = scannerRunId,
        startTime = Clock.System.now(),
        endTime = Clock.System.now(),
        environment = Environment.EMPTY,
        config = ScannerConfiguration(
            skipConcluded = false,
            skipExcluded = false,
            detectedLicenseMappings = emptyMap(),
            config = emptyMap(),
            ignorePatterns = listOf(IGNORE_PATTERN)
        ),
        scanners = emptyMap(),
        issues = emptyMap()
    )

    db.transaction {
        // A package with a fixed revision and without a VCS path. This is the only case in which the scanner worker
        // links the scan result of a repository to the package provenance.
        val fixedVcs = vcsInfo("fixed-revision", "1111111111111111111111111111111111111111")
        val fixedProvenance = createPackageProvenance(scannerRunId, fixedId, fixedVcs, fixedVcs.revision)
        createScanResult(
            scannerRunId,
            fixedVcs,
            linkedProvenance = fixedProvenance,
            AssignmentFinding("MIT", "LICENSE", 1, 20)
        )

        // A package with a tag revision. The scan result is stored for the resolved revision.
        val taggedVcs = vcsInfo("tag-revision", "v1.0.0")
        val taggedResolvedRevision = "2222222222222222222222222222222222222222"
        createPackageProvenance(scannerRunId, taggedId, taggedVcs, taggedResolvedRevision)
        createScanResult(
            scannerRunId,
            taggedVcs.copy(revision = taggedResolvedRevision),
            linkedProvenance = null,
            AssignmentFinding("BSD-3-Clause", "LICENSE", 1, 20)
        )

        // Two packages in different paths of the same repository. The scan result is stored for the whole
        // repository.
        val modulesVcs = vcsInfo("modules", "3333333333333333333333333333333333333333")
        createPackageProvenance(scannerRunId, moduleAId, modulesVcs.copy(path = "module-a"), modulesVcs.revision)
        createPackageProvenance(scannerRunId, moduleBId, modulesVcs.copy(path = "module-b"), modulesVcs.revision)
        createScanResult(
            scannerRunId,
            modulesVcs,
            linkedProvenance = null,
            AssignmentFinding("Apache-2.0", "LICENSE", 1, 20),
            AssignmentFinding("MIT", "module-a/src/a.c", 1, 3),
            AssignmentFinding("GPL-2.0-only", "module-b/src/b.c", 1, 3)
        )

        // A package with a sub-repository. The sub-repository has its own scan result with paths relative to the
        // sub-repository.
        val nestedVcs = vcsInfo("sub-repository", "4444444444444444444444444444444444444444")
        val subRepositoryVcs = vcsInfo("lib", "5555555555555555555555555555555555555555")
        val nestedProvenance = createPackageProvenance(scannerRunId, nestedId, nestedVcs, nestedVcs.revision)
        nestedProvenance.nestedProvenance = NestedProvenanceDao.new {
            rootVcs = VcsInfoDao.getOrPut(nestedVcs)
            rootResolvedRevision = nestedVcs.revision
            hasOnlyFixedRevisions = true
        }.also { nestedProvenanceDao ->
            NestedProvenanceSubRepositoryDao.new {
                this.nestedProvenance = nestedProvenanceDao
                vcs = VcsInfoDao.getOrPut(subRepositoryVcs)
                resolvedRevision = subRepositoryVcs.revision
                path = "vendor/lib"
            }
        }
        createScanResult(
            scannerRunId,
            nestedVcs,
            linkedProvenance = nestedProvenance,
            AssignmentFinding("MIT", "LICENSE", 1, 20)
        )
        createScanResult(
            scannerRunId,
            subRepositoryVcs,
            linkedProvenance = null,
            AssignmentFinding("Zlib", "zlib.h", 1, 10)
        )

        // A package with a finding in a path that matches the ignore pattern of the scanner run.
        val ignoredVcs = vcsInfo("ignored-path", "6666666666666666666666666666666666666666")
        val ignoredProvenance = createPackageProvenance(scannerRunId, ignoredId, ignoredVcs, ignoredVcs.revision)
        createScanResult(
            scannerRunId,
            ignoredVcs,
            linkedProvenance = ignoredProvenance,
            AssignmentFinding("MIT", "LICENSE", 1, 20),
            AssignmentFinding("Apache-2.0", "META-INF/DEPENDENCIES", 1, 5)
        )
    }

    return ortRun.id
}

/**
 * Create a package provenance for the given [identifier] and associate it with the scanner run. As in the scanner
 * worker, [vcs] is the VCS info of the package with the requested revision and the VCS path.
 */
private fun createPackageProvenance(
    scannerRunId: Long,
    identifier: Identifier,
    vcs: VcsInfo,
    resolvedRevision: String
): PackageProvenanceDao {
    val provenance = PackageProvenanceDao.new {
        this.identifier = IdentifierDao.getOrPut(identifier)
        this.vcs = VcsInfoDao.getOrPut(vcs)
        this.resolvedRevision = resolvedRevision
        this.clonedRevision = resolvedRevision
        this.isFixedRevision = true
    }

    ScannerRunsPackageProvenancesTable.insertIfNotExists(scannerRunId, provenance.id.value)

    return provenance
}

/**
 * Create a scan result with the given [findings] for the repository [vcs], which has the resolved revision, and
 * associate it with the scanner run. Link it to [linkedProvenance] if the scanner worker would do so.
 */
private fun createScanResult(
    scannerRunId: Long,
    vcs: VcsInfo,
    linkedProvenance: PackageProvenanceDao?,
    vararg findings: AssignmentFinding
) {
    val scanSummary = ScanSummaryDao.new {
        startTime = Clock.System.now()
        endTime = Clock.System.now()
        hash = "assignment-${vcs.url}"
    }

    findings.forEach { finding ->
        LicenseFindingDao.new {
            this.scanSummary = scanSummary
            license = finding.license
            path = finding.path
            startLine = finding.startLine
            endLine = finding.endLine
            score = 100f
        }
    }

    val scanResult = ScanResultDao.new {
        vcsType = vcs.type.name
        vcsUrl = vcs.url
        vcsRevision = vcs.revision
        this.scanSummary = scanSummary
        scannerName = "LicenseScanner"
        scannerVersion = "1.0.0"
        scannerConfiguration = "default"
    }

    ScannerRunsScanResultsTable.insertIfNotExists(scannerRunId, scanResult.id.value)

    linkedProvenance?.let {
        ScanResultPackageProvenancesTable.insertIfNotExists(scanResult.id.value, it.id.value)
    }
}
