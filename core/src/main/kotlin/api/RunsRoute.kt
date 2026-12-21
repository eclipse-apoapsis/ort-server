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

@file:Suppress("TooManyFunctions")

package org.eclipse.apoapsis.ortserver.core.api

import io.ktor.http.ContentDisposition
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.util.AttributeKey

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApi
import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApiSummary
import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToModel
import org.eclipse.apoapsis.ortserver.api.v1.model.ComparisonOperator
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicensesInfo
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicensesState
import org.eclipse.apoapsis.ortserver.api.v1.model.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.api.v1.model.HealthMetricFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.IssueFilter
import org.eclipse.apoapsis.ortserver.api.v1.model.JobSummaries
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatistics
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatus
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.ProjectFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.RuleViolationFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.Severity
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityFilters
import org.eclipse.apoapsis.ortserver.components.authorization.rights.EffectiveRole
import org.eclipse.apoapsis.ortserver.components.authorization.rights.HierarchyPermissions
import org.eclipse.apoapsis.ortserver.components.authorization.rights.RepositoryPermission
import org.eclipse.apoapsis.ortserver.components.authorization.routes.AuthorizationChecker
import org.eclipse.apoapsis.ortserver.components.authorization.routes.delete
import org.eclipse.apoapsis.ortserver.components.authorization.routes.get
import org.eclipse.apoapsis.ortserver.components.authorization.routes.requireSuperuser
import org.eclipse.apoapsis.ortserver.components.authorization.service.AuthorizationService
import org.eclipse.apoapsis.ortserver.components.authorization.service.InvalidHierarchyIdException
import org.eclipse.apoapsis.ortserver.components.projections.PreparedResult
import org.eclipse.apoapsis.ortserver.components.projections.map
import org.eclipse.apoapsis.ortserver.components.reportstorage.ReportStorageService
import org.eclipse.apoapsis.ortserver.core.apiDocs.deleteRun
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRun
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunCopyrightFindings
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunDetectedLicenseExpressionSummaries
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunDetectedLicensePackageSummaries
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunDetectedLicenseSummaries
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunDetectedLicensesInfo
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunHealthMetricAdvisors
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunHealthMetrics
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunIssues
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunLicenseFindings
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunLogs
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunPackageLicenses
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunPackages
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunProjectLicenses
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunProjects
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunReport
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunRuleViolationRules
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunRuleViolations
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunStatistics
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunVulnerabilities
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRunVulnerabilityAdvisors
import org.eclipse.apoapsis.ortserver.core.apiDocs.getRuns
import org.eclipse.apoapsis.ortserver.core.utils.findByName
import org.eclipse.apoapsis.ortserver.core.utils.vulnerabilityAdvisorFilter
import org.eclipse.apoapsis.ortserver.core.utils.vulnerabilityExternalIdFilter
import org.eclipse.apoapsis.ortserver.core.utils.vulnerabilityIdentifierFilter
import org.eclipse.apoapsis.ortserver.core.utils.vulnerabilityPurlFilter
import org.eclipse.apoapsis.ortserver.core.utils.vulnerabilityRatingFilter
import org.eclipse.apoapsis.ortserver.dao.QueryParametersException
import org.eclipse.apoapsis.ortserver.logaccess.LogFileService
import org.eclipse.apoapsis.ortserver.model.JobStatus
import org.eclipse.apoapsis.ortserver.model.LogLevel
import org.eclipse.apoapsis.ortserver.model.LogSource
import org.eclipse.apoapsis.ortserver.model.OrtRun
import org.eclipse.apoapsis.ortserver.model.RepositoryId
import org.eclipse.apoapsis.ortserver.model.repositories.OrtRunRepository
import org.eclipse.apoapsis.ortserver.model.runs.CopyrightFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.DetectedCopyrightFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFilters
import org.eclipse.apoapsis.ortserver.model.runs.Identifier as ModelIdentifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.LicenseFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.RuleViolation
import org.eclipse.apoapsis.ortserver.model.runs.advisor.PackageHealthMetrics
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.services.RepositoryService
import org.eclipse.apoapsis.ortserver.services.ortrun.DetectedLicenseService
import org.eclipse.apoapsis.ortserver.services.ortrun.HealthMetricService
import org.eclipse.apoapsis.ortserver.services.ortrun.IssueService
import org.eclipse.apoapsis.ortserver.services.ortrun.OrtRunService
import org.eclipse.apoapsis.ortserver.services.ortrun.PackageService
import org.eclipse.apoapsis.ortserver.services.ortrun.ProjectService
import org.eclipse.apoapsis.ortserver.services.ortrun.RuleViolationService
import org.eclipse.apoapsis.ortserver.services.ortrun.VulnerabilityService
import org.eclipse.apoapsis.ortserver.shared.apimappings.mapToApi
import org.eclipse.apoapsis.ortserver.shared.apimappings.mapToModel
import org.eclipse.apoapsis.ortserver.shared.apimodel.ErrorResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortDirection
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortProperty
import org.eclipse.apoapsis.ortserver.shared.ktorutils.pagingOptions
import org.eclipse.apoapsis.ortserver.shared.ktorutils.requireIdParameter
import org.eclipse.apoapsis.ortserver.shared.ktorutils.requireParameter
import org.eclipse.apoapsis.ortserver.shared.ktorutils.stringSetFilter

