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

import org.eclipse.apoapsis.ortserver.api.v1.model.AdvisorJobConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.AnalyzerJobConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.ComparisonOperator
import org.eclipse.apoapsis.ortserver.api.v1.model.EcosystemStats
import org.eclipse.apoapsis.ortserver.api.v1.model.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.api.v1.model.JobConfigurations
import org.eclipse.apoapsis.ortserver.api.v1.model.Jobs
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRun
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatistics
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatus
import org.eclipse.apoapsis.ortserver.api.v1.model.PatchProduct
import org.eclipse.apoapsis.ortserver.api.v1.model.PostRepository
import org.eclipse.apoapsis.ortserver.api.v1.model.PostRepositoryRun
import org.eclipse.apoapsis.ortserver.api.v1.model.Product
import org.eclipse.apoapsis.ortserver.api.v1.model.Repository
import org.eclipse.apoapsis.ortserver.api.v1.model.RepositoryType
import org.eclipse.apoapsis.ortserver.api.v1.model.Severity
import org.eclipse.apoapsis.ortserver.api.v1.model.User
import org.eclipse.apoapsis.ortserver.api.v1.model.UserWithProductRole
import org.eclipse.apoapsis.ortserver.api.v1.model.Username
import org.eclipse.apoapsis.ortserver.api.v1.model.Vulnerability
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityForRunsFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityRating
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityReference
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityWithStats
import org.eclipse.apoapsis.ortserver.components.authorization.api.ProductRole
import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedSearchResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagingData
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortDirection
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortProperty
import org.eclipse.apoapsis.ortserver.shared.apimodel.asPresent
import org.eclipse.apoapsis.ortserver.shared.ktorutils.jsonBody
import org.eclipse.apoapsis.ortserver.shared.ktorutils.standardListQueryParameters

val getProducts: RouteConfig.() -> Unit = {
    operationId = "getProducts"
    summary = "Get all products"
    description = "Get the products of all organizations on the server. This requires superuser rights."
    tags = listOf("Products")

    request {
        standardListQueryParameters()
        queryParameter<String>("filter") {
            description = "A regular expression to filter products by name or description."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<PagedResponse<Product>> {
                example("List all products") {
                    value = PagedResponse(
                        listOf(
                            Product(id = 1, organizationId = 1, name = "First Product", description = "Description"),
                            Product(id = 2, organizationId = 2, name = "Second Product")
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

val getProduct: RouteConfig.() -> Unit = {
    operationId = "getProduct"
    summary = "Get details of a product"
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<Product> {
                example("Get Product") {
                    value = Product(id = 1, organizationId = 2, name = "My Product", description = "Description")
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }
    }
}

val patchProduct: RouteConfig.() -> Unit = {
    operationId = "patchProduct"
    summary = "Update a product"
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }
        jsonBody<PatchProduct> {
            description = "Set the values that should be updated. Omitted values are not changed. To delete the " +
                    "description, set it explicitly to null."
            example("Update Product") {
                value = PatchProduct(name = "Update Product".asPresent(), description = "Updated product".asPresent())
            }
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<Product> {
                example("Update Product") {
                    value = Product(
                        id = 1,
                        organizationId = 2,
                        name = "My updated product",
                        description = "Updated product."
                    )
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }
    }
}

val deleteProduct: RouteConfig.() -> Unit = {
    operationId = "deleteProduct"
    summary = "Delete a product"
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }
    }

    response {
        HttpStatusCode.NoContent to {
            description = "Success"
        }

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }
    }
}

val getProductRepositories: RouteConfig.() -> Unit = {
    operationId = "getProductRepositories"
    summary = "Get all repositories of a product"
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }

        standardListQueryParameters()

        queryParameter<String>("filter") {
            description = "A regular expression to filter repositories by name, URL or description."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<PagedResponse<Repository>> {
                example("Get repositories of a product") {
                    value = PagedResponse(
                        listOf(
                            Repository(
                                id = 1,
                                organizationId = 2,
                                productId = 3,
                                type = RepositoryType.GIT,
                                url = "https://example.com/first/repo.git",
                                name = "first-repo"
                            ),
                            Repository(
                                id = 2,
                                organizationId = 2,
                                productId = 3,
                                type = RepositoryType.SUBVERSION,
                                url = "https://example.com/second/repo",
                                name = "second-repo"
                            )
                        ),
                        PagingData(
                            limit = 20,
                            offset = 0,
                            totalCount = 2,
                            sortProperties = listOf(SortProperty("url", SortDirection.ASCENDING))
                        )
                    )
                }
            }
        }

        HttpStatusCode.BadRequest to {
            description = "The filter is not a valid regular expression."
        }

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }
    }
}

val postRepository: RouteConfig.() -> Unit = {
    operationId = "postRepository"
    summary = "Create a repository for a product"
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }
        jsonBody<PostRepository> {
            example("Create repository") {
                value = PostRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/namspace/repo.git",
                    name = "repo"
                )
            }
        }
    }

    response {
        HttpStatusCode.Created to {
            description = "Success"
            jsonBody<Repository> {
                example("Create repository") {
                    value = Repository(
                        id = 1,
                        organizationId = 2,
                        productId = 3,
                        type = RepositoryType.GIT,
                        url = "https://example.com/namspace/repo.git",
                        name = "repo"
                    )
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }

        HttpStatusCode.Conflict to {
            description = "A repository with the same URL and name already exists in the product."
        }
    }
}

val putProductRoleToUser: RouteConfig.() -> Unit = {
    operationId = "putProductRoleToUser"
    summary = "Assign a product role to a user"
    description = "Assign a product role to a user. If the user already has another role for the same product, it " +
            "will be replaced with the new one."
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }
        pathParameter<ProductRole>("role") {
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
            description = "The product or the user does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "The role is invalid."
        }
    }
}

