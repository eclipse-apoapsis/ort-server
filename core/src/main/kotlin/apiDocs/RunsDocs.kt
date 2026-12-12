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

package org.eclipse.apoapsis.ortserver.core.apiDocs

import io.github.smiley4.ktoropenapi.config.RouteConfig

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.api.v1.model.AdvisorDetails
import org.eclipse.apoapsis.ortserver.api.v1.model.AdvisorHealthMetrics
import org.eclipse.apoapsis.ortserver.api.v1.model.ComparisonOperator
import org.eclipse.apoapsis.ortserver.api.v1.model.Criticality
import org.eclipse.apoapsis.ortserver.api.v1.model.EcosystemStats
import org.eclipse.apoapsis.ortserver.api.v1.model.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.api.v1.model.HealthMetric
import org.eclipse.apoapsis.ortserver.api.v1.model.HealthSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.Issue
import org.eclipse.apoapsis.ortserver.api.v1.model.JobSummaries
import org.eclipse.apoapsis.ortserver.api.v1.model.LicenseSource
import org.eclipse.apoapsis.ortserver.api.v1.model.Licenses
import org.eclipse.apoapsis.ortserver.api.v1.model.LogLevel
import org.eclipse.apoapsis.ortserver.api.v1.model.LogSource
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRun
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatistics
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatus
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.Package
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageCuration
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageCurationData
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageHealthMetrics
import org.eclipse.apoapsis.ortserver.api.v1.model.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.api.v1.model.Project
import org.eclipse.apoapsis.ortserver.api.v1.model.ProjectFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.RemoteArtifact
import org.eclipse.apoapsis.ortserver.api.v1.model.RepositoryType
import org.eclipse.apoapsis.ortserver.api.v1.model.RuleViolation
import org.eclipse.apoapsis.ortserver.api.v1.model.Severity
import org.eclipse.apoapsis.ortserver.api.v1.model.ShortestDependencyPath
import org.eclipse.apoapsis.ortserver.api.v1.model.UserDisplayName
import org.eclipse.apoapsis.ortserver.api.v1.model.VcsInfo
import org.eclipse.apoapsis.ortserver.api.v1.model.Vulnerability
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityRating
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityReference
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityWithDetails
import org.eclipse.apoapsis.ortserver.shared.apimodel.AppliedIssueResolution
import org.eclipse.apoapsis.ortserver.shared.apimodel.AppliedRuleViolationResolution
import org.eclipse.apoapsis.ortserver.shared.apimodel.AppliedVulnerabilityResolution
import org.eclipse.apoapsis.ortserver.shared.apimodel.ErrorResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier
import org.eclipse.apoapsis.ortserver.shared.apimodel.IssueResolution
import org.eclipse.apoapsis.ortserver.shared.apimodel.IssueResolutionReason
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedSearchResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagingData
import org.eclipse.apoapsis.ortserver.shared.apimodel.ResolutionSource
import org.eclipse.apoapsis.ortserver.shared.apimodel.RuleViolationResolution
import org.eclipse.apoapsis.ortserver.shared.apimodel.RuleViolationResolutionReason
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortDirection
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortProperty
import org.eclipse.apoapsis.ortserver.shared.apimodel.VulnerabilityResolution
import org.eclipse.apoapsis.ortserver.shared.apimodel.VulnerabilityResolutionReason
import org.eclipse.apoapsis.ortserver.shared.ktorutils.jsonBody
import org.eclipse.apoapsis.ortserver.shared.ktorutils.standardListQueryParameters

