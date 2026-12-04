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

package org.eclipse.apoapsis.ortserver.core.api

import io.kotest.assertions.ktor.client.shouldHaveStatus
import io.kotest.data.forAll
import io.kotest.data.row
import io.kotest.inspectors.forAll
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldContainIgnoringCase

import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode

import io.mockk.mockk

import kotlin.enums.enumEntries
import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApi
import org.eclipse.apoapsis.ortserver.api.v1.model.AdvisorJobConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.AnalyzerJobConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.ComparisonOperator
import org.eclipse.apoapsis.ortserver.api.v1.model.EcosystemStats
import org.eclipse.apoapsis.ortserver.api.v1.model.EvaluatorJobConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.api.v1.model.JobConfigurations
import org.eclipse.apoapsis.ortserver.api.v1.model.NotifierJobConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRun
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatistics
import org.eclipse.apoapsis.ortserver.api.v1.model.PatchProduct
import org.eclipse.apoapsis.ortserver.api.v1.model.PluginConfig
import org.eclipse.apoapsis.ortserver.api.v1.model.PostOrganization
import org.eclipse.apoapsis.ortserver.api.v1.model.PostRepository
import org.eclipse.apoapsis.ortserver.api.v1.model.PostRepositoryRun
import org.eclipse.apoapsis.ortserver.api.v1.model.Product
import org.eclipse.apoapsis.ortserver.api.v1.model.ProviderPluginConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.ReporterJobConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.Repository
import org.eclipse.apoapsis.ortserver.api.v1.model.RepositoryType as ApiRepositoryType
import org.eclipse.apoapsis.ortserver.api.v1.model.ScannerJobConfiguration
import org.eclipse.apoapsis.ortserver.api.v1.model.Severity as ApiSeverity
import org.eclipse.apoapsis.ortserver.api.v1.model.User as ApiUser
import org.eclipse.apoapsis.ortserver.api.v1.model.UserWithProductRole as ApiUserWithProductRole
import org.eclipse.apoapsis.ortserver.api.v1.model.Username
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityForRunsFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityRating
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityWithStats
import org.eclipse.apoapsis.ortserver.components.authorization.api.ProductRole as ApiProductRole
import org.eclipse.apoapsis.ortserver.components.authorization.rights.ProductRole
import org.eclipse.apoapsis.ortserver.components.authorization.rights.RepositoryRole
import org.eclipse.apoapsis.ortserver.components.authorization.routes.mapToModel
import org.eclipse.apoapsis.ortserver.components.authorization.service.AuthorizationService
import org.eclipse.apoapsis.ortserver.components.authorization.service.DbAuthorizationService
import org.eclipse.apoapsis.ortserver.components.pluginmanager.PluginOptionTemplate
import org.eclipse.apoapsis.ortserver.components.pluginmanager.PluginService
import org.eclipse.apoapsis.ortserver.components.pluginmanager.PluginType
import org.eclipse.apoapsis.ortserver.config.ConfigFileProviderFactoryForTesting
import org.eclipse.apoapsis.ortserver.core.SUPERUSER
import org.eclipse.apoapsis.ortserver.core.TEST_USER
import org.eclipse.apoapsis.ortserver.model.AdvisorJobConfiguration as ModelAdvisorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.CompoundHierarchyId
import org.eclipse.apoapsis.ortserver.model.JobStatus
import org.eclipse.apoapsis.ortserver.model.OrganizationId
import org.eclipse.apoapsis.ortserver.model.OrtRunStatus
import org.eclipse.apoapsis.ortserver.model.ProductId
import org.eclipse.apoapsis.ortserver.model.RepositoryId
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.VulnerabilityRating as ModelVulnerabilityRating
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedItemsResult
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.RuleViolation
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorResult
import org.eclipse.apoapsis.ortserver.model.runs.advisor.Vulnerability
import org.eclipse.apoapsis.ortserver.model.runs.advisor.VulnerabilityReference
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.ResolutionSource
import org.eclipse.apoapsis.ortserver.model.runs.repository.RuleViolationResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.RuleViolationResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.VulnerabilityResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.VulnerabilityResolutionReason
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters.Companion.DEFAULT_LIMIT
import org.eclipse.apoapsis.ortserver.model.util.asPresent as asPresent2
import org.eclipse.apoapsis.ortserver.services.OrganizationService
import org.eclipse.apoapsis.ortserver.services.ProductService
import org.eclipse.apoapsis.ortserver.shared.apimappings.mapToApi
import org.eclipse.apoapsis.ortserver.shared.apimodel.ErrorResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedSearchResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagingData
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortDirection
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortProperty
import org.eclipse.apoapsis.ortserver.shared.apimodel.asPresent
import org.eclipse.apoapsis.ortserver.shared.apimodel.valueOrThrow
import org.eclipse.apoapsis.ortserver.shared.ktorutils.shouldHaveBody
import org.eclipse.apoapsis.ortserver.utils.test.Integration