import org.koin.ktor.ext.inject

/** The number of seconds after which clients should retry a request for data that is being prepared. */
private const val PREPARING_RETRY_AFTER_SECONDS = "1"

/** The preference of a client to receive an asynchronous response, as defined in RFC 7240. */
private const val RESPOND_ASYNC = "respond-async"

/** API for the run's endpoint. This endpoint provides information related to ORT runs and their results. */
@Suppress("LongMethod")
fun Route.runs() = route("runs") {
    val healthMetricService by inject<HealthMetricService>()
    val issueService by inject<IssueService>()
    val ortRunRepository by inject<OrtRunRepository>()
    val repositoryService by inject<RepositoryService>()
    val vulnerabilityService by inject<VulnerabilityService>()
    val ruleViolationService by inject<RuleViolationService>()
    val detectedLicenseService by inject<DetectedLicenseService>()
    val packageService by inject<PackageService>()
    val projectService by inject<ProjectService>()
    val ortRunService by inject<OrtRunService>()

    /**
     * Return a special [AuthorizationChecker] that checks for the given [permission] on the repository to which a
     * run identified by the `runId` parameter belongs.
     */
    fun requireRunPermission(
        permission: RepositoryPermission = RepositoryPermission.READ_ORT_RUNS
    ): AuthorizationChecker =
        object : AuthorizationChecker {
            override suspend fun loadEffectiveRole(
                service: AuthorizationService,
                userId: String,
                userSub: String,
                call: ApplicationCall
            ): EffectiveRole? {
                val runId = call.requireIdParameter("runId")
                val ortRun = ortRunRepository.get(runId) ?: throw InvalidHierarchyIdException(RepositoryId(runId))

                return service.checkPermissions(
                    userId,
                    RepositoryId(ortRun.repositoryId),
                    HierarchyPermissions.permissions(permission),
                    userSub
                ).also {
                    // Store the current run, so that it is directly available to route handlers.
                    call.attributes.put(keyOrtRun, ortRun)
                }
            }
        }

    get(getRuns, requireSuperuser()) {
        val pagingOptions = call.pagingOptions(SortProperty("createdAt", SortDirection.DESCENDING))
        val filters = call.filters()

        val ortRunsWithJobSummaries =
            ortRunService.listOrtRuns(
                pagingOptions.mapToModel(),
                filters.mapToModel()
            ).mapData { ortRun ->
                val jobSummaries = repositoryService.getJobs(ortRun.repositoryId, ortRun.index)?.mapToApiSummary()
                    ?: JobSummaries()
                ortRun.mapToApiSummary(jobSummaries)
            }

        val pagedSearchResponse = ortRunsWithJobSummaries
            .mapToApi { runs -> runs }
            .toSearchResponse(filters)

        call.respond(HttpStatusCode.OK, pagedSearchResponse)
    }

    route("{runId}") {
        get(getRun, requireRunPermission()) {
            val ortRun = call.ortRun

            repositoryService.getJobs(ortRun.repositoryId, ortRun.index)?.let { jobs ->
                call.respond(HttpStatusCode.OK, ortRun.mapToApi(jobs.mapToApi()))
            } ?: call.respond(HttpStatusCode.NotFound)
        }

        delete(deleteRun, requireRunPermission(RepositoryPermission.DELETE)) {
            val ortRunId = call.requireIdParameter("runId")

            ortRunService.deleteOrtRun(ortRunId)
            call.respond(HttpStatusCode.NoContent)
        }

        route("logs") {
            val logFileService by inject<LogFileService>()

            get(getRunLogs, requireRunPermission()) {
                val sources = call.extractSteps()
                val level = call.extractLevel()
                val startTime = call.ortRun.createdAt
                val endTime = call.ortRun.finishedAt ?: Clock.System.now()
                val logArchive = logFileService.createLogFilesArchive(
                    call.ortRun.id,
                    sources,
                    level,
                    startTime,
                    endTime
                )

                try {
                    call.response.header(
                        HttpHeaders.ContentDisposition,
                        ContentDisposition.Attachment.withParameter(
                            ContentDisposition.Parameters.FileName,
                            "run-${call.ortRun.id}-$level-logs.zip"
                        ).toString()
                    )

                    call.respondFile(logArchive)
                } finally {
                    logArchive.delete()
                }
            }
        }

        route("issues") {
            get(getRunIssues, requireRunPermission()) {
                val pagingOptions = call.pagingOptions(SortProperty("timestamp", SortDirection.DESCENDING))
                val filters = call.issueFilters()

                val issueForOrtRun =
                    issueService.listForOrtRunId(call.ortRun.id, pagingOptions.mapToModel(), filters.mapToModel())

                val pagedResponse = issueForOrtRun.mapToApi(Issue::mapToApi)

                call.respond(HttpStatusCode.OK, pagedResponse)
            }
        }

        route("vulnerabilities") {
            get(getRunVulnerabilities, requireRunPermission()) {
                val pagingOptions = call.pagingOptions(SortProperty("rating", SortDirection.DESCENDING))
                val filters = call.vulnerabilityFilters()

                call.respondPrepared("vulnerabilities") { respondAsync ->
                    vulnerabilityService.getForOrtRunId(
                        call.ortRun.id,
                        pagingOptions.mapToModel(),
                        filters.mapToModel(),
                        respondAsync
                    ).map { vulnerabilities -> vulnerabilities.mapToApi { it } }
                }
            }

            route("advisors") {
                get(getRunVulnerabilityAdvisors, requireRunPermission()) {
                    val advisors = vulnerabilityService.getAdvisorsForOrtRunId(call.ortRun.id)
                    call.respond(HttpStatusCode.OK, advisors.toList())
                }
            }
        }

        route("health-metrics") {
            get(getRunHealthMetrics, requireRunPermission()) {
                val pagingOptions = call.pagingOptions(SortProperty("overallScore", SortDirection.ASCENDING))
                val filters = call.healthMetricFilters()

                val healthMetrics = healthMetricService.listForOrtRunId(
                    call.ortRun.id,
                    pagingOptions.mapToModel(),
                    filters.mapToModel()
                )

                call.respond(HttpStatusCode.OK, healthMetrics.mapToApi(PackageHealthMetrics::mapToApi))
            }

            route("advisors") {
                get(getRunHealthMetricAdvisors, requireRunPermission()) {
                    val advisors = healthMetricService.getAdvisorsForOrtRunId(call.ortRun.id)
                    call.respond(HttpStatusCode.OK, advisors.toList())
                }
            }
        }

        route("rule-violations") {
            get(getRunRuleViolations, requireRunPermission()) {
                val pagingOptions = call.pagingOptions(SortProperty("rule", SortDirection.ASCENDING))
                val filters = call.ruleViolationFilters()

                val ruleViolationsForOrtRun = ruleViolationService
                    .listForOrtRunId(
                        call.ortRun.id,
                        pagingOptions.mapToModel(),
                        filters.mapToModel()
                    )

                val pagedResponse = ruleViolationsForOrtRun.mapToApi(
                    RuleViolation::mapToApi
                )

                call.respond(HttpStatusCode.OK, pagedResponse)
            }

            route("rules") {
                get(getRunRuleViolationRules, requireRunPermission()) {
                    call.respond(HttpStatusCode.OK, ruleViolationService.getRulesForOrtRunId(call.ortRun.id))
                }
            }
        }

        route("detected-licenses") {
            get("info", getRunDetectedLicensesInfo, requireRunPermission()) {
                val ortRunId = call.ortRun.id

                call.respond(
                    HttpStatusCode.OK,
                    DetectedLicensesInfo(
                        state = DetectedLicensesState.valueOf(detectedLicenseService.getState(ortRunId).name),
                        categories = detectedLicenseService.getCategories(ortRunId).map { it.mapToApi() },
                        scanners = detectedLicenseService.getScanners(ortRunId)
                    )
                )
            }

            get("licenses", getRunDetectedLicenseSummaries, requireRunPermission()) {
                val parameters = call.pagingOptions(SortProperty("license", SortDirection.ASCENDING)).mapToModel()
                val filters = call.detectedLicenseFilters()

                call.respondPrepared("detected licenses") { respondAsync ->
                    detectedLicenseService.getLicenses(
                        call.ortRun.id,
                        parameters,
                        filters,
                        respondAsync,
                        search = call.parameters["search"]?.takeIf { it.isNotEmpty() }
                    )
                        .map { result -> result.mapToApi { it.mapToApi() } }
                }
            }

            get("expressions", getRunDetectedLicenseExpressionSummaries, requireRunPermission()) {
                val parameters = call.pagingOptions(SortProperty("expression", SortDirection.ASCENDING)).mapToModel()
                val filters = call.detectedLicenseFilters()

                call.respondPrepared("detected licenses") { respondAsync ->
                    detectedLicenseService.getExpressions(
                        call.ortRun.id,
                        parameters,
                        filters,
                        respondAsync,
                        search = call.parameters["search"]?.takeIf { it.isNotEmpty() }
                    )
                        .map { result -> result.mapToApi { it.mapToApi() } }
                }
            }

            get("packages", getRunDetectedLicensePackageSummaries, requireRunPermission()) {
                val parameters = call.pagingOptions(SortProperty("identifier", SortDirection.ASCENDING)).mapToModel()
                val filters = call.detectedLicenseFilters()

                call.respondPrepared("detected licenses") { respondAsync ->
                    detectedLicenseService.getPackages(
                        call.ortRun.id,
                        parameters,
                        filters,
                        respondAsync,
                        search = call.parameters["search"]?.takeIf { it.isNotEmpty() }
                    )
                        .map { result -> result.mapToApi { it.mapToApi() } }
                }
            }

            get("findings", getRunLicenseFindings, requireRunPermission()) {
                val parameters = call.findingPagingParameters()
                val filters = call.detectedLicenseFilters()

                call.respondPrepared("license findings") { respondAsync ->
                    detectedLicenseService.getLicenseFindings(call.ortRun.id, parameters, filters, respondAsync)
                        .map { result -> result.mapToApi { it.mapToApi() } }
                }
            }

            get("copyrights", getRunCopyrightFindings, requireRunPermission()) {
                val parameters = call.findingPagingParameters()
                val filters = call.detectedCopyrightFilters()

                call.respondPrepared("copyright findings") { respondAsync ->
                    detectedLicenseService.getCopyrightFindings(
                        call.ortRun.id,
                        parameters,
                        filters,
                        respondAsync,
                        search = call.parameters["search"]?.takeIf { it.isNotEmpty() }
                    )
                        .map { result -> result.mapToApi { it.mapToApi() } }
                }
            }
        }

        route("packages") {
            get(getRunPackages, requireRunPermission()) {
                val pagingOptions = call.pagingOptions(SortProperty("purl", SortDirection.ASCENDING))

                val filters = call.packageFilters()

                call.respondPrepared("packages") { respondAsync ->
                    packageService.getForOrtRunId(
                        call.ortRun.id,
                        pagingOptions.mapToModel(),
                        filters.mapToModel(),
                        respondAsync
                    ).map { packages -> packages.mapToApi { it }.toSearchResponse(filters) }
                }
            }

            route("licenses") {
                get(getRunPackageLicenses, requireRunPermission()) {
                    call.respondPrepared("licenses") { respondAsync ->
                        packageService.getLicensesForOrtRunId(call.ortRun.id, respondAsync)
                    }
                }
            }
        }

        route("reporter/{fileName}") {
            val reportStorageService by inject<ReportStorageService>()

            get(getRunReport, requireRunPermission()) {
                val fileName = call.requireParameter("fileName")

                val downloadData = reportStorageService.fetchReport(call.ortRun.id, fileName)

                call.response.header(
                    HttpHeaders.ContentDisposition,
                    ContentDisposition.Attachment.withParameter(
                        ContentDisposition.Parameters.FileName,
                        fileName
                    ).toString()
                )

                call.respondOutputStream(
                    downloadData.contentType,
                    producer = downloadData.loader,
                    contentLength = downloadData.contentLength
                )
            }
        }

        route("statistics") {
            get(getRunStatistics, requireRunPermission()) {
                val ortRun = call.ortRun
                val jobs = repositoryService.getJobs(ortRun.repositoryId, ortRun.index)

                val analyzerJobInFinalState = jobs?.analyzer?.status in JobStatus.FINAL_STATUSES
                val analyzerJobInFinishedState = jobs?.analyzer?.status in JobStatus.SUCCESSFUL_STATUSES
                val advisorJobInFinishedState = jobs?.advisor?.status in JobStatus.SUCCESSFUL_STATUSES
                val evaluatorJobInFinishedState = jobs?.evaluator?.status in JobStatus.SUCCESSFUL_STATUSES

                val issuesCount = if (analyzerJobInFinalState) {
                    issueService.countUnresolvedForOrtRunIds(ortRun.id)
                } else {
                    null
                }

                val issuesBySeverity = if (analyzerJobInFinalState) {
                    issueService.countUnresolvedBySeverityForOrtRunIds(ortRun.id).map.mapKeys { it.key.mapToApi() }
                } else {
                    null
                }

                val issuesCountTotal = if (analyzerJobInFinalState) {
                    issueService.countForOrtRunIds(ortRun.id)
                } else {
                    null
                }

                val issuesBySeverityTotal = if (analyzerJobInFinalState) {
                    issueService.countBySeverityForOrtRunIds(ortRun.id).map.mapKeys { it.key.mapToApi() }
                } else {
                    null
                }

                val packagesCount =
                    if (analyzerJobInFinishedState) packageService.countForOrtRunIds(ortRun.id) else null

                val ecosystems = if (analyzerJobInFinishedState) {
                    packageService.countEcosystemsForOrtRunIds(ortRun.id).map { ecosystemStats ->
                        ecosystemStats.mapToApi()
                    }
                } else {
                    null
                }

                val vulnerabilitiesCount = if (advisorJobInFinishedState) {
                    vulnerabilityService.countUnresolvedForOrtRunIds(ortRun.id)
                } else {
                    null
                }

                val vulnerabilitiesByRating = if (advisorJobInFinishedState) {
                    vulnerabilityService.countUnresolvedByRatingForOrtRunIds(ortRun.id).map
                } else {
                    null
                }

                val vulnerabilitiesCountTotal = if (advisorJobInFinishedState) {
                    vulnerabilityService.countForOrtRunIds(ortRun.id)
                } else {
                    null
                }

                val vulnerabilitiesByRatingTotal = if (advisorJobInFinishedState) {
                    vulnerabilityService.countByRatingForOrtRunIds(ortRun.id).map
                } else {
                    null
                }

                val ruleViolationsCount = if (evaluatorJobInFinishedState) {
                    ruleViolationService.countUnresolvedForOrtRunIds(ortRun.id)
                } else {
                    null
                }

                val ruleViolationsBySeverity = if (evaluatorJobInFinishedState) {
                    ruleViolationService.countUnresolvedBySeverityForOrtRunIds(
                        ortRun.id
                    ).map.mapKeys { it.key.mapToApi() }
                } else {
                    null
                }

                val ruleViolationsCountTotal = if (evaluatorJobInFinishedState) {
                    ruleViolationService.countForOrtRunIds(ortRun.id)
                } else {
                    null
                }

                val ruleViolationsBySeverityTotal = if (evaluatorJobInFinishedState) {
                    ruleViolationService.countBySeverityForOrtRunIds(ortRun.id).map.mapKeys { it.key.mapToApi() }
                } else {
                    null
                }

                call.respond(
                    HttpStatusCode.OK,
                    OrtRunStatistics(
                        issuesCount = issuesCount,
                        issuesCountBySeverity = issuesBySeverity,
                        issuesCountTotal = issuesCountTotal,
                        issuesCountTotalBySeverity = issuesBySeverityTotal,
                        packagesCount = packagesCount,
                        ecosystems = ecosystems,
                        vulnerabilitiesCount = vulnerabilitiesCount,
                        vulnerabilitiesCountByRating = vulnerabilitiesByRating,
                        vulnerabilitiesCountTotal = vulnerabilitiesCountTotal,
                        vulnerabilitiesCountTotalByRating = vulnerabilitiesByRatingTotal,
                        ruleViolationsCount = ruleViolationsCount,
                        ruleViolationsCountBySeverity = ruleViolationsBySeverity,
                        ruleViolationsCountTotal = ruleViolationsCountTotal,
                        ruleViolationsCountTotalBySeverity = ruleViolationsBySeverityTotal
                    )
                )
            }
        }

        route("projects") {
            get(getRunProjects, requireRunPermission()) {
                val pagingOptions = call.pagingOptions(SortProperty("id", SortDirection.ASCENDING))
                val filters = call.projectFilters()

                call.respondPrepared("projects") { respondAsync ->
                    projectService.getForOrtRunId(
                        call.ortRun.id,
                        pagingOptions.mapToModel(),
                        filters.mapToModel(),
                        respondAsync
                    ).map { projects -> projects.mapToApi { it }.toSearchResponse(filters) }
                }
            }

            route("licenses") {
                get(getRunProjectLicenses, requireRunPermission()) {
                    call.respondPrepared("licenses") { respondAsync ->
                        projectService.getLicensesForOrtRunId(call.ortRun.id, respondAsync)
                    }
                }
            }
        }
    }
}

