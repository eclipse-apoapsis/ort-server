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

package org.eclipse.apoapsis.ortserver.workers.reporter

import com.github.michaelbull.result.Ok

import io.kotest.assertions.AssertionErrorBuilder
import io.kotest.core.spec.style.StringSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.collections.containExactlyInAnyOrder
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
import io.mockk.unmockkAll

import java.io.File

import kotlin.time.Clock
import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionService
import org.eclipse.apoapsis.ortserver.config.ConfigManager
import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.dao.test.mockkTransaction
import org.eclipse.apoapsis.ortserver.model.EvaluatorJob
import org.eclipse.apoapsis.ortserver.model.EvaluatorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.Hierarchy
import org.eclipse.apoapsis.ortserver.model.JobStatus
import org.eclipse.apoapsis.ortserver.model.OrtRun
import org.eclipse.apoapsis.ortserver.model.ReporterJob
import org.eclipse.apoapsis.ortserver.model.ReporterJobConfiguration
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedConfiguration
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedItemsResult
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerRun
import org.eclipse.apoapsis.ortserver.model.runs.EvaluatorRun
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorRun
import org.eclipse.apoapsis.ortserver.model.runs.reporter.Report
import org.eclipse.apoapsis.ortserver.model.runs.reporter.ReporterRun
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerRun
import org.eclipse.apoapsis.ortserver.services.ortrun.OrtRunService
import org.eclipse.apoapsis.ortserver.services.ortrun.ResolvedFindingLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt
import org.eclipse.apoapsis.ortserver.shared.orttestdata.OrtTestData
import org.eclipse.apoapsis.ortserver.workers.common.RunResult
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContext
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContextFactory
import org.eclipse.apoapsis.ortserver.workers.common.env.EnvironmentService

import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.Repository

private const val ORT_SERVER_MAPPINGS_FILE = "org.eclipse.apoapsis.ortserver.services.ortrun.OrtServerMappingsKt"

private const val ORGANIZATION_ID = 1L
private const val REPORTER_JOB_ID = 1L
private const val REPOSITORY_ID = 1L
private const val ORT_RUN_ID = 12L
private const val TRACE_ID = "42"

private val evaluatorJob = EvaluatorJob(
    id = 1L,
    ortRunId = ORT_RUN_ID,
    createdAt = Clock.System.now(),
    startedAt = Clock.System.now(),
    finishedAt = null,
    configuration = EvaluatorJobConfiguration(),
    status = JobStatus.CREATED,
    errorMessage = null
)

private val reporterJob = ReporterJob(
    id = REPORTER_JOB_ID,
    ortRunId = ORT_RUN_ID,
    createdAt = Clock.System.now(),
    startedAt = Clock.System.now(),
    finishedAt = null,
    configuration = ReporterJobConfiguration(formats = listOf("WebApp")),
    status = JobStatus.CREATED,
    errorMessage = null
)