@Suppress("LargeClass")
class ProductsRouteIntegrationTest : AbstractIntegrationTest({
    tags(Integration)

    lateinit var authorizationService: AuthorizationService
    lateinit var organizationService: OrganizationService
    lateinit var pluginService: PluginService
    lateinit var productService: ProductService

    var orgId = -1L

    beforeEach {
        authorizationService = DbAuthorizationService(dbExtension.db)

        organizationService = OrganizationService(
            dbExtension.db,
            dbExtension.fixtures.organizationRepository,
            dbExtension.fixtures.productRepository,
            dbExtension.fixtures.repositoryRepository,
            mockk()
        )

        pluginService = PluginService(dbExtension.db)

        productService = ProductService(
            dbExtension.db,
            dbExtension.fixtures.productRepository,
            dbExtension.fixtures.repositoryRepository,
            dbExtension.fixtures.ortRunRepository,
            authorizationService
        )

        orgId = organizationService.createOrganization(name = "name", description = "description").id
    }

    val productName = "name"
    val productDescription = "description"

    suspend fun createProduct(
        name: String = productName,
        description: String = productDescription,
        organizationId: Long = orgId
    ) = organizationService.createProduct(name, description, organizationId)

    fun org.eclipse.apoapsis.ortserver.model.Product.hierarchyId(organizationId: Long = orgId): CompoundHierarchyId =
        CompoundHierarchyId.forProduct(OrganizationId(organizationId), ProductId(id))

    "GET /products" should {
        "return the products of all organizations sorted by name" {
            integrationTestApplication {
                val orgId2 = organizationService.createOrganization(name = "name2", description = "description").id
                val product1 = createProduct(name = "product b")
                val product2 = createProduct(name = "product a", organizationId = orgId2)
                val product3 = createProduct(name = "product c", organizationId = orgId2)

                val response = superuserClient.get("/api/v1/products")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse(
                    listOf(
                        Product(product2.id, orgId2, "product a", productDescription),
                        Product(product1.id, orgId, "product b", productDescription),
                        Product(product3.id, orgId2, "product c", productDescription)
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 3,
                        sortProperties = listOf(SortProperty("name", SortDirection.ASCENDING))
                    )
                )
            }
        }

        "apply the limit and offset and return the number of all products" {
            integrationTestApplication {
                val orgId2 = organizationService.createOrganization(name = "name2", description = "description").id
                createProduct(name = "product a")
                val product2 = createProduct(name = "product b", organizationId = orgId2)
                createProduct(name = "product c")

                val response = superuserClient.get("/api/v1/products?limit=1&offset=1")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse(
                    listOf(Product(product2.id, orgId2, "product b", productDescription)),
                    PagingData(
                        limit = 1,
                        offset = 1,
                        totalCount = 3,
                        sortProperties = listOf(SortProperty("name", SortDirection.ASCENDING))
                    )
                )
            }
        }

        "return only the products whose name matches the filter" {
            integrationTestApplication {
                val orgId2 = organizationService.createOrganization(name = "name2", description = "description").id
                val product1 = createProduct(name = "Web shop")
                createProduct(name = "Payments")
                val product3 = createProduct(name = "Shop admin", organizationId = orgId2)

                val response = superuserClient.get("/api/v1/products?filter=shop")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse(
                    listOf(
                        Product(product3.id, orgId2, "Shop admin", productDescription),
                        Product(product1.id, orgId, "Web shop", productDescription)
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 2,
                        sortProperties = listOf(SortProperty("name", SortDirection.ASCENDING))
                    )
                )
            }
        }

        "respond with 'Bad Request' if the filter is not a valid regular expression" {
            integrationTestApplication {
                createProduct(name = "Web shop")

                val response = superuserClient.get("/api/v1/products?filter=shop(")

                response shouldHaveStatus HttpStatusCode.BadRequest

                val body = response.body<ErrorResponse>()
                body.message shouldBe "Invalid query parameters."
                body.cause shouldContain "regular expression"
            }
        }

        "require superuser rights" {
            requestShouldRequireSuperuser {
                get("/api/v1/products")
            }
        }
    }

    "GET /products/{productId}" should {
        "return a single product" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val response = superuserClient.get("/api/v1/products/${createdProduct.id}")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody Product(createdProduct.id, orgId, productName, productDescription)
            }
        }

        "require ProductPermission.READ" {
            val createdProduct = createProduct()
            requestShouldRequireRole(ProductRole.READER, createdProduct.hierarchyId()) {
                get("/api/v1/products/${createdProduct.id}")
            }
        }
    }

    "PATCH /products/{id}" should {
        "update a product" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val updatedProduct = PatchProduct(
                    "updatedProduct".asPresent(),
                    "updateDescription".asPresent()
                )
                val response = superuserClient.patch("/api/v1/products/${createdProduct.id}") {
                    setBody(updatedProduct)
                }

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody Product(
                    createdProduct.id,
                    orgId,
                    updatedProduct.name.valueOrThrow,
                    updatedProduct.description.valueOrThrow
                )
            }
        }

        "require ProductPermission.WRITE" {
            val createdProduct = createProduct()
            requestShouldRequireRole(ProductRole.WRITER, createdProduct.hierarchyId()) {
                val updatedProduct = PatchProduct("updatedName".asPresent(), "updatedDescription".asPresent())
                patch("/api/v1/products/${createdProduct.id}") { setBody(updatedProduct) }
            }
        }

        "respond with 'Bad Request' if the product's name is invalid" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val updatedProduct = PatchProduct(
                    " updatedProduct! ".asPresent(),
                    "updateDescription".asPresent()
                )
                val response = superuserClient.patch("/api/v1/products/${createdProduct.id}") {
                    setBody(updatedProduct)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest

                val body = response.body<ErrorResponse>()
                body.message shouldBe "Request validation has failed."
                body.cause shouldContain "Validation failed for PatchProduct"
            }
        }
    }

    "DELETE /products/{id}" should {
        "delete a product" {
            integrationTestApplication {
                val createdProduct = createProduct()

                superuserClient.delete("/api/v1/products/${createdProduct.id}") shouldHaveStatus
                    HttpStatusCode.NoContent

                organizationService.listProductsForOrganization(orgId).data should beEmpty()
            }
        }

        "require ProductPermission.DELETE" {
            val createdProduct = createProduct()
            requestShouldRequireRole(ProductRole.ADMIN, createdProduct.hierarchyId(), HttpStatusCode.NoContent) {
                delete("/api/v1/products/${createdProduct.id}")
            }
        }
    }

    "GET /products/{id}/repositories" should {
        "return all repositories of an organization" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val type = RepositoryType.GIT
                val url1 = "https://example.com/repo1.git"
                val url2 = "https://example.com/repo2.git"
                val name1 = "repo1"
                val name2 = "repo2"
                val description = "description"

                val createdRepository1 = productService.createRepository(
                    type = type,
                    url = url1,
                    productId = createdProduct.id,
                    name = name1,
                    description = description
                )
                val createdRepository2 = productService.createRepository(
                    type = type,
                    url = url2,
                    productId = createdProduct.id,
                    name = name2,
                    description = description
                )

                val response = superuserClient.get("/api/v1/products/${createdProduct.id}/repositories")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse(
                    listOf(
                        Repository(
                            id = createdRepository1.id,
                            organizationId = orgId,
                            productId = createdProduct.id,
                            type = type.mapToApi(),
                            url = url1,
                            name = name1,
                            description = description
                        ),
                        Repository(
                            id = createdRepository2.id,
                            organizationId = orgId,
                            productId = createdProduct.id,
                            type = type.mapToApi(),
                            url = url2,
                            name = name2,
                            description = description
                        )
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 2,
                        sortProperties = listOf(SortProperty("url", SortDirection.ASCENDING))
                    )
                )
            }
        }

        "return the repositories a user has access to" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val type = RepositoryType.GIT
                val url1 = "https://example.com/repo1.git"
                val url2 = "https://example.com/repo2.git"
                val name1 = "repo1"
                val name2 = "repo2"
                val description = "description"

                val createdRepository1 = productService.createRepository(
                    type = type,
                    url = url1,
                    productId = createdProduct.id,
                    name = name1,
                    description = description
                )
                val createdRepository2 = productService.createRepository(
                    type = type,
                    url = url2,
                    productId = createdProduct.id,
                    name = name2,
                    description = description
                )
                productService.createRepository(
                    type = type,
                    url = "https://example.com/hidden-repo.git",
                    productId = createdProduct.id,
                    name = "hidden-repo",
                    description = "You cannot see me"
                )

                authorizationService.assignRole(
                    TEST_USER.username.value,
                    RepositoryRole.READER,
                    CompoundHierarchyId.forRepository(
                        OrganizationId(createdProduct.organizationId),
                        ProductId(createdProduct.id),
                        RepositoryId(createdRepository1.id)
                    )
                )
                authorizationService.assignRole(
                    TEST_USER.username.value,
                    RepositoryRole.READER,
                    CompoundHierarchyId.forRepository(
                        OrganizationId(createdProduct.organizationId),
                        ProductId(createdProduct.id),
                        RepositoryId(createdRepository2.id)
                    )
                )

                val response = testUserClient.get("/api/v1/products/${createdProduct.id}/repositories")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse(
                    listOf(
                        Repository(
                            id = createdRepository1.id,
                            organizationId = orgId,
                            productId = createdProduct.id,
                            type = type.mapToApi(),
                            url = url1,
                            name = name1,
                            description = description
                        ),
                        Repository(
                            id = createdRepository2.id,
                            organizationId = orgId,
                            productId = createdProduct.id,
                            type = type.mapToApi(),
                            url = url2,
                            name = name2,
                            description = description
                        )
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 2,
                        sortProperties = listOf(SortProperty("url", SortDirection.ASCENDING))
                    )
                )
            }
        }

        "support query parameters" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val type = RepositoryType.GIT
                val url1 = "https://example.com/repo1.git"
                val url2 = "https://example.com/repo2.git"
                val name1 = "repo1"
                val name2 = "repo2"
                val description = "description"

                productService.createRepository(
                    type = type,
                    url = url1,
                    productId = createdProduct.id,
                    name = name1,
                    description = description
                )
                val createdRepository2 = productService.createRepository(
                    type = type,
                    url = url2,
                    productId = createdProduct.id,
                    name = name2,
                    description = description
                )

                val response =
                    superuserClient.get("/api/v1/products/${createdProduct.id}/repositories?sort=-url&limit=1")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse(
                    listOf(
                        Repository(
                            id = createdRepository2.id,
                            organizationId = orgId,
                            productId = createdProduct.id,
                            type = type.mapToApi(),
                            url = url2,
                            name = name2,
                            description = description
                        )
                    ),
                    PagingData(
                        limit = 1,
                        offset = 0,
                        totalCount = 2,
                        sortProperties = listOf(SortProperty("url", SortDirection.DESCENDING))
                    )
                )
            }
        }

        "require ProductPermission.READ_REPOSITORIES" {
            val createdProduct = createProduct()
            requestShouldRequireRole(ProductRole.WRITER, createdProduct.hierarchyId()) {
                get("/api/v1/products/${createdProduct.id}/repositories")
            }
        }
    }

    "POST /products/{id}/repositories" should {
        "create a repository" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val repository = PostRepository(
                    type = ApiRepositoryType.GIT,
                    url = "https://example.com/repo.git",
                    name = "repository-name",
                    description = "description"
                )
                val response = superuserClient.post("/api/v1/products/${createdProduct.id}/repositories") {
                    setBody(repository)
                }

                response shouldHaveStatus HttpStatusCode.Created
                response shouldHaveBody Repository(
                    id = 1,
                    organizationId = orgId,
                    productId = createdProduct.id,
                    type = repository.type,
                    url = repository.url,
                    name = repository.name,
                    description = repository.description
                )
            }
        }

        "create repositories with the same url if their names differ" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val repository1 = PostRepository(
                    type = ApiRepositoryType.GIT,
                    url = "https://example.com/repo.git",
                    name = "repository-name-1",
                    description = "description"
                )
                val repository2 = PostRepository(
                    type = ApiRepositoryType.GIT,
                    url = "https://example.com/repo.git",
                    name = "repository-name-2",
                    description = "description"
                )

                superuserClient.post("/api/v1/products/${createdProduct.id}/repositories") {
                    setBody(repository1)
                } shouldHaveStatus HttpStatusCode.Created

                val response = superuserClient.post("/api/v1/products/${createdProduct.id}/repositories") {
                    setBody(repository2)
                }

                response shouldHaveStatus HttpStatusCode.Created
                response.body<Repository>().name shouldBe repository2.name
            }
        }

        "respond with 'Conflict' if the repository's url and name already exist" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val repository = PostRepository(
                    type = ApiRepositoryType.GIT,
                    url = "https://example.com/repo.git",
                    name = "repository-name",
                    description = "description"
                )

                superuserClient.post("/api/v1/products/${createdProduct.id}/repositories") {
                    setBody(repository)
                } shouldHaveStatus HttpStatusCode.Created

                val response = superuserClient.post("/api/v1/products/${createdProduct.id}/repositories") {
                    setBody(repository)
                }

                response shouldHaveStatus HttpStatusCode.Conflict
            }
        }

        "respond with 'Bad Request' if the repository's URL is malformed" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val repository = PostRepository(
                    type = ApiRepositoryType.GIT,
                    url = "https://github.com/org/repo.git?\b"
                )
                val response = superuserClient.post("/api/v1/products/${createdProduct.id}/repositories") {
                    setBody(repository)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest

                val body = response.body<ErrorResponse>()
                body.message shouldBe "Request validation has failed."
                body.cause shouldContain "Validation failed for PostRepository"
            }
        }

        "respond with 'Bad Request' if the repository's URL contains userinfo" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val repository = PostRepository(type = ApiRepositoryType.GIT, url = "https://user:password@github.com")
                val response = superuserClient.post("/api/v1/products/${createdProduct.id}/repositories") {
                    setBody(repository)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest

                val body = response.body<ErrorResponse>()
                body.message shouldBe "Request validation has failed."
                body.cause shouldContain "Validation failed for PostRepository"
            }
        }

        "respond with 'Bad Request' if the repository's name contains invalid characters" {
            integrationTestApplication {
                val createdProduct = createProduct()

                val repository = PostRepository(
                    type = ApiRepositoryType.GIT,
                    url = "https://github.com/org/repo.git",
                    name = "invalid<name"
                )
                val response = superuserClient.post("/api/v1/products/${createdProduct.id}/repositories") {
                    setBody(repository)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest

                val body = response.body<ErrorResponse>()
                body.message shouldBe "Request validation has failed."
                body.cause shouldContain "Validation failed for PostRepository"
            }
        }

        "require ProductPermission.CREATE_REPOSITORY" {
            val createdProduct = createProduct()
            requestShouldRequireRole(
                ProductRole.WRITER,
                createdProduct.hierarchyId(),
                HttpStatusCode.Created
            ) {
                val repository = PostRepository(
                    type = ApiRepositoryType.GIT,
                    url = "https://example.com/repo.git"
                )
                post("/api/v1/products/${createdProduct.id}/repositories") { setBody(repository) }
            }
        }
    }

    "PUT/DELETE /products/{productId}/roles/{role}" should {
        forAll(
            row(HttpMethod.Put),
            row(HttpMethod.Delete)
        ) { method ->
            "require ProductPermission.MANAGE_ROLES for method '${method.value}'" {
                val createdProd = createProduct()
                val user = Username(TEST_USER.username.value)
                requestShouldRequireRole(
                    ProductRole.ADMIN,
                    createdProd.hierarchyId(),
                    HttpStatusCode.NoContent
                ) {
                    when (method) {
                        HttpMethod.Put -> put("/api/v1/products/${createdProd.id}/roles/READER") {
                            setBody(user)
                        }

                        HttpMethod.Delete -> delete(
                            "/api/v1/products/${createdProd.id}/roles/READER?username=${user.username}"
                        )

                        else -> error("Unsupported method: $method")
                    }
                }
            }
        }

        forAll(
            row(HttpMethod.Put),
            row(HttpMethod.Delete)
        ) { method ->
            "respond with 'NotFound' if the user does not exist for method '${method.value}'" {
                integrationTestApplication {
                    val createdProd = createProduct()
                    val user = Username("non-existing-username")
                    val response = when (method) {
                        HttpMethod.Put -> superuserClient.put(
                            "/api/v1/products/${createdProd.id}/roles/READER"
                        ) {
                            setBody(user)
                        }

                        HttpMethod.Delete -> superuserClient.delete(
                            "/api/v1/products/${createdProd.id}/roles/READER?username=${user.username}"
                        )

                        else -> error("Unsupported method: $method")
                    }

                    response shouldHaveStatus HttpStatusCode.NotFound

                    val body = response.body<ErrorResponse>()
                    body.message shouldContain "Could not find user"
                }
            }
        }

        forAll(
            row(HttpMethod.Put),
            row(HttpMethod.Delete)
        ) { method ->
            "respond with 'NotFound' if the product does not exist for method '${method.value}'" {
                integrationTestApplication {
                    val user = Username(TEST_USER.username.value)

                    val response = when (method) {
                        HttpMethod.Put -> superuserClient.put(
                            "/api/v1/products/999999/roles/READER"
                        ) {
                            setBody(user)
                        }

                        HttpMethod.Delete -> superuserClient.delete(
                            "/api/v1/products/999999/roles/READER?username=${user.username}"
                        )

                        else -> error("Unsupported method: $method")
                    }

                    response shouldHaveStatus HttpStatusCode.NotFound

                    val body = response.body<ErrorResponse>()
                    body.message shouldContain "Could not resolve hierarchy ID"
                }
            }
        }

        forAll(
            row(HttpMethod.Put)
        ) { method ->
            "respond with 'BadRequest' if the request body is invalid for method '${method.value}'" {
                integrationTestApplication {
                    val createdProd = createProduct()
                    val org = PostOrganization(name = "name", description = "description") // Wrong request body

                    val response = when (method) {
                        HttpMethod.Put -> superuserClient.put(
                            "/api/v1/products/${createdProd.id}/roles/READER"
                        ) {
                            setBody(org)
                        }

                        else -> error("Unsupported method: $method")
                    }

                    response shouldHaveStatus HttpStatusCode.BadRequest
                }
            }
        }

        forAll(
            row(HttpMethod.Put),
            row(HttpMethod.Delete)
        ) { method ->
            "respond with 'BadRequest' if the role does not exist for method '${method.value}'" {
                integrationTestApplication {
                    val createdProd = createProduct()
                    val user = Username(TEST_USER.username.value)

                    val response = when (method) {
                        HttpMethod.Put -> superuserClient.put(
                            "/api/v1/products/${createdProd.id}/roles/non-existing-role"
                        ) {
                            setBody(user)
                        }

                        HttpMethod.Delete -> superuserClient.delete(
                            "/api/v1/products/${createdProd.id}/roles/non-existing-role?username=${user.username}"
                        )

                        else -> error("Unsupported method: $method")
                    }

                    response shouldHaveStatus HttpStatusCode.BadRequest
                }
            }
        }
    }

    "PUT /products/{productId}/roles/{role}" should {
        enumEntries<ApiProductRole>().forAll { role ->
            "assign the '$role' role to the user" {
                integrationTestApplication {
                    val createdProd = createProduct()
                    val user = Username(TEST_USER.username.value)

                    val response = superuserClient.put(
                        "/api/v1/products/${createdProd.id}/roles/${role.name}"
                    ) {
                        setBody(user)
                    }

                    response shouldHaveStatus HttpStatusCode.NoContent

                    val members = authorizationService.listUsersWithRole(
                        role.mapToModel(),
                        CompoundHierarchyId.forProduct(
                            OrganizationId(createdProd.organizationId),
                            ProductId(createdProd.id)
                        )
                    )
                    members shouldHaveSize 1
                    members shouldContain TEST_USER.username.value
                }
            }
        }
    }

    "DELETE /products/{productId}/roles/{role}" should {
        enumEntries<ApiProductRole>().forAll { role ->
            "remove the '$role' role from the user" {
                integrationTestApplication {
                    val createdProd = createProduct()
                    val productHierarchyId = CompoundHierarchyId.forProduct(
                        OrganizationId(createdProd.organizationId),
                        ProductId(createdProd.id)
                    )
                    val user = Username(TEST_USER.username.value)

                    authorizationService.assignRole(user.username, role.mapToModel(), productHierarchyId)

                    val response = superuserClient.delete(
                        "/api/v1/products/${createdProd.id}/roles/${role.name}?username=${user.username}"
                    )

                    response shouldHaveStatus HttpStatusCode.NoContent

                    val membersAfter = authorizationService.listUsersWithRole(role.mapToModel(), productHierarchyId)
                    membersAfter should beEmpty()
                }
            }
        }
    }

    "GET /products/{productId}/vulnerabilities" should {
        "return vulnerabilities across repositories in the product found in latest successful advisor jobs" {
            integrationTestApplication {
                val productId = createProduct().id
                val repositoryName1 = "repo"
                val repositoryName2 = "repo2"
                val description = "description"
                val repository1Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.org/repo.git",
                    productId = productId,
                    name = repositoryName1,
                    description = description
                ).id
                val repository2Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.org/repo2.git",
                    productId = productId,
                    name = repositoryName2,
                    description = description
                ).id

                val commonVulnerability = Vulnerability(
                    externalId = "CVE-2021-1234",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "Medium",
                            score = 4.2f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )
                val identifier1 = Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0")
                val identifier2 = Identifier("Maven", "org.apache.logging.log4j", "log4j-api", "2.14.0")

                val pkg1 = dbExtension.fixtures.generatePackage(identifier1)
                val pkg2 = dbExtension.fixtures.generatePackage(identifier2)

                val run1Id = dbExtension.fixtures.createOrtRun(repository1Id).id

                val analyzerJob1Id = dbExtension.fixtures.createAnalyzerJob(run1Id).id
                dbExtension.fixtures.createAnalyzerRun(analyzerJob1Id, packages = setOf(pkg1))

                val advisorJob1Id = dbExtension.fixtures.createAdvisorJob(run1Id).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob1Id,
                    status = JobStatus.FINISHED.asPresent2()
                )
                val run1Vulnerability = Vulnerability(
                    externalId = "CVE-2022-2345",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "LOW",
                            score = 1.1f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )
                dbExtension.fixtures.createAdvisorRun(
                    advisorJob1Id,
                    mapOf(
                        identifier1 to listOf(
                            generateAdvisorResult(
                                listOf(
                                    commonVulnerability,
                                    run1Vulnerability
                                )
                            )
                        )
                    )
                )

                val run2Id = dbExtension.fixtures.createOrtRun(repository1Id).id

                val analyzerJob2Id = dbExtension.fixtures.createAnalyzerJob(run2Id).id
                dbExtension.fixtures.createAnalyzerRun(analyzerJob2Id, packages = setOf(pkg1, pkg2))

                val advisorJob2Id = dbExtension.fixtures.createAdvisorJob(run2Id).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob2Id,
                    status = JobStatus.FAILED.asPresent2()
                )

                val run3Id = dbExtension.fixtures.createOrtRun(repository2Id).id

                val analyzerJob3Id = dbExtension.fixtures.createAnalyzerJob(run3Id).id
                dbExtension.fixtures.createAnalyzerRun(analyzerJob3Id, packages = setOf(pkg1, pkg2))

                val advisorJob3Id = dbExtension.fixtures.createAdvisorJob(run3Id).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob3Id,
                    status = JobStatus.FINISHED.asPresent2()
                )
                dbExtension.fixtures.createAdvisorRun(
                    advisorJob3Id,
                    mapOf(
                        identifier1 to listOf(generateAdvisorResult(listOf(commonVulnerability))),
                        identifier2 to listOf(generateAdvisorResult(listOf(commonVulnerability)))
                    )
                )

                authorizationService.assignRole(
                    TEST_USER.username.value,
                    RepositoryRole.READER,
                    CompoundHierarchyId.forRepository(
                        OrganizationId(orgId),
                        ProductId(productId),
                        RepositoryId(repository1Id)
                    )
                )

                val response =
                    superuserClient.get("/api/v1/products/$productId/vulnerabilities?sort=-rating,-repositoriesCount")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedSearchResponse(
                    listOf(
                        VulnerabilityWithStats(
                            vulnerability = commonVulnerability.mapToApi(),
                            identifier = identifier1.mapToApi(),
                            purl = pkg1.purl,
                            rating = VulnerabilityRating.MEDIUM,
                            ortRunIds = listOf(run1Id, run3Id),
                            repositoriesCount = 2
                        ),
                        VulnerabilityWithStats(
                            vulnerability = commonVulnerability.mapToApi(),
                            identifier = identifier2.mapToApi(),
                            purl = pkg2.purl,
                            rating = VulnerabilityRating.MEDIUM,
                            ortRunIds = listOf(run3Id),
                            repositoriesCount = 1
                        ),
                        VulnerabilityWithStats(
                            vulnerability = run1Vulnerability.mapToApi(),
                            identifier = identifier1.mapToApi(),
                            purl = pkg1.purl,
                            rating = VulnerabilityRating.LOW,
                            ortRunIds = listOf(run1Id),
                            repositoriesCount = 1
                        )
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 3,
                        sortProperties = listOf(
                            SortProperty("rating", SortDirection.DESCENDING),
                            SortProperty("repositoriesCount", SortDirection.DESCENDING)
                        )
                    ),
                    VulnerabilityForRunsFilters()
                )

                val restrictedResponse = testUserClient.get(
                    "/api/v1/products/$productId/vulnerabilities?sort=-rating,-repositoriesCount"
                )

                restrictedResponse shouldHaveStatus HttpStatusCode.OK
                restrictedResponse shouldHaveBody PagedSearchResponse(
                    listOf(
                        VulnerabilityWithStats(
                            vulnerability = commonVulnerability.mapToApi(),
                            identifier = identifier1.mapToApi(),
                            purl = pkg1.purl,
                            rating = VulnerabilityRating.MEDIUM,
                            ortRunIds = listOf(run1Id),
                            repositoriesCount = 1
                        ),
                        VulnerabilityWithStats(
                            vulnerability = run1Vulnerability.mapToApi(),
                            identifier = identifier1.mapToApi(),
                            purl = pkg1.purl,
                            rating = VulnerabilityRating.LOW,
                            ortRunIds = listOf(run1Id),
                            repositoriesCount = 1
                        )
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 2,
                        sortProperties = listOf(
                            SortProperty("rating", SortDirection.DESCENDING),
                            SortProperty("repositoriesCount", SortDirection.DESCENDING)
                        )
                    ),
                    VulnerabilityForRunsFilters()
                )
            }
        }

        "return an empty response when the user can read only an empty product" {
            integrationTestApplication {
                val product = createProduct()
                authorizationService.assignRole(
                    TEST_USER.username.value,
                    ProductRole.READER,
                    product.hierarchyId()
                )

                val response = testUserClient.get("/api/v1/products/${product.id}/vulnerabilities")

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities =
                    response.body<PagedSearchResponse<VulnerabilityWithStats, VulnerabilityForRunsFilters>>()
                vulnerabilities.data should beEmpty()
            }
        }

        "allow filtering by identifier and rating" {
            integrationTestApplication {
                val prodId = createProduct().id

                val repo1Id = dbExtension.fixtures.createRepository(productId = prodId).id
                val repo2Id = dbExtension.fixtures.createRepository(
                    productId = prodId,
                    url = "https://example.org/repo2.git"
                ).id

                val commonVulnerability1 = Vulnerability(
                    externalId = "CVE-2020-01232",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "High",
                            score = 6.2f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )
                val commonVulnerability2 = Vulnerability(
                    externalId = "CVE-2021-12346",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "Medium",
                            score = 4.2f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )

                val pkg1 = dbExtension.fixtures.generatePackage(
                    Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0")
                )
                val pkg2 = dbExtension.fixtures.generatePackage(
                    Identifier("Maven", "org.apache.logging.log4j", "log4j-api", "2.14.0")
                )

                val run1Id = dbExtension.fixtures.createOrtRun(repo1Id).id
                val analyzerJob1Id = dbExtension.fixtures.createAnalyzerJob(run1Id).id
                dbExtension.fixtures.createAnalyzerRun(analyzerJob1Id, packages = setOf(pkg1, pkg2))
                val advisorJob1Id = dbExtension.fixtures.createAdvisorJob(run1Id).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob1Id,
                    status = JobStatus.FINISHED.asPresent2()
                )
                val run1Vulnerability = Vulnerability(
                    externalId = "CVE-2022-23458",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "LOW",
                            score = 1.1f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )
                dbExtension.fixtures.createAdvisorRun(
                    advisorJob1Id,
                    mapOf(
                        pkg1.identifier to listOf(
                            generateAdvisorResult(listOf(commonVulnerability1))
                        ),
                        pkg2.identifier to listOf(
                            generateAdvisorResult(listOf(commonVulnerability2, run1Vulnerability))
                        )
                    )
                )

                val run2Id = dbExtension.fixtures.createOrtRun(repo2Id).id
                val analyzerJob2Id = dbExtension.fixtures.createAnalyzerJob(run2Id).id
                dbExtension.fixtures.createAnalyzerRun(analyzerJob2Id, packages = setOf(pkg1, pkg2))
                val advisorJob2Id = dbExtension.fixtures.createAdvisorJob(run2Id).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob2Id,
                    status = JobStatus.FINISHED.asPresent2()
                )
                val run2Vulnerability = Vulnerability(
                    externalId = "CVE-2023-34560",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "CRITICAL",
                            score = 9.9f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )
                dbExtension.fixtures.createAdvisorRun(
                    advisorJob2Id,
                    mapOf(
                        pkg1.identifier to listOf(
                            generateAdvisorResult(listOf(commonVulnerability1))
                        ),
                        pkg2.identifier to listOf(
                            generateAdvisorResult(listOf(commonVulnerability2, run2Vulnerability))
                        )
                    )
                )

                val response =
                    superuserClient.get("/api/v1/products/$prodId/vulnerabilities?identifier=api&rating=low,medium")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedSearchResponse(
                    listOf(
                        VulnerabilityWithStats(
                            vulnerability = commonVulnerability2.mapToApi(),
                            identifier = pkg2.identifier.mapToApi(),
                            purl = pkg2.purl,
                            rating = VulnerabilityRating.MEDIUM,
                            ortRunIds = listOf(run1Id, run2Id),
                            repositoriesCount = 2
                        ),
                        VulnerabilityWithStats(
                            vulnerability = run1Vulnerability.mapToApi(),
                            identifier = pkg2.identifier.mapToApi(),
                            purl = pkg2.purl,
                            rating = VulnerabilityRating.LOW,
                            ortRunIds = listOf(run1Id),
                            repositoriesCount = 1
                        )
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 2,
                        sortProperties = listOf(
                            SortProperty("rating", SortDirection.DESCENDING)
                        )
                    ),
                    VulnerabilityForRunsFilters(
                        rating = FilterOperatorAndValue(
                            ComparisonOperator.IN,
                            setOf(VulnerabilityRating.LOW, VulnerabilityRating.MEDIUM)
                        ),
                        identifier = FilterOperatorAndValue(
                            ComparisonOperator.ILIKE,
                            "api"
                        )
                    )
                )
            }
        }

        "allow filtering by purl and external ID" {
            integrationTestApplication {
                val prodId = createProduct().id

                val repo1Id = dbExtension.fixtures.createRepository(productId = prodId).id
                val repo2Id = dbExtension.fixtures.createRepository(
                    productId = prodId,
                    url = "https://example.org/repo2.git"
                ).id

                val commonVulnerability1 = Vulnerability(
                    externalId = "CVE-2020-01232",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "High",
                            score = 6.2f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )
                val commonVulnerability2 = Vulnerability(
                    externalId = "CVE-2021-12346",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "Medium",
                            score = 4.2f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )

                val pkg1 = dbExtension.fixtures.generatePackage(
                    Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0")
                )
                val pkg2 = dbExtension.fixtures.generatePackage(
                    Identifier("Maven", "org.apache.logging.log4j", "log4j-api", "2.14.0")
                )

                val run1Id = dbExtension.fixtures.createOrtRun(repo1Id).id
                val analyzerJob1Id = dbExtension.fixtures.createAnalyzerJob(run1Id).id
                dbExtension.fixtures.createAnalyzerRun(analyzerJob1Id, packages = setOf(pkg1, pkg2))
                val advisorJob1Id = dbExtension.fixtures.createAdvisorJob(run1Id).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob1Id,
                    status = JobStatus.FINISHED.asPresent2()
                )
                val run1Vulnerability = Vulnerability(
                    externalId = "CVE-2022-23458",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "LOW",
                            score = 1.1f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )
                dbExtension.fixtures.createAdvisorRun(
                    advisorJob1Id,
                    mapOf(
                        pkg1.identifier to listOf(
                            generateAdvisorResult(listOf(commonVulnerability1))
                        ),
                        pkg2.identifier to listOf(
                            generateAdvisorResult(listOf(commonVulnerability2, run1Vulnerability))
                        )
                    )
                )

                val run2Id = dbExtension.fixtures.createOrtRun(repo2Id).id
                val analyzerJob2Id = dbExtension.fixtures.createAnalyzerJob(run2Id).id
                dbExtension.fixtures.createAnalyzerRun(analyzerJob2Id, packages = setOf(pkg1, pkg2))
                val advisorJob2Id = dbExtension.fixtures.createAdvisorJob(run2Id).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob2Id,
                    status = JobStatus.FINISHED.asPresent2()
                )
                val run2Vulnerability = Vulnerability(
                    externalId = "CVE-2023-34560",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "CRITICAL",
                            score = 9.9f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )
                dbExtension.fixtures.createAdvisorRun(
                    advisorJob2Id,
                    mapOf(
                        pkg1.identifier to listOf(
                            generateAdvisorResult(listOf(commonVulnerability1))
                        ),
                        pkg2.identifier to listOf(
                            generateAdvisorResult(listOf(commonVulnerability2, run2Vulnerability))
                        )
                    )
                )

                val response =
                    superuserClient.get("/api/v1/products/$prodId/vulnerabilities?purl=api&externalId=234")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedSearchResponse(
                    listOf(
                        VulnerabilityWithStats(
                            vulnerability = commonVulnerability2.mapToApi(),
                            identifier = pkg2.identifier.mapToApi(),
                            purl = pkg2.purl,
                            rating = VulnerabilityRating.MEDIUM,
                            ortRunIds = listOf(run1Id, run2Id),
                            repositoriesCount = 2
                        ),
                        VulnerabilityWithStats(
                            vulnerability = run1Vulnerability.mapToApi(),
                            identifier = pkg2.identifier.mapToApi(),
                            purl = pkg2.purl,
                            rating = VulnerabilityRating.LOW,
                            ortRunIds = listOf(run1Id),
                            repositoriesCount = 1
                        )
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 2,
                        sortProperties = listOf(
                            SortProperty("rating", SortDirection.DESCENDING)
                        )
                    ),
                    VulnerabilityForRunsFilters(
                        purl = FilterOperatorAndValue(
                            ComparisonOperator.ILIKE,
                            "api"
                        ),
                        externalId = FilterOperatorAndValue(
                            ComparisonOperator.ILIKE,
                            "234"
                        )
                    )
                )
            }
        }

        "allow filtering by advisor" {
            integrationTestApplication {
                val prodId = createProduct().id
                val repoId = dbExtension.fixtures.createRepository(productId = prodId).id
                val runId = dbExtension.fixtures.createOrtRun(repoId).id
                val advisorJobId = dbExtension.fixtures.createAdvisorJob(runId).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJobId,
                    status = JobStatus.FINISHED.asPresent2()
                )
                dbExtension.fixtures.createAdvisorRun(
                    advisorJobId,
                    mapOf(
                        Identifier("Maven", "com.example", "lib-a", "1.0") to listOf(
                            generateAdvisorResult(
                                listOf(
                                    Vulnerability(
                                        externalId = "CVE-2021-11111",
                                        summary = "A vulnerability",
                                        description = "A description",
                                        references = listOf(
                                            VulnerabilityReference(
                                                url = "https://example.com",
                                                scoringSystem = "CVSS",
                                                severity = "MEDIUM",
                                                score = 4.2f,
                                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                            )
                                        )
                                    )
                                )
                            ).copy(advisorName = "OSV")
                        ),
                        Identifier("Maven", "com.example", "lib-b", "1.0") to listOf(
                            generateAdvisorResult(
                                listOf(
                                    Vulnerability(
                                        externalId = "CVE-2021-22222",
                                        summary = "A vulnerability",
                                        description = "A description",
                                        references = listOf(
                                            VulnerabilityReference(
                                                url = "https://example.com",
                                                scoringSystem = "CVSS",
                                                severity = "LOW",
                                                score = 1.2f,
                                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                            )
                                        )
                                    )
                                )
                            ).copy(advisorName = "VulnerableCode")
                        )
                    )
                )

                val response = superuserClient.get(
                    "/api/v1/products/$prodId/vulnerabilities?advisors=OSV"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulns = response.body<PagedSearchResponse<VulnerabilityWithStats, VulnerabilityForRunsFilters>>()

                vulns.data shouldHaveSize 1
                vulns.data.single().vulnerability.externalId shouldBe "CVE-2021-11111"
            }
        }

        "require ProductPermission.READ" {
            val createdProduct = createProduct()
            requestShouldRequireRole(ProductRole.READER, createdProduct.hierarchyId()) {
                get("/api/v1/products/${createdProduct.id}/vulnerabilities")
            }
        }

        "return the ratings stored by the advisor" {
            integrationTestApplication {
                val productId = createProduct().id
                val repositoryId = dbExtension.fixtures.createRepository(productId = productId).id
                val identifier = Identifier("Maven", "com.example", "lib", "1.0")
                val lowSeverity = Vulnerability(
                    externalId = "CVE-2021-1111",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference("https://example.com", "CVSS:3.1", "LOW", 3.1f, "CVSS:3.1/AV:N")
                    )
                )
                val mediumSeverity = Vulnerability(
                    externalId = "CVE-2021-2222",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference("https://example.com", "CVSS:3.1", "MEDIUM", 5.3f, "CVSS:3.1/AV:N")
                    )
                )

                val runId = dbExtension.fixtures.createOrtRun(repositoryId).id
                val advisorJobId = dbExtension.fixtures.createAdvisorJob(runId).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJobId,
                    status = JobStatus.FINISHED.asPresent2()
                )
                dbExtension.fixtures.createAdvisorRun(
                    advisorJobId,
                    mapOf(
                        identifier to listOf(
                            generateAdvisorResult(listOf(lowSeverity, mediumSeverity)).copy(
                                vulnerabilityRatings = mapOf(
                                    lowSeverity to ModelVulnerabilityRating.HIGH,
                                    mediumSeverity to ModelVulnerabilityRating.CRITICAL
                                )
                            )
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/products/$productId/vulnerabilities")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedSearchResponse<VulnerabilityWithStats, VulnerabilityForRunsFilters>>()
                    .data.map { it.vulnerability.externalId to it.rating } should containExactlyInAnyOrder(
                        "CVE-2021-1111" to VulnerabilityRating.HIGH,
                        "CVE-2021-2222" to VulnerabilityRating.CRITICAL
                    )
            }
        }
    }

    "GET /products/{productId}/vulnerabilities/advisors" should {
        "return distinct advisors from latest successful advisor runs across repositories" {
            integrationTestApplication {
                val productId = createProduct().id
                val repo1Id = dbExtension.fixtures.createRepository(productId = productId).id
                val repo2Id = dbExtension.fixtures.createRepository(
                    url = "https://example.com/repo2.git",
                    productId = productId
                ).id

                val run1Id = dbExtension.fixtures.createOrtRun(repo1Id).id
                val advisorJob1Id = dbExtension.fixtures.createAdvisorJob(
                    ortRunId = run1Id,
                    configuration = ModelAdvisorJobConfiguration(advisors = listOf("OSV", "VulnerableCode"))
                ).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob1Id,
                    status = JobStatus.FINISHED.asPresent2()
                )

                val run2Id = dbExtension.fixtures.createOrtRun(repo2Id).id
                val advisorJob2Id = dbExtension.fixtures.createAdvisorJob(
                    ortRunId = run2Id,
                    configuration = ModelAdvisorJobConfiguration(advisors = listOf("NexusIQ", "VulnerableCode"))
                ).id
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob2Id,
                    status = JobStatus.FINISHED.asPresent2()
                )

                authorizationService.assignRole(
                    TEST_USER.username.value,
                    RepositoryRole.READER,
                    CompoundHierarchyId.forRepository(
                        OrganizationId(orgId),
                        ProductId(productId),
                        RepositoryId(repo1Id)
                    )
                )

                val response = superuserClient.get("/api/v1/products/$productId/vulnerabilities/advisors")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<List<String>>() should containExactly("NexusIQ", "OSV", "VulnerableCode")

                val restrictedResponse =
                    testUserClient.get("/api/v1/products/$productId/vulnerabilities/advisors")

                restrictedResponse shouldHaveStatus HttpStatusCode.OK
                restrictedResponse.body<List<String>>() should containExactly("OSV", "VulnerableCode")
            }
        }

        "return an empty list when the user can read only an empty product" {
            integrationTestApplication {
                val product = createProduct()
                authorizationService.assignRole(
                    TEST_USER.username.value,
                    ProductRole.READER,
                    product.hierarchyId()
                )

                val response = testUserClient.get("/api/v1/products/${product.id}/vulnerabilities/advisors")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<List<String>>() should beEmpty()
            }
        }

        "require ProductPermission.READ" {
            val createdProduct = createProduct()
            requestShouldRequireRole(ProductRole.READER, createdProduct.hierarchyId()) {
                get("/api/v1/products/${createdProduct.id}/vulnerabilities/advisors")
            }
        }
    }

    "GET /products/{productId}/statistics/runs" should {
        "return statistics for runs in repositories of a product" {
            integrationTestApplication {
                val prodId = createProduct().id
                val repo1Id = dbExtension.fixtures.createRepository(productId = prodId).id
                val repo2Id = dbExtension.fixtures.createRepository(
                    url = "https://example.com/repo2.git",
                    productId = prodId
                ).id

                val commonIssue = Issue(
                    timestamp = Clock.System.now(),
                    source = "Analyzer",
                    message = "Issue 1",
                    severity = Severity.ERROR,
                    affectedPath = "path"
                )

                val commonPackage = generatePackage(Identifier("Maven", "com.example", "example", "1.0"))

                // Define the vulnerability object separately so it can be used in resolved items
                val criticalVulnerability = Vulnerability(
                    externalId = "CVE-2023-5234",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "CRITICAL",
                            score = 1.1f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )

                val commonVulnerability = Identifier("Maven", "com.example", "example", "1.0") to
                    listOf(
                        generateAdvisorResult(listOf(criticalVulnerability))
                    )

                val commonRuleViolation = RuleViolation(
                    "rule",
                    null,
                    null,
                    emptySet(),
                    Severity.ERROR,
                    "message",
                    "how-to-fix"
                )

                // Successful evaluator run for repository 1
                val repo1Run1Id = dbExtension.fixtures.createOrtRun(repo1Id).id
                val evJob1Id = dbExtension.fixtures.createEvaluatorJob(repo1Run1Id).id
                dbExtension.fixtures.evaluatorRunRepository.create(
                    evaluatorJobId = evJob1Id,
                    startTime = Clock.System.now(),
                    endTime = Clock.System.now(),
                    environment = Environment.EMPTY,
                    violations = listOf(
                        commonRuleViolation,
                        RuleViolation(
                            "rule1",
                            null,
                            null,
                            emptySet(),
                            Severity.HINT,
                            "message",
                            "how-to-fix"
                        )
                    )
                )
                dbExtension.fixtures.evaluatorJobRepository.update(
                    evJob1Id,
                    status = JobStatus.FINISHED_WITH_ISSUES.asPresent2()
                )

                // Successful advisor run for repository 1
                val repo1Run2Id = dbExtension.fixtures.createOrtRun(repo1Id).id
                val advJob1Id = dbExtension.fixtures.createAdvisorJob(repo1Run2Id).id
                dbExtension.fixtures.createAdvisorRun(
                    advJob1Id,
                    mapOf(
                        Identifier("NPM", "com.example", "example2", "1.0") to
                            listOf(
                                generateAdvisorResult(
                                    listOf(
                                        Vulnerability(
                                            externalId = "CVE-2021-1234",
                                            summary = "A vulnerability",
                                            description = "A description",
                                            references = listOf(
                                                VulnerabilityReference(
                                                    url = "https://example.com",
                                                    scoringSystem = "CVSS",
                                                    severity = "LOW",
                                                    score = 1.1f,
                                                    vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                                )
                                            )
                                        )
                                    )
                                )
                            ),
                        commonVulnerability
                    )
                )
                dbExtension.fixtures.advisorJobRepository.update(advJob1Id, status = JobStatus.FINISHED.asPresent2())

                // Successful analyzer run for repository 1
                val repo1Run3Id = dbExtension.fixtures.createOrtRun(repo1Id).id
                val anJob1Id = dbExtension.fixtures.createAnalyzerJob(repo1Run3Id).id
                dbExtension.fixtures.createAnalyzerRun(
                    analyzerJobId = anJob1Id,
                    packages = setOf(
                        commonPackage,
                        generatePackage(Identifier("NPM", "com.example", "example2", "1.0"))
                    )
                )
                dbExtension.fixtures.analyzerJobRepository.update(
                    anJob1Id,
                    status = JobStatus.FINISHED.asPresent2()
                )
                // Final analyzer run for repository 1
                val repo1Run4Id = dbExtension.fixtures.createOrtRun(repo1Id).id
                val anJob2Id = dbExtension.fixtures.createAnalyzerJob(repo1Run4Id).id
                dbExtension.fixtures.analyzerJobRepository.update(
                    anJob2Id,
                    status = JobStatus.FAILED.asPresent2()
                )
                dbExtension.fixtures.ortRunRepository.update(
                    repo1Run4Id,
                    issues = listOf(
                        commonIssue,
                        Issue(
                            timestamp = Clock.System.now(),
                            source = "Advisor",
                            message = "Issue 1",
                            severity = Severity.WARNING,
                            affectedPath = "path"
                        )
                    ).asPresent2()
                )

                val repo2RunId = dbExtension.fixtures.createOrtRun(repo2Id).id

                val anJob3Id = dbExtension.fixtures.createAnalyzerJob(repo2RunId).id
                dbExtension.fixtures.createAnalyzerRun(
                    anJob3Id,
                    packages = setOf(
                        commonPackage,
                        generatePackage(Identifier("PyPI", "", "example", "1.0"))
                    ),
                    issues = listOf(
                        commonIssue,
                        Issue(
                            timestamp = Clock.System.now(),
                            source = "Analyzer",
                            message = "Issue",
                            severity = Severity.WARNING,
                            affectedPath = "path"
                        )
                    )
                )
                dbExtension.fixtures.analyzerJobRepository.update(
                    anJob3Id,
                    status = JobStatus.FINISHED_WITH_ISSUES.asPresent2()
                )

                val advJob2Id = dbExtension.fixtures.createAdvisorJob(repo2RunId).id
                dbExtension.fixtures.createAdvisorRun(
                    advJob2Id,
                    mapOf(
                        Identifier("PyPI", "", "example", "1.0") to
                            listOf(
                                generateAdvisorResult(
                                    listOf(
                                        Vulnerability(
                                            externalId = "CVE-2020-2346",
                                            summary = "A vulnerability",
                                            description = "A description",
                                            references = listOf(
                                                VulnerabilityReference(
                                                    url = "https://example.com",
                                                    scoringSystem = "CVSS",
                                                    severity = "MEDIUM",
                                                    score = 5.1f,
                                                    vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                                )
                                            )
                                        )
                                    )
                                )
                            ),
                        commonVulnerability
                    )
                )
                dbExtension.fixtures.advisorJobRepository.update(advJob2Id, status = JobStatus.FINISHED.asPresent2())

                val evJob2Id = dbExtension.fixtures.createEvaluatorJob(repo2RunId).id
                dbExtension.fixtures.evaluatorRunRepository.create(
                    evaluatorJobId = evJob2Id,
                    startTime = Clock.System.now(),
                    endTime = Clock.System.now(),
                    environment = Environment.EMPTY,
                    violations = listOf(
                        commonRuleViolation,
                        RuleViolation(
                            "rule2",
                            null,
                            null,
                            emptySet(),
                            Severity.ERROR,
                            "message",
                            "how-to-fix"
                        )
                    )
                )
                dbExtension.fixtures.evaluatorJobRepository.update(
                    evJob2Id,
                    status = JobStatus.FINISHED_WITH_ISSUES.asPresent2()
                )

                // Add resolutions to mark some items as resolved
                val issueResolution = IssueResolution(
                    message = "Issue 1",
                    reason = IssueResolutionReason.CANT_FIX_ISSUE,
                    comment = "Cannot fix this issue",
                    source = ResolutionSource.REPOSITORY_FILE
                )
                val vulnerabilityResolution = VulnerabilityResolution(
                    externalId = "CVE-2023-5234",
                    reason = VulnerabilityResolutionReason.INEFFECTIVE_VULNERABILITY,
                    comment = "Ineffective in our context",
                    source = ResolutionSource.REPOSITORY_FILE
                )
                val ruleViolationResolution = RuleViolationResolution(
                    message = "rule",
                    reason = RuleViolationResolutionReason.CANT_FIX_EXCEPTION,
                    comment = "Exception applies",
                    source = ResolutionSource.REPOSITORY_FILE
                )

                // Mark items from the second repository as resolved
                dbExtension.fixtures.resolvedConfigurationRepository.addResolutions(
                    repo2RunId,
                    ResolvedItemsResult(
                        issues = mapOf(
                            commonIssue to listOf(issueResolution)
                        ),
                        vulnerabilities = mapOf(
                            criticalVulnerability to listOf(vulnerabilityResolution)
                        ),
                        ruleViolations = mapOf(
                            commonRuleViolation to listOf(ruleViolationResolution)
                        )
                    )
                )

                authorizationService.assignRole(
                    TEST_USER.username.value,
                    RepositoryRole.READER,
                    CompoundHierarchyId.forRepository(
                        OrganizationId(orgId),
                        ProductId(prodId),
                        RepositoryId(repo1Id)
                    )
                )

                val response = superuserClient.get("/api/v1/products/$prodId/statistics/runs")

                response shouldHaveStatus HttpStatusCode.OK

                val statistics = response.body<OrtRunStatistics>()

                with(statistics) {
                    // Original counts (before resolving): 4 issues, 3 vulnerabilities, 3 rule violations
                    // After resolving 1 of each from repo2:
                    // - Issues: 3 unresolved (1 ERROR, 2 WARNING)
                    // - Vulnerabilities: 2 unresolved (1 LOW, 1 MEDIUM)
                    // - Rule violations: 2 unresolved (1 HINT, 1 ERROR)
                    issuesCount shouldBe 3
                    issuesCountBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 0,
                            ApiSeverity.WARNING to 2,
                            ApiSeverity.ERROR to 1
                        )
                    )
                    issuesCountTotal shouldBe 4
                    issuesCountTotalBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 0,
                            ApiSeverity.WARNING to 2,
                            ApiSeverity.ERROR to 2
                        )
                    )
                    packagesCount shouldBe 3
                    ecosystems should containExactlyInAnyOrder(
                        EcosystemStats("NPM", 1),
                        EcosystemStats("Maven", 1),
                        EcosystemStats("PyPI", 1)
                    )
                    vulnerabilitiesCount shouldBe 2
                    vulnerabilitiesCountByRating?.shouldContainExactly(
                        mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 1,
                            VulnerabilityRating.MEDIUM to 1,
                            VulnerabilityRating.HIGH to 0,
                            VulnerabilityRating.CRITICAL to 0
                        )
                    )
                    vulnerabilitiesCountTotal shouldBe 3
                    vulnerabilitiesCountTotalByRating?.shouldContainExactly(
                        mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 1,
                            VulnerabilityRating.MEDIUM to 1,
                            VulnerabilityRating.HIGH to 0,
                            VulnerabilityRating.CRITICAL to 1
                        )
                    )
                    ruleViolationsCount shouldBe 2
                    ruleViolationsCountBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 1,
                            ApiSeverity.WARNING to 0,
                            ApiSeverity.ERROR to 1
                        )
                    )
                    ruleViolationsCountTotal shouldBe 3
                    ruleViolationsCountTotalBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 1,
                            ApiSeverity.WARNING to 0,
                            ApiSeverity.ERROR to 2
                        )
                    )
                }

                val restrictedResponse = testUserClient.get("/api/v1/products/$prodId/statistics/runs")

                restrictedResponse shouldHaveStatus HttpStatusCode.OK
                with(restrictedResponse.body<OrtRunStatistics>()) {
                    issuesCount shouldBe 2
                    issuesCountBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 0,
                            ApiSeverity.WARNING to 1,
                            ApiSeverity.ERROR to 1
                        )
                    )
                    issuesCountTotal shouldBe 2
                    issuesCountTotalBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 0,
                            ApiSeverity.WARNING to 1,
                            ApiSeverity.ERROR to 1
                        )
                    )
                    packagesCount shouldBe 2
                    ecosystems should containExactlyInAnyOrder(
                        EcosystemStats("NPM", 1),
                        EcosystemStats("Maven", 1)
                    )
                    vulnerabilitiesCount shouldBe 2
                    vulnerabilitiesCountByRating?.shouldContainExactly(
                        mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 1,
                            VulnerabilityRating.MEDIUM to 0,
                            VulnerabilityRating.HIGH to 0,
                            VulnerabilityRating.CRITICAL to 1
                        )
                    )
                    vulnerabilitiesCountTotal shouldBe 2
                    vulnerabilitiesCountTotalByRating?.shouldContainExactly(
                        mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 1,
                            VulnerabilityRating.MEDIUM to 0,
                            VulnerabilityRating.HIGH to 0,
                            VulnerabilityRating.CRITICAL to 1
                        )
                    )
                    ruleViolationsCount shouldBe 2
                    ruleViolationsCountBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 1,
                            ApiSeverity.WARNING to 0,
                            ApiSeverity.ERROR to 1
                        )
                    )
                    ruleViolationsCountTotal shouldBe 2
                    ruleViolationsCountTotalBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 1,
                            ApiSeverity.WARNING to 0,
                            ApiSeverity.ERROR to 1
                        )
                    )
                }
            }
        }

        "return nulls when the user can read only an empty product" {
            integrationTestApplication {
                val product = createProduct()
                authorizationService.assignRole(
                    TEST_USER.username.value,
                    ProductRole.READER,
                    product.hierarchyId()
                )

                val response = testUserClient.get("/api/v1/products/${product.id}/statistics/runs")

                response shouldHaveStatus HttpStatusCode.OK
                val statistics = response.body<OrtRunStatistics>()

                with(statistics) {
                    issuesCount should beNull()
                    issuesCountBySeverity should beNull()
                    issuesCountTotal should beNull()
                    issuesCountTotalBySeverity should beNull()
                    packagesCount should beNull()
                    ecosystems should beNull()
                    vulnerabilitiesCount should beNull()
                    vulnerabilitiesCountByRating should beNull()
                    vulnerabilitiesCountTotal should beNull()
                    vulnerabilitiesCountTotalByRating should beNull()
                    ruleViolationsCount should beNull()
                    ruleViolationsCountBySeverity should beNull()
                    ruleViolationsCountTotal should beNull()
                    ruleViolationsCountTotalBySeverity should beNull()
                }
            }
        }

        "require ProductPermission.READ" {
            val createdProduct = createProduct()
            requestShouldRequireRole(ProductRole.READER, createdProduct.hierarchyId()) {
                get("/api/v1/products/${createdProduct.id}/statistics/runs")
            }
        }
    }

    "GET /products/{productId}/users" should {
        "return list of users that have rights for product" {
            integrationTestApplication {
                val product = createProduct()
                val productId = product.id
                val productHierarchyId = CompoundHierarchyId.forProduct(
                    OrganizationId(product.organizationId),
                    ProductId(productId)
                )

                authorizationService.assignRole(TEST_USER.username.value, ProductRole.READER, productHierarchyId)
                authorizationService.assignRole(SUPERUSER.username.value, ProductRole.ADMIN, productHierarchyId)

                val response = superuserClient.get("/api/v1/products/$productId/users")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse(
                    listOf(
                        ApiUserWithProductRole(
                            ApiUser(SUPERUSER.username.value, SUPERUSER.firstName, SUPERUSER.lastName, SUPERUSER.email),
                            ApiProductRole.ADMIN
                        ),
                        ApiUserWithProductRole(
                            ApiUser(TEST_USER.username.value, TEST_USER.firstName, TEST_USER.lastName, TEST_USER.email),
                            ApiProductRole.READER
                        )
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 2,
                        sortProperties = listOf(SortProperty("username", SortDirection.ASCENDING))
                    )
                )
            }
        }

        "return empty list if no user has rights for product" {
            integrationTestApplication {
                val productId = createProduct().id
                val response = superuserClient.get("/api/v1/products/$productId/users")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse<ApiUserWithProductRole>(
                    emptyList(),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 0,
                        sortProperties = listOf(SortProperty("username", SortDirection.ASCENDING))
                    )
                )
            }
        }

        "filter out users with inherited roles" {
            integrationTestApplication {
                val product = createProduct()
                val productId = product.id
                val productHierarchyId = CompoundHierarchyId.forProduct(
                    OrganizationId(product.organizationId),
                    ProductId(productId)
                )

                authorizationService.assignRole(TEST_USER.username.value, ProductRole.READER, productHierarchyId)
                authorizationService.assignRole(
                    SUPERUSER.username.value,
                    ProductRole.ADMIN,
                    CompoundHierarchyId.forOrganization(
                        OrganizationId(product.organizationId)
                    )
                )

                val response = superuserClient.get("/api/v1/products/$productId/users")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody PagedResponse(
                    listOf(
                        ApiUserWithProductRole(
                            ApiUser(TEST_USER.username.value, TEST_USER.firstName, TEST_USER.lastName, TEST_USER.email),
                            ApiProductRole.READER
                        )
                    ),
                    PagingData(
                        limit = DEFAULT_LIMIT,
                        offset = 0,
                        totalCount = 1,
                        sortProperties = listOf(SortProperty("username", SortDirection.ASCENDING))
                    )
                )
            }
        }

        "respond with 'Bad Request' if there is more than one sort field" {
            integrationTestApplication {
                val productId = createProduct().id

                val response = superuserClient.get("/api/v1/products/$productId/users?sort=username,firstName")

                response shouldHaveStatus HttpStatusCode.BadRequest

                val body = response.body<ErrorResponse>()
                body.message shouldBe "Invalid query parameters."
                body.cause shouldBe "Exactly one sort field must be defined."
            }
        }

        "respond with 'Bad Request' if there is no sort field" {
            integrationTestApplication {
                val productId = createProduct().id

                val response = superuserClient.get("/api/v1/products/$productId/users?sort=")

                response shouldHaveStatus HttpStatusCode.BadRequest

                val body = response.body<ErrorResponse>()
                body.message shouldBe "Invalid query parameters."
                body.cause shouldBe "Empty sort field."
            }
        }

        "require ProductPermission.READ" {
            val createProduct = createProduct()

            requestShouldRequireRole(ProductRole.READER, createProduct.hierarchyId()) {
                get("/api/v1/products/${createProduct.id}/users")
            }
        }
    }

    "POST /products/{productId}/runs" should {
        "trigger ORT runs for repositories in the product" {
            integrationTestApplication {
                val productId = createProduct().id
                val repositoryName1 = "repo1"
                val repositoryName2 = "repo2"
                val description = "description"
                val repository1Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo1.git",
                    productId = productId,
                    name = repositoryName1,
                    description = description
                ).id
                val repository2Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo2.git",
                    productId = productId,
                    name = repositoryName2,
                    description = description
                ).id

                val createOrtRunAll = PostRepositoryRun(
                    revision = "main",
                    path = "",
                    jobConfigs = JobConfigurations(),
                    jobConfigContext = null,
                    labels = emptyMap(),
                    environmentConfigPath = null,
                    repositoryIds = emptyList()
                )

                val responseAll = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createOrtRunAll)
                }

                responseAll shouldHaveStatus HttpStatusCode.Created

                val createdRunsAll = responseAll.body<List<OrtRun>>()
                createdRunsAll shouldHaveSize 2

                val repositoryIdsAll = createdRunsAll.map { run ->
                    dbExtension.fixtures.ortRunRepository.get(run.id)?.repositoryId
                }
                repositoryIdsAll should containExactlyInAnyOrder(repository1Id, repository2Id)

                val createOrtRunSpecific = PostRepositoryRun(
                    revision = "main",
                    path = "",
                    jobConfigs = JobConfigurations(),
                    jobConfigContext = null,
                    labels = emptyMap(),
                    environmentConfigPath = null,
                    repositoryIds = listOf(repository1Id)
                )

                val responseSpecific = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createOrtRunSpecific)
                }

                responseSpecific shouldHaveStatus HttpStatusCode.Created

                val createdRunsSpecific = responseSpecific.body<List<OrtRun>>()
                createdRunsSpecific shouldHaveSize 1

                val repositoryIdsSpecific = createdRunsSpecific.map { run ->
                    dbExtension.fixtures.ortRunRepository.get(run.id)?.repositoryId
                }
                repositoryIdsSpecific should containExactlyInAnyOrder(repository1Id)
            }
        }

        "store the resolved config context for all created runs" {
            integrationTestApplication {
                val productId = createProduct().id
                val repositoryIds = listOf("repo1", "repo2").map { name ->
                    productService.createRepository(
                        type = RepositoryType.GIT,
                        url = "https://example.com/$name.git",
                        productId = productId,
                        name = name,
                        description = null
                    ).id
                }
                val jobConfigContext = "testContext"

                val createOrtRun = PostRepositoryRun(
                    revision = "main",
                    jobConfigs = JobConfigurations(),
                    jobConfigContext = jobConfigContext
                )

                val response = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createOrtRun)
                }

                response shouldHaveStatus HttpStatusCode.Created

                val runs = response.body<List<OrtRun>>().map { run ->
                    dbExtension.fixtures.ortRunRepository.get(run.id).shouldNotBeNull()
                }

                runs.map { it.repositoryId } should containExactlyInAnyOrder(repositoryIds)
                runs.forAll {
                    it.jobConfigContext shouldBe jobConfigContext
                    it.resolvedJobConfigContext shouldBe ConfigFileProviderFactoryForTesting.RESOLVED_PREFIX +
                            jobConfigContext
                }
            }
        }

        "respond with BadRequest if the config context cannot be resolved" {
            integrationTestApplication {
                val productId = createProduct().id
                val repositoryId = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo.git",
                    productId = productId,
                    name = "repo",
                    description = null
                ).id

                val createOrtRun = PostRepositoryRun(
                    revision = "main",
                    jobConfigs = JobConfigurations(),
                    jobConfigContext = ConfigFileProviderFactoryForTesting.ERROR_VALUE
                )

                val response = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createOrtRun)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest
                response.body<ErrorResponse>().message shouldBe "Could not resolve the config context."

                dbExtension.fixtures.ortRunRepository.listForRepository(repositoryId).data should beEmpty()
            }
        }

        "respond with 'BadRequest' if not installed plugins are used" {
            integrationTestApplication {
                val productId = createProduct().id

                val advisorPluginId = "notInstalledAdvisor"
                val packageConfigurationProviderPluginId = "notInstalledPackageConfigurationProvider"
                val packageCurationProviderPluginId = "notInstalledPackageCurationProvider"
                val packageManagerPluginId = "notInstalledPackageManager"
                val reporterPluginId = "notInstalledReporter"
                val scannerPluginId = "notInstalledScanner"

                // Create a run with not installed plugins.
                val createRun = PostRepositoryRun(
                    revision = "main",
                    jobConfigs = JobConfigurations(
                        analyzer = AnalyzerJobConfiguration(
                            enabledPackageManagers = listOf(packageManagerPluginId),
                            packageCurationProviders = listOf(
                                ProviderPluginConfiguration(type = packageCurationProviderPluginId)
                            )
                        ),
                        advisor = AdvisorJobConfiguration(advisors = listOf(advisorPluginId)),
                        scanner = ScannerJobConfiguration(scanners = listOf(scannerPluginId)),
                        evaluator = EvaluatorJobConfiguration(
                            packageConfigurationProviders = listOf(
                                ProviderPluginConfiguration(type = packageConfigurationProviderPluginId)
                            )
                        ),
                        reporter = ReporterJobConfiguration(
                            formats = listOf(reporterPluginId)
                        )
                    )
                )

                val response = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createRun)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest
                val errorMessage = response.bodyAsText()
                errorMessage shouldContain "not installed"
                errorMessage shouldContain advisorPluginId
                errorMessage shouldContain packageConfigurationProviderPluginId
                errorMessage shouldContain packageCurationProviderPluginId
                errorMessage shouldContain packageManagerPluginId
                errorMessage shouldContain reporterPluginId
                errorMessage shouldContain scannerPluginId
            }
        }

        "respond with 'BadRequest' if disabled plugins are used" {
            integrationTestApplication {
                val productId = createProduct().id

                val installedPlugins = pluginService.getPlugins()
                val advisorPluginId = installedPlugins.first { it.type == PluginType.ADVISOR }.id
                val packageConfigurationProviderPluginId =
                    installedPlugins.first { it.type == PluginType.PACKAGE_CONFIGURATION_PROVIDER }.id
                val packageCurationProviderPluginId =
                    installedPlugins.first { it.type == PluginType.PACKAGE_CURATION_PROVIDER }.id
                val packageManagerPluginId = installedPlugins.first { it.type == PluginType.PACKAGE_MANAGER }.id
                val reporterPluginId = installedPlugins.first { it.type == PluginType.REPORTER }.id
                val scannerPluginId = installedPlugins.first { it.type == PluginType.SCANNER }.id

                // Disable one plugin of each type.
                suspend fun disablePlugin(pluginType: PluginType, pluginId: String) =
                    superuserClient.post("/api/v1/admin/plugins/$pluginType/$pluginId/disable")

                disablePlugin(PluginType.ADVISOR, advisorPluginId)
                disablePlugin(PluginType.PACKAGE_CONFIGURATION_PROVIDER, packageConfigurationProviderPluginId)
                disablePlugin(PluginType.PACKAGE_CURATION_PROVIDER, packageCurationProviderPluginId)
                disablePlugin(PluginType.PACKAGE_MANAGER, packageManagerPluginId)
                disablePlugin(PluginType.REPORTER, reporterPluginId)
                disablePlugin(PluginType.SCANNER, scannerPluginId)

                // Create a run with disabled plugins.
                val createRun = PostRepositoryRun(
                    revision = "main",
                    jobConfigs = JobConfigurations(
                        analyzer = AnalyzerJobConfiguration(
                            enabledPackageManagers = listOf(packageManagerPluginId),
                            packageCurationProviders = listOf(
                                ProviderPluginConfiguration(type = packageCurationProviderPluginId)
                            )
                        ),
                        advisor = AdvisorJobConfiguration(advisors = listOf(advisorPluginId)),
                        scanner = ScannerJobConfiguration(scanners = listOf(scannerPluginId)),
                        evaluator = EvaluatorJobConfiguration(
                            packageConfigurationProviders = listOf(
                                ProviderPluginConfiguration(type = packageConfigurationProviderPluginId)
                            )
                        ),
                        reporter = ReporterJobConfiguration(
                            formats = listOf(reporterPluginId)
                        )
                    )
                )

                val response = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createRun)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest
                val errorMessage = response.bodyAsText()
                errorMessage shouldContain "disabled"
                errorMessage shouldContain advisorPluginId
                errorMessage shouldContain packageConfigurationProviderPluginId
                errorMessage shouldContain packageCurationProviderPluginId
                errorMessage shouldContain packageManagerPluginId
                errorMessage shouldContain reporterPluginId
                errorMessage shouldContain scannerPluginId
            }
        }

        "respond with 'BadRequest' if final plugin template options are overwritten" {
            integrationTestApplication {
                val productId = createProduct().id

                val installedPlugins = pluginService.getPlugins()

                val pluginType = PluginType.ADVISOR
                val plugin = installedPlugins.first { it.type == pluginType && it.id == "VulnerableCode" }
                val pluginId = plugin.id
                val pluginOption = plugin.options.first { it.name == "serverUrl" }

                // Create a plugin template with a final option.
                superuserClient.post("/api/v1/admin/plugins/$pluginType/$pluginId/templates/test") {
                    setBody(
                        listOf(
                            PluginOptionTemplate(
                                option = pluginOption.name,
                                type = pluginOption.type,
                                value = "https://example.org",
                                isFinal = true
                            )
                        )
                    )
                }

                // Make the plugin template globally active.
                superuserClient.post("/api/v1/admin/plugins/$pluginType/$pluginId/templates/test/enableGlobal")

                // Create a run trying to overwrite the final option.
                val createRun = PostRepositoryRun(
                    "main",
                    null,
                    JobConfigurations(
                        advisor = AdvisorJobConfiguration(
                            advisors = listOf(pluginId),
                            config = mapOf(
                                pluginId to PluginConfig(
                                    options = mapOf(pluginOption.name to "https://new.example.org"),
                                    secrets = emptyMap()
                                )
                            )
                        )
                    )
                )

                val response = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createRun)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest
                response.bodyAsText() shouldContain "is set to a fixed value by the server administrators"
            }
        }

        "respond with 'BadRequest' if plugin configs differ only in the case of the plugin ID" {
            integrationTestApplication {
                val productId = createProduct().id

                val installedPlugins = pluginService.getPlugins()

                val pluginType = PluginType.ADVISOR
                val plugin = installedPlugins.first { it.type == pluginType && it.id == "VulnerableCode" }
                val pluginId = plugin.id
                val pluginOption = plugin.options.first { it.name == "serverUrl" }

                // Create a plugin template with a final option.
                superuserClient.post("/api/v1/admin/plugins/$pluginType/$pluginId/templates/test") {
                    setBody(
                        listOf(
                            PluginOptionTemplate(
                                option = pluginOption.name,
                                type = pluginOption.type,
                                value = "https://example.org",
                                isFinal = true
                            )
                        )
                    )
                }

                // Make the plugin template globally active.
                superuserClient.post("/api/v1/admin/plugins/$pluginType/$pluginId/templates/test/enableGlobal")

                // Create a run trying to overwrite the final option with a differently spelled config key.
                val createRun = PostRepositoryRun(
                    "main",
                    null,
                    JobConfigurations(
                        advisor = AdvisorJobConfiguration(
                            advisors = listOf(pluginId),
                            config = mapOf(
                                pluginId to PluginConfig(
                                    options = mapOf(pluginOption.name to "https://example.org"),
                                    secrets = emptyMap()
                                ),
                                pluginId.lowercase() to PluginConfig(
                                    options = mapOf(pluginOption.name to "https://new.example.org"),
                                    secrets = emptyMap()
                                )
                            )
                        )
                    )
                )

                val response = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createRun)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest
                response.bodyAsText() shouldContain "multiple times with different spellings"
            }
        }

        val keepAliveJobConfigs = JobConfigurations().let {
            listOf(
                it.copy(analyzer = AnalyzerJobConfiguration(keepAliveWorker = true)),
                it.copy(advisor = AdvisorJobConfiguration(keepAliveWorker = true)),
                it.copy(evaluator = EvaluatorJobConfiguration(keepAliveWorker = true)),
                it.copy(notifier = NotifierJobConfiguration(keepAliveWorker = true)),
                it.copy(reporter = ReporterJobConfiguration(keepAliveWorker = true)),
                it.copy(scanner = ScannerJobConfiguration(keepAliveWorker = true))
            )
        }

        "respond with 'Forbidden' if 'keepAliveWorker' is set by a non super-user" {
            integrationTestApplication {
                val product = createProduct()
                val productId = product.id
                val productHierarchyId = CompoundHierarchyId.forProduct(
                    OrganizationId(product.organizationId),
                    ProductId(productId)
                )

                authorizationService.assignRole(TEST_USER.username.value, ProductRole.WRITER, productHierarchyId)

                keepAliveJobConfigs.forAll {
                    val response = testUserClient.post("/api/v1/products/$productId/runs") {
                        setBody(PostRepositoryRun(revision = "main", jobConfigs = it))
                    }

                    response shouldHaveStatus HttpStatusCode.Forbidden
                    response.body<ErrorResponse>().message shouldContainIgnoringCase "keepAliveWorker"
                }
            }
        }

        "continue if 'keepAliveWorker' is set by a super-user" {
            integrationTestApplication {
                val productId = createProduct().id

                keepAliveJobConfigs.forAll {
                    val response = superuserClient.post("/api/v1/products/$productId/runs") {
                        setBody(PostRepositoryRun(revision = "main", jobConfigs = it))
                    }

                    response shouldHaveStatus HttpStatusCode.Created
                }
            }
        }

        "create ORT runs when 'repositoryFailedIds' is set and the last runs of all repositories failed" {
            integrationTestApplication {
                val productId = createProduct().id
                val repositoryName1 = "repo1"
                val repositoryName2 = "repo2"
                val repositoryName3 = "repo3"
                val description = "description"
                val repository1Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo1.git",
                    productId = productId,
                    name = repositoryName1,
                    description = description
                ).id
                val repository2Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo2.git",
                    productId = productId,
                    name = repositoryName2,
                    description = description
                ).id
                val repository3Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo3.git",
                    productId = productId,
                    name = repositoryName3,
                    description = description
                ).id

                dbExtension.fixtures.createOrtRun(repository1Id)
                val ortRunRepo1Failed = dbExtension.fixtures.createOrtRun(repository1Id)
                dbExtension.fixtures.createOrtRun(repository2Id)
                dbExtension.fixtures.createOrtRun(repository3Id)
                val ortRunRepo3Failed = dbExtension.fixtures.createOrtRun(repository3Id)

                dbExtension.fixtures.ortRunRepository.update(
                    id = ortRunRepo1Failed.id,
                    status = OrtRunStatus.FAILED.asPresent2()
                )

                dbExtension.fixtures.ortRunRepository.update(
                    id = ortRunRepo3Failed.id,
                    status = OrtRunStatus.FAILED.asPresent2()
                )

                val createOrtRunFailed = PostRepositoryRun(
                    revision = "main",
                    path = "",
                    jobConfigs = JobConfigurations(),
                    jobConfigContext = null,
                    labels = emptyMap(),
                    environmentConfigPath = null,
                    repositoryFailedIds = listOf(repository1Id, repository3Id)
                )

                val responseSpecific = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createOrtRunFailed)
                }

                responseSpecific shouldHaveStatus HttpStatusCode.Created

                val createdRunsSpecific = responseSpecific.body<List<OrtRun>>()
                createdRunsSpecific shouldHaveSize 2

                val repositoryIdsSpecific = createdRunsSpecific.map { it.repositoryId }

                repositoryIdsSpecific should containExactlyInAnyOrder(repository1Id, repository3Id)
            }
        }

        "respond with 'BadRequest' if repository IDs do not belong to the product" {
            integrationTestApplication {
                val productId = createProduct().id
                val otherProductId = createProduct(name = "other-product").id
                val repositoryId = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo1.git",
                    productId = productId,
                    name = "repo1",
                    description = "description"
                ).id
                val otherRepositoryId = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo2.git",
                    productId = otherProductId,
                    name = "repo2",
                    description = "description"
                ).id

                val createOrtRun = PostRepositoryRun(
                    revision = "main",
                    path = "",
                    jobConfigs = JobConfigurations(),
                    jobConfigContext = null,
                    labels = emptyMap(),
                    environmentConfigPath = null,
                    repositoryIds = listOf(repositoryId, otherRepositoryId)
                )

                val response = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createOrtRun)
                }

                response shouldHaveStatus HttpStatusCode.BadRequest

                val body = response.body<ErrorResponse>()

                body.message shouldBe "The repositories do not belong to product $productId."
                body.cause shouldBe "Invalid repository IDs: $otherRepositoryId"
            }
        }

        "return 'Conflict' when 'repositoryFailedIds' is used and the latest run for a repository did not fail" {
            integrationTestApplication {
                val productId = createProduct().id
                val repositoryName1 = "repo1"
                val repositoryName2 = "repo2"
                val repositoryName3 = "repo3"
                val description = "description"
                val repository1Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo1.git",
                    productId = productId,
                    name = repositoryName1,
                    description = description
                ).id
                val repository2Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo2.git",
                    productId = productId,
                    name = repositoryName2,
                    description = description
                ).id
                val repository3Id = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example.com/repo3.git",
                    productId = productId,
                    name = repositoryName3,
                    description = description
                ).id

                dbExtension.fixtures.createOrtRun(repository1Id)
                val ortRunRepo1Failed = dbExtension.fixtures.createOrtRun(repository1Id)
                dbExtension.fixtures.createOrtRun(repository2Id)
                dbExtension.fixtures.createOrtRun(repository3Id)
                val ortRunRepo3Failed = dbExtension.fixtures.createOrtRun(repository3Id)
                val ortRunRepo3Active = dbExtension.fixtures.createOrtRun(repository3Id)

                dbExtension.fixtures.ortRunRepository.update(
                    id = ortRunRepo1Failed.id,
                    status = OrtRunStatus.FAILED.asPresent2()
                )

                dbExtension.fixtures.ortRunRepository.update(
                    id = ortRunRepo3Failed.id,
                    status = OrtRunStatus.FAILED.asPresent2()
                )

                dbExtension.fixtures.ortRunRepository.update(
                    id = ortRunRepo3Active.id,
                    status = OrtRunStatus.ACTIVE.asPresent2()
                )

                val createOrtRunFailed = PostRepositoryRun(
                    revision = "main",
                    path = "",
                    jobConfigs = JobConfigurations(),
                    jobConfigContext = null,
                    labels = emptyMap(),
                    environmentConfigPath = null,
                    repositoryFailedIds = listOf(repository1Id, repository3Id)
                )

                val response = superuserClient.post("/api/v1/products/$productId/runs") {
                    setBody(createOrtRunFailed)
                }

                response shouldHaveStatus HttpStatusCode.Conflict

                val body = response.body<ErrorResponse>()

                body.message shouldBe "The repositories do not have a latest ORT run " +
                        "with status FAILED for product $productId."
                body.cause shouldBe "Invalid repository IDs: $repository3Id"
            }
        }

        "require ProductPermission.TRIGGER_ORT_RUN" {
            val createdProduct = createProduct()
            requestShouldRequireRole(
                ProductRole.WRITER,
                createdProduct.hierarchyId(),
                HttpStatusCode.Created
            ) {
                val createOrtRun = PostRepositoryRun(
                    revision = "main",
                    path = "",
                    jobConfigs = JobConfigurations(),
                    jobConfigContext = null,
                    labels = emptyMap(),
                    environmentConfigPath = null,
                    repositoryIds = emptyList()
                )
                post("/api/v1/products/${createdProduct.id}/runs") {
                    setBody(createOrtRun)
                }
            }
        }
    }
})