/**
 * Obtain the [OrtRun] with the ID specified as `runId` parameter in this [ApplicationCall] from the given
 * [repository] and pass it as parameter to the given [handler] function. Return a 404 response if the run cannot be
 * resolved.
 */
internal suspend fun ApplicationCall.forRun(repository: OrtRunRepository, handler: suspend (OrtRun) -> Unit) {
    val runId = requireIdParameter("runId")
    repository.get(runId)?.also { handler(it) } ?: respond(HttpStatusCode.NotFound)
}

/**
 * Extract the parameter for the log level from this [ApplicationCall]. If this parameter is missing or empty, return
 * the default [LogLevel.INFO]. If an invalid log level name is specified, throw a meaningful exception.
 */
private fun ApplicationCall.extractLevel(): LogLevel =
    parameters["level"]?.takeUnless { it.isEmpty() }?.let { findByName<LogLevel>(it) } ?: LogLevel.INFO

/**
 * Extract the parameter for the steps for which logs are to be retrieved from this [ApplicationCall]. If this
 * parameter is missing or empty, the logs for all workers are retrieved. Otherwise, it is interpreted as a
 * comma-delimited list of [LogSource] constants. If an invalid worker name is specified, throw a meaningful exception.
 */
private fun ApplicationCall.extractSteps(): Set<LogSource> =
    parameters["steps"]?.split(',').orEmpty()
        .map { findByName<LogSource>(it) }
        .ifEmpty { LogSource.entries }
        .toSet()

