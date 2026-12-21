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
package org.eclipse.apoapsis.ortserver.core.apiDocs

import io.github.smiley4.ktoropenapi.config.RequestConfig
import io.github.smiley4.ktoropenapi.config.RouteConfig

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode

import org.eclipse.apoapsis.ortserver.api.v1.model.CopyrightFindingStatus
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedCopyrightFinding
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedFindingProvenance
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedFindingScanner
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicenseExpressionSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicenseFinding
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicensePackageSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicenseSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicensesInfo
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicensesState
import org.eclipse.apoapsis.ortserver.api.v1.model.LicenseCategory
import org.eclipse.apoapsis.ortserver.api.v1.model.LicenseFindingStatus
import org.eclipse.apoapsis.ortserver.api.v1.model.VcsInfo
import org.eclipse.apoapsis.ortserver.shared.apimodel.ErrorResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagingData
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortDirection
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortProperty
import org.eclipse.apoapsis.ortserver.shared.ktorutils.jsonBody
import org.eclipse.apoapsis.ortserver.shared.ktorutils.standardListQueryParameters

private const val AVAILABILITY_DESCRIPTION = """
The detected licenses are the license findings that ORT assigns to the packages and projects of the run. They are
stored by the scanner. How ORT applies the configuration of the run to them, like license finding curations, path
excludes, and license choices, is stored by the evaluator, or by the reporter if no evaluator job is configured. As
long as none of them has finished, all findings are returned as detected with the status 'INCLUDED'. For runs
without stored findings, like runs that were made before this data was stored, the result is empty. The endpoint
'detected-licenses/info' tells which data is available.

The data is prepared for querying when it is requested for the first time. Usually, the request waits until it is
prepared. If that takes too long, the response has the status 'Service Unavailable' and a 'Retry-After' header with
the number of seconds after which the request should be repeated. Clients that send the header 'Prefer:
respond-async' receive the status 'Accepted' instead, after a shorter time.
"""

val getRunDetectedLicensesInfo: RouteConfig.() -> Unit = {
    operationId = "getRunDetectedLicensesInfo"
    summary = "Get which data is available for the detected licenses of an ORT run"
    description = """
        The state is 'NOT_AVAILABLE' if the findings that ORT assigns to the packages and projects were not stored,
        'RESOLVED' if they are available as detected, and 'CONFIGURED' if they are available with the configuration
        of the run applied to them. The license categories are those that are assigned to at least one license of
        the findings. They are only known in the state 'CONFIGURED'.
    """.trimIndent()
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<DetectedLicensesInfo> {
                example("Get the available data for the detected licenses") {
                    value = DetectedLicensesInfo(
                        state = DetectedLicensesState.CONFIGURED,
                        categories = listOf(LicenseCategory("permissive", "Licenses with permissive terms.")),
                        scanners = listOf("ScanCode")
                    )
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }
    }
}

private val exampleScanner = DetectedFindingScanner(
    name = "ScanCode",
    version = "32.4.1",
    configuration = "--copyright --license --info --strip-root --timeout 300"
)

private val exampleProvenance = DetectedFindingProvenance(
    vcs = VcsInfo(
        type = "GIT",
        url = "https://github.com/example/name.git",
        revision = "0000000000000000000000000000000000000000",
        path = ""
    )
)

val getRunDetectedLicenseSummaries = detectedLicensesRoute(
    operationId = "getRunDetectedLicenseSummaries",
    summary = "Get the single licenses of the license findings of an ORT run",
    sortFields = "'license', 'findingCount', and 'packageCount'",
    details = "The 'license' filter is ignored, so that the other licenses remain visible when a license is selected.",
    parameters = {
        licenseFindingParameters()
        searchParameter("Return only the licenses whose name contains this text, ignoring case.")
    },
    example = pagedExample(
        "license",
        DetectedLicenseSummary("MIT", categories = setOf("permissive"), findingCount = 12, packageCount = 3)
    )
)