val deleteProductRoleFromUser: RouteConfig.() -> Unit = {
    operationId = "deleteProductRoleFromUser"
    summary = "Remove a product role from a user"
    description = "Remove the role that the user has on the product. The role in the path must be " +
            "a valid role, but it is not compared with the role that is actually assigned."
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }
        pathParameter<ProductRole>("role") {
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
            description = "The product or the user does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "The role is invalid."
        }
    }
}

val getProductVulnerabilities: RouteConfig.() -> Unit = {
    operationId = "getProductVulnerabilities"
    summary = "Get vulnerabilities from a product"
    description = "Get the vulnerabilities from latest successful advisor runs across the repositories in a product."
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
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
                example("Get vulnerabilities for product") {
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

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }
    }
}

val getProductVulnerabilityAdvisors: RouteConfig.() -> Unit = {
    operationId = "getProductVulnerabilityAdvisors"
    summary = "Get the advisors used for vulnerability checks in a product"
    description = "Get the distinct advisor names from the latest successful advisor runs across the repositories " +
            "in a product."
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success. The advisors are sorted by name."
            jsonBody<List<String>> {
                example("Get vulnerability advisors for a product") {
                    value = listOf("NexusIQ", "OSV", "VulnerableCode")
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }
    }
}

val getProductRunStatistics: RouteConfig.() -> Unit = {
    operationId = "getProductRunStatistics"
    summary = "Get statistics about ORT runs across the repositories of a product"
    description = """
        Returns aggregated statistics for issues, vulnerabilities, and rule violations found in the ORT runs
        across all repositories of a product. Statistics distinguish between unresolved and total counts:
        - Unresolved counts (issuesCount, vulnerabilitiesCount, ruleViolationsCount) exclude items that have been
          marked as resolved via resolutions configured in the repository configuration.
        - Total counts (issuesCountTotal, vulnerabilitiesCountTotal, ruleViolationsCountTotal) include all items
          regardless of their resolved status.
    """.trimIndent()
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<OrtRunStatistics> {
                example("Get run statistics across repositories of a product") {
                    value = OrtRunStatistics(
                        issuesCount = 120,
                        issuesCountBySeverity = mapOf(
                            Severity.HINT to 35,
                            Severity.WARNING to 0,
                            Severity.ERROR to 85
                        ),
                        issuesCountTotal = 131,
                        issuesCountTotalBySeverity = mapOf(
                            Severity.HINT to 40,
                            Severity.WARNING to 0,
                            Severity.ERROR to 91
                        ),
                        packagesCount = 953,
                        ecosystems = listOf(
                            EcosystemStats("Maven", 578),
                            EcosystemStats("NPM", 326),
                            EcosystemStats("PyPI", 49)
                        ),
                        vulnerabilitiesCount = 152,
                        vulnerabilitiesCountByRating = mapOf(
                            VulnerabilityRating.NONE to 10,
                            VulnerabilityRating.LOW to 1,
                            VulnerabilityRating.MEDIUM to 45,
                            VulnerabilityRating.HIGH to 78,
                            VulnerabilityRating.CRITICAL to 18
                        ),
                        vulnerabilitiesCountTotal = 163,
                        vulnerabilitiesCountTotalByRating = mapOf(
                            VulnerabilityRating.NONE to 11,
                            VulnerabilityRating.LOW to 1,
                            VulnerabilityRating.MEDIUM to 47,
                            VulnerabilityRating.HIGH to 83,
                            VulnerabilityRating.CRITICAL to 21
                        ),
                        ruleViolationsCount = 98,
                        ruleViolationsCountBySeverity = mapOf(
                            Severity.HINT to 0,
                            Severity.WARNING to 6,
                            Severity.ERROR to 92
                        ),
                        ruleViolationsCountTotal = 104,
                        ruleViolationsCountTotalBySeverity = mapOf(
                            Severity.HINT to 0,
                            Severity.WARNING to 6,
                            Severity.ERROR to 98
                        )
                    )
                }
            }
        }

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }
    }
}