/**
 * Extract the filter for the status from this [ApplicationCall]. If this filter is missing or empty, return
 * null. Otherwise, it is interpreted as a comma-delimited list of [OrtRunStatus] constants to filter the
 * result by. If an invalid status name is specified, throw a meaningful exception. If the first item on the
 * list is a minus, the provided statuses will be excluded from the result.
 */
private fun ApplicationCall.status(): FilterOperatorAndValue<Set<OrtRunStatus>>? {
    val parts = parameters["status"]?.split(',').orEmpty()

    if (parts.isEmpty()) return null

    val operator = if (parts.first() == ("-")) ComparisonOperator.NOT_IN else ComparisonOperator.IN

    val statuses = parts
        .filter { it != "-" }
        .map { findByName<OrtRunStatus>(it) }
        .toSet()

    return FilterOperatorAndValue(
        operator,
        statuses
    )
}

/** Extract the filters for the run's endpoint from this [ApplicationCall]. */
private fun ApplicationCall.filters(): OrtRunFilters =
    OrtRunFilters(
        status = status()
    )

/**
 * Extract the filter for declared licenses from this [ApplicationCall]. If this filter is missing or empty, return
 * null. Otherwise, it is interpreted as a comma-delimited list of license strings to filter the result by. If the
 * first item on the list is a minus, the provided licenses will be excluded from the result.
 */
