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

import kotlin.coroutines.cancellation.CancellationException

import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.services.ortrun.OrtRunService
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel
import org.eclipse.apoapsis.ortserver.transport.EndpointComponent
import org.eclipse.apoapsis.ortserver.workers.common.JobIgnoredException
import org.eclipse.apoapsis.ortserver.workers.common.RunResult
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContextFactory
import org.eclipse.apoapsis.ortserver.workers.common.env.EnvironmentService
import org.eclipse.apoapsis.ortserver.workers.common.validateForProcessing

import org.jetbrains.exposed.v1.jdbc.Database

import org.ossreviewtoolkit.model.Severity as OrtSeverity
import org.ossreviewtoolkit.utils.ort.ORT_VERSION

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger(EvaluatorWorker::class.java)

internal class EvaluatorWorker(
    private val db: Database,
    private val runner: EvaluatorRunner,
    private val ortRunService: OrtRunService,
    private val contextFactory: WorkerContextFactory,
    private val environmentService: EnvironmentService
) {
    suspend fun run(jobId: Long, traceId: String): RunResult = runCatching {
        var job = getValidEvaluatorJob(jobId)
        contextFactory.withContext(job.ortRunId) { context ->
            environmentService.setupAuthenticationForCurrentRun(context)

            val ortRun = context.ortRun

            job = ortRunService.startEvaluatorJob(job.id)
                ?: throw IllegalArgumentException("The evaluator job with id '$jobId' could not be started.")
            logger.debug("Evaluator job with id '{}' started at {}.", job.id, job.startedAt)
            logger.info("Using ORT version {}.", ORT_VERSION)

            if (job.configuration.keepAliveWorker) {
                EndpointComponent.generateKeepAliveFile()
            }

            val ortResult = ortRunService.generateOrtResult(ortRun)

            // The resolved files are only used to display the findings, so loading them must not fail the job.
            val resolvedFiles = runCatching { ortRunService.getResolvedFileFindings(ortRun.id) }.onFailure {
                if (it is CancellationException) throw it
                logger.error("Could not load the resolved files with findings for evaluator job '$jobId'.", it)
            }.getOrNull()

            val evaluatorRunnerResult = runner.run(ortResult, job.configuration, context, resolvedFiles)

            db.transaction {
                getValidEvaluatorJob(job.id)
                ortRunService.storeEvaluatorRun(evaluatorRunnerResult.evaluatorRun.mapToModel(job.id))
                ortRunService.storeResolvedPackageConfigurations(ortRun.id, evaluatorRunnerResult.packageConfigurations)
                ortRunService.storeResolvedPackageLicenses(ortRun.id, evaluatorRunnerResult.resolvedPackageLicenses)
                ortRunService.storeResolvedProjectLicenses(ortRun.id, evaluatorRunnerResult.resolvedProjectLicenses)
                // Store the issues before the resolved items, as resolutions can only be stored for existing issues.
                evaluatorRunnerResult.issues.takeUnless { it.isEmpty() }?.let {
                    ortRunService.storeIssues(ortRun.id, it)
                }
                ortRunService.storeResolvedItems(ortRun.id, evaluatorRunnerResult.resolvedItems)
            }

            // Storing the configurations applied to the findings and their licenses must not fail the evaluator job
            // either, so this is done in a separate transaction that does not roll back the result of the run.
            evaluatorRunnerResult.findingConfigurations?.also { configurations ->
                runCatching {
                    db.transaction {
                        ortRunService.storeResolvedFindingConfigurations(ortRun.id, configurations)
                        evaluatorRunnerResult.findingLicenses?.also {
                            ortRunService.storeResolvedLicenseExpressions(ortRun.id, it.licensesByExpression)
                            ortRunService.storeResolvedLicenseClassifications(ortRun.id, it.classifications)
                        }
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    logger.error("Could not store the data resolved for the findings for evaluator job '$jobId'.", it)
                }
            }

            val allRuleViolations = evaluatorRunnerResult.evaluatorRun.violations

            val unresolvedRuleViolations = allRuleViolations.filter { ruleViolation ->
                ruleViolation.mapToModel() !in evaluatorRunnerResult.resolvedItems.ruleViolations.keys
            }

            val allIssues = evaluatorRunnerResult.issues
            val unresolvedIssues = allIssues.filter { it !in evaluatorRunnerResult.resolvedItems.issues.keys }

            logger.info(
                "Evaluator job ${job.id} finished with ${allRuleViolations.size} total violations" +
                        " and ${unresolvedRuleViolations.size} unresolved violations, and with ${allIssues.size}" +
                        " total issues and ${unresolvedIssues.size} unresolved issues."
            )

            if (
                unresolvedRuleViolations.any { it.severity >= OrtSeverity.WARNING } ||
                unresolvedIssues.any { it.severity >= Severity.WARNING }
            ) {
                RunResult.FinishedWithIssues
            } else {
                RunResult.Success
            }
        }
    }.getOrElse {
        when (it) {
            is JobIgnoredException -> {
                logger.warn("Not running the evaluator because message '$traceId' got ignored: ${it.message}")
                RunResult.Ignored
            }

            else -> {
                logger.error("Error while running the evaluator as instructed by message '$traceId': ${it.message}")
                RunResult.Failed(it)
            }
        }
    }

    private suspend fun getValidEvaluatorJob(jobId: Long) =
        ortRunService.getEvaluatorJob(jobId).validateForProcessing(jobId)
}