private fun generateAdvisorResult(vulnerabilities: List<Vulnerability>) = AdvisorResult(
    advisorName = "advisor",
    startTime = Clock.System.now(),
    endTime = Clock.System.now(),
    issues = emptyList(),
    vulnerabilities = vulnerabilities,
    healthMetrics = emptyList(),
    healthSummary = null
)

private fun generatePackage(identifier: Identifier) = Package(
    identifier = identifier,
    purl = "pkg:${identifier.type}/${identifier.namespace}/${identifier.name}@${identifier.version}",
    cpe = null,
    authors = emptySet(),
    declaredLicenses = emptySet(),
    processedDeclaredLicense = ProcessedDeclaredLicense(
        spdxExpression = null,
        mappedLicenses = emptyMap(),
        unmappedLicenses = emptySet()
    ),
    description = "An example package",
    homepageUrl = "https://example.com",
    binaryArtifact = RemoteArtifact(
        "https://example.com/example-1.0.jar",
        "0123456789abcdef0123456789abcdef01234567",
        "SHA-1"
    ),
    sourceArtifact = RemoteArtifact(
        "https://example.com/example-1.0-sources.jar",
        "0123456789abcdef0123456789abcdef01234567",
        "SHA-1"
    ),
    vcs = VcsInfo(
        RepositoryType("GIT"),
        "https://example.com/git",
        "revision",
        "path"
    ),
    vcsProcessed = VcsInfo(
        RepositoryType("GIT"),
        "https://example.com/git",
        "revision",
        "path"
    ),
    isMetadataOnly = false,
    isModified = false
)