private fun ApplicationCall.declaredLicense(): FilterOperatorAndValue<Set<String>>? =
    stringSetFilter("declaredLicense")

private fun ApplicationCall.severityFilter(): FilterOperatorAndValue<Set<Severity>>? =
    parameters["severity"]?.let { value ->
        val parts = value.split(',')
        val operator = if (parts.first() == "-") ComparisonOperator.NOT_IN else ComparisonOperator.IN
        val severities = if (operator == ComparisonOperator.NOT_IN) parts.drop(1) else parts

        FilterOperatorAndValue(operator, severities.mapTo(mutableSetOf()) { findByName<Severity>(it) })
    }

/** Extract the filters for the detected licenses from this [ApplicationCall]. */
private fun ApplicationCall.detectedLicenseFilters(): DetectedLicenseFilters =
    DetectedLicenseFilters(
        statuses = enumSetParameter<LicenseFindingStatus>("status"),
        includeExcluded = parameters["includeExcluded"]?.lowercase()?.toBooleanStrictOrNull() ?: true,
        categories = parameters["category"]?.split(',')?.filterTo(mutableSetOf()) { it.isNotEmpty() }.orEmpty(),
        uncategorized = parameters["uncategorized"]?.lowercase()?.toBooleanStrictOrNull() ?: false,
        hideNotChosen = parameters["hideNotChosen"]?.lowercase()?.toBooleanStrictOrNull() ?: false,
        license = parameters["license"],
        expression = parameters["expression"],
        identifier = exactIdentifierParameter(),
        isProject = booleanParameter("isProject"),
        scanner = parameters["scanner"]
    )

