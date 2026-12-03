/*
 * Copyright (C) 2022 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import io.ktor.http.HttpStatusCode

import org.eclipse.apoapsis.ortserver.api.v1.model.ComparisonOperator
import org.eclipse.apoapsis.ortserver.api.v1.model.EcosystemStats
import org.eclipse.apoapsis.ortserver.api.v1.model.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.api.v1.model.Organization
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatistics
import org.eclipse.apoapsis.ortserver.api.v1.model.PatchOrganization
import org.eclipse.apoapsis.ortserver.api.v1.model.PostOrganization
import org.eclipse.apoapsis.ortserver.api.v1.model.PostProduct
import org.eclipse.apoapsis.ortserver.api.v1.model.Product
import org.eclipse.apoapsis.ortserver.api.v1.model.Severity
import org.eclipse.apoapsis.ortserver.api.v1.model.User
import org.eclipse.apoapsis.ortserver.api.v1.model.UserWithOrganizationRole
import org.eclipse.apoapsis.ortserver.api.v1.model.Username
import org.eclipse.apoapsis.ortserver.api.v1.model.Vulnerability
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityForRunsFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityRating
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityReference
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityWithStats
import org.eclipse.apoapsis.ortserver.components.authorization.api.OrganizationRole
import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedSearchResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagingData
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortDirection
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortProperty
import org.eclipse.apoapsis.ortserver.shared.apimodel.asPresent
import org.eclipse.apoapsis.ortserver.shared.ktorutils.jsonBody
import org.eclipse.apoapsis.ortserver.shared.ktorutils.standardListQueryParameters

val getOrganization: RouteConfig.() -> Unit = {
    operationId = "getOrganization"
    summary = "Get details of an organization"
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<Organization> {
                example("Get Organization") {
                    value = Organization(id = 1, name = "My Organization", description = "This is my organization.")
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The organization does not exist."
        }
    }
}

val getOrganizations: RouteConfig.() -> Unit = {
    operationId = "getOrganizations"
    summary = "Get all organizations"
    tags = listOf("Organizations")

    request {
        standardListQueryParameters()

        queryParameter<String>("filter") {
            description = "A regular expression to filter organizations by name or description."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<PagedResponse<Organization>> {
                example("List all organizations") {
                    value = PagedResponse(
                        listOf(
                            Organization(id = 1, name = "First Organization", description = "Description"),
                            Organization(id = 2, name = "Second Organization")
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 2,
                            sortProperties = listOf(SortProperty("name", SortDirection.ASCENDING))
                        )
                    )
                }
            }
        }

        HttpStatusCode.BadRequest to {
            description = "The filter is not a valid regular expression."
        }
    }
}

val postOrganization: RouteConfig.() -> Unit = {
    operationId = "postOrganization"
    summary = "Create an organization"
    tags = listOf("Organizations")

    request {
        jsonBody<PostOrganization> {
            example("Create Organization") {
                value = PostOrganization(name = "My Organization", description = "This is my organization.")
            }
        }
    }

    response {
        HttpStatusCode.Created to {
            description = "Success"
            jsonBody<Organization> {
                example("Create Organization") {
                    value = Organization(id = 1, name = "My Organization", description = "This is my organization.")
                }
            }
        }

        HttpStatusCode.Conflict to {
            description = "An organization with the same name already exists."
        }
    }
}

val patchOrganization: RouteConfig.() -> Unit = {
    operationId = "patchOrganization"
    summary = "Update an organization"
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }
        jsonBody<PatchOrganization> {
            description = "Set the values that should be updated. Omitted values are not changed. To delete the " +
                    "description, set it explicitly to null."
            example("Update Organization") {
                value = PatchOrganization(
                    name = "My updated Organization".asPresent(),
                    description = "Updated description".asPresent()
                )
            }
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<Organization> {
                example("Update Organization") {
                    value = Organization(id = 1, name = "My updated Organization", description = "Updated description.")
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The organization does not exist."
        }
    }
}

val deleteOrganization: RouteConfig.() -> Unit = {
    operationId = "deleteOrganization"
    summary = "Delete an organization"
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }
    }

    response {
        HttpStatusCode.NoContent to {
            description = "Success"
        }

        HttpStatusCode.NotFound to {
            description = "The organization does not exist."
        }

        HttpStatusCode.Conflict to {
            description = "The organization still contains products."
        }
    }
}

val getOrganizationProducts: RouteConfig.() -> Unit = {
    operationId = "getOrganizationProducts"
    summary = "Get all products of an organization"
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }

        standardListQueryParameters()

        queryParameter<String>("filter") {
            description = "A regular expression to filter products by name or description."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<PagedResponse<Product>> {
                example("Get products of an organization") {
                    value = PagedResponse(
                        listOf(
                            Product(id = 1, organizationId = 2, name = "My first product", description = "Description"),
                            Product(id = 2, organizationId = 2, name = "My second product")
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 2,
                            sortProperties = listOf(SortProperty("name", SortDirection.ASCENDING))
                        )
                    )
                }
            }
        }

        HttpStatusCode.BadRequest to {
            description = "The filter is not a valid regular expression."
        }
    }
}

val postProduct: RouteConfig.() -> Unit = {
    operationId = "postProduct"
    summary = "Create a product for an organization"
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }
        jsonBody<PostProduct> {
            example("Create product") {
                value = PostProduct(name = "My product", description = "Description")
            }
        }
    }

    response {
        HttpStatusCode.Created to {
            description = "Success"
            jsonBody<Product> {
                example("Create product") {
                    value = Product(id = 1, organizationId = 2, name = "My product", description = "Description")
                }
            }
        }

        HttpStatusCode.Conflict to {
            description = "A product with the same name already exists in the organization."
        }
    }
}

val putOrganizationRoleToUser: RouteConfig.() -> Unit = {
    operationId = "putOrganizationRoleToUser"
    summary = "Assign an organization role to a user"
    description = "Assign an organization role to a user. If the user already has another role for the same " +
            "organization, it will be replaced with the new one."
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }
        pathParameter<OrganizationRole>("role") {
            description = "The role to assign to the user."
        }

        jsonBody<Username> {
            example("Add user identified by username 'abc123'.") {
                value = Username(username = "abc123")
            }
        }
    }

    response {
        HttpStatusCode.NoContent to {
            description = "Successfully added the role to the user."
        }

        HttpStatusCode.NotFound to {
            description = "The organization or the user does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "The role is invalid."
        }
    }
}

val deleteOrganizationRoleFromUser: RouteConfig.() -> Unit = {
    operationId = "deleteOrganizationRoleFromUser"
    summary = "Remove an organization role from a user"
    description = "Remove the role that the user has on the organization. The role in the path must be " +
            "a valid role, but it is not compared with the role that is actually assigned."
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }
        pathParameter<OrganizationRole>("role") {
            description = "The role to remove from the user."
        }

        queryParameter<String>("username") {
            description = "The username of the user."
            required = true
        }
    }

    response {
        HttpStatusCode.NoContent to {
            description = "Successfully removed the role from the user."
        }

        HttpStatusCode.NotFound to {
            description = "The organization or the user does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "The role is invalid."
        }
    }
}

val getOrganizationVulnerabilities: RouteConfig.() -> Unit = {
    operationId = "getOrganizationVulnerabilities"
    summary = "Get vulnerabilities from an organization"
    description = "Get the vulnerabilities from latest successful advisor runs across the repositories in an " +
            "organization."
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }

        standardListQueryParameters()

        queryParameter<String>("rating") {
            description = "Defines the ratings to filter the results by. This is a comma-separated string with the" +
                    " following allowed ratings: " + VulnerabilityRating.entries.joinToString { "'$it'" } +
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
            description = "Defines an external ID to filter the results by. Uses a case-insensitive substring match."
        }
        queryParameter<String>("advisors") {
            description = "Defines the advisors to filter the results by. This is a comma-separated string of " +
                    "advisor names (e.g. 'OSV,VulnerableCode'). Add a minus as the first item to exclude " +
                    "vulnerabilities from the specified advisors, e.g. '-,OSV'."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<PagedSearchResponse<VulnerabilityWithStats, VulnerabilityForRunsFilters>> {
                example("Get vulnerabilities for organization") {
                    value = PagedSearchResponse(
                        listOf(
                            VulnerabilityWithStats(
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
                                purl = "pkg:maven/org.namespace/name@1.0",
                                rating = VulnerabilityRating.HIGH,
                                ortRunIds = listOf(40, 53),
                                repositoriesCount = 2
                            ),
                            // Projects have no purl.
                            VulnerabilityWithStats(
                                vulnerability = Vulnerability(
                                    externalId = "CVE-2021-5678",
                                    summary = "A vulnerability of a project",
                                    description = "A description",
                                    references = emptyList()
                                ),
                                identifier = Identifier("Gradle", "org.namespace", "project", "1.0"),
                                rating = VulnerabilityRating.MEDIUM,
                                ortRunIds = listOf(40),
                                repositoriesCount = 1
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 2,
                            sortProperties = listOf(SortProperty("rating", SortDirection.DESCENDING))
                        ),
                        VulnerabilityForRunsFilters(
                            rating = FilterOperatorAndValue(
                                operator = ComparisonOperator.IN,
                                value = setOf(VulnerabilityRating.HIGH)
                            )
                        )
                    )
                }
            }
        }
    }
}

val getOrganizationVulnerabilityAdvisors: RouteConfig.() -> Unit = {
    operationId = "getOrganizationVulnerabilityAdvisors"
    summary = "Get the advisors used for vulnerability checks in an organization"
    description = "Get the distinct advisor names from the latest successful advisor runs across the repositories " +
            "in an organization."
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The organization's ID."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success. The advisors are sorted by name."
            jsonBody<List<String>> {
                example("Get vulnerability advisors for an organization") {
                    value = listOf("NexusIQ", "OSV", "VulnerableCode")
                }
            }
        }
    }
}

val getOrganizationRunStatistics: RouteConfig.() -> Unit = {
    operationId = "getOrganizationRunStatistics"
    summary = "Get statistics about ORT runs across the repositories of an organization"
    description = """
        Returns aggregated statistics for issues, vulnerabilities, and rule violations found in the ORT runs
        across all repositories of an organization. Statistics distinguish between unresolved and total counts:
        - Unresolved counts (issuesCount, vulnerabilitiesCount, ruleViolationsCount) exclude items that have been
          marked as resolved via resolutions configured in the repository configuration.
        - Total counts (issuesCountTotal, vulnerabilitiesCountTotal, ruleViolationsCountTotal) include all items
          regardless of their resolved status.
    """.trimIndent()
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The ID of an organization."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<OrtRunStatistics> {
                example("Get run statistics across repositories of an organization") {
                    value = OrtRunStatistics(
                        issuesCount = 4,
                        issuesCountBySeverity = mapOf(
                            Severity.HINT to 0,
                            Severity.WARNING to 3,
                            Severity.ERROR to 1
                        ),
                        issuesCountTotal = 5,
                        issuesCountTotalBySeverity = mapOf(
                            Severity.HINT to 0,
                            Severity.WARNING to 4,
                            Severity.ERROR to 1
                        ),
                        packagesCount = 452,
                        ecosystems = listOf(
                            EcosystemStats("Maven", 422),
                            EcosystemStats("NPM", 30)
                        ),
                        vulnerabilitiesCount = 2,
                        vulnerabilitiesCountByRating = mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 0,
                            VulnerabilityRating.MEDIUM to 1,
                            VulnerabilityRating.HIGH to 0,
                            VulnerabilityRating.CRITICAL to 1
                        ),
                        vulnerabilitiesCountTotal = 3,
                        vulnerabilitiesCountTotalByRating = mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 0,
                            VulnerabilityRating.MEDIUM to 2,
                            VulnerabilityRating.HIGH to 0,
                            VulnerabilityRating.CRITICAL to 1
                        ),
                        ruleViolationsCount = 3,
                        ruleViolationsCountBySeverity = mapOf(
                            Severity.HINT to 2,
                            Severity.WARNING to 1,
                            Severity.ERROR to 0
                        ),
                        ruleViolationsCountTotal = 4,
                        ruleViolationsCountTotalBySeverity = mapOf(
                            Severity.HINT to 3,
                            Severity.WARNING to 1,
                            Severity.ERROR to 0
                        )
                    )
                }
            }
        }
    }
}

val getOrganizationUsers: RouteConfig.() -> Unit = {
    operationId = "getOrganizationUsers"
    summary = "Get all users for an organization"
    description = "Get all users that have a role assigned directly on an organization, including their role. " +
            "Users that only inherit access from a higher level are not included. Fields available for " +
            "sorting: 'username', 'firstName', 'lastName', 'email', 'role'. NOTE: This endpoint supports " +
            "exactly one sort field."
    tags = listOf("Organizations")

    request {
        pathParameter<Long>("organizationId") {
            description = "The ID of an organization."
        }

        standardListQueryParameters()
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<PagedResponse<UserWithOrganizationRole>> {
                example("Get users for organization") {
                    value = PagedResponse(
                        listOf(
                            UserWithOrganizationRole(
                                User(
                                    username = "jdoe",
                                    firstName = "John",
                                    lastName = "Doe",
                                    email = "johndoe@example.com"
                                ),
                                OrganizationRole.WRITER
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 1,
                            sortProperties = listOf(SortProperty("username", SortDirection.ASCENDING))
                        )
                    )
                }
            }
        }

        HttpStatusCode.BadRequest to {
            description = "Not exactly one sort field or an unsupported sort field was provided."
        }
    }
}
