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

import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.components.adminconfig.AdminConfigService
import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionService
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.RepositoryId
import org.eclipse.apoapsis.ortserver.model.runs.reporter.Report
import org.eclipse.apoapsis.ortserver.model.runs.reporter.ReporterRun
import org.eclipse.apoapsis.ortserver.services.ortrun.OrtRunService
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt
import org.eclipse.apoapsis.ortserver.transport.EndpointComponent
import org.eclipse.apoapsis.ortserver.workers.common.JobIgnoredException
import org.eclipse.apoapsis.ortserver.workers.common.RunResult
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContextFactory
import org.eclipse.apoapsis.ortserver.workers.common.env.EnvironmentService
import org.eclipse.apoapsis.ortserver.workers.common.resolutions.OrtServerResolutionProvider
import org.eclipse.apoapsis.ortserver.workers.common.validateForProcessing

import org.jetbrains.exposed.v1.jdbc.Database

import org.ossreviewtoolkit.model.Repository
import org.ossreviewtoolkit.model.Severity
import org.ossreviewtoolkit.utils.ort.ORT_VERSION

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger(ReporterWorker::class.java)

internal class ReporterWorker(
    private val contextFactory: WorkerContextFactory,
    private val db: Database,
    private val environmentService: EnvironmentService,
    private val runner: ReporterRunner,
    private val ortRunService: OrtRunService,
    private val linkGenerator: ReportDownloadLinkGenerator,
    private val adminConfigService: AdminConfigService,
    private val issueResolutionService: IssueResolutionService
) {
    suspend fun run(jobId: Long, traceId: String): RunResult = runCatching {
        var job = getValidReporterJob(jobId)
        val ortRun = ortRunService.getOrtRun(job.ortRunId)
        requireNotNull(ortRun) {
            "ORT run '${job.ortRunId}' not found."
        }

        job = ortRunService.startReporterJob(job.id)
            ?: throw IllegalArgumentException("The reporter job with id '$jobId' could not be started.")
        logger.debug("Reporter job with id '{}' started at {}.", job.id, job.startedAt)
        logger.info("Using ORT version {}.", ORT_VERSION)

        if (job.configuration.keepAliveWorker) {
            EndpointComponent.generateKeepAliveFile()
        }

        val ortResult = ortRunService.generateOrtResult(ortRun, failIfRepoInfoMissing = false)
        val startTime = Clock.System.now()

        if (ortResult.repository == Repository.EMPTY) {
            logger.warn(
                "No repository information found in ORT result for ORT run '${job.ortRunId}'. Most likely, the " +
                        "analyzer worker did not complete successfully."
            )

            val reporterRun = ReporterRun(
                id = -1L,
                reporterJobId = jobId,
                startTime = startTime,
                endTime = startTime,
                reports = emptyList()
            )
            ortRunService.storeReporterRun(reporterRun)
            return RunResult.FinishedWithIssues
        }

        contextFactory.withContext(job.ortRunId) { context ->
            environmentService.setupAuthenticationForCurrentRun(context)

            val evaluatorConfig = ortRunService.getEvaluatorJobForOrtRun(ortRun.id)?.configuration

            // The resolved files are only required if the evaluator did not already resolve the configurations applied
            // to their findings. They are only used to display the findings, so loading them must not fail the job.
            val resolvedFiles = if (evaluatorConfig == null) {
                runCatching { ortRunService.getResolvedFileFindings(ortRun.id) }.onFailure {
                    if (it is CancellationException) throw it
                    logger.error("Could not load the resolved files with findings for reporter job '$jobId'.", it)
                }.getOrNull()
            } else {
                null
            }

            val reporterRunnerResult = runner.run(ortResult, job.configuration, evaluatorConfig, context, resolvedFiles)

            val endTime = Clock.System.now()

            val reports = reporterRunnerResult.reports.map { (filename, size) ->
                toReport(filename, size, job.ortRunId)
            }

            val reporterRun = ReporterRun(
                id = -1L,
                reporterJobId = jobId,
                startTime = startTime,
                endTime = endTime,
                reports = reports
            )

            val allIssues = reporterRunnerResult.issues
            val reporterIssuesAsOrt = allIssues.groupBy({ issue ->
                issue.identifier?.mapToOrt() ?: org.ossreviewtoolkit.model.Identifier.EMPTY
            }) { issue ->
                issue.mapToOrt()
            }

            val resolutionProvider = OrtServerResolutionProvider.create(
                context,
                adminConfigService,
                ortResult.repository.config.resolutions,
                RepositoryId(ortRun.repositoryId),
                issueResolutionService
            )

            val resolvedReporterItems = resolutionProvider.matchResolutions(
                issuesByIdentifier = reporterIssuesAsOrt,
                ruleViolations = emptyList(),
                vulnerabilities = emptyList()
            )

            db.transaction {
                ortRunService.storeReporterRun(reporterRun)
                reporterRunnerResult.resolvedPackageConfigurations?.let {
                    ortRunService.storeResolvedPackageConfigurations(ortRun.id, it)
                }
                reporterRunnerResult.resolvedPackageLicenses?.let {
                    ortRunService.storeResolvedPackageLicenses(ortRun.id, it)
                }
                reporterRunnerResult.resolvedProjectLicenses?.let {
                    ortRunService.storeResolvedProjectLicenses(ortRun.id, it)
                }
                reporterRunnerResult.resolvedItems?.let {
                    ortRunService.storeResolvedItems(ortRun.id, it)
                }
                reporterRunnerResult.issues.takeUnless { it.isEmpty() }?.let {
                    ortRunService.storeIssues(ortRun.id, it)
                }
                ortRunService.updateIssueHowToFixTexts(ortRun.id, reporterRunnerResult.issuesWithHowToFix)
                ortRunService.storeResolvedItems(ortRun.id, resolvedReporterItems)
            }

            // Storing the configurations applied to the findings and their licenses must not fail the reporter job
            // either, so this is done in a separate transaction that does not roll back the result of the run.
            reporterRunnerResult.findingConfigurations?.also { configurations ->
                runCatching {
                    db.transaction {
                        ortRunService.storeResolvedFindingConfigurations(ortRun.id, configurations)
                        reporterRunnerResult.findingLicenses?.also {
                            ortRunService.storeResolvedLicenseExpressions(ortRun.id, it.licensesByExpression)
                            ortRunService.storeResolvedLicenseClassifications(ortRun.id, it.classifications)
                        }
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    logger.error("Could not store the data resolved for the findings for reporter job '$jobId'.", it)
                }
            }

            val unresolvedIssues = reporterIssuesAsOrt.flatMap { entry ->
                entry.value.filter { issue ->
                    resolutionProvider.getResolutionsFor(issue).isEmpty()
                }
            }

            logger.info(
                "Reporter job ${job.id} finished with ${allIssues.size} total issues" +
                        " and ${unresolvedIssues.size} unresolved issues."
            )

            if (unresolvedIssues.any { it.severity >= Severity.WARNING }) {
                RunResult.FinishedWithIssues
            } else {
                RunResult.Success
            }
        }
    }.getOrElse {
        when (it) {
            is JobIgnoredException -> {
                logger.warn("Not running the reporter because message '$traceId' got ignored: ${it.message}")
                RunResult.Ignored
            }

            else -> {
                logger.error("Error while running the reporter as instructed by message '$traceId': ${it.message}")
                RunResult.Failed(it)
            }
        }
    }

    private suspend fun getValidReporterJob(jobId: Long) =
        ortRunService.getReporterJob(jobId).validateForProcessing(jobId)

    /** Create a [Report] for the given [file] and [runId] together with a link to download it. */
    private fun toReport(file: String, sizeInBytes: Long, runId: Long): Report {
        val reportToken = linkGenerator.generateLink(runId)
        return Report(file, reportToken.downloadLink, reportToken.expirationTime, sizeInBytes)
    }
}