/**
 * Return the paging parameters for the license and copyright findings from this [ApplicationCall]. Without a sort
 * parameter, no sort fields are set, so that the findings are sorted by their default order of package and path, as
 * [pagingOptions] only supports a single default property.
 */
private fun ApplicationCall.findingPagingParameters(): ListQueryParameters {
    val listQueryParameters = pagingOptions(SortProperty("identifier", SortDirection.ASCENDING)).mapToModel()

    return if (parameters["sort"].isNullOrBlank()) {
        listQueryParameters.copy(sortFields = emptyList())
    } else {
        listQueryParameters
    }
}

/** Extract the filters for the detected copyrights from this [ApplicationCall]. */
private fun ApplicationCall.detectedCopyrightFilters(): DetectedCopyrightFilters =
    DetectedCopyrightFilters(
        statuses = enumSetParameter<CopyrightFindingStatus>("status"),
        includeExcluded = parameters["includeExcluded"]?.lowercase()?.toBooleanStrictOrNull() ?: true,
        identifier = exactIdentifierParameter(),
        isProject = booleanParameter("isProject"),
        scanner = parameters["scanner"],
        license = parameters["license"],
        expression = parameters["expression"]
    )

/** Return the value of the boolean query parameter with the given [name], or null if it is not set. */
private fun ApplicationCall.booleanParameter(name: String): Boolean? =
    parameters[name]?.let { value ->
        value.lowercase().toBooleanStrictOrNull() ?: throw QueryParametersException(
            "Unsupported '$name' value '$value'. Supported values are: true, false."
        )
    }

