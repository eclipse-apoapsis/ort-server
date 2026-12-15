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

import kotlin.coroutines.cancellation.CancellationException

import org.eclipse.apoapsis.ortserver.components.adminconfig.AdminConfigService
import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionService
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.RepositoryId
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.services.ortrun.OrtRunService
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt
import org.eclipse.apoapsis.ortserver.transport.EndpointComponent
import org.eclipse.apoapsis.ortserver.workers.common.JobIgnoredException
import org.eclipse.apoapsis.ortserver.workers.common.RunResult
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContextFactory
import org.eclipse.apoapsis.ortserver.workers.common.env.EnvironmentService
import org.eclipse.apoapsis.ortserver.workers.common.resolutions.OrtServerResolutionProvider
import org.eclipse.apoapsis.ortserver.workers.common.validateForProcessing

import org.jetbrains.exposed.v1.jdbc.Database

import org.ossreviewtoolkit.model.Identifier as OrtIdentifier
import org.ossreviewtoolkit.model.Issue as OrtIssue
import org.ossreviewtoolkit.model.Provenance
import org.ossreviewtoolkit.model.ProvenanceResolutionResult
import org.ossreviewtoolkit.model.Severity
import org.ossreviewtoolkit.model.utils.getKnownProvenancesWithoutVcsPath
import org.ossreviewtoolkit.utils.ort.ORT_VERSION

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger(ScannerWorker::class.java)

