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

package org.eclipse.apoapsis.ortserver.workers.scanner

import com.github.michaelbull.result.Ok

import io.kotest.assertions.AssertionErrorBuilder
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.maps.beEmpty
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.slot

import java.io.ByteArrayInputStream
import java.io.File
import java.time.Instant

import kotlin.time.Clock
import kotlin.time.toKotlinInstant

import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionService
import org.eclipse.apoapsis.ortserver.config.ConfigManager
import org.eclipse.apoapsis.ortserver.dao.queries.scannerrun.ScanResultFindings
import org.eclipse.apoapsis.ortserver.dao.test.mockkTransaction
import org.eclipse.apoapsis.ortserver.model.Hierarchy
import org.eclipse.apoapsis.ortserver.model.JobStatus
import org.eclipse.apoapsis.ortserver.model.OrtRun
import org.eclipse.apoapsis.ortserver.model.ScannerJob
import org.eclipse.apoapsis.ortserver.model.ScannerJobConfiguration
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedConfiguration
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedItemsResult
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerRun
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFileFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.CopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.KnownProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation
import org.eclipse.apoapsis.ortserver.services.ortrun.OrtRunService
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt
import org.eclipse.apoapsis.ortserver.shared.orttestdata.OrtTestData
import org.eclipse.apoapsis.ortserver.shared.orttestdata.OrtTestData.issue
import org.eclipse.apoapsis.ortserver.shared.orttestdata.OrtTestData.pkgIdentifier
import org.eclipse.apoapsis.ortserver.shared.orttestdata.OrtTestData.providerIssue
import org.eclipse.apoapsis.ortserver.workers.common.RunResult
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContext
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContextFactory
import org.eclipse.apoapsis.ortserver.workers.common.env.EnvironmentService

import org.ossreviewtoolkit.model.ArtifactProvenance
import org.ossreviewtoolkit.model.Identifier
import org.ossreviewtoolkit.model.Issue as OrtIssue
import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.Provenance
import org.ossreviewtoolkit.model.ProvenanceResolutionResult
import org.ossreviewtoolkit.model.RepositoryProvenance
import org.ossreviewtoolkit.model.ScanResult
import org.ossreviewtoolkit.model.ScanSummary
import org.ossreviewtoolkit.model.ScannerRun
import org.ossreviewtoolkit.model.Severity
import org.ossreviewtoolkit.model.VcsInfo
import org.ossreviewtoolkit.model.VcsType
import org.ossreviewtoolkit.model.config.IssueResolution
import org.ossreviewtoolkit.model.config.IssueResolutionReason
import org.ossreviewtoolkit.model.config.Resolutions

private const val ORT_SERVER_MAPPINGS_FILE = "org.eclipse.apoapsis.ortserver.services.ortrun.OrtServerMappingsKt"

private const val SCANNER_JOB_ID = 1L
private const val ORGANIZATION_ID = 1L
private const val REPOSITORY_ID = 1L
private const val ORT_RUN_ID = 12L
private const val TRACE_ID = "42"

private val scannerJob = ScannerJob(
    id = SCANNER_JOB_ID,
    ortRunId = ORT_RUN_ID,
    createdAt = Clock.System.now(),
    startedAt = Clock.System.now(),
    finishedAt = null,
    configuration = ScannerJobConfiguration(),
    status = JobStatus.CREATED,
    errorMessage = null
)

