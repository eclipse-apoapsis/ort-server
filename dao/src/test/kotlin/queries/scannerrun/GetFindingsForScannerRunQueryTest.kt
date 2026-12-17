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

package org.eclipse.apoapsis.ortserver.dao.queries.scannerrun

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.should

import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.AdditionalScanResultData
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ArtifactProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.CopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.KnownProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.RepositoryProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class GetFindingsForScannerRunQueryTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    val scanner = ScannerDetail("ScanCode", "32.0.0", "config")

    val artifactProvenance = ArtifactProvenance(
        RemoteArtifact("https://example.com/package-1.0.tar.gz", "1111111111111111111111111111111111111111", "SHA-1")
    )

    val repositoryProvenance = "2222222222222222222222222222222222222222".let { revision ->
        RepositoryProvenance(VcsInfo(RepositoryType.GIT, "https://example.com/package.git", revision, ""), revision)
    }

    val licenseFinding = LicenseFinding("MIT", TextLocation("LICENSE", 1, 20), 100f)
    val licenseFindingWithoutScore = LicenseFinding("Apache-2.0", TextLocation("src/main.c", 2, 3), null)
    val copyrightFinding = CopyrightFinding("Copyright (C) Example", TextLocation("LICENSE", 1, 1))

    suspend fun createScannerRun(): Long {
        val ortRun = dbExtension.fixtures.createOrtRun()
        val scannerJob = dbExtension.fixtures.createScannerJob(ortRun.id)

        return dbExtension.fixtures.scannerRunRepository.create(scannerJob.id).id
    }

    /**
     * Create a scan result for the given [provenance] with the given findings, associate it with the scanner run, and
     * return the expected result of the query. Multiple scan results for the same provenance can only be created with
     * different [additionalData].
     */
    fun createScanResult(
        scannerRunId: Long,
        provenance: KnownProvenance,
        licenseFindings: List<LicenseFinding> = emptyList(),
        copyrightFindings: List<CopyrightFinding> = emptyList(),
        scanEndTime: Instant = Clock.System.now(),
        additionalData: Map<String, String>? = null
    ): ScanResultFindings {
        val scanSummary = ScanSummaryDao.new {
            startTime = scanEndTime
            endTime = scanEndTime
            hash = "hash-$scannerRunId-${provenance.hashCode()}"
        }

        val licenseFindingsById = licenseFindings.associateBy { finding ->
            LicenseFindingDao.new {
                this.scanSummary = scanSummary
                license = finding.spdxLicense
                path = finding.location.path
                startLine = finding.location.startLine
                endLine = finding.location.endLine
                score = finding.score
            }.id.value
        }

        val copyrightFindingsById = copyrightFindings.associateBy { finding ->
            CopyrightFindingDao.new {
                this.scanSummary = scanSummary
                statement = finding.statement
                path = finding.location.path
                startLine = finding.location.startLine
                endLine = finding.location.endLine
            }.id.value
        }

        val scanResult = ScanResultDao.new {
            when (provenance) {
                is ArtifactProvenance -> {
                    artifactUrl = provenance.sourceArtifact.url
                    artifactHash = provenance.sourceArtifact.hashValue
                    artifactHashAlgorithm = provenance.sourceArtifact.hashAlgorithm
                }

                is RepositoryProvenance -> {
                    vcsType = provenance.vcsInfo.type.name
                    vcsUrl = provenance.vcsInfo.url
                    vcsRevision = provenance.resolvedRevision
                }
            }

            this.scanSummary = scanSummary
            scannerName = scanner.name
            scannerVersion = scanner.version
            scannerConfiguration = scanner.configuration
            additionalScanResultData = additionalData?.let { AdditionalScanResultData(it) }
        }

        ScannerRunsScanResultsTable.insertIfNotExists(scannerRunId, scanResult.id.value)

        return ScanResultFindings(scanResult.id.value, provenance, scanner, licenseFindingsById, copyrightFindingsById)
    }

    "execute" should {
        "return the findings of all scan results of the scanner run with their IDs" {
            val scannerRunId = createScannerRun()

            val (expectedResults, results) = dbExtension.db.transaction {
                val expectedResults = listOf(
                    createScanResult(
                        scannerRunId,
                        artifactProvenance,
                        listOf(licenseFinding, licenseFindingWithoutScore),
                        listOf(copyrightFinding)
                    ),
                    createScanResult(scannerRunId, repositoryProvenance, listOf(licenseFinding))
                )

                expectedResults to GetFindingsForScannerRunQuery(scannerRunId).execute()
            }

            results should containExactlyInAnyOrder(expectedResults)
        }

        "return scan results without findings" {
            val scannerRunId = createScannerRun()

            val (expectedResult, results) = dbExtension.db.transaction {
                createScanResult(scannerRunId, artifactProvenance) to
                    GetFindingsForScannerRunQuery(scannerRunId).execute()
            }

            results should containExactlyInAnyOrder(expectedResult)
        }

        "return only the findings of the newest scan result for the same provenance and scanner" {
            val scannerRunId = createScannerRun()
            val endTime = Instant.parse("2026-01-01T12:00:00Z")

            val (expectedResult, results) = dbExtension.db.transaction {
                val newestResult = createScanResult(
                    scannerRunId,
                    artifactProvenance,
                    listOf(licenseFinding),
                    scanEndTime = endTime,
                    additionalData = mapOf("key" to "newest")
                )

                // The older result is stored last, so that the results are not told apart by the order they were
                // stored in.
                createScanResult(
                    scannerRunId,
                    artifactProvenance,
                    listOf(licenseFindingWithoutScore),
                    listOf(copyrightFinding),
                    scanEndTime = endTime - 1.days,
                    additionalData = mapOf("key" to "older")
                )

                newestResult to GetFindingsForScannerRunQuery(scannerRunId).execute()
            }

            results should containExactlyInAnyOrder(expectedResult)
        }

        "not return the findings of other scanner runs" {
            val scannerRunId = createScannerRun()
            val otherScannerRunId = createScannerRun()

            val results = dbExtension.db.transaction {
                createScanResult(
                    otherScannerRunId,
                    artifactProvenance,
                    listOf(licenseFinding),
                    listOf(copyrightFinding)
                )

                GetFindingsForScannerRunQuery(scannerRunId).execute()
            }

            results should beEmpty()
        }
    }
})