class ScannerWorker(
    private val db: Database,
    private val runner: ScannerRunner,
    private val ortRunService: OrtRunService,
    private val contextFactory: WorkerContextFactory,
    private val environmentService: EnvironmentService,
    private val adminConfigService: AdminConfigService,
    private val issueResolutionService: IssueResolutionService
) {
    suspend fun run(jobId: Long, traceId: String): RunResult = runCatching {
        val (scannerJob, ortRun, ortResult) = db.transaction {
            var job = getValidScannerJob(jobId)
            val ortRun = ortRunService.getOrtRun(job.ortRunId)
            requireNotNull(ortRun) {
                "ORT run '${job.ortRunId}' not found."
            }

            job = ortRunService.startScannerJob(job.id)
                ?: throw IllegalArgumentException("The scanner job with id '$jobId' could not be started.")
            logger.debug("Scanner job with id '{}' started at {}.", job.id, job.startedAt)
            logger.info("Using ORT version {}.", ORT_VERSION)

            val repository = ortRunService.getOrtRepositoryInformation(ortRun)
            val resolvedConfiguration = ortRunService.getResolvedConfiguration(ortRun)

            val analyzerRun = ortRunService.getAnalyzerRunForOrtRun(ortRun.id)

            val ortResult = ortRun.mapToOrt(
                repository = repository,
                analyzerRun = analyzerRun?.mapToOrt(),
                resolvedConfiguration = resolvedConfiguration.mapToOrt()
            )

            Triple(job, ortRun, ortResult)
        }

        contextFactory.withContext(scannerJob.ortRunId) { context ->
            environmentService.setupAuthenticationForCurrentRun(context)

            val scannerRunId = ortRunService.createScannerRun(scannerJob.id).id

            if (scannerJob.configuration.keepAliveWorker) {
                EndpointComponent.generateKeepAliveFile()
            }

            val scannerRunResult = runner.run(context, ortResult, scannerJob.configuration, scannerRunId)

            val issues = scannerRunResult.extractIssues()
            val allIssues = issues + scannerRunResult.scannerRun.issues.values.flatten().map { it.mapToModel() }

            val resolutionProvider = OrtServerResolutionProvider.create(
                context,
                adminConfigService,
                ortResult.repository.config.resolutions,
                RepositoryId(ortRun.repositoryId),
                issueResolutionService
            )

            // Apply resolutions using the common function.
            val allOrtIssues = allIssues.groupBy({ issue ->
                issue.identifier?.mapToOrt() ?: org.ossreviewtoolkit.model.Identifier.EMPTY
            }) { issue ->
                issue.mapToOrt()
            }

            val resolvedItems = resolutionProvider.matchResolutions(
                issuesByIdentifier = allOrtIssues,
                ruleViolations = emptyList(),
                vulnerabilities = emptyList()
            )

            // Resolving the files must not fail the scanner job, as they are only used to display the findings.
            val resolvedFiles = runCatching {
                val provenances = scannerRunResult.scannerRun.provenances.flatMapTo(mutableSetOf()) {
                    it.getKnownProvenancesWithoutVcsPath().values
                }

                val findings = ortRunService.getScanResultFindings(scannerRunId)
                val files = resolveFiles(
                    scannerRunResult.scannerRun,
                    findings,
                    ortRunService.getFileLists(provenances)
                )

                files to getSingleLicenses(files, findings)
            }.onFailure {
                if (it is CancellationException) throw it
                logger.error("Could not resolve the files with findings for scanner job '$jobId'.", it)
            }.getOrNull()

            db.transaction {
                getValidScannerJob(scannerJob.id)
                ortRunService.finalizeScannerRun(
                    scannerRunResult.scannerRun.mapToModel(scannerJob.id).copy(id = scannerRunId),
                    issues
                )
                ortRunService.storeResolvedItems(scannerJob.ortRunId, resolvedItems)
            }

            // Storing the files must not fail the scanner job either, so this is done in a separate transaction that
            // does not roll back the result of the scanner run.
            resolvedFiles?.also { (files, licensesByExpression) ->
                runCatching {
                    db.transaction {
                        ortRunService.storeResolvedFiles(scannerJob.ortRunId, files)
                        ortRunService.storeResolvedLicenseExpressions(scannerJob.ortRunId, licensesByExpression)
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    logger.error("Could not store the files with findings for scanner job '$jobId'.", it)
                }
            }

            // Calculate unresolved issues for logging.
            val unresolvedIssues = allOrtIssues.flatMap { (ortIdentifier, issues) ->
                val identifier = ortIdentifier.takeIf { it != OrtIdentifier.EMPTY }?.mapToModel()
                issues.filter { it.mapToModel(identifier) !in resolvedItems.issues.keys }
            }

            logger.info(
                "Scanner job $jobId finished with ${allIssues.size} total issues " +
                        "and ${unresolvedIssues.size} unresolved issues."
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
                logger.warn("Not running the scanner because message '$traceId' got ignored: ${it.message}")
                RunResult.Ignored
            }

            else -> {
                logger.error("Error while running the scanner as instructed by message '$traceId': ${it.message}")
                RunResult.Failed(it)
            }
        }
    }

    private suspend fun getValidScannerJob(jobId: Long) =
        ortRunService.getScannerJob(jobId).validateForProcessing(jobId)
}

/** Extract all [Issue]s from this [OrtScannerResult] and convert it to the ORT Server model. */
private fun OrtScannerResult.extractIssues(): Set<Issue> {
    val result = mutableSetOf<Issue>()

    val idsByProvenance = mutableMapOf<Provenance, Identifier>()
    scannerRun.getAllScanResults().forEach { (id, results) ->
        results.forEach { result ->
            idsByProvenance[result.provenance] = id.mapToModel()
        }
    }

    issues.forEach { (provenance, provenanceIssues) ->
        provenanceIssues.forEach { issue ->
            result += issue.mapToModel(identifier = idsByProvenance[provenance], worker = "scanner")
        }
    }

    scannerRun.provenances.extractIssues(result, ProvenanceResolutionResult::packageProvenanceResolutionIssue)
    scannerRun.provenances.extractIssues(result, ProvenanceResolutionResult::nestedProvenanceResolutionIssue)

    return result
}

/**
 * Extract a certain kind of issues from the [ProvenanceResolutionResult]s in this [Set] as determined by the given
 * [extract] function to the provided [issues].
 */
private fun Set<ProvenanceResolutionResult>.extractIssues(
    issues: MutableSet<Issue>,
    extract: (ProvenanceResolutionResult) -> OrtIssue?
) {
    mapNotNull { resolutionResult ->
        extract(resolutionResult)?.let { resolutionResult.id to it }
    }.forEach { (id, issue) ->
        issues += issue.mapToModel(identifier = id.mapToModel(), worker = "scanner")
    }
}