val getRunDetectedLicenseExpressionSummaries = detectedLicensesRoute(
    operationId = "getRunDetectedLicenseExpressionSummaries",
    summary = "Get the license expressions of the license findings of an ORT run",
    sortFields = "'expression', 'findingCount', and 'packageCount'",
    details = "The 'expression' filter is ignored, so that the other expressions remain visible when an expression " +
        "is selected.",
    parameters = {
        licenseFindingParameters()
        searchParameter("Return only the license expressions that contain this text, ignoring case.")
    },
    example = pagedExample(
        "expression",
        DetectedLicenseExpressionSummary("Apache-2.0 OR MIT", listOf("Apache-2.0", "MIT"), 4, 2)
    )
)

val getRunDetectedLicensePackageSummaries = detectedLicensesRoute(
    operationId = "getRunDetectedLicensePackageSummaries",
    summary = "Get the packages and projects with license findings of an ORT run",
    sortFields = "'identifier', 'purl', 'findingCount', and 'expressionCount'",
    details = "The 'identifier' filter is ignored, so that the other packages remain visible when a package is " +
        "selected.",
    parameters = {
        licenseFindingParameters()
        searchParameter(
            "Return only the packages and projects whose ORT identifier or PURL contains this text, ignoring case."
        )
    },
    example = pagedExample(
        "identifier",
        DetectedLicensePackageSummary(
            identifier = Identifier("Maven", "org.example", "name", "1.0"),
            purl = "pkg:maven/org.example/name@1.0",
            isProject = false,
            excluded = false,
            findingCount = 7,
            expressionCount = 2
        )
    )
)

val getRunLicenseFindings = detectedLicensesRoute(
    operationId = "getRunLicenseFindings",
    summary = "Get the license findings of an ORT run",
    sortFields = "'identifier', 'purl', 'path', and 'expression'",
    details = "By default, the findings are sorted by identifier and path.",
    parameters = { licenseFindingParameters() },
    example = pagedExample(
        "identifier",
        DetectedLicenseFinding(
            identifier = Identifier("Maven", "org.example", "name", "1.0"),
            path = "LICENSE",
            startLine = 1,
            endLine = 20,
            score = 100f,
            sha1 = "da39a3ee5e6b4b0d3255bfef95601890afd80709",
            purl = "pkg:maven/org.example/name@1.0",
            scanner = exampleScanner,
            provenance = exampleProvenance,
            expression = "Apache-2.0 OR MIT",
            detectedExpression = "Apache-2.0 OR MIT",
            status = LicenseFindingStatus.INCLUDED,
            licenses = listOf("Apache-2.0", "MIT"),
            notChosenLicenses = listOf("Apache-2.0"),
            pathExcludes = emptyList()
        )
    )
)

val getRunCopyrightFindings = detectedLicensesRoute(
    operationId = "getRunCopyrightFindings",
    summary = "Get the copyright findings of an ORT run",
    sortFields = "'identifier', 'purl', 'path', and 'statement'",
    details = "By default, the findings are sorted by identifier and path. The status of the findings and the " +
        "license findings they are matched to are only known if the configuration of the run was applied. " +
        "Otherwise the status is missing, and the filters 'status', 'license', and 'expression' are ignored.",
    parameters = {
        queryParameter<String>("status") {
            description = "The status of the findings as a comma-separated string of 'MATCHED', 'UNMATCHED', " +
                "'GARBAGE', and 'EXCLUDED'. Omit for all."
            required = false
        }

        commonParameters()

        queryParameter<String>("license") {
            description = "A single license that the expression of a license finding must contain that the " +
                "findings are matched to."
            required = false
        }

        queryParameter<String>("expression") {
            description = "The license expression of a license finding that the findings are matched to."
            required = false
        }

        searchParameter("Return only the findings whose copyright statement contains this text, ignoring case.")
    },
    example = pagedExample(
        "identifier",
        DetectedCopyrightFinding(
            identifier = Identifier("Maven", "org.example", "name", "1.0"),
            path = "LICENSE",
            startLine = 1,
            endLine = 1,
            scanner = exampleScanner,
            provenance = exampleProvenance,
            statement = "Copyright (C) 2026 Example",
            status = CopyrightFindingStatus.MATCHED,
            matchedExpressions = listOf("MIT"),
            pathExcludes = emptyList()
        )
    )
)