val getRun: RouteConfig.() -> Unit = {
    operationId = "getRun"
    summary = "Get details of an ORT run"
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The run's ID."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<OrtRun> {
                example("Get ORT run") {
                    value = OrtRun(
                        id = 1,
                        index = 2,
                        organizationId = 1,
                        productId = 1,
                        repositoryId = 1,
                        revision = "main",
                        createdAt = CREATED_AT,
                        jobConfigs = fullJobConfigurations,
                        resolvedJobConfigs = fullJobConfigurations,
                        jobs = jobs,
                        status = OrtRunStatus.ACTIVE,
                        finishedAt = null,
                        labels = mapOf("label key" to "label value"),
                        issues = emptyList(),
                        jobConfigContext = null,
                        resolvedJobConfigContext = "32f955941e94d0a318e1c985903f42af924e9050",
                        traceId = "35b67724-a85a-4cc4-b2a4-60fd914634e7",
                        environmentConfigPath = null,
                        userDisplayName = UserDisplayName("john.doe", "John Doe"),
                        paths = examplePathIncludesExcludes,
                        scopes = exampleScopeIncludesExcludes
                    )
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val deleteRun: RouteConfig.() -> Unit = {
    operationId = "deleteRun"
    summary = "Delete an ORT run"
    description = "This operation deletes an ORT run and all generated data, including the generated reports."
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The run's ID."
        }
    }

    response {
        HttpStatusCode.NoContent to {
            description = "Successfully deleted the ORT run."
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val getRunReport: RouteConfig.() -> Unit = {
    operationId = "getRunReport"
    summary = "Download a report of an ORT run"
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }
        pathParameter<String>("fileName") {
            description = "The name of the report file to be downloaded."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success. The response body contains the requested report file."
            header<String>("Content-Type") {
                description = "The content type is set to the media type derived from the report file."
            }
        }

        HttpStatusCode.NotFound to {
            description = "The requested report file or the ORT run could not be resolved."
        }
    }
}

val getRunLogs: RouteConfig.() -> Unit = {
    operationId = "getRunLogs"
    summary = "Download an archive with selected logs of an ORT run"
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        queryParameter<String>("level") {
            description = "The log level; can be one of " +
                    LogLevel.entries.joinToString { "'$it'" } + " (ignoring case). " +
                    "Only logs of this level or higher are retrieved. Defaults to 'INFO' if missing."
        }

        queryParameter<String>("steps") {
            description = "Defines the run steps for which logs are to be retrieved. This is a comma-separated " +
                    "string with the following allowed steps: " + LogSource.entries.joinToString { "'$it'" } +
                    " (ignoring case). If missing, the logs for all steps are retrieved."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success. The response body contains a Zip archive with the selected log files."
            header<String>("Content-Type") {
                description = "The content type is set to 'application/zip'."
            }
            header<String>("Content-Disposition") {
                description = "Contains the suggested file name of the archive."
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "Invalid values have been provided for the log level or steps parameters."
        }
    }
}

val getRunIssues: RouteConfig.() -> Unit = {
    operationId = "getRunIssues"
    summary = "Get the issues of an ORT run"
    description = "Supported sort fields are 'timestamp', 'source', 'message', 'severity', 'affectedPath', " +
            "'identifier', 'purl', 'status', and 'worker'."
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        queryParameter<Boolean>("resolved") {
            description =
                """
                    If true, only resolved issues are returned. If false, only unresolved issues are returned.
                    If missing, both resolved and unresolved issues are returned.
                """.trimIndent()
        }

        queryParameter<String>("identifier") {
            description = "Defines an ORT package identifier to filter the results by. Uses a case-insensitive " +
                    "substring match against the full ORT coordinates."
        }

        queryParameter<String>("purl") {
            description = "Defines a package purl to filter the results by. Uses a case-insensitive substring match " +
                    "against the effective purl, where a curated purl takes precedence over the analyzer purl. " +
                    "Issues of projects, which have no purl, are matched against their ORT identifier instead."
        }

        queryParameter<String>("severity") {
            description = "Defines the severities to filter the results by. This is a comma-separated string with " +
                    "the following allowed severities: " + Severity.entries.joinToString { "'$it'" } +
                    " (ignoring case). Add a minus as the first item to exclude issues with the specified " +
                    "severities, e.g. '-,HINT,WARNING'."
        }

        standardListQueryParameters()
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<PagedResponse<Issue>> {
                example("Get issues for an ORT run") {
                    value = PagedResponse(
                        listOf(
                            Issue(
                                message = "An issue",
                                severity = Severity.ERROR,
                                source = "source",
                                timestamp = CREATED_AT,
                                howToFix = "Upgrade the affected dependency to version **2.0** or later.",
                                resolutions = listOf(
                                    AppliedIssueResolution(
                                        message = "An issue",
                                        messageHash = "stable-message-hash",
                                        reason = IssueResolutionReason.BUILD_TOOL_ISSUE,
                                        comment = "Tracked upstream.",
                                        source = ResolutionSource.SERVER,
                                        isDeleted = false
                                    )
                                ),
                                unappliedResolutions = listOf(
                                    IssueResolution(
                                        message = "A future issue",
                                        reason = IssueResolutionReason.SCANNER_ISSUE,
                                        comment = "Will apply on the next run.",
                                        source = ResolutionSource.SERVER
                                    )
                                )
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 1,
                            sortProperties = listOf(SortProperty("timestamp", SortDirection.DESCENDING))
                        )
                    )
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val getRunVulnerabilities: RouteConfig.() -> Unit = {
    operationId = "getRunVulnerabilities"
    summary = "Get the vulnerabilities found in an ORT run"
    description = """
        Supported sort fields are 'rating', 'externalId', 'identifier', 'purl', and 'epssScore'. The 'epssScore' is the
        highest EPSS probability among the references of a vulnerability. Vulnerabilities without an EPSS score come
        last in both directions. Vulnerabilities with the same EPSS score are sorted by rating in the same direction,
        unless 'rating' is also given as a sort field.

        The vulnerabilities are prepared for querying when they are requested for the first time. Usually, the request
        waits until they are prepared. If that takes too long, the response has the status 'Service Unavailable' and a
        'Retry-After' header with the number of seconds after which the request should be repeated. Clients that send
        the header 'Prefer: respond-async' receive the status 'Accepted' instead, after a shorter time.
    """.trimIndent()
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        headerParameter<String>(HttpHeaders.Prefer) {
            description = "Set to 'respond-async' to receive the status 'Accepted' while the vulnerabilities are " +
                    "being prepared."
            required = false
        }

        standardListQueryParameters()

        queryParameter<Boolean>("resolved") {
            description =
                """
                    If true, only resolved vulnerabilities are returned. If false, only unresolved vulnerabilities are
                    returned. If missing, both resolved and unresolved vulnerabilities are returned.
                """.trimIndent()
        }

        queryParameter<Boolean>("fixAvailable") {
            description =
                """
                    If true, only vulnerabilities for which at least one fixed version is known are returned. If false,
                    only vulnerabilities without any known fixed version are returned. If missing, vulnerabilities are
                    returned regardless of fix availability. This does not take the version of the affected package into
                    account; a known fixed version may be older than the version in use.
                """.trimIndent()
            required = false
        }

        queryParameter<String>("rating") {
            description = "Defines the ratings to filter the results by. This is a comma-separated string with the " +
                    "following allowed ratings: " + VulnerabilityRating.entries.joinToString { "'$it'" } +
                    " (ignoring case). Add a minus as the first item to exclude vulnerabilities with the specified " +
                    "ratings, e.g. '-,HIGH'."
        }

        queryParameter<String>("identifier") {
            description = "Defines an ORT package identifier to filter the results by. Uses a case-insensitive " +
                    "substring match."
        }

        queryParameter<String>("purl") {
            description = "Defines a purl to filter the results by. Uses a case-insensitive substring match. " +
                    "Vulnerabilities of projects, which have no purl, are matched against their ORT identifier instead."
        }

        queryParameter<String>("externalId") {
            description = "Defines an external ID to filter the results by. Uses a case-insensitive " +
                    "substring match."
        }
        queryParameter<String>("advisors") {
            description = "Defines the advisors to filter the results by. This is a comma-separated string of " +
                    "advisor names (e.g. 'OSV,VulnerableCode'). Add a minus as the first item to exclude " +
                    "vulnerabilities from the specified advisors, e.g. '-,OSV'."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<PagedResponse<VulnerabilityWithDetails>> {
                example("Get vulnerabilities for an ORT run") {
                    value = PagedResponse(
                        listOf(
                            VulnerabilityWithDetails(
                                vulnerability = Vulnerability(
                                    externalId = "CVE-2021-1234",
                                    summary = "A vulnerability",
                                    description = "A description",
                                    references = listOf(
                                        VulnerabilityReference(
                                            "https://example.com",
                                            "CVSS3",
                                            "HIGH",
                                            9.8f,
                                            "CVSS:3.0/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                        )
                                    )
                                ),
                                identifier = Identifier("Maven", "org.namespace", "name", "1.0"),
                                rating = VulnerabilityRating.HIGH,
                                resolutions = listOf(
                                    AppliedVulnerabilityResolution(
                                        externalId = "CVE-2021-1234",
                                        reason = VulnerabilityResolutionReason.INEFFECTIVE_VULNERABILITY,
                                        comment = "A comment why the vulnerability can be resolved.",
                                        source = ResolutionSource.REPOSITORY_FILE,
                                        isDeleted = false
                                    )
                                ),
                                unappliedResolutions = listOf(
                                    VulnerabilityResolution(
                                        externalId = "CVE-2021-1234",
                                        reason = VulnerabilityResolutionReason.NOT_A_VULNERABILITY,
                                        comment = "A comment why the vulnerability is not a vulnerability.",
                                        source = ResolutionSource.SERVER
                                    )
                                ),
                                advisor = AdvisorDetails(name = "VulnerableCode"),
                                purl = "pkg:maven/org.namespace/name@1.0",
                                firstFixedVersions = setOf("1.7", "2.4", "3.3")
                            ),
                            // Projects have no purl.
                            VulnerabilityWithDetails(
                                vulnerability = Vulnerability(
                                    externalId = "CVE-2021-5678",
                                    summary = "A vulnerability of a project",
                                    description = "A description",
                                    references = emptyList()
                                ),
                                identifier = Identifier("Gradle", "org.namespace", "project", "1.0"),
                                rating = VulnerabilityRating.MEDIUM,
                                resolutions = emptyList(),
                                unappliedResolutions = emptyList(),
                                advisor = AdvisorDetails(name = "VulnerableCode")
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 2,
                            sortProperties = listOf(SortProperty("rating", SortDirection.DESCENDING))
                        )
                    )
                }
            }
        }

        HttpStatusCode.Accepted to {
            description = "The vulnerabilities are being prepared and the client prefers an asynchronous response. " +
                    "Repeat the request after the time given in the 'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
            header<String>(HttpHeaders.PreferenceApplied) {
                description = "Set to 'respond-async' if the preference for an asynchronous response was applied."
            }
        }

        HttpStatusCode.ServiceUnavailable to {
            description = "The vulnerabilities are still being prepared. Repeat the request after the time given in " +
                    "the 'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
        }

        HttpStatusCode.InternalServerError to {
            description = "Preparing the vulnerabilities failed. They are prepared again on a later request."
            jsonBody<ErrorResponse> {}
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "An unsupported sort field was provided."
        }
    }
}

val getRunVulnerabilityAdvisors: RouteConfig.() -> Unit = {
    operationId = "getRunVulnerabilityAdvisors"
    summary = "Get the advisors used for vulnerability checks in an ORT run"
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success. The advisors are sorted by name."
            jsonBody<List<String>> {
                example("Get vulnerability advisors for an ORT run") {
                    value = listOf("NexusIQ", "OSV", "VulnerableCode")
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val getRunHealthMetrics: RouteConfig.() -> Unit = {
    operationId = "getRunHealthMetrics"
    summary = "Get the project health metrics of the packages of an ORT run"
    description = """
        Return one item for each package that an advisor reported health data for, with the results grouped by
        advisor. Projects are included if an advisor rated them. A project has no PURL, so the 'purl' filter and sorting
        use its identifier instead.

        Supported sort fields are 'overallScore', 'criticalityCounts', 'identifier', and 'purl'. 'overallScore' sorts
        by the worst overall score of a package, compared as a fraction of the scale of each score, so that scores of
        advisors with different scales can be compared. In ascending order, the package with the worst score comes
        first. 'criticalityCounts' sorts by the number of 'CRITICAL', then 'HIGH', then 'MEDIUM' metrics. Packages
        without an overall score come last in both directions.
    """.trimIndent()
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        standardListQueryParameters()

        queryParameter<String>("identifier") {
            description = "Defines an ORT package identifier to filter the results by. Uses a case-insensitive " +
                    "substring match."
        }

        queryParameter<String>("purl") {
            description = "Defines a purl to filter the results by. Uses a case-insensitive substring match."
        }

        queryParameter<String>("advisors") {
            description = "Defines the advisors to filter the results by. This is a comma-separated string of " +
                    "advisor names (e.g. 'Scorecard,Crossd'), compared ignoring case. Add a minus as the first item " +
                    "to exclude the specified advisors, e.g. '-,Crossd'. The results of the other advisors are left " +
                    "out of the returned packages, and the criticality counts and the sorting cover only the " +
                    "returned results."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<PagedResponse<PackageHealthMetrics>> {
                example("Get the project health metrics of an ORT run") {
                    value = PagedResponse(
                        listOf(
                            PackageHealthMetrics(
                                identifier = Identifier("NPM", "", "debug", "4.4.1"),
                                purl = "pkg:npm/debug@4.4.1",
                                criticalityCounts = mapOf(Criticality.CRITICAL to 1),
                                advisorResults = listOf(
                                    AdvisorHealthMetrics(
                                        advisor = AdvisorDetails(name = "Scorecard"),
                                        summary = HealthSummary(
                                            overallScore = HealthMetric(
                                                name = "Aggregate-Score",
                                                minValue = 0.0,
                                                maxValue = 10.0,
                                                higherIsBetter = true,
                                                value = 3.9
                                            ),
                                            analyzedAt = Instant.parse("2025-06-02T06:12:41Z"),
                                            analyzedRevision = "4e8a3e5ac1f3e5d49c4d4ce71d5ec24b9a7bb4e0",
                                            toolVersion = "v5.2.1"
                                        ),
                                        metrics = listOf(
                                            HealthMetric(
                                                name = "Code-Review",
                                                documentation = "Determines if the project requires human code " +
                                                        "review before pull requests are merged.",
                                                documentationLink = "https://github.com/ossf/scorecard/blob/" +
                                                        "main/docs/checks.md#code-review",
                                                minValue = 0.0,
                                                maxValue = 10.0,
                                                higherIsBetter = true,
                                                value = 0.0,
                                                referenceValue = 5.0,
                                                criticality = Criticality.CRITICAL,
                                                reason = "Found 0/30 approved changesets.",
                                                details = emptyList()
                                            )
                                        )
                                    )
                                )
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 1,
                            sortProperties = listOf(SortProperty("overallScore", SortDirection.ASCENDING))
                        )
                    )
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "An unsupported sort field was provided."
        }
    }
}

val getRunHealthMetricAdvisors: RouteConfig.() -> Unit = {
    operationId = "getRunHealthMetricAdvisors"
    summary = "Get the advisors that reported project health metrics in an ORT run"
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success. The advisors are sorted by name."
            jsonBody<List<String>> {
                example("Get the health metric advisors of an ORT run") {
                    value = listOf("Crossd", "Scorecard")
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val getRunRuleViolations: RouteConfig.() -> Unit = {
    operationId = "getRunRuleViolations"
    summary = "Get the rule violations found in an ORT run"
    description = "Supported sort fields are 'identifier', 'purl', 'status', 'severity', and 'rule'."
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        queryParameter<String>("identifier") {
            description = "Defines an ORT package identifier to filter the results by. Uses a case-insensitive " +
                    "substring match against the full ORT coordinates."
        }

        queryParameter<String>("purl") {
            description = "Defines a package purl to filter the results by. Uses a case-insensitive substring match " +
                    "against the effective purl, where a curated purl takes precedence over the analyzer purl. " +
                    "Rule violations of projects, which have no purl, are matched against their ORT identifier instead."
        }

        queryParameter<String>("severity") {
            description = "Defines the severities to filter the results by. This is a comma-separated string with " +
                    "the following allowed severities: " + Severity.entries.joinToString { "'$it'" } +
                    " (ignoring case). Add a minus as the first item to exclude rule violations with the specified " +
                    "severities, e.g. '-,HINT,WARNING'."
        }

        queryParameter<String>("rule") {
            description = "Defines the exact rule names to filter the results by as a comma-separated string. Add a " +
                    "minus as the first item to exclude rule violations with the specified rules, e.g. " +
                    "'-,Unmapped declared license found'."
        }

        queryParameter<Boolean>("resolved") {
            description =
                """
                    If true, only resolved rule violations are returned. If false, only unresolved rule violations are
                    returned. If missing, both resolved and unresolved rule violations are returned.
                """.trimIndent()
        }

        standardListQueryParameters()
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<PagedResponse<RuleViolation>> {
                example("Get rule violations for an ORT run") {
                    value = PagedResponse(
                        listOf(
                            RuleViolation(
                                "Unmapped declared license found",
                                Identifier(
                                    "Maven",
                                    "org.glassfish.jersey.media",
                                    "jersey-media-jaxb",
                                    "2.42"
                                ),
                                "GPL-1.0-or-later",
                                LicenseSource.DETECTED,
                                setOf(LicenseSource.DECLARED, LicenseSource.DETECTED),
                                Severity.ERROR,
                                "The declared license 'LPGL-2.1' could not be mapped to a valid SPDX expression.",
                                """
                                    |Please add a declared license mapping via a curation for package
                                    |'SpdxDocumentFile::hal:7.70.0'.
                                    |If this is a false-positive or ineffective finding, it can be fixed in your 
                                    |`.ort.yml` file:
                                    |```yaml
                                    |---
                                    |curations:
                                    |  packages:
                                    |  - id: \"SpdxDocumentFile::hal:7.70.0\"
                                    |    curations:
                                    |      comment: \"<Describe the reason for the curation.>\"
                                    |      declared_license_mapping:
                                    |        LPGL-2.1: <Insert correct license.>
                                    |```
                                    |Documentation in how to configure curations in the `.ort.yml` file can be found
                                    |[here](https://oss-review-toolkit.org/ort/docs/configuration/ort-yml).
                                    """.trimMargin(),
                                resolutions = listOf(
                                    AppliedRuleViolationResolution(
                                        message =
                                            "The declared license '.*' could not be mapped to a valid SPDX expression.",
                                        reason = RuleViolationResolutionReason.CANT_FIX_EXCEPTION,
                                        comment = "A comment why the rule violation can be resolved.",
                                        source = ResolutionSource.REPOSITORY_FILE,
                                        isDeleted = false
                                    )
                                ),
                                unappliedResolutions = listOf(
                                    RuleViolationResolution(
                                        message =
                                            "The declared license '.*' could not be mapped to a valid SPDX expression.",
                                        messageHash = "4f91c6a7d2dca0f5fd8f2e791ec0a31b66e6f0fc",
                                        reason = RuleViolationResolutionReason.LICENSE_ACQUIRED_EXCEPTION,
                                        comment = "A server-managed rule violation resolution for future runs.",
                                        source = ResolutionSource.SERVER
                                    )
                                )
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 1,
                            sortProperties = listOf(SortProperty("rule", SortDirection.ASCENDING))
                        )
                    )
                    description = """
                        A list of all rule violations found in the ORT run.
                        Note: ORT may now detect multiple license sources for a single rule violation. These are
                        available in the `licenseSources` property. For backward compatibility, there is also a
                        `licenseSource` property containing only the first license source if available. This is
                        deprecated, and clients should migrate to using the `licenseSources` property.
                    """.trimIndent()
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val getRunRuleViolationRules: RouteConfig.() -> Unit = {
    operationId = "getRunRuleViolationRules"
    summary = "Get the rules found in an ORT run"
    description = "Returns the distinct rule names found in the run, sorted case-insensitively by name."
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<List<String>> {
                example("Get rules for an ORT run") {
                    value = listOf("LicenseRule", "VulnerabilityRule")
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val getRunPackages: RouteConfig.() -> Unit = {
    operationId = "getRunPackages"
    summary = "Get the packages found in an ORT run"
    description = """
        Supported sort fields are 'identifier', 'purl', 'processedDeclaredLicense', 'effectiveLicense', and
        'publishedAt'. By default, packages are sorted by purl in ascending order. When sorting by 'publishedAt' or
        'effectiveLicense', packages with an unknown publication date or without an effective license come last in
        both directions. Filters and sort fields use the values of the packages with the
        curations applied. A package's 'publishedAt' is the date from its applied curation with the highest priority
        that has one, or else the package's own date. Publication dates are provided by package curation providers such
        as 'ClearlyDefined' or 'OpenSourceInsights', which must be enabled in the analyzer job configuration of the
        run. Dates are not known for every package.

        The property 'excluded' tells whether a package is excluded by the excludes of the run. Runs that were analyzed
        with the analyzer option 'skipExcluded' do not contain excluded packages, so none of their packages is
        excluded.

        The property 'resolvedLicenses' contains the concluded, declared, detected, and effective licenses that ORT
        resolved for a package, and the license choices that were applied to the effective license. They are stored by
        the evaluator, or by the reporter if no evaluator job is configured, so the property is missing as long as
        none of them has run, and for runs that were made before these licenses were stored.

        The packages are prepared for querying when they are requested for the first time. Usually, the request waits
        until they are prepared. If that takes too long, the response has the status 'Service Unavailable' and a
        'Retry-After' header with the number of seconds after which the request should be repeated. Clients that send
        the header 'Prefer: respond-async' receive the status 'Accepted' instead, after a shorter time.
    """.trimIndent()
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        headerParameter<String>(HttpHeaders.Prefer) {
            description = "Set to 'respond-async' to receive the status 'Accepted' while the packages are being " +
                    "prepared."
            required = false
        }

        queryParameter<String>("identifier") {
            description = "Defines an ORT package identifier for which the packages are to be retrieved. This uses a " +
                    "case-insensitive substring match by default."
        }

        queryParameter<String>("identifierMatchType") {
            description = "How to match the identifier filter: 'substring' performs a case-insensitive substring " +
                    "match (the default), while 'exact' performs case-sensitive equality."
        }

        queryParameter<String>("purl") {
            description = "Defines a purl for which the packages are to be retrieved. This uses a case-insensitive " +
                    "substring match."
        }

        queryParameter<String>("declaredLicense") {
            description = "Defines the displayed declared license values for which packages are to be retrieved, " +
                    "including processed declared licenses and unmapped declared license strings. This is a " +
                    "comma-separated string. Add a minus as the first item to exclude packages with the specified " +
                    "licenses, e.g. '-,MIT'."
        }

        queryParameter<Boolean>("isDirectDependency") {
            description = "Filter packages by dependency type. true = direct, false = transitive, omit for all."
            required = false
        }

        queryParameter<Boolean>("excluded") {
            description = "Filter packages by excluded status. true = excluded, false = not excluded, omit for all."
            required = false
        }

        standardListQueryParameters()
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<PagedSearchResponse<Package, PackageFilters>> {
                example("Get packages for an ORT run") {
                    value = PagedSearchResponse(
                        listOf(
                            Package(
                                identifier = Identifier("Maven", "org.example", "name", "1.0"),
                                purl = "pkg:maven/org.example/name@1.0",
                                cpe = null,
                                authors = setOf("author1", "author2"),
                                declaredLicenses = setOf("license1", "license2"),
                                processedDeclaredLicense = ProcessedDeclaredLicense(
                                    spdxExpression = "Apache-2.0",
                                    mappedLicenses = emptyMap(),
                                    unmappedLicenses = emptySet()
                                ),
                                description = "A description",
                                homepageUrl = "https://example.com/namespace/name",
                                binaryArtifact = RemoteArtifact("url", "hashValue", "hashAlgorithm"),
                                sourceArtifact = RemoteArtifact("url", "hashValue", "hashAlgorithm"),
                                vcs = VcsInfo(RepositoryType.GIT.name, "url", "revision", "path"),
                                vcsProcessed = VcsInfo(RepositoryType.GIT.name, "url", "revision", "path"),
                                isMetadataOnly = false,
                                isModified = false,
                                sourceCodeOrigins = null,
                                labels = emptyMap(),
                                publishedAt = Instant.parse("2024-05-06T07:08:09Z"),
                                shortestDependencyPaths = listOf(
                                    ShortestDependencyPath(
                                        scope = "productionRuntimeClasspath",
                                        projectIdentifier = Identifier("Gradle", "", "project-name", "1.0"),
                                        path = listOf(
                                            Identifier("Maven", "org.example", "some", "1.0"),
                                            Identifier("Maven", "org.example", "other", "1.0")
                                        )
                                    )
                                ),
                                curations = listOf(
                                    PackageCuration(
                                        providerName = "Example",
                                        data = PackageCurationData(
                                            comment = "Fix the homepage URL and add the publication date.",
                                            purl = null,
                                            cpe = null,
                                            authors = null,
                                            concludedLicense = null,
                                            description = null,
                                            homepageUrl = "https://example.org",
                                            binaryArtifact = null,
                                            sourceArtifact = null,
                                            vcs = null,
                                            isMetadataOnly = null,
                                            isModified = null,
                                            declaredLicenseMapping = emptyMap(),
                                            sourceCodeOrigins = null,
                                            labels = emptyMap(),
                                            publishedAt = Instant.parse("2024-05-06T07:08:09Z")
                                        )
                                    )
                                )
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 1,
                            sortProperties = listOf(SortProperty("purl", SortDirection.ASCENDING))
                        ),
                        PackageFilters(
                            identifier = FilterOperatorAndValue(
                                operator = ComparisonOperator.ILIKE,
                                value = "Maven:org.example/name@1.0"
                            ),
                            purl = FilterOperatorAndValue(
                                operator = ComparisonOperator.ILIKE,
                                value = "pkg:maven/org.example/name@1.0"
                            ),
                            declaredLicense = FilterOperatorAndValue(
                                operator = ComparisonOperator.IN,
                                value = setOf("Apache-2.0")
                            ),
                            isDirectDependency = true
                        )
                    )
                }
            }
        }

        HttpStatusCode.Accepted to {
            description = "The packages are being prepared and the client prefers an asynchronous response. " +
                    "Repeat the request after the time given in the 'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
            header<String>(HttpHeaders.PreferenceApplied) {
                description = "Set to 'respond-async' if the preference for an asynchronous response was applied."
            }
        }

        HttpStatusCode.ServiceUnavailable to {
            description = "The packages are still being prepared. Repeat the request after the time given in the " +
                    "'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
        }

        HttpStatusCode.InternalServerError to {
            description = "Preparing the packages failed. They are prepared again on a later request."
            jsonBody<ErrorResponse> {}
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "If 'identifierMatchType' or the sort field has an unsupported value."
        }
    }
}

val getRunProjects: RouteConfig.() -> Unit = {
    operationId = "getRunProjects"
    summary = "Get the projects found in an ORT run"
    description = """
        Supported sort fields are 'identifier', 'declaredLicense', 'effectiveLicense', and 'definitionFilePath'. When
        sorting by 'effectiveLicense', projects without an effective license come last in both directions. By default,
        and if they have the same value for the sort fields, projects are sorted by the internal ID of their
        identifier. The sort field 'id' is deprecated: It sorts by the same internal ID and is only supported for
        existing clients.

        The property 'excluded' tells whether a project is excluded by the excludes of the run. Runs that were analyzed
        with the analyzer option 'skipExcluded' do not contain excluded projects, so none of their projects is
        excluded.

        The property 'resolvedLicenses' contains the declared, detected, and effective licenses that ORT resolved for a
        project, and the license choices that were applied to the effective license. They are stored by the evaluator,
        or by the reporter if no evaluator job is configured, so the property is missing as long as none of them has
        run, and for runs that were made before these licenses were stored.

        The projects are prepared for querying when they are requested for the first time. Usually, the request waits
        until they are prepared. If that takes too long, the response has the status 'Service Unavailable' and a
        'Retry-After' header with the number of seconds after which the request should be repeated. Clients that send
        the header 'Prefer: respond-async' receive the status 'Accepted' instead, after a shorter time.
    """.trimIndent()
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        headerParameter<String>(HttpHeaders.Prefer) {
            description = "Set to 'respond-async' to receive the status 'Accepted' while the projects are being " +
                    "prepared."
            required = false
        }

        queryParameter<String>("identifier") {
            description = "Defines an ORT project identifier to filter the results by. Uses a case-insensitive " +
                    "substring match against the full ORT coordinates by default."
        }

        queryParameter<String>("identifierMatchType") {
            description = "How to match the identifier filter: 'substring' performs a case-insensitive substring " +
                    "match (the default), while 'exact' performs case-sensitive equality."
        }

        queryParameter<String>("declaredLicense") {
            description = "Defines the displayed declared license values for which projects are to be retrieved, " +
                    "including processed declared licenses and unmapped declared license strings. This is a " +
                    "comma-separated string. Add a minus as the first item to exclude projects with the specified " +
                    "licenses, e.g. '-,MIT'."
        }

        queryParameter<String>("definitionFilePath") {
            description = "Defines a definition file path to filter the results by. Uses a case-insensitive " +
                    "substring match."
        }

        queryParameter<Boolean>("excluded") {
            description = "Filter projects by excluded status. true = excluded, false = not excluded, omit for all."
            required = false
        }

        standardListQueryParameters()
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<PagedSearchResponse<Project, ProjectFilters>> {
                example("Get projects for an ORT run") {
                    value = PagedSearchResponse(
                        listOf(
                            Project(
                                identifier = Identifier("Maven", "org.namespace", "name", "1.0"),
                                cpe = null,
                                definitionFilePath = "path/to/definition",
                                authors = setOf("author1", "author2"),
                                declaredLicenses = setOf("license1", "license2"),
                                processedDeclaredLicense = ProcessedDeclaredLicense(
                                    spdxExpression = "Expression",
                                    mappedLicenses = emptyMap(),
                                    unmappedLicenses = emptySet()
                                ),
                                vcs = VcsInfo(RepositoryType.GIT.name, "url", "revision", "path"),
                                vcsProcessed = VcsInfo(RepositoryType.GIT.name, "url", "revision", "path"),
                                description = "A description",
                                homepageUrl = "https://example.com/namespace/name",
                                scopeNames = setOf("scope1", "scope2")
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 1,
                            sortProperties = listOf(SortProperty("id", SortDirection.ASCENDING))
                        ),
                        ProjectFilters(
                            identifier = FilterOperatorAndValue(ComparisonOperator.ILIKE, "org.namespace"),
                            declaredLicense = FilterOperatorAndValue(ComparisonOperator.IN, setOf("Expression")),
                            definitionFilePath = FilterOperatorAndValue(ComparisonOperator.ILIKE, "path/to")
                        )
                    )
                }
            }
        }

        HttpStatusCode.Accepted to {
            description = "The projects are being prepared and the client prefers an asynchronous response. " +
                    "Repeat the request after the time given in the 'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
            header<String>(HttpHeaders.PreferenceApplied) {
                description = "Set to 'respond-async' if the preference for an asynchronous response was applied."
            }
        }

        HttpStatusCode.ServiceUnavailable to {
            description = "The projects are still being prepared. Repeat the request after the time given in the " +
                    "'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
        }

        HttpStatusCode.InternalServerError to {
            description = "Preparing the projects failed. They are prepared again on a later request."
            jsonBody<ErrorResponse> {}
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "If 'identifierMatchType' or the sort field has an unsupported value."
        }
    }
}

val getRunProjectLicenses: RouteConfig.() -> Unit = {
    operationId = "getRunProjectLicenses"
    summary = "Get the declared licenses for projects found in an ORT run"
    description = """
        The response contains independently deduplicated and case-insensitively sorted processed and unmapped declared
        licenses.

        The licenses are prepared together with the projects of the run when they are requested for the first time.
        Usually, the request waits until they are prepared. If that takes too long, the response has the status
        'Service Unavailable' and a 'Retry-After' header with the number of seconds after which the request should be
        repeated. Clients that send the header 'Prefer: respond-async' receive the status 'Accepted' instead, after a
        shorter time.
    """.trimIndent()
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        headerParameter<String>(HttpHeaders.Prefer) {
            description = "Set to 'respond-async' to receive the status 'Accepted' while the licenses are being " +
                    "prepared."
            required = false
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<Licenses> {
                example("Get licenses for projects") {
                    value = Licenses(
                        processedDeclaredLicenses = listOf("Apache-2.0", "MIT"),
                        unmappedDeclaredLicenses = listOf("custom-license")
                    )
                }
            }
        }

        HttpStatusCode.Accepted to {
            description = "The licenses are being prepared and the client prefers an asynchronous response. " +
                    "Repeat the request after the time given in the 'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
            header<String>(HttpHeaders.PreferenceApplied) {
                description = "Set to 'respond-async' if the preference for an asynchronous response was applied."
            }
        }

        HttpStatusCode.ServiceUnavailable to {
            description = "The licenses are still being prepared. Repeat the request after the time given in the " +
                    "'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
        }

        HttpStatusCode.InternalServerError to {
            description = "Preparing the licenses failed. They are prepared again on a later request."
            jsonBody<ErrorResponse> {}
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val getRuns: RouteConfig.() -> Unit = {
    operationId = "getRuns"
    summary = "Get all ORT runs"
    tags = listOf("Runs")

    request {
        queryParameter<String>("status") {
            description = "Defines the statuses for which runs are to be retrieved. This is a comma-separated " +
                    "string with the following allowed statuses: " + OrtRunStatus.entries.joinToString { "'$it'" } +
                    " (ignoring case). If missing, the runs for all statuses are retrieved. Add a minus as the first " +
                    "item to exclude runs with the specified status(es), e.g. '-,FINISHED'."
        }

        standardListQueryParameters()
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<PagedSearchResponse<OrtRunSummary, OrtRunFilters>> {
                example("Get ORT runs for server instance") {
                    value = PagedSearchResponse(
                        listOf(
                            OrtRunSummary(
                                id = 1,
                                index = 2,
                                organizationId = 1,
                                productId = 1,
                                repositoryId = 1,
                                revision = "main",
                                createdAt = CREATED_AT,
                                finishedAt = FINISHED_AT,
                                jobs = JobSummaries(
                                    analyzer = createJobSummary(10.minutes),
                                    advisor = createJobSummary(8.minutes),
                                    scanner = createJobSummary(8.minutes),
                                    evaluator = createJobSummary(6.minutes),
                                    reporter = createJobSummary(4.minutes)
                                ),
                                status = OrtRunStatus.FINISHED,
                                labels = mapOf("label key" to "label value"),
                                jobConfigContext = null,
                                resolvedJobConfigContext = "32f955941e94d0a318e1c985903f42af924e9050",
                                environmentConfigPath = null
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 1,
                            sortProperties = listOf(SortProperty("createdAt", SortDirection.DESCENDING))
                        ),
                        OrtRunFilters(
                            status = FilterOperatorAndValue(
                                ComparisonOperator.IN,
                                setOf(OrtRunStatus.FINISHED)
                            )
                        )
                    )
                }
            }
        }
    }
}

val getRunStatistics: RouteConfig.() -> Unit = {
    operationId = "getRunStatistics"
    summary = "Get statistics about an ORT run"
    description = """
        Returns statistics for issues, vulnerabilities, and rule violations found in the ORT run.
        Statistics distinguish between unresolved and total counts:
        - Unresolved counts (issuesCount, vulnerabilitiesCount, ruleViolationsCount) exclude items that have been
          marked as resolved via resolutions configured in the repository configuration.
        - Total counts (issuesCountTotal, vulnerabilitiesCountTotal, ruleViolationsCountTotal) include all items
          regardless of their resolved status.
    """.trimIndent()
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<OrtRunStatistics> {
                example("Get ORT run statistics") {
                    value = OrtRunStatistics(
                        issuesCount = 8,
                        issuesCountBySeverity = mapOf(
                            Severity.HINT to 3,
                            Severity.WARNING to 0,
                            Severity.ERROR to 5
                        ),
                        issuesCountTotal = 10,
                        issuesCountTotalBySeverity = mapOf(
                            Severity.HINT to 4,
                            Severity.WARNING to 0,
                            Severity.ERROR to 6
                        ),
                        packagesCount = 200,
                        ecosystems = listOf(
                            EcosystemStats("Maven", 55),
                            EcosystemStats("NPM", 145)
                           ),
                        vulnerabilitiesCount = 2,
                        vulnerabilitiesCountByRating = mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 1,
                            VulnerabilityRating.MEDIUM to 0,
                            VulnerabilityRating.HIGH to 1,
                            VulnerabilityRating.CRITICAL to 0
                        ),
                        vulnerabilitiesCountTotal = 3,
                        vulnerabilitiesCountTotalByRating = mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 1,
                            VulnerabilityRating.MEDIUM to 0,
                            VulnerabilityRating.HIGH to 1,
                            VulnerabilityRating.CRITICAL to 1
                        ),
                        ruleViolationsCount = 4,
                        ruleViolationsCountBySeverity = mapOf(
                            Severity.HINT to 0,
                            Severity.WARNING to 1,
                            Severity.ERROR to 3
                        ),
                        ruleViolationsCountTotal = 5,
                        ruleViolationsCountTotalBySeverity = mapOf(
                            Severity.HINT to 0,
                            Severity.WARNING to 1,
                            Severity.ERROR to 4
                        )
                    )
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

val getRunPackageLicenses: RouteConfig.() -> Unit = {
    operationId = "getRunPackageLicenses"
    summary = "Get the declared licenses for packages found in an ORT run"
    description = """
        The response contains independently deduplicated and case-insensitively sorted processed and unmapped declared
        licenses of the packages with the curations applied.

        The licenses are prepared together with the packages of the run when they are requested for the first time.
        Usually, the request waits until they are prepared. If that takes too long, the response has the status
        'Service Unavailable' and a 'Retry-After' header with the number of seconds after which the request should be
        repeated. Clients that send the header 'Prefer: respond-async' receive the status 'Accepted' instead, after a
        shorter time.
    """.trimIndent()
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        headerParameter<String>(HttpHeaders.Prefer) {
            description = "Set to 'respond-async' to receive the status 'Accepted' while the licenses are being " +
                    "prepared."
            required = false
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<Licenses> {
                example("Get licenses for packages") {
                    value = Licenses(
                        processedDeclaredLicenses = listOf("Apache-2.0", "MIT"),
                        unmappedDeclaredLicenses = listOf(
                            "https://www.nuget.org/packages/CommandLineParser/2.9.1/license"
                        )
                    )
                }
            }
        }

        HttpStatusCode.Accepted to {
            description = "The licenses are being prepared and the client prefers an asynchronous response. " +
                    "Repeat the request after the time given in the 'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
            header<String>(HttpHeaders.PreferenceApplied) {
                description = "Set to 'respond-async' if the preference for an asynchronous response was applied."
            }
        }

        HttpStatusCode.ServiceUnavailable to {
            description = "The licenses are still being prepared. Repeat the request after the time given in the " +
                    "'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
        }

        HttpStatusCode.InternalServerError to {
            description = "Preparing the licenses failed. They are prepared again on a later request."
            jsonBody<ErrorResponse> {}
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}
