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

package org.eclipse.apoapsis.ortserver.workers.evaluator

import io.kotest.assertions.AssertionErrorBuilder
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.slot
import io.mockk.spyk
import io.mockk.unmockkAll

import java.time.Instant as JavaInstant

import kotlin.time.Clock
import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.components.resolutions.ruleviolations.RuleViolationResolutionService
import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.dao.test.mockkTransaction
import org.eclipse.apoapsis.ortserver.model.EvaluatorJob
import org.eclipse.apoapsis.ortserver.model.EvaluatorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.Hierarchy
import org.eclipse.apoapsis.ortserver.model.JobStatus
import org.eclipse.apoapsis.ortserver.model.OrtRun
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedConfiguration
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedItemsResult
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerRun
import org.eclipse.apoapsis.ortserver.model.runs.EvaluatorRun
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorRun
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.runs.repository.ResolutionSource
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

import org.ossreviewtoolkit.model.EvaluatorRun as OrtEvaluatorRun
import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.config.RuleViolationResolution
import org.ossreviewtoolkit.model.config.RuleViolationResolutionReason
import org.ossreviewtoolkit.utils.ort.Environment

private const val ORT_SERVER_MAPPINGS_FILE = "org.eclipse.apoapsis.ortserver.services.ortrun.OrtServerMappingsKt"

private const val EVALUATOR_JOB_ID = 1L
private const val ORGANIZATION_ID = 1L
private const val REPOSITORY_ID = 1L
private const val ORT_RUN_ID = 12L
private const val TRACE_ID = "42"

private val evaluatorJob = EvaluatorJob(
    id = EVALUATOR_JOB_ID,
    ortRunId = ORT_RUN_ID,
    createdAt = Clock.System.now(),
    startedAt = Clock.System.now(),
    finishedAt = null,
    configuration = EvaluatorJobConfiguration(),
    status = JobStatus.CREATED,
    errorMessage = null
)