@Suppress("LargeClass")
class ScannerWorkerTest : StringSpec({
    "A project should be scanned successfully" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getScanResultFindings(any()) } returns emptyList()
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }

        val contextFactory = mockContextFactory(context)

        val ortIdentifier = Identifier("type", "namespace", "name", "version")
        val mappedIdentifier = org.eclipse.apoapsis.ortserver.model.runs.Identifier(
            ortIdentifier.type,
            ortIdentifier.namespace,
            ortIdentifier.name,
            ortIdentifier.version
        )

        val provenance = mockk<ArtifactProvenance>(relaxed = true)
        val ortScannerRun = ScannerRun.EMPTY.copy(
            scanners = mapOf(ortIdentifier to setOf("scanner1", "scanner2")),
            scanResults = setOf(
                ScanResult(
                    provenance = provenance,
                    scanner = mockk(relaxed = true),
                    summary = ScanSummary(
                        startTime = Instant.now(),
                        endTime = Instant.now(),
                        issues = emptyList()
                    )
                )
            ),
            provenances = setOf(
                ProvenanceResolutionResult(packageProvenance = provenance, id = ortIdentifier)
            )
        )
        val issue = OrtIssue(
            timestamp = Instant.now(),
            source = "TestScanner",
            message = "Test hint message",
            severity = Severity.HINT,
            affectedPath = "test/path"
        )
        val issuesMap = mapOf<Provenance, Set<OrtIssue>>(provenance to setOf(issue))

        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(ortScannerRun, issuesMap)
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(SCANNER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success

            val slotScannerRun = slot<org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerRun>()
            coVerify(exactly = 1) { ortRunService.finalizeScannerRun(capture(slotScannerRun), any()) }
            slotScannerRun.captured.scanners shouldBe mapOf(mappedIdentifier to setOf("scanner1", "scanner2"))

            coVerify { environmentService.setupAuthenticationForCurrentRun(context) }
        }
    }

    "Issues should be stored correctly" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getScanResultFindings(any()) } returns emptyList()
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }

        val contextFactory = mockContextFactory(context)

        val provenance1 = mockk<ArtifactProvenance>(relaxed = true)
        val provenance2 = mockk<RepositoryProvenance>(relaxed = true)
        val provenance3 = mockk<RepositoryProvenance>(relaxed = true)
        val ortIdentifier1 = Identifier("type", "namespace", "name", "version")
        val ortIdentifier2 = Identifier("type2", "namespace2", "name2", "version2")
        val ortIdentifier3 = Identifier("type3", "namespace3", "name3", "version3")
        val ortIssue1 = OrtIssue(
            timestamp = Instant.now(),
            source = "TestScanner",
            message = "Test message",
            severity = Severity.WARNING,
            affectedPath = "test/path"
        )
        val ortIssue2 = OrtIssue(
            timestamp = Instant.now(),
            source = "TestScanner2",
            message = "Test message 2",
            severity = Severity.ERROR,
            affectedPath = "test/path"
        )
        val ortIssue3 = OrtIssue(
            timestamp = Instant.now(),
            source = "TestScanner3",
            message = "Test message 3",
            severity = Severity.HINT,
            affectedPath = "test/path"
        )
        val ortIssue4 = OrtIssue(
            timestamp = Instant.now(),
            source = "TestScanner4",
            message = "Test message 4",
            severity = Severity.HINT,
            affectedPath = "test/path2"
        )
        val provenanceResolutionIssue = OrtIssue(
            timestamp = Instant.now(),
            source = "Scanner",
            message = "Could not resolve provenance.",
            severity = Severity.ERROR
        )
        val nestedResolutionIssue = OrtIssue(
            timestamp = Instant.now(),
            source = "Scanner",
            message = "Could not resolve nested provenance.",
            severity = Severity.ERROR
        )
        val scanResult1 = ScanResult(
            provenance = provenance1,
            scanner = mockk(relaxed = true),
            summary = ScanSummary(
                startTime = Instant.now(),
                endTime = Instant.now(),
                issues = listOf(ortIssue1)
            )
        )
        val scanResult2 = ScanResult(
            provenance = provenance2,
            scanner = mockk(relaxed = true),
            summary = ScanSummary(
                startTime = Instant.now(),
                endTime = Instant.now(),
                issues = listOf(ortIssue2, ortIssue3)
            )
        )
        val scanResult3 = ScanResult(
            provenance = provenance3,
            scanner = mockk(relaxed = true),
            summary = ScanSummary(
                startTime = Instant.now(),
                endTime = Instant.now(),
                issues = listOf(ortIssue4)
            )
        )
        val ortScannerRun = mockk<ScannerRun>(relaxed = true) {
            every { scanners } returns mapOf(
                ortIdentifier1 to setOf("scanner1", "scanner2"),
                ortIdentifier2 to setOf("scanner3")
            )
            every { scanResults } returns setOf(scanResult1, scanResult2)
            every { getAllScanResults() } returns mapOf(
                ortIdentifier1 to listOf(scanResult1),
                ortIdentifier2 to listOf(scanResult2, scanResult3)
            )
            every { provenances } returns setOf(
                ProvenanceResolutionResult(
                    id = ortIdentifier1,
                    packageProvenance = provenance1
                ),
                ProvenanceResolutionResult(
                    id = ortIdentifier2,
                    packageProvenanceResolutionIssue = provenanceResolutionIssue
                ),
                ProvenanceResolutionResult(
                    id = ortIdentifier3,
                    packageProvenance = provenance2,
                    nestedProvenanceResolutionIssue = nestedResolutionIssue
                )
            )
        }
        val scannerIssuesMap = mapOf<Provenance, Set<OrtIssue>>(
            provenance1 to setOf(ortIssue1, ortIssue2),
            provenance2 to setOf(ortIssue2, ortIssue3),
            provenance3 to setOf(ortIssue4, ortIssue2)
        )

        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(ortScannerRun, scannerIssuesMap)
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(SCANNER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.FinishedWithIssues

            val slotScannerRun = slot<org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerRun>()
            val slotIssues = slot<Collection<Issue>>()
            coVerify(exactly = 1) {
                ortRunService.finalizeScannerRun(capture(slotScannerRun), capture(slotIssues))
            }
            slotScannerRun.captured.scanners shouldBe mapOf(
                ortIdentifier1.mapToModel() to setOf("scanner1", "scanner2"),
                ortIdentifier2.mapToModel() to setOf("scanner3")
            )

            val identifier1 = ortIdentifier1.mapToModel()
            val identifier2 = ortIdentifier2.mapToModel()
            val expectedIssues = listOf(
                ortIssue1,
                ortIssue2,
                ortIssue2,
                ortIssue3,
                ortIssue4,
                provenanceResolutionIssue,
                nestedResolutionIssue
            )
                .zip(
                    listOf(
                        identifier1,
                        identifier1,
                        identifier2,
                        identifier2,
                        identifier2,
                        identifier2,
                        ortIdentifier3.mapToModel()
                    )
                )
                .map { (issue, identifier) ->
                    Issue(
                        timestamp = issue.timestamp.toKotlinInstant(),
                        source = issue.source,
                        message = issue.message,
                        severity = issue.severity.mapToModel(),
                        affectedPath = issue.affectedPath,
                        identifier = identifier,
                        worker = "scanner"
                    )
                }
            slotIssues.captured shouldContainExactlyInAnyOrder expectedIssues

            coVerify { environmentService.setupAuthenticationForCurrentRun(context) }
        }
    }

    "A failure result should be returned in case of an error" {
        val textException = IllegalStateException("Test exception")
        val ortRunService = mockk<OrtRunService> {
            coEvery { getScannerJob(any()) } throws textException
        }

        val worker = ScannerWorker(
            mockk(),
            mockk(),
            ortRunService,
            mockk(),
            mockk(),
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            when (val result = worker.run(SCANNER_JOB_ID, TRACE_ID)) {
                is RunResult.Failed -> result.error shouldBe textException
                else -> AssertionErrorBuilder.fail("Unexpected result: $result")
            }
        }
    }

    "A 'finished with issues' result should be returned if the scanner run finished with unresolved issues" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getScanResultFindings(any()) } returns emptyList()
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }

        val contextFactory = mockContextFactory(context)

        val provenance: Provenance =
            OrtTestData.scannerRun.provenances.firstNotNullOf(ProvenanceResolutionResult::packageProvenance)
        val issue = OrtIssue(
            timestamp = Instant.now(),
            source = "TestScanner",
            message = "Test message",
            severity = Severity.WARNING,
            affectedPath = "test/path"
        )
        val issuesMap = mapOf(provenance to setOf(issue))
        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(OrtTestData.scannerRun, issuesMap)
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(SCANNER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.FinishedWithIssues
        }
    }

    "A 'Success' result should be returned if the scanner run finished with resolved issues" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }
        val ortResult = OrtTestData.result

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns ortResult

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getScanResultFindings(any()) } returns emptyList()
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }

        val contextFactory = mockContextFactory(context)

        val provenance: Provenance =
            OrtTestData.scannerRun.provenances.firstNotNullOf(ProvenanceResolutionResult::packageProvenance)

        val scannerIssuesMap = mapOf(provenance to setOf(issue))
        val run = OrtTestData.scannerRun.copy(
            provenances = OrtTestData.scannerRun.provenances + ProvenanceResolutionResult(
                id = pkgIdentifier.copy(version = "version2"),
                packageProvenanceResolutionIssue = providerIssue
            )
        )
        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(run, scannerIssuesMap)
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(SCANNER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success
        }
    }

    "Resolved items should be stored for scanner issues" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        val scannerIssue = OrtIssue(
            timestamp = Instant.now(),
            source = "TestScanner",
            message = "Scanner issue",
            severity = Severity.ERROR,
            affectedPath = "test/path"
        )

        val ortResult = OrtResult.EMPTY.copy(
            repository = OrtResult.EMPTY.repository.copy(
                config = OrtResult.EMPTY.repository.config.copy(
                    resolutions = Resolutions(
                        issues = listOf(
                            IssueResolution(
                                message = scannerIssue.message,
                                reason = IssueResolutionReason.CANT_FIX_ISSUE,
                                comment = "Scanner resolution."
                            )
                        )
                    )
                )
            )
        )

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns ortResult

        val resolvedItemsSlot = slot<ResolvedItemsResult>()

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getScanResultFindings(any()) } returns emptyList()
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), capture(resolvedItemsSlot)) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }

        val contextFactory = mockContextFactory(context)

        val provenance = mockk<ArtifactProvenance>(relaxed = true)
        val ortIdentifier = Identifier("type", "namespace", "name", "version")
        val ortScannerRun = ScannerRun.EMPTY.copy(
            scanners = mapOf(ortIdentifier to setOf("scanner1")),
            scanResults = setOf(
                ScanResult(
                    provenance = provenance,
                    scanner = mockk(relaxed = true),
                    summary = ScanSummary(
                        startTime = Instant.now(),
                        endTime = Instant.now(),
                        issues = emptyList()
                    )
                )
            ),
            provenances = setOf(
                ProvenanceResolutionResult(packageProvenance = provenance, id = ortIdentifier)
            )
        )
        val issuesMap = mapOf<Provenance, Set<OrtIssue>>(provenance to setOf(scannerIssue))

        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(ortScannerRun, issuesMap)
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(SCANNER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success

            val resolvedIssue = resolvedItemsSlot.captured.issues.keys.single()
            resolvedIssue.message shouldBe scannerIssue.message
            resolvedIssue.source shouldBe scannerIssue.source
            resolvedIssue.severity.name shouldBe scannerIssue.severity.name
        }
    }

    "Resolved items should be stored even if no resolutions match for scanner issues" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        val scannerIssue = OrtIssue(
            timestamp = Instant.now(),
            source = "TestScanner",
            message = "Unresolved scanner issue",
            severity = Severity.ERROR,
            affectedPath = "test/path"
        )

        val emptyResolutionsYaml = """
            ---
            issues: []
            rule_violations: []
            vulnerabilities: []
        """.trimIndent()

        val ortResult = OrtResult.EMPTY.copy(
            repository = OrtResult.EMPTY.repository.copy(
                config = OrtResult.EMPTY.repository.config.copy(
                    resolutions = Resolutions()
                )
            )
        )

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns ortResult

        val resolvedItemsSlot = slot<ResolvedItemsResult>()

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getScanResultFindings(any()) } returns emptyList()
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), capture(resolvedItemsSlot)) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockk<ConfigManager> {
                coEvery { getFile(any(), any()) } returns ByteArrayInputStream(emptyResolutionsYaml.toByteArray())
            }
            every { this@mockk.ortRun } returns ortRun
        }

        val contextFactory = mockContextFactory(context)

        val provenance = mockk<ArtifactProvenance>(relaxed = true)
        val ortIdentifier = Identifier("type", "namespace", "name", "version")
        val ortScannerRun = ScannerRun.EMPTY.copy(
            scanners = mapOf(ortIdentifier to setOf("scanner1")),
            scanResults = setOf(
                ScanResult(
                    provenance = provenance,
                    scanner = mockk(relaxed = true),
                    summary = ScanSummary(
                        startTime = Instant.now(),
                        endTime = Instant.now(),
                        issues = emptyList()
                    )
                )
            ),
            provenances = setOf(
                ProvenanceResolutionResult(packageProvenance = provenance, id = ortIdentifier)
            )
        )
        val issuesMap = mapOf<Provenance, Set<OrtIssue>>(provenance to setOf(scannerIssue))

        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(ortScannerRun, issuesMap)
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(SCANNER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.FinishedWithIssues
            resolvedItemsSlot.captured.issues should beEmpty()
        }
    }

    "An ignore result should be returned for an invalid job" {
        val invalidJob = scannerJob.copy(status = JobStatus.FINISHED)
        val ortRunService = mockk<OrtRunService> {
            coEvery { getScannerJob(any()) } returns invalidJob
        }

        val worker = ScannerWorker(
            mockk(),
            mockk(),
            ortRunService,
            mockk(),
            mockk(),
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(SCANNER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Ignored
        }
    }
    "The files with the findings resolved by ORT should be stored" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortIdentifier = Identifier("type", "namespace", "name", "version")
        val provenance = RepositoryProvenance(
            VcsInfo(VcsType.GIT, "https://example.com/repo.git", "0000000000000000000000000000000000000000"),
            "0000000000000000000000000000000000000000"
        )
        val ortScannerRun = ScannerRun.EMPTY.copy(
            scanners = mapOf(ortIdentifier to setOf("scanner")),
            provenances = setOf(ProvenanceResolutionResult(packageProvenance = provenance, id = ortIdentifier))
        )

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getScanResultFindings(scannerJob.id) } returns listOf(
                ScanResultFindings(
                    scanResultId = 3L,
                    provenance = provenance.mapToModel() as KnownProvenance,
                    scanner = ScannerDetail("scanner", "1.0.0", "config"),
                    licenseFindings = mapOf(1L to LicenseFinding("MIT", TextLocation("LICENSE", 1, 2), 100f)),
                    copyrightFindings = mapOf(2L to CopyrightFinding("Copyright", TextLocation("LICENSE", 1, 1)))
                )
            )
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }

        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(ortScannerRun, emptyMap())
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            mockContextFactory(context),
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            worker.run(SCANNER_JOB_ID, TRACE_ID) shouldBe RunResult.Success

            coVerify(exactly = 1) {
                ortRunService.getFileLists(setOf(provenance))
                ortRunService.storeResolvedLicenseExpressions(ORT_RUN_ID, mapOf("MIT" to setOf("MIT")))
                ortRunService.storeResolvedFiles(
                    ORT_RUN_ID,
                    listOf(
                        ResolvedFile(
                            identifier = ortIdentifier.mapToModel(),
                            subRepositoryPath = "",
                            path = "LICENSE",
                            sha1 = null,
                            sha1git = null,
                            licenseFindings = setOf(ResolvedFileFinding(findingId = 1L, scanResultId = 3L)),
                            copyrightFindings = setOf(ResolvedFileFinding(findingId = 2L, scanResultId = 3L))
                        )
                    )
                )
            }
        }
    }

    "The scanner job should not fail if the files with findings cannot be resolved" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortIdentifier = Identifier("type", "namespace", "name", "version")
        val provenance = RepositoryProvenance(
            VcsInfo(VcsType.GIT, "https://example.com/repo.git", "0000000000000000000000000000000000000000"),
            "0000000000000000000000000000000000000000"
        )
        val ortScannerRun = ScannerRun.EMPTY.copy(
            scanners = mapOf(ortIdentifier to setOf("scanner")),
            provenances = setOf(ProvenanceResolutionResult(packageProvenance = provenance, id = ortIdentifier))
        )

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getScanResultFindings(any()) } throws IllegalStateException("Test exception.")
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }

        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(ortScannerRun, emptyMap())
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            mockContextFactory(context),
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            worker.run(SCANNER_JOB_ID, TRACE_ID) shouldBe RunResult.Success

            coVerify(exactly = 1) { ortRunService.finalizeScannerRun(any(), any()) }
            coVerify(exactly = 0) { ortRunService.storeResolvedFiles(any(), any()) }
            coVerify(exactly = 0) { ortRunService.storeResolvedLicenseExpressions(any(), any()) }
        }
    }

    "The scanner job should not fail if the files with findings cannot be stored" {
        val analyzerRun = mockk<AnalyzerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortIdentifier = Identifier("type", "namespace", "name", "version")
        val provenance = RepositoryProvenance(
            VcsInfo(VcsType.GIT, "https://example.com/repo.git", "0000000000000000000000000000000000000000"),
            "0000000000000000000000000000000000000000"
        )
        val ortScannerRun = ScannerRun.EMPTY.copy(
            scanners = mapOf(ortIdentifier to setOf("scanner")),
            provenances = setOf(ProvenanceResolutionResult(packageProvenance = provenance, id = ortIdentifier))
        )

        val ortRunService = mockk<OrtRunService> {
            coEvery { createScannerRun(any()) } returns mockk {
                every { id } returns scannerJob.id
            }
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getOrtRun(any()) } returns ortRun
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerJob(any()) } returns scannerJob
            coEvery { finalizeScannerRun(any(), any()) } returns mockk()
            coEvery { getFileLists(any()) } returns emptyList()
            coEvery { getScanResultFindings(any()) } returns emptyList()
            coEvery { storeResolvedFiles(any(), any()) } throws IllegalStateException("Test exception.")
            coEvery { startScannerJob(any()) } returns scannerJob
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }

        val runner = mockk<ScannerRunner> {
            coEvery { run(context, any(), any(), any()) } returns OrtScannerResult(ortScannerRun, emptyMap())
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val worker = ScannerWorker(
            mockk(),
            runner,
            ortRunService,
            mockContextFactory(context),
            environmentService,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            worker.run(SCANNER_JOB_ID, TRACE_ID) shouldBe RunResult.Success

            coVerify(exactly = 1) { ortRunService.finalizeScannerRun(any(), any()) }
            coVerify(exactly = 1) { ortRunService.storeResolvedFiles(any(), any()) }
        }
    }
})

/** Create a mock [WorkerContextFactory] and prepare it to return the given [context]. */
private fun mockContextFactory(context: WorkerContext = mockk()): WorkerContextFactory {
    val slot = slot<suspend (WorkerContext) -> RunResult>()
    return mockk {
        coEvery { withContext(ORT_RUN_ID, capture(slot)) } coAnswers {
            slot.captured(context)
        }
    }
}

private fun mockConfigManager() = mockk<ConfigManager> {
    coEvery { getFile(any(), any()) } returns
            File("src/test/resources/resolutions.yml").inputStream()
}

private fun mockIssueResolutionService() = mockk<IssueResolutionService> {
    coEvery { getResolutionsForRepository(any()) } returns Ok(emptyList())
}