val getProductUsers: RouteConfig.() -> Unit = {
    operationId = "getProductUsers"
    summary = "Get all users for a product"
    description = "Get all users that have a role assigned directly on a product, including their role. " +
            "Users that only inherit access from a higher level are not included. Fields available for " +
            "sorting: 'username', 'firstName', 'lastName', 'email', 'role'. NOTE: This endpoint supports " +
            "exactly one sort field."
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }

        standardListQueryParameters()
    }

    response {
        HttpStatusCode.OK to {
            description = "Success"
            jsonBody<PagedResponse<UserWithProductRole>> {
                example("Get users for product") {
                    value = PagedResponse(
                        listOf(
                            UserWithProductRole(
                                User(
                                    username = "jdoe",
                                    firstName = "John",
                                    lastName = "Doe",
                                    email = "johndoe@example.com"
                                ),
                                ProductRole.WRITER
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

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }

        HttpStatusCode.BadRequest to {
            description = "Not exactly one sort field or an unsupported sort field was provided."
        }
    }
}

private val minimalJobConfigurations = JobConfigurations(
    analyzer = AnalyzerJobConfiguration(
        skipExcluded = true
    ),
    advisor = AdvisorJobConfiguration(
        skipExcluded = true
    )
)

val postProductRuns: RouteConfig.() -> Unit = {
    operationId = "postProductRuns"
    summary = "Create ORT runs for repositories under a product"
    description = "Create ORT runs for all repositories under a product. To create runs only for specific " +
            "repositories, set 'repositoryIds'. To rerun only the repositories whose latest ORT run failed, set " +
            "'repositoryFailedIds'."
    tags = listOf("Products")

    request {
        pathParameter<Long>("productId") {
            description = "The product's ID."
        }

        jsonBody<PostRepositoryRun> {
            example("Create ORT runs for all repositories using minimal job configurations") {
                value = PostRepositoryRun(
                    revision = "main",
                    jobConfigs = minimalJobConfigurations
                )
            }

            example("Create ORT runs for specific repositories using minimal job configurations") {
                value = PostRepositoryRun(
                    revision = "main",
                    jobConfigs = minimalJobConfigurations,
                    repositoryIds = listOf(1, 2)
                )
            }

            example("Create ORT runs for all repositories with includes and excludes") {
                value = PostRepositoryRun(
                    revision = "main",
                    jobConfigs = minimalJobConfigurations,
                    paths = examplePathIncludesExcludes,
                    scopes = exampleScopeIncludesExcludes
                )
            }

            example("Rerun ORT runs for repositories whose latest run failed") {
                value = PostRepositoryRun(
                    revision = "main",
                    jobConfigs = minimalJobConfigurations,
                    repositoryFailedIds = listOf(1, 2)
                )
            }
        }
    }

    response {
        HttpStatusCode.Created to {
            description = "Success"
            jsonBody<List<OrtRun>> {
                example("Create ORT runs") {
                    value = listOf(
                        OrtRun(
                            id = 1,
                            index = 2,
                            organizationId = 1,
                            productId = 1,
                            repositoryId = 1,
                            revision = "main",
                            createdAt = CREATED_AT,
                            jobConfigs = fullJobConfigurations,
                            resolvedJobConfigs = null,
                            jobs = Jobs(),
                            status = OrtRunStatus.CREATED,
                            finishedAt = null,
                            labels = mapOf("label key" to "label value"),
                            issues = emptyList(),
                            jobConfigContext = null,
                            resolvedJobConfigContext = "32f955941e94d0a318e1c985903f42af924e9050",
                            traceId = "35b67724-a85b-4cc3-b2a4-60fd914634e7"
                        ),
                        OrtRun(
                            id = 2,
                            index = 1,
                            organizationId = 1,
                            productId = 1,
                            repositoryId = 2,
                            revision = "main",
                            createdAt = CREATED_AT,
                            jobConfigs = fullJobConfigurations,
                            resolvedJobConfigs = null,
                            jobs = Jobs(),
                            status = OrtRunStatus.CREATED,
                            finishedAt = null,
                            labels = mapOf("label key" to "label value"),
                            issues = emptyList(),
                            jobConfigContext = null,
                            resolvedJobConfigContext = "32f955941e94d0a318e1c985903f42af924e9050",
                            traceId = "35b67724-a85b-4cc3-b2a4-60fd914634e7"
                        )
                    )
                }
            }
        }

        HttpStatusCode.BadRequest to {
            description = "Invalid request, e.g., provided repository IDs do not belong to the product, the " +
                    "plugin configuration is invalid, or the config context cannot be resolved."
        }

        HttpStatusCode.NotFound to {
            description = "The product does not exist."
        }

        HttpStatusCode.Forbidden to {
            description = "The 'keepAliveWorker' flag was set, which is only allowed for superusers."
        }

        HttpStatusCode.Conflict to {
            description = "Some of the repositories in 'repositoryFailedIds' do not have a latest ORT run with " +
                    "status FAILED."
        }
    }
}