/** Create the configuration of a route that returns a page of data for the detected licenses of an ORT run. */
private inline fun <reified T> detectedLicensesRoute(
    operationId: String,
    summary: String,
    sortFields: String,
    details: String,
    crossinline parameters: RequestConfig.() -> Unit,
    example: PagedResponse<T>
): RouteConfig.() -> Unit = {
    this.operationId = operationId
    this.summary = summary
    description = "Supported sort fields are $sortFields. $details\n$AVAILABILITY_DESCRIPTION"
    tags = listOf("Runs")

    request {
        pathParameter<Long>("runId") {
            description = "The ID of the ORT run."
        }

        headerParameter<String>(HttpHeaders.Prefer) {
            description = "Set to 'respond-async' to receive the status 'Accepted' while the data is being prepared."
            required = false
        }

        parameters()

        standardListQueryParameters()
    }

    response {
        HttpStatusCode.OK to {
            description = "Success."
            jsonBody<PagedResponse<T>> {
                example(summary) {
                    value = example
                }
            }
        }

        HttpStatusCode.Accepted to {
            description = "The data is being prepared and the client prefers an asynchronous response. Repeat the " +
                "request after the time given in the 'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
            header<String>(HttpHeaders.PreferenceApplied) {
                description = "Set to 'respond-async' if the preference for an asynchronous response was applied."
            }
        }

        HttpStatusCode.ServiceUnavailable to {
            description = "The data is still being prepared. Repeat the request after the time given in the " +
                "'Retry-After' header."
            header<Int>(HttpHeaders.RetryAfter) {
                description = "The number of seconds after which the request should be repeated."
            }
        }

        HttpStatusCode.InternalServerError to {
            description = "Preparing the data failed. It is prepared again on a later request."
            jsonBody<ErrorResponse> {}
        }

        HttpStatusCode.NotFound to {
            description = "The ORT run does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "If a filter or the sort field has an unsupported value."
        }
    }
}

/** Return an example page with the given [item] that is sorted by the given [sortField]. */
private fun <T> pagedExample(sortField: String, item: T) =
    PagedResponse(
        listOf(item),
        PagingData(
            limit = 20,
            offset = 0,
            totalCount = 1,
            sortProperties = listOf(SortProperty(sortField, SortDirection.ASCENDING))
        )
    )

/** The query parameters that the endpoints for license and copyright findings have in common. */
private fun RequestConfig.commonParameters() {
    queryParameter<Boolean>("includeExcluded") {
        description = "Whether findings of excluded packages and projects are returned. The default is true."
        required = false
    }

    queryParameter<String>("identifier") {
        description = "The ORT identifier of the package or project of the findings."
        required = false
    }

    queryParameter<Boolean>("isProject") {
        description = "Whether only findings of projects are returned, or only findings of packages. By default, " +
            "the findings of both are returned."
        required = false
    }

    queryParameter<String>("scanner") {
        description = "The name of the scanner that created the findings, like 'ScanCode'. By default, the " +
            "findings of all scanners are returned. The scanners of a run are returned with the info about its " +
            "detected licenses."
        required = false
    }
}

/** The query parameter to search the entries of a summary by name, with the given [description]. */
private fun RequestConfig.searchParameter(description: String) {
    queryParameter<String>("search") {
        this.description = description
        required = false
    }
}

/** The query parameters to filter license findings. */
private fun RequestConfig.licenseFindingParameters() {
    queryParameter<String>("status") {
        description = "The status of the findings as a comma-separated string of 'INCLUDED', 'CURATED', 'EXCLUDED', " +
            "and 'REMOVED'. Omit for all."
        required = false
    }

    commonParameters()

    queryParameter<String>("category") {
        description = "License categories as a comma-separated string. A finding matches if one of its licenses " +
            "has one of the categories. The categories are only known if the configuration of the run was " +
            "applied, otherwise this filter is ignored."
        required = false
    }

    queryParameter<Boolean>("uncategorized") {
        description = "Whether a finding also matches the categories if one of its licenses has no category."
        required = false
    }

    queryParameter<Boolean>("hideNotChosen") {
        description = "Whether licenses that are not part of the effective license of the package or project " +
            "because of a license choice are ignored. Findings that only have such licenses are not returned."
        required = false
    }

    queryParameter<String>("license") {
        description = "A single license that the expression of the findings must contain."
        required = false
    }

    queryParameter<String>("expression") {
        description = "The license expression of the findings, after applying license finding curations."
        required = false
    }
}