@Suppress("LargeClass")
class ReporterWorkerTest : StringSpec({
    fun mockContext(): WorkerContext =
        mockk<WorkerContext>(relaxed = true) {
            every { configManager } returns mockConfigManager()
            every { createTempDir() } answers { tempdir() }
        }

    fun mockContextFactory(context: WorkerContext = mockContext()): WorkerContextFactory {
        val slot = slot<suspend (WorkerContext) -> RunResult>()
        return mockk {
            coEvery { withContext(ORT_RUN_ID, capture(slot)) } coAnswers {
                slot.captured(context)
            }
        }
    }

    beforeSpec {
        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
    }

    afterSpec {
        unmockkAll()
    }

    "Reports for a project should be created successfully" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val evaluatorRun = mockk<EvaluatorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { labels } returns mapOf("projectName" to "Test project")
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { evaluatorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtTestData.result

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(ortRun, failIfRepoInfoMissing = false) } returns OrtTestData.result
            coEvery { getAdvisorRunForOrtRun(ORT_RUN_ID) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(ORT_RUN_ID) } returns analyzerRun
            coEvery { getEvaluatorJobForOrtRun(ORT_RUN_ID) } returns evaluatorJob
            coEvery { getEvaluatorRunForOrtRun(ORT_RUN_ID) } returns evaluatorRun
            coEvery { getHierarchyForOrtRun(ORT_RUN_ID) } returns hierarchy
            coEvery { getOrtRepositoryInformation(ortRun) } returns mockk()
            coEvery { getOrtRun(ORT_RUN_ID) } returns ortRun
            coEvery { getReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { getResolvedConfiguration(ortRun) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(ORT_RUN_ID) } returns scannerRun
            coEvery { startReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { storeIssues(any(), any()) } just runs
            coEvery { storeReporterRun(any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val runnerResult = ReporterRunnerResult(
            reports = mapOf("report.html" to 12345L),
            resolvedPackageConfigurations = null,
            resolvedItems = null,
            resolvedPackageLicenses = null,
            resolvedProjectLicenses = null,
            issues = listOf(Issue(Clock.System.now(), "Test issue", "Test message", Severity.HINT)),
            issuesWithHowToFix = listOf(
                OrtTestData.issue.mapToModel().copy(howToFix = "Test guidance"),
                OrtTestData.providerIssue.mapToModel().copy(howToFix = null)
            )
        )
        coEvery { ortRunService.updateIssueHowToFixTexts(any(), any()) } returns 0

        val runner = mockk<ReporterRunner> {
            coEvery {
                run(any(), reporterJob.configuration, evaluatorJob.configuration, context)
            } returns runnerResult
        }

        val link = ReportDownloadLink("https://report.example.org/ap1/$ORT_RUN_ID/someToken", Instant.DISTANT_FUTURE)
        val linkGenerator = mockk<ReportDownloadLinkGenerator> {
            every { generateLink(ORT_RUN_ID) } returns link
        }

        val worker = ReporterWorker(
            contextFactory,
            mockk(),
            environmentService,
            runner,
            ortRunService,
            linkGenerator,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success
        }

        val slotReporterRun = slot<ReporterRun>()
        coVerify {
            ortRunService.storeReporterRun(capture(slotReporterRun))
            ortRunService.storeIssues(ORT_RUN_ID, runnerResult.issues)
            ortRunService.updateIssueHowToFixTexts(ORT_RUN_ID, runnerResult.issuesWithHowToFix)
            environmentService.setupAuthenticationForCurrentRun(context)
        }

        coVerify(exactly = 0) {
            ortRunService.storeResolvedPackageLicenses(any(), any())
            ortRunService.storeResolvedProjectLicenses(any(), any())
        }

        slotReporterRun.captured.reports should containExactlyInAnyOrder(
            Report("report.html", link.downloadLink, link.expirationTime, 12345L)
        )
    }

    "A failure result should be returned in case of an error" {
        val testException = IllegalStateException("Test exception")
        val ortRunService = mockk<OrtRunService> {
            coEvery { getReporterJob(any()) } throws testException
        }

        val worker = ReporterWorker(
            mockContextFactory(),
            mockk(),
            mockk(),
            mockk(),
            ortRunService,
            mockk(),
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            when (val result = worker.run(REPORTER_JOB_ID, TRACE_ID)) {
                is RunResult.Failed -> result.error shouldBe testException
                else -> AssertionErrorBuilder.fail("Unexpected result: $result")
            }
        }
    }

    "A 'success' result should be returned if the reporter run finished with resolved issues" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val evaluatorRun = mockk<EvaluatorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { labels } returns mapOf("projectName" to "Test project")
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { evaluatorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtTestData.result

        val ortRunService = mockk<OrtRunService> {
            coEvery { getAdvisorRunForOrtRun(ORT_RUN_ID) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(ORT_RUN_ID) } returns analyzerRun
            coEvery { getEvaluatorJobForOrtRun(ORT_RUN_ID) } returns evaluatorJob
            coEvery { getEvaluatorRunForOrtRun(ORT_RUN_ID) } returns evaluatorRun
            coEvery { getHierarchyForOrtRun(ORT_RUN_ID) } returns hierarchy
            coEvery { getOrtRepositoryInformation(ortRun) } returns mockk()
            coEvery { getOrtRun(ORT_RUN_ID) } returns ortRun
            coEvery { getReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { getResolvedConfiguration(ortRun) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(ORT_RUN_ID) } returns scannerRun
            coEvery { startReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { storeReporterRun(any()) } just runs
            coEvery { storeIssues(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
            coEvery { generateOrtResult(ortRun, failIfRepoInfoMissing = false) } returns OrtTestData.result
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val runnerResult = ReporterRunnerResult(
            reports = mapOf("report.html" to 12345L),
            resolvedPackageConfigurations = null,
            resolvedItems = null,
            resolvedPackageLicenses = null,
            resolvedProjectLicenses = null,
            issues = listOf(OrtTestData.issue.mapToModel())
        )
        coEvery { ortRunService.updateIssueHowToFixTexts(any(), any()) } returns 0

        val runner = mockk<ReporterRunner> {
            coEvery {
                run(any(), reporterJob.configuration, evaluatorJob.configuration, context)
            } returns runnerResult
        }

        val link = ReportDownloadLink("https://report.example.org/ap1/$ORT_RUN_ID/someToken", Instant.DISTANT_FUTURE)
        val linkGenerator = mockk<ReportDownloadLinkGenerator> {
            every { generateLink(ORT_RUN_ID) } returns link
        }

        val worker = ReporterWorker(
            contextFactory,
            mockk(),
            environmentService,
            runner,
            ortRunService,
            linkGenerator,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success
        }

        val slotReporterRun = slot<ReporterRun>()
        coVerify {
            ortRunService.storeReporterRun(capture(slotReporterRun))
            ortRunService.storeIssues(ORT_RUN_ID, runnerResult.issues)
            environmentService.setupAuthenticationForCurrentRun(context)
        }

        slotReporterRun.captured.reports should containExactlyInAnyOrder(
            Report("report.html", link.downloadLink, link.expirationTime, 12345L)
        )
    }

    "A 'finished with issues' result should be returned if the reporter run finished with unresolved issues" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val evaluatorRun = mockk<EvaluatorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { labels } returns mapOf("projectName" to "Test project")
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { evaluatorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtTestData.result

        val ortRunService = mockk<OrtRunService> {
            coEvery { getAdvisorRunForOrtRun(ORT_RUN_ID) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(ORT_RUN_ID) } returns analyzerRun
            coEvery { getEvaluatorJobForOrtRun(ORT_RUN_ID) } returns evaluatorJob
            coEvery { getEvaluatorRunForOrtRun(ORT_RUN_ID) } returns evaluatorRun
            coEvery { getHierarchyForOrtRun(ORT_RUN_ID) } returns hierarchy
            coEvery { getOrtRepositoryInformation(ortRun) } returns mockk()
            coEvery { getOrtRun(ORT_RUN_ID) } returns ortRun
            coEvery { getReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { getResolvedConfiguration(ortRun) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(ORT_RUN_ID) } returns scannerRun
            coEvery { startReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { storeReporterRun(any()) } just runs
            coEvery { storeIssues(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
            coEvery { generateOrtResult(ortRun, failIfRepoInfoMissing = false) } returns OrtTestData.result
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val runnerResult = ReporterRunnerResult(
            reports = mapOf("report.html" to 12345L),
            resolvedPackageConfigurations = null,
            resolvedItems = null,
            resolvedPackageLicenses = null,
            resolvedProjectLicenses = null,
            issues = listOf(Issue(Clock.System.now(), "Test issue", "Test message", Severity.ERROR))
        )
        coEvery { ortRunService.updateIssueHowToFixTexts(any(), any()) } returns 0

        val runner = mockk<ReporterRunner> {
            coEvery {
                run(any(), reporterJob.configuration, evaluatorJob.configuration, context)
            } returns runnerResult
        }

        val link = ReportDownloadLink("https://report.example.org/ap1/$ORT_RUN_ID/someToken", Instant.DISTANT_FUTURE)
        val linkGenerator = mockk<ReportDownloadLinkGenerator> {
            every { generateLink(ORT_RUN_ID) } returns link
        }

        val worker = ReporterWorker(
            contextFactory,
            mockk(),
            environmentService,
            runner,
            ortRunService,
            linkGenerator,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.FinishedWithIssues
        }

        val slotReporterRun = slot<ReporterRun>()
        coVerify {
            ortRunService.storeReporterRun(capture(slotReporterRun))
            ortRunService.storeIssues(ORT_RUN_ID, runnerResult.issues)
            environmentService.setupAuthenticationForCurrentRun(context)
        }

        slotReporterRun.captured.reports should containExactlyInAnyOrder(
            Report("report.html", link.downloadLink, link.expirationTime, 12345L)
        )
    }

    "storeResolvedItems should be called when resolvedItems is not null" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { labels } returns mapOf("projectName" to "Test project")
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtTestData.result

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(ortRun, failIfRepoInfoMissing = false) } returns OrtTestData.result
            coEvery { getAdvisorRunForOrtRun(ORT_RUN_ID) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(ORT_RUN_ID) } returns analyzerRun
            coEvery { getEvaluatorJobForOrtRun(ORT_RUN_ID) } returns null // No evaluator job
            coEvery { getResolvedFileFindings(ORT_RUN_ID) } returns null
            coEvery { getHierarchyForOrtRun(ORT_RUN_ID) } returns hierarchy
            coEvery { getOrtRepositoryInformation(ortRun) } returns mockk()
            coEvery { getOrtRun(ORT_RUN_ID) } returns ortRun
            coEvery { getReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { getResolvedConfiguration(ortRun) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(ORT_RUN_ID) } returns scannerRun
            coEvery { startReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { storeReporterRun(any()) } just runs
            coEvery { storeResolvedPackageConfigurations(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val resolvedItems = ResolvedItemsResult.EMPTY
        val runnerResult = ReporterRunnerResult(
            reports = mapOf("report.html" to 12345L),
            resolvedPackageConfigurations = emptyList(),
            resolvedItems = resolvedItems,
            resolvedPackageLicenses = null,
            resolvedProjectLicenses = null,
            issues = emptyList()
        )
        coEvery { ortRunService.updateIssueHowToFixTexts(any(), any()) } returns 0

        val runner = mockk<ReporterRunner> {
            coEvery {
                run(any(), reporterJob.configuration, null, context)
            } returns runnerResult
        }

        val link = ReportDownloadLink("https://report.example.org/ap1/$ORT_RUN_ID/someToken", Instant.DISTANT_FUTURE)
        val linkGenerator = mockk<ReportDownloadLinkGenerator> {
            every { generateLink(ORT_RUN_ID) } returns link
        }

        val worker = ReporterWorker(
            contextFactory,
            mockk(),
            environmentService,
            runner,
            ortRunService,
            linkGenerator,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success
        }

        coVerify {
            ortRunService.storeResolvedItems(ORT_RUN_ID, resolvedItems)
        }
    }

    "The licenses and finding data resolved by the reporter should be stored if no evaluator job is configured" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { labels } returns mapOf("projectName" to "Test project")
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtTestData.result

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(ortRun, failIfRepoInfoMissing = false) } returns OrtTestData.result
            coEvery { getAdvisorRunForOrtRun(ORT_RUN_ID) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(ORT_RUN_ID) } returns analyzerRun
            coEvery { getEvaluatorJobForOrtRun(ORT_RUN_ID) } returns null // No evaluator job
            coEvery { getResolvedFileFindings(ORT_RUN_ID) } returns null
            coEvery { getHierarchyForOrtRun(ORT_RUN_ID) } returns hierarchy
            coEvery { getOrtRepositoryInformation(ortRun) } returns mockk()
            coEvery { getOrtRun(ORT_RUN_ID) } returns ortRun
            coEvery { getReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { getResolvedConfiguration(ortRun) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(ORT_RUN_ID) } returns scannerRun
            coEvery { startReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { storeReporterRun(any()) } just runs
            coEvery { storeResolvedPackageConfigurations(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
            coEvery { storeResolvedPackageLicenses(any(), any()) } just runs
            coEvery { storeResolvedProjectLicenses(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val resolvedPackageLicenses = listOf(
            ResolvedLicenses(
                identifier = OrtTestData.pkgIdentifier.mapToModel(),
                concludedLicense = null,
                declaredLicense = "MIT",
                detectedLicense = null,
                effectiveLicense = "MIT",
                appliedLicenseChoices = emptyList()
            )
        )
        val resolvedProjectLicenses = listOf(
            ResolvedLicenses(
                identifier = OrtTestData.project.id.mapToModel(),
                concludedLicense = null,
                declaredLicense = "Apache-2.0",
                detectedLicense = null,
                effectiveLicense = "Apache-2.0",
                appliedLicenseChoices = emptyList()
            )
        )
        val resolvedFiles = listOf(
            ResolvedFileFindings(OrtTestData.pkgIdentifier.mapToModel(), "LICENSE", emptyMap(), emptyMap())
        )
        val findingConfigurations = listOf(
            ResolvedFindingConfigurations(
                identifier = OrtTestData.pkgIdentifier.mapToModel(),
                pathExcludes = mapOf("LICENSE" to setOf(PathExclude("LICENSE", "OTHER")))
            )
        )
        val findingLicenses = ResolvedFindingLicenses(
            licensesByExpression = mapOf("MIT" to setOf("MIT")),
            classifications = ResolvedLicenseClassifications(
                categories = setOf(ResolvedLicenseCategory("permissive")),
                categorizations = mapOf("MIT" to setOf("permissive"))
            )
        )
        val runnerResult = ReporterRunnerResult(
            reports = mapOf("report.html" to 12345L),
            resolvedPackageConfigurations = emptyList(),
            resolvedItems = null,
            resolvedPackageLicenses = resolvedPackageLicenses,
            resolvedProjectLicenses = resolvedProjectLicenses,
            issues = emptyList(),
            findingConfigurations = findingConfigurations,
            findingLicenses = findingLicenses
        )
        coEvery { ortRunService.getResolvedFileFindings(ORT_RUN_ID) } returns resolvedFiles
        coEvery { ortRunService.storeResolvedFindingConfigurations(any(), any()) } just runs
        coEvery { ortRunService.storeResolvedLicenseExpressions(any(), any()) } just runs
        coEvery { ortRunService.storeResolvedLicenseClassifications(any(), any()) } just runs
        coEvery { ortRunService.updateIssueHowToFixTexts(any(), any()) } returns 0

        val runner = mockk<ReporterRunner> {
            coEvery {
                run(any(), reporterJob.configuration, null, context, resolvedFiles)
            } returns runnerResult
        }

        val link = ReportDownloadLink("https://report.example.org/ap1/$ORT_RUN_ID/someToken", Instant.DISTANT_FUTURE)
        val linkGenerator = mockk<ReportDownloadLinkGenerator> {
            every { generateLink(ORT_RUN_ID) } returns link
        }

        val worker = ReporterWorker(
            contextFactory,
            mockk(),
            environmentService,
            runner,
            ortRunService,
            linkGenerator,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success
        }

        coVerify(exactly = 1) {
            ortRunService.storeResolvedPackageLicenses(ORT_RUN_ID, resolvedPackageLicenses)
            ortRunService.storeResolvedProjectLicenses(ORT_RUN_ID, resolvedProjectLicenses)
            ortRunService.storeResolvedFindingConfigurations(ORT_RUN_ID, findingConfigurations)
            ortRunService.storeResolvedLicenseExpressions(ORT_RUN_ID, findingLicenses.licensesByExpression)
            ortRunService.storeResolvedLicenseClassifications(ORT_RUN_ID, findingLicenses.classifications)
        }
    }

    "The reporter job should not fail if the configurations applied to the findings cannot be stored" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { labels } returns mapOf("projectName" to "Test project")
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtTestData.result

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(ortRun, failIfRepoInfoMissing = false) } returns OrtTestData.result
            coEvery { getAdvisorRunForOrtRun(ORT_RUN_ID) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(ORT_RUN_ID) } returns analyzerRun
            coEvery { getEvaluatorJobForOrtRun(ORT_RUN_ID) } returns null // No evaluator job
            coEvery { getResolvedFileFindings(ORT_RUN_ID) } returns null
            coEvery { getHierarchyForOrtRun(ORT_RUN_ID) } returns hierarchy
            coEvery { getOrtRepositoryInformation(ortRun) } returns mockk()
            coEvery { getOrtRun(ORT_RUN_ID) } returns ortRun
            coEvery { getReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { getResolvedConfiguration(ortRun) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(ORT_RUN_ID) } returns scannerRun
            coEvery { startReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { storeReporterRun(any()) } just runs
            coEvery { storeResolvedPackageConfigurations(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
            coEvery { storeResolvedPackageLicenses(any(), any()) } just runs
            coEvery { storeResolvedProjectLicenses(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val resolvedPackageLicenses = listOf(
            ResolvedLicenses(
                identifier = OrtTestData.pkgIdentifier.mapToModel(),
                concludedLicense = null,
                declaredLicense = "MIT",
                detectedLicense = null,
                effectiveLicense = "MIT",
                appliedLicenseChoices = emptyList()
            )
        )
        val resolvedProjectLicenses = listOf(
            ResolvedLicenses(
                identifier = OrtTestData.project.id.mapToModel(),
                concludedLicense = null,
                declaredLicense = "Apache-2.0",
                detectedLicense = null,
                effectiveLicense = "Apache-2.0",
                appliedLicenseChoices = emptyList()
            )
        )
        val resolvedFiles = listOf(
            ResolvedFileFindings(OrtTestData.pkgIdentifier.mapToModel(), "LICENSE", emptyMap(), emptyMap())
        )
        val findingConfigurations = listOf(
            ResolvedFindingConfigurations(
                identifier = OrtTestData.pkgIdentifier.mapToModel(),
                pathExcludes = mapOf("LICENSE" to setOf(PathExclude("LICENSE", "OTHER")))
            )
        )
        val runnerResult = ReporterRunnerResult(
            reports = mapOf("report.html" to 12345L),
            resolvedPackageConfigurations = emptyList(),
            resolvedItems = null,
            resolvedPackageLicenses = resolvedPackageLicenses,
            resolvedProjectLicenses = resolvedProjectLicenses,
            issues = emptyList(),
            findingConfigurations = findingConfigurations
        )
        coEvery { ortRunService.getResolvedFileFindings(ORT_RUN_ID) } returns resolvedFiles
        coEvery {
            ortRunService.storeResolvedFindingConfigurations(any(), any())
        } throws IllegalStateException("Test exception.")
        coEvery { ortRunService.updateIssueHowToFixTexts(any(), any()) } returns 0

        val runner = mockk<ReporterRunner> {
            coEvery {
                run(any(), reporterJob.configuration, null, context, resolvedFiles)
            } returns runnerResult
        }

        val link = ReportDownloadLink("https://report.example.org/ap1/$ORT_RUN_ID/someToken", Instant.DISTANT_FUTURE)
        val linkGenerator = mockk<ReportDownloadLinkGenerator> {
            every { generateLink(ORT_RUN_ID) } returns link
        }

        val worker = ReporterWorker(
            contextFactory,
            mockk(),
            environmentService,
            runner,
            ortRunService,
            linkGenerator,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success
        }

        coVerify(exactly = 1) {
            ortRunService.storeReporterRun(any())
            ortRunService.storeResolvedFindingConfigurations(ORT_RUN_ID, findingConfigurations)
        }
    }

    "The reporter job should not fail if the resolved files with findings cannot be loaded" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { labels } returns mapOf("projectName" to "Test project")
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns ""
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtTestData.result

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(ortRun, failIfRepoInfoMissing = false) } returns OrtTestData.result
            coEvery { getAdvisorRunForOrtRun(ORT_RUN_ID) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(ORT_RUN_ID) } returns analyzerRun
            coEvery { getEvaluatorJobForOrtRun(ORT_RUN_ID) } returns null // No evaluator job
            coEvery { getResolvedFileFindings(ORT_RUN_ID) } returns null
            coEvery { getHierarchyForOrtRun(ORT_RUN_ID) } returns hierarchy
            coEvery { getOrtRepositoryInformation(ortRun) } returns mockk()
            coEvery { getOrtRun(ORT_RUN_ID) } returns ortRun
            coEvery { getReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { getResolvedConfiguration(ortRun) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(ORT_RUN_ID) } returns scannerRun
            coEvery { startReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { storeReporterRun(any()) } just runs
            coEvery { storeResolvedPackageConfigurations(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
            coEvery { storeResolvedPackageLicenses(any(), any()) } just runs
            coEvery { storeResolvedProjectLicenses(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.configManager } returns mockConfigManager()
            every { this@mockk.ortRun } returns ortRun
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val resolvedPackageLicenses = listOf(
            ResolvedLicenses(
                identifier = OrtTestData.pkgIdentifier.mapToModel(),
                concludedLicense = null,
                declaredLicense = "MIT",
                detectedLicense = null,
                effectiveLicense = "MIT",
                appliedLicenseChoices = emptyList()
            )
        )
        val resolvedProjectLicenses = listOf(
            ResolvedLicenses(
                identifier = OrtTestData.project.id.mapToModel(),
                concludedLicense = null,
                declaredLicense = "Apache-2.0",
                detectedLicense = null,
                effectiveLicense = "Apache-2.0",
                appliedLicenseChoices = emptyList()
            )
        )
        val runnerResult = ReporterRunnerResult(
            reports = mapOf("report.html" to 12345L),
            resolvedPackageConfigurations = emptyList(),
            resolvedItems = null,
            resolvedPackageLicenses = resolvedPackageLicenses,
            resolvedProjectLicenses = resolvedProjectLicenses,
            issues = emptyList()
        )
        coEvery { ortRunService.getResolvedFileFindings(ORT_RUN_ID) } throws IllegalStateException("Test exception.")
        coEvery { ortRunService.updateIssueHowToFixTexts(any(), any()) } returns 0

        val runner = mockk<ReporterRunner> {
            coEvery {
                run(any(), reporterJob.configuration, null, context, null)
            } returns runnerResult
        }

        val link = ReportDownloadLink("https://report.example.org/ap1/$ORT_RUN_ID/someToken", Instant.DISTANT_FUTURE)
        val linkGenerator = mockk<ReportDownloadLinkGenerator> {
            every { generateLink(ORT_RUN_ID) } returns link
        }

        val worker = ReporterWorker(
            contextFactory,
            mockk(),
            environmentService,
            runner,
            ortRunService,
            linkGenerator,
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success
        }

        coVerify(exactly = 1) { ortRunService.storeReporterRun(any()) }
        coVerify(exactly = 0) { ortRunService.storeResolvedFindingConfigurations(any(), any()) }
    }

    "An ignored result should be returned for an invalid job" {
        val invalidJob = reporterJob.copy(status = JobStatus.FINISHED)
        val ortRunService = mockk<OrtRunService> {
            coEvery { getReporterJob(any()) } returns invalidJob
        }

        val worker = ReporterWorker(
            mockContextFactory(),
            mockk(),
            mockk(),
            mockk(),
            ortRunService,
            mockk(),
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Ignored
        }
    }

    "Reporter should run without error even if there is no analyzer result" {
        val ortRun = mockk<OrtRun> {
            every { id } returns ORT_RUN_ID
            every { labels } returns mapOf("projectName" to "Test project")
            every { organizationId } returns ORGANIZATION_ID
            every { repositoryId } returns REPOSITORY_ID
            every { resolvedJobConfigContext } returns null
            every { resolvedJobConfigs } returns null
            every { revision } returns "main"
        }

        val ortResult = mockk<OrtResult> {
            every { repository } returns Repository.EMPTY
        }

        val ortRunService = mockk<OrtRunService> {
            coEvery { getOrtRun(ORT_RUN_ID) } returns ortRun
            coEvery { getReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { startReporterJob(REPORTER_JOB_ID) } returns reporterJob
            coEvery { generateOrtResult(ortRun, failIfRepoInfoMissing = false) } returns ortResult
            coEvery { storeReporterRun(any()) } just runs
        }

        val worker = ReporterWorker(
            mockk(),
            mockk(),
            mockk(),
            mockk<ReporterRunner>(),
            ortRunService,
            mockk(),
            mockk(relaxed = true),
            mockIssueResolutionService()
        )

        mockkTransaction {
            val result = worker.run(REPORTER_JOB_ID, TRACE_ID)

            result shouldBe RunResult.FinishedWithIssues
        }

        coVerify {
            ortRunService.storeReporterRun(any())
        }
    }
})

private fun mockConfigManager() = mockk<ConfigManager> {
    coEvery { getFile(any(), any()) } returns
            File("src/test/resources/resolutions.yml").inputStream()
}

private fun mockIssueResolutionService() = mockk<IssueResolutionService> {
    coEvery { getResolutionsForRepository(any()) } returns Ok(emptyList())
}