/** Return the values of the comma-separated query parameter with the given [name] as enum constants. */
private inline fun <reified E : Enum<E>> ApplicationCall.enumSetParameter(name: String): Set<E> =
    parameters[name]?.split(',')?.filter { it.isNotEmpty() }?.mapTo(mutableSetOf()) { value ->
        enumValues<E>().find { it.name.equals(value, ignoreCase = true) } ?: throw QueryParametersException(
            "Unsupported '$name' value '$value'. Supported values are: ${enumValues<E>().joinToString { it.name }}."
        )
    }.orEmpty()

/**
 * Return the ORT identifier from the 'identifier' query parameter of this [ApplicationCall], which must have the
 * format 'type:namespace:name:version'.
 */
private fun ApplicationCall.exactIdentifierParameter(): ModelIdentifier? =
    parameters["identifier"]?.let { value ->
        val parts = value.split(':', limit = 4)

        if (parts.size != 4) {
            throw QueryParametersException(
                "Invalid 'identifier' value '$value'. The format is 'type:namespace:name:version'."
            )
        }

        ModelIdentifier(parts[0], parts[1], parts[2], parts[3])
    }

/** Extract the package filters from this [ApplicationCall]. */
private fun ApplicationCall.packageFilters(): PackageFilters =
    PackageFilters(
        identifier = identifierFilter(),
        purl = parameters["purl"]?.let { FilterOperatorAndValue(ComparisonOperator.ILIKE, it) },
        declaredLicense = declaredLicense(),
        isDirectDependency = parameters["isDirectDependency"]?.lowercase()?.toBooleanStrictOrNull(),
        excluded = parameters["excluded"]?.lowercase()?.toBooleanStrictOrNull()
    )

/**
 * Extract the filter for the full identifier from this [ApplicationCall]. The 'identifierMatchType' parameter selects
 * a case-insensitive substring match ('substring', the default) or case-sensitive equality ('exact').
 */
private fun ApplicationCall.identifierFilter(): FilterOperatorAndValue<String>? =
    parameters["identifier"]?.let { value ->
        val operator = when (val matchType = parameters["identifierMatchType"] ?: "substring") {
            "substring" -> ComparisonOperator.ILIKE

            "exact" -> ComparisonOperator.EQUALS

            else -> throw QueryParametersException(
                "Unsupported 'identifierMatchType' value '$matchType'. Supported values are 'substring' and 'exact'."
            )
        }

        FilterOperatorAndValue(operator, value)
    }