class EvaluatorWorkerTest : StringSpec({
    afterSpec {
        unmockkAll()
    }

    "A project should be evaluated successfully" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()

        val ortRun = mockOrtRun()

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(any(), failIfRepoInfoMissing = true) } returns OrtResult.EMPTY
            coEvery { getAdvisorRunForOrtRun(any()) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getEvaluatorJob(any()) } returns evaluatorJob
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(any()) } returns scannerRun
            coEvery { startEvaluatorJob(any()) } returns evaluatorJob
            coEvery { storeEvaluatorRun(any()) } returns mockk()
            coEvery { storeResolvedPackageConfigurations(any(), any()) } just runs
            coEvery { storeResolvedPackageLicenses(any(), any()) } just runs
            coEvery { getResolvedFileFindings(any()) } returns null
            coEvery { storeResolvedProjectLicenses(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.ortRun } returns ortRun
            coEvery { resolveProviderPluginConfigSecrets(any()) } returns mockk(relaxed = true)
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val evaluatorRun = EvaluatorRun(
            id = -1,
            evaluatorJobId = EVALUATOR_JOB_ID,
            startTime = Instant.parse("2025-06-18T07:41:30Z"),
            endTime = Instant.parse("2025-06-18T07:42:17Z"),
            environment = environment.mapToModel(),
            violations = emptyList()
        )
        val ortEvaluatorRun = OrtEvaluatorRun(
            startTime = JavaInstant.parse("2025-06-18T07:41:30Z"),
            endTime = JavaInstant.parse("2025-06-18T07:42:17Z"),
            environment = environment,
            violations = emptyList()
        )
        val resolvedItems = ResolvedItemsResult.EMPTY
        val resolvedPackageLicenses = listOf(
            ResolvedLicenses(
                identifier = Identifier("Maven", "com.example", "package", "1.0"),
                concludedLicense = null,
                declaredLicense = "MIT",
                detectedLicense = null,
                effectiveLicense = "MIT",
                appliedLicenseChoices = emptyList()
            )
        )
        val resolvedProjectLicenses = listOf(
            ResolvedLicenses(
                identifier = Identifier("Gradle", "com.example", "project", "1.0"),
                concludedLicense = null,
                declaredLicense = "Apache-2.0",
                detectedLicense = null,
                effectiveLicense = "Apache-2.0",
                appliedLicenseChoices = emptyList()
            )
        )
        val evaluatorResult = EvaluatorRunnerResult(
            evaluatorRun = ortEvaluatorRun,
            packageConfigurations = listOf(mockk()),
            resolvedItems = resolvedItems,
            resolvedPackageLicenses = resolvedPackageLicenses,
            resolvedProjectLicenses = resolvedProjectLicenses
        )
        val runner = mockk<EvaluatorRunner>()
        coEvery { runner.run(any(), any(), any(), any()) } returns evaluatorResult

        val worker = EvaluatorWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService
        )

        mockkTransaction {
            val result = worker.run(EVALUATOR_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success

            coVerify(exactly = 1) {
                ortRunService.storeEvaluatorRun(evaluatorRun)
                ortRunService.storeResolvedItems(ORT_RUN_ID, resolvedItems)
                ortRunService.storeResolvedPackageLicenses(ORT_RUN_ID, resolvedPackageLicenses)
                ortRunService.storeResolvedProjectLicenses(ORT_RUN_ID, resolvedProjectLicenses)
            }
        }
    }

    "A failure result should be returned in case of an error" {
        val testException = IllegalStateException("Test exception")
        val ortRunService = mockk<OrtRunService> {
            coEvery { getEvaluatorJob(any()) } throws testException
        }

        val worker =
            EvaluatorWorker(
                mockk(),
                EvaluatorRunner(mockk(), mockk(), mockk<RuleViolationResolutionService>(), mockk()),
                ortRunService,
                mockk(),
                mockk()
            )

        mockkTransaction {
            when (val result = worker.run(EVALUATOR_JOB_ID, TRACE_ID)) {
                is RunResult.Failed -> result.error shouldBe testException
                else -> AssertionErrorBuilder.fail("Unexpected result: $result")
            }
        }
    }

    "Nothing should be stored if the evaluation fails" {
        val testException = IllegalStateException("Test exception")
        val ortRun = mockOrtRun()

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(any(), failIfRepoInfoMissing = true) } returns OrtResult.EMPTY
            coEvery { getEvaluatorJob(any()) } returns evaluatorJob
            coEvery { getResolvedFileFindings(any()) } returns null
            coEvery { startEvaluatorJob(any()) } returns evaluatorJob
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.ortRun } returns ortRun
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val runner = mockk<EvaluatorRunner>()
        coEvery { runner.run(any(), any(), any(), any()) } throws testException

        val worker = EvaluatorWorker(mockk(), runner, ortRunService, mockContextFactory(context), environmentService)

        mockkTransaction {
            when (val result = worker.run(EVALUATOR_JOB_ID, TRACE_ID)) {
                is RunResult.Failed -> result.error shouldBe testException
                else -> AssertionErrorBuilder.fail("Unexpected result: $result")
            }

            coVerify(exactly = 0) {
                ortRunService.storeEvaluatorRun(any())
                ortRunService.storeResolvedPackageLicenses(any(), any())
                ortRunService.storeResolvedProjectLicenses(any(), any())
                ortRunService.storeResolvedFindingConfigurations(any(), any())
            }
        }
    }

    "A 'finished with issues' result should be returned if the advisor run finished with unresolved policy violations" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockOrtRun()

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(any(), failIfRepoInfoMissing = true) } returns OrtResult.EMPTY
            coEvery { getAdvisorRunForOrtRun(any()) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getEvaluatorJob(any()) } returns evaluatorJob
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(any()) } returns scannerRun
            coEvery { startEvaluatorJob(any()) } returns evaluatorJob
            coEvery { storeEvaluatorRun(any()) } returns mockk()
            coEvery { storeResolvedPackageConfigurations(any(), any()) } just runs
            coEvery { storeResolvedPackageLicenses(any(), any()) } just runs
            coEvery { getResolvedFileFindings(any()) } returns null
            coEvery { storeResolvedProjectLicenses(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.ortRun } returns mockOrtRun()
            coEvery { resolveProviderPluginConfigSecrets(any()) } returns mockk(relaxed = true)
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val runner = spyk(EvaluatorRunner(mockk(), mockk(), mockk<RuleViolationResolutionService>(), mockk()))
        coEvery { runner.run(any(), any(), any(), any()) } returns EvaluatorRunnerResult(
            OrtTestData.evaluatorRun, emptyList(), ResolvedItemsResult.EMPTY, emptyList(), emptyList()
        )
        val worker = EvaluatorWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService
        )

        mockkTransaction {
            val result = worker.run(EVALUATOR_JOB_ID, TRACE_ID)

            result shouldBe RunResult.FinishedWithIssues

            coVerify(exactly = 1) {
                ortRunService.storeEvaluatorRun(any())
            }
        }
    }

    "A 'Success' result should be returned if the advisor run finished with resolved policy violations" {
        val analyzerRun = mockk<AnalyzerRun>()
        val advisorRun = mockk<AdvisorRun>()
        val scannerRun = mockk<ScannerRun>()
        val hierarchy = mockk<Hierarchy>()
        val ortRun = mockOrtRun()

        mockkStatic(ORT_SERVER_MAPPINGS_FILE)
        every { analyzerRun.mapToOrt() } returns mockk()
        every { advisorRun.mapToOrt() } returns mockk()
        every { scannerRun.mapToOrt() } returns mockk()
        every { ortRun.mapToOrt(any(), any(), any(), any(), any(), any()) } returns OrtResult.EMPTY

        val ortRunService = mockk<OrtRunService> {
            coEvery { generateOrtResult(any(), failIfRepoInfoMissing = true) } returns OrtTestData.result
            coEvery { getAdvisorRunForOrtRun(any()) } returns advisorRun
            coEvery { getAnalyzerRunForOrtRun(any()) } returns analyzerRun
            coEvery { getEvaluatorJob(any()) } returns evaluatorJob
            coEvery { getHierarchyForOrtRun(any()) } returns hierarchy
            coEvery { getOrtRepositoryInformation(any()) } returns mockk()
            coEvery { getResolvedConfiguration(any()) } returns ResolvedConfiguration()
            coEvery { getScannerRunForOrtRun(any()) } returns scannerRun
            coEvery { startEvaluatorJob(any()) } returns evaluatorJob
            coEvery { storeEvaluatorRun(any()) } returns mockk()
            coEvery { storeResolvedPackageConfigurations(any(), any()) } just runs
            coEvery { storeResolvedPackageLicenses(any(), any()) } just runs
            coEvery { getResolvedFileFindings(any()) } returns null
            coEvery { storeResolvedProjectLicenses(any(), any()) } just runs
            coEvery { storeResolvedItems(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.ortRun } returns ortRun
            coEvery { resolveProviderPluginConfigSecrets(any()) } returns mockk(relaxed = true)
        }
        val contextFactory = mockContextFactory(context)

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val resolvedViolations = OrtTestData.evaluatorRun.violations.associateWith {
            listOf(
                RuleViolationResolution(
                    message = ".*",
                    reason = RuleViolationResolutionReason.CANT_FIX_EXCEPTION,
                    comment = "Test rule violation resolution."
                ).mapToModel(ResolutionSource.SERVER)
            )
        }.mapKeys { (violation, _) -> violation.mapToModel() }

        val runner = spyk(EvaluatorRunner(mockk(), mockk(), mockk<RuleViolationResolutionService>(), mockk()))
        coEvery { runner.run(any(), any(), any(), any()) } returns EvaluatorRunnerResult(
            OrtTestData.evaluatorRun,
            emptyList(),
            ResolvedItemsResult(ruleViolations = resolvedViolations),
            emptyList(),
            emptyList()
        )
        val worker = EvaluatorWorker(
            mockk(),
            runner,
            ortRunService,
            contextFactory,
            environmentService
        )

        mockkTransaction {
            val result = worker.run(EVALUATOR_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Success

            coVerify(exactly = 1) {
                ortRunService.storeEvaluatorRun(any())
            }
        }
    }

    "A 'finished with issues' result should be returned if the evaluator run has unresolved issues" {
        val ortRunService = mockOrtRunService()
        val issue = createIssue()

        val result = runWorker(
            ortRunService,
            EvaluatorRunnerResult(
                evaluatorRun = OrtEvaluatorRun.EMPTY,
                packageConfigurations = emptyList(),
                resolvedItems = ResolvedItemsResult.EMPTY,
                resolvedPackageLicenses = emptyList(),
                resolvedProjectLicenses = emptyList(),
                issues = listOf(issue)
            )
        )

        result shouldBe RunResult.FinishedWithIssues

        coVerify(exactly = 1) {
            ortRunService.storeIssues(ORT_RUN_ID, listOf(issue))
        }
    }

    "A 'Success' result should be returned if the issues of the evaluator run are resolved" {
        val ortRunService = mockOrtRunService()
        val issue = createIssue()
        val resolvedItems = ResolvedItemsResult(issues = mapOf(issue to listOf(mockk<IssueResolution>())))

        val result = runWorker(
            ortRunService,
            EvaluatorRunnerResult(
                evaluatorRun = OrtEvaluatorRun.EMPTY,
                packageConfigurations = emptyList(),
                resolvedItems = resolvedItems,
                resolvedPackageLicenses = emptyList(),
                resolvedProjectLicenses = emptyList(),
                issues = listOf(issue)
            )
        )

        result shouldBe RunResult.Success

        coVerifyOrder {
            ortRunService.storeIssues(ORT_RUN_ID, listOf(issue))
            ortRunService.storeResolvedItems(ORT_RUN_ID, resolvedItems)
        }
    }

    "The configurations applied to the findings and their licenses should be stored if the findings are resolved" {
        val identifier = Identifier("Maven", "com.example", "package", "1.0")
        val resolvedFiles = listOf(ResolvedFileFindings(identifier, "LICENSE", emptyMap(), emptyMap()))
        val findingConfigurations = listOf(
            ResolvedFindingConfigurations(
                identifier = identifier,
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

        val ortRunService = mockOrtRunService().apply {
            coEvery { getResolvedFileFindings(ORT_RUN_ID) } returns resolvedFiles
            coEvery { storeResolvedFindingConfigurations(any(), any()) } just runs
            coEvery { storeResolvedLicenseExpressions(any(), any()) } just runs
            coEvery { storeResolvedLicenseClassifications(any(), any()) } just runs
        }

        val context = mockk<WorkerContext> {
            every { this@mockk.ortRun } returns mockOrtRun()
        }

        val environmentService = mockk<EnvironmentService> {
            coEvery { setupAuthenticationForCurrentRun(context) } just runs
        }

        val runner = mockk<EvaluatorRunner> {
            coEvery { run(any(), any(), any(), resolvedFiles) } returns EvaluatorRunnerResult(
                evaluatorRun = OrtTestData.evaluatorRun.copy(violations = emptyList()),
                packageConfigurations = emptyList(),
                resolvedItems = ResolvedItemsResult.EMPTY,
                resolvedPackageLicenses = emptyList(),
                resolvedProjectLicenses = emptyList(),
                findingConfigurations = findingConfigurations,
                findingLicenses = findingLicenses
            )
        }

        val worker = EvaluatorWorker(mockk(), runner, ortRunService, mockContextFactory(context), environmentService)

        mockkTransaction {
            worker.run(EVALUATOR_JOB_ID, TRACE_ID) shouldBe RunResult.Success

            coVerify(exactly = 1) {
                ortRunService.storeResolvedFindingConfigurations(ORT_RUN_ID, findingConfigurations)
                ortRunService.storeResolvedLicenseExpressions(ORT_RUN_ID, findingLicenses.licensesByExpression)
                ortRunService.storeResolvedLicenseClassifications(ORT_RUN_ID, findingLicenses.classifications)
            }
        }
    }

    "The configurations applied to the findings and their licenses should not be stored if they were not resolved" {
        val ortRunService = mockOrtRunService()

        val result = runWorker(
            ortRunService,
            EvaluatorRunnerResult(
                evaluatorRun = OrtTestData.evaluatorRun.copy(violations = emptyList()),
                packageConfigurations = emptyList(),
                resolvedItems = ResolvedItemsResult.EMPTY,
                resolvedPackageLicenses = emptyList(),
                resolvedProjectLicenses = emptyList()
            )
        )

        result shouldBe RunResult.Success

        coVerify(exactly = 0) {
            ortRunService.storeResolvedFindingConfigurations(any(), any())
            ortRunService.storeResolvedLicenseExpressions(any(), any())
            ortRunService.storeResolvedLicenseClassifications(any(), any())
        }
    }

    "The evaluator job should not fail if the configurations applied to the findings cannot be stored" {
        val ortRunService = mockOrtRunService().apply {
            coEvery { storeResolvedFindingConfigurations(any(), any()) } throws IllegalStateException("Test exception.")
        }

        val result = runWorker(
            ortRunService,
            EvaluatorRunnerResult(
                evaluatorRun = OrtTestData.evaluatorRun.copy(violations = emptyList()),
                packageConfigurations = emptyList(),
                resolvedItems = ResolvedItemsResult.EMPTY,
                resolvedPackageLicenses = emptyList(),
                resolvedProjectLicenses = emptyList(),
                findingConfigurations = emptyList()
            )
        )

        result shouldBe RunResult.Success

        coVerify(exactly = 1) {
            ortRunService.storeEvaluatorRun(any())
            ortRunService.storeResolvedFindingConfigurations(ORT_RUN_ID, emptyList())
        }
    }

    "The evaluator job should not fail if the resolved files with findings cannot be loaded" {
        val ortRunService = mockOrtRunService().apply {
            coEvery { getResolvedFileFindings(any()) } throws IllegalStateException("Test exception.")
        }

        val result = runWorker(
            ortRunService,
            EvaluatorRunnerResult(
                evaluatorRun = OrtTestData.evaluatorRun.copy(violations = emptyList()),
                packageConfigurations = emptyList(),
                resolvedItems = ResolvedItemsResult.EMPTY,
                resolvedPackageLicenses = emptyList(),
                resolvedProjectLicenses = emptyList()
            )
        )

        result shouldBe RunResult.Success

        coVerify(exactly = 1) { ortRunService.storeEvaluatorRun(any()) }
    }

    "An ignore result should be returned for an invalid job" {
        val invalidJob = evaluatorJob.copy(status = JobStatus.FINISHED)
        val ortRunService = mockk<OrtRunService> {
            coEvery { getEvaluatorJob(any()) } returns invalidJob
        }

        val worker =
            EvaluatorWorker(
                mockk(),
                EvaluatorRunner(mockk(), mockk(), mockk<RuleViolationResolutionService>(), mockk()),
                ortRunService,
                mockk(),
                mockk()
            )

        mockkTransaction {
            val result = worker.run(EVALUATOR_JOB_ID, TRACE_ID)

            result shouldBe RunResult.Ignored
        }
    }
})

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

/** Create a mock [WorkerContextFactory] and prepare it to return the given [context]. */
private fun mockContextFactory(context: WorkerContext = mockk()): WorkerContextFactory {
    val slot = slot<suspend (WorkerContext) -> RunResult>()
    return mockk {
        coEvery { withContext(ORT_RUN_ID, capture(slot)) } coAnswers {
            slot.captured(context)
        }
    }
}

/** Create a mock [OrtRunService] for an evaluator job that accepts all data to store. */
private fun mockOrtRunService() = mockk<OrtRunService> {
    coEvery { generateOrtResult(any(), failIfRepoInfoMissing = true) } returns OrtResult.EMPTY
    coEvery { getEvaluatorJob(any()) } returns evaluatorJob
    coEvery { startEvaluatorJob(any()) } returns evaluatorJob
    coEvery { storeEvaluatorRun(any()) } returns mockk()
    coEvery { storeResolvedPackageConfigurations(any(), any()) } just runs
    coEvery { storeResolvedItems(any(), any()) } just runs
    coEvery { storeResolvedPackageLicenses(any(), any()) } just runs
    coEvery { getResolvedFileFindings(any()) } returns null
    coEvery { storeResolvedProjectLicenses(any(), any()) } just runs
    coEvery { storeIssues(any(), any()) } just runs
}

/** Run an [EvaluatorWorker] with the given [ortRunService] whose runner returns the given [runnerResult]. */
private suspend fun runWorker(ortRunService: OrtRunService, runnerResult: EvaluatorRunnerResult): RunResult {
    val context = mockk<WorkerContext> {
        every { this@mockk.ortRun } returns mockOrtRun()
    }

    val environmentService = mockk<EnvironmentService> {
        coEvery { setupAuthenticationForCurrentRun(context) } just runs
    }

    val runner = mockk<EvaluatorRunner> {
        coEvery { run(any(), any(), any(), any()) } returns runnerResult
    }

    val worker = EvaluatorWorker(mockk(), runner, ortRunService, mockContextFactory(context), environmentService)

    return mockkTransaction { worker.run(EVALUATOR_JOB_ID, TRACE_ID) }
}

private fun createIssue() =
    Issue(
        timestamp = Instant.parse("2025-06-18T07:42:17Z"),
        source = "Evaluator",
        message = "Test issue.",
        severity = Severity.WARNING
    )

private fun mockOrtRun() = mockk<OrtRun> {
    every { id } returns ORT_RUN_ID
    every { labels } returns emptyMap()
    every { organizationId } returns ORGANIZATION_ID
    every { repositoryId } returns REPOSITORY_ID
    every { resolvedJobConfigContext } returns null
    every { resolvedJobConfigs } returns null
    every { revision } returns "main"
}