/** Extract the project filters from this [ApplicationCall]. */
private fun ApplicationCall.projectFilters(): ProjectFilters =
    ProjectFilters(
        identifier = identifierFilter(),
        declaredLicense = stringSetFilter("declaredLicense"),
        definitionFilePath = parameters["definitionFilePath"]?.let {
            FilterOperatorAndValue(ComparisonOperator.ILIKE, it)
        },
        excluded = parameters["excluded"]?.lowercase()?.toBooleanStrictOrNull()
    )

/** Extract the rule violation filters from this [ApplicationCall]. */
private fun ApplicationCall.ruleViolationFilters(): RuleViolationFilters =
    RuleViolationFilters(
        resolved = parameters["resolved"]?.lowercase()?.toBooleanStrictOrNull(),
        identifier = parameters["identifier"]?.let { FilterOperatorAndValue(ComparisonOperator.ILIKE, it) },
        purl = parameters["purl"]?.let { FilterOperatorAndValue(ComparisonOperator.ILIKE, it) },
        severity = severityFilter(),
        rule = stringSetFilter("rule")
    )

/** Extract the issue filters from this [ApplicationCall]. */
private fun ApplicationCall.issueFilters(): IssueFilter =
    IssueFilter(
        resolved = parameters["resolved"]?.lowercase()?.toBooleanStrictOrNull(),
        identifier = parameters["identifier"]?.let {
            FilterOperatorAndValue(ComparisonOperator.ILIKE, it)
        },
        purl = parameters["purl"]?.let {
            FilterOperatorAndValue(ComparisonOperator.ILIKE, it)
        },
        severity = severityFilter()
    )

/** Extract the health metric filters from this [ApplicationCall]. */
private fun ApplicationCall.healthMetricFilters(): HealthMetricFilters =
    HealthMetricFilters(
        identifier = parameters["identifier"]?.let { FilterOperatorAndValue(ComparisonOperator.ILIKE, it) },
        purl = parameters["purl"]?.let { FilterOperatorAndValue(ComparisonOperator.ILIKE, it) },
        advisors = stringSetFilter("advisors")
    )

/** Extract the vulnerability filters from this [ApplicationCall]. */
private fun ApplicationCall.vulnerabilityFilters() =
    VulnerabilityFilters(
        resolved = parameters["resolved"]?.lowercase()?.toBooleanStrictOrNull(),
        fixAvailable = parameters["fixAvailable"]?.lowercase()?.toBooleanStrictOrNull(),
        rating = vulnerabilityRatingFilter(),
        identifier = vulnerabilityIdentifierFilter(),
        purl = vulnerabilityPurlFilter(),
        externalId = vulnerabilityExternalIdFilter(),
        advisors = vulnerabilityAdvisorFilter()
    )

/** Return whether the client of this [ApplicationCall] prefers an asynchronous response, as defined in RFC 7240. */
private fun ApplicationCall.prefersRespondAsync(): Boolean =
    request.headers.getAll(HttpHeaders.Prefer).orEmpty()
        .flatMap { it.split(',') }
        .any { preference -> preference.substringBefore(';').substringBefore('=').trim().equals(RESPOND_ASYNC, true) }

/**
 * Respond with the data returned by [get], which is called with whether the client prefers an asynchronous response.
 * If the data is still being prepared, respond with `202 Accepted` to clients that prefer an asynchronous response,
 * and with `503 Service Unavailable` to other clients, together with a `Retry-After` header. Use the given [dataName]
 * in the error message if preparing the data failed.
 */
private suspend inline fun <reified T : Any> ApplicationCall.respondPrepared(
    dataName: String,
    get: (respondAsync: Boolean) -> PreparedResult<T>
) {
    val respondAsync = prefersRespondAsync()
    if (respondAsync) response.header(HttpHeaders.PreferenceApplied, RESPOND_ASYNC)

    when (val result = get(respondAsync)) {
        is PreparedResult.Available -> respond(HttpStatusCode.OK, result.data)

        PreparedResult.Preparing -> {
            response.header(HttpHeaders.RetryAfter, PREPARING_RETRY_AFTER_SECONDS)
            respond(if (respondAsync) HttpStatusCode.Accepted else HttpStatusCode.ServiceUnavailable)
        }

        is PreparedResult.Failed -> respond(
            HttpStatusCode.InternalServerError,
            ErrorResponse("Failed to prepare the $dataName of the ORT run.", result.error)
        )
    }
}

/** A key under which the current [OrtRun] is stored in the current call. */
private val keyOrtRun = AttributeKey<OrtRun>("RunsRoute.OrtRun")

/** The current [OrtRun] stored in this [ApplicationCall]. */
private val ApplicationCall.ortRun: OrtRun
    get() = attributes[keyOrtRun]
