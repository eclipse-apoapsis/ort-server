/*
 * Copyright (C) 2025 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.components.search.backend

import org.eclipse.apoapsis.ortserver.components.authorization.rights.RepositoryPermission
import org.eclipse.apoapsis.ortserver.components.authorization.service.AuthorizationService
import org.eclipse.apoapsis.ortserver.components.search.apimodel.RunWithPackage
import org.eclipse.apoapsis.ortserver.components.search.apimodel.RunWithVulnerability
import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.buildPurlByRunIdentifier
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorjob.AdvisorJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.AdvisorResultsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.AdvisorResultsVulnerabilitiesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.AdvisorRunsIdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.AdvisorRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.VulnerabilitiesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerjob.AnalyzerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.AnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunDao
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.product.ProductsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repository.RepositoriesTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.dao.utils.apply
import org.eclipse.apoapsis.ortserver.dao.utils.applyIRegex
import org.eclipse.apoapsis.ortserver.dao.utils.extractIds
import org.eclipse.apoapsis.ortserver.model.CompoundHierarchyId
import org.eclipse.apoapsis.ortserver.model.HierarchyId
import org.eclipse.apoapsis.ortserver.model.HierarchyLevel
import org.eclipse.apoapsis.ortserver.model.OrganizationId
import org.eclipse.apoapsis.ortserver.model.ProductId
import org.eclipse.apoapsis.ortserver.model.RepositoryId
import org.eclipse.apoapsis.ortserver.model.util.HierarchyFilter
import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier

import org.jetbrains.exposed.v1.core.ExpressionWithColumnType
import org.jetbrains.exposed.v1.core.Join
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.innerJoin
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.stringLiteral
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select

class SearchService(
    private val db: Database,
    private val authorizationService: AuthorizationService
) {
    /**
     * Search for Analyzer runs containing the given package identifier or PURL, with optional scoping.
     *
     * @param identifier The package identifier regex to search for (ORT format: type:namespace:name:version).
     * @param purl The package URL regex to search for. When provided, searches against effective (post-curation) PURLs.
     * @param userId The user ID performing the search.
     * @param scope Optional scope to limit the search. Can be an [OrganizationId], [ProductId], or [RepositoryId].
     *              If null, performs a global search (requires superuser permission).
     * @param userSub The ID in Keycloak of the user performing the search.
     */
    suspend fun findOrtRunsByPackage(
        identifier: String?,
        purl: String?,
        userId: String,
        scope: HierarchyId? = null,
        userSub: String? = null
    ): List<RunWithPackage> {
        require((identifier == null) != (purl == null)) {
            "Exactly one of 'identifier' or 'purl' must be provided."
        }

        val hierarchyFilter = authorizationService.filterHierarchyIds(
            userId = userId,
            repositoryPermissions = setOf(RepositoryPermission.READ),
            containedIn = scope,
            userSub = userSub
        )

        return db.transaction {
            val query = OrtRunsTable
                .innerJoin(AnalyzerJobsTable, { OrtRunsTable.id }, { ortRunId })
                .innerJoin(AnalyzerRunsTable, { AnalyzerJobsTable.id }, { analyzerJobId })
                .innerJoin(PackagesAnalyzerRunsTable, { AnalyzerRunsTable.id }, { analyzerRunId })
                .innerJoin(PackagesTable, { PackagesAnalyzerRunsTable.packageId }, { PackagesTable.id })
                .innerJoin(IdentifiersTable, { PackagesTable.identifierId }, { IdentifiersTable.id })
                .innerJoin(RepositoriesTable, { OrtRunsTable.repositoryId }, { RepositoriesTable.id })
                .innerJoin(ProductsTable, { RepositoriesTable.productId }, { ProductsTable.id })

            when {
                identifier != null -> findByIdentifier(identifier, query, hierarchyFilter)
                else -> findByPurl(checkNotNull(purl), query, hierarchyFilter)
            }
        }
    }

    /**
     * Search for ORT runs containing the given vulnerability external ID, with optional scoping.
     *
     * @param externalId The vulnerability external ID regex to search for (e.g., CVE-2021-44228).
     * @param returnPurl When true, return the effective PURL; when false, return the package identifier.
     * @param userId The user ID performing the search.
     * @param scope Optional scope to limit the search. Can be an [OrganizationId], [ProductId], or [RepositoryId].
     *              If null, performs a global search (requires superuser permission).
     * @param userSub The ID in Keycloak of the user performing the search.
     */
    suspend fun findOrtRunsByVulnerability(
        externalId: String,
        userId: String,
        scope: HierarchyId? = null,
        returnPurl: Boolean = false,
        userSub: String? = null
    ): List<RunWithVulnerability> {
        val hierarchyFilter = authorizationService.filterHierarchyIds(
            userId = userId,
            repositoryPermissions = setOf(RepositoryPermission.READ),
            containedIn = scope,
            userSub = userSub
        )

        return db.transaction {
            val query = createVulnerabilityBaseQuery()

            if (returnPurl) {
                findVulnerabilitiesWithPurl(externalId, query, hierarchyFilter)
            } else {
                findVulnerabilitiesWithIdentifier(externalId, query, hierarchyFilter)
            }
        }
    }
}

/** Find runs by ORT package identifier without curation resolution (for performance reasons). */
private fun findByIdentifier(
    identifier: String,
    query: Join,
    hierarchyFilter: HierarchyFilter
): List<RunWithPackage> {
    val identifierCondition = IdentifiersTable.coordinates.applyIRegex(identifier)

    val whereClause = hierarchyFilter.apply(identifierCondition) { level, ids ->
        generateHierarchyCondition(level, ids, hierarchyFilter)
    }

    return query.select(OrtRunsTable.columns + IdentifiersTable.columns).where(whereClause).map { row ->
        val ortRun = OrtRunDao.wrapRow(row).mapToModel()
        val packageId = Identifier(
            type = row[IdentifiersTable.type],
            namespace = row[IdentifiersTable.namespace],
            name = row[IdentifiersTable.name],
            version = row[IdentifiersTable.version]
        )

        RunWithPackage(
            organizationId = ortRun.organizationId,
            productId = ortRun.productId,
            repositoryId = ortRun.repositoryId,
            ortRunId = ortRun.id,
            ortRunIndex = ortRun.index,
            revision = ortRun.revision,
            createdAt = ortRun.createdAt,
            packageId = packageId,
            purl = null
        )
    }
}

/** Find runs by PURL using curated PURL resolution. Return the identifier of the matching package as well. */
private fun findByPurl(
    purl: String,
    query: Join,
    hierarchyFilter: HierarchyFilter
): List<RunWithPackage> {
    val hierarchyCondition = hierarchyFilter.apply { level, ids ->
        generateHierarchyCondition(level, ids, hierarchyFilter)
    }
    val (queryWithPurls, effectivePurl) = query.joinPurls(hierarchyCondition)

    return queryWithPurls
        .select(OrtRunsTable.columns + IdentifiersTable.columns + effectivePurl)
        .where(hierarchyCondition and effectivePurl.applyIRegex(purl))
        .map { row ->
            val ortRun = OrtRunDao.wrapRow(row).mapToModel()
            val packageId = Identifier(
                type = row[IdentifiersTable.type],
                namespace = row[IdentifiersTable.namespace],
                name = row[IdentifiersTable.name],
                version = row[IdentifiersTable.version]
            )

            RunWithPackage(
                organizationId = ortRun.organizationId,
                productId = ortRun.productId,
                repositoryId = ortRun.repositoryId,
                ortRunId = ortRun.id,
                ortRunIndex = ortRun.index,
                revision = ortRun.revision,
                createdAt = ortRun.createdAt,
                packageId = packageId,
                purl = row[effectivePurl]
            )
        }
}

private fun createVulnerabilityBaseQuery() = OrtRunsTable
    .innerJoin(AdvisorJobsTable, { OrtRunsTable.id }, { ortRunId })
    .innerJoin(AdvisorRunsTable, { AdvisorJobsTable.id }, { advisorJobId })
    .innerJoin(AdvisorRunsIdentifiersTable, { AdvisorRunsTable.id }, { advisorRunId })
    .innerJoin(IdentifiersTable, { AdvisorRunsIdentifiersTable.identifierId }, { IdentifiersTable.id })
    .innerJoin(AdvisorResultsTable, { AdvisorRunsIdentifiersTable.id }, { advisorRunIdentifierId })
    .innerJoin(AdvisorResultsVulnerabilitiesTable, { AdvisorResultsTable.id }, { advisorResultId })
    .innerJoin(
        VulnerabilitiesTable,
        { AdvisorResultsVulnerabilitiesTable.vulnerabilityId },
        { VulnerabilitiesTable.id }
    )
    .innerJoin(RepositoriesTable, { OrtRunsTable.repositoryId }, { RepositoriesTable.id })
    .innerJoin(ProductsTable, { RepositoriesTable.productId }, { ProductsTable.id })

/** Search for vulnerabilities and return package identifiers. */
private fun findVulnerabilitiesWithIdentifier(
    externalId: String,
    query: Join,
    hierarchyFilter: HierarchyFilter
): List<RunWithVulnerability> {
    val vulnerabilityCondition = VulnerabilitiesTable.externalId.applyIRegex(externalId)

    val whereClause = hierarchyFilter.apply(vulnerabilityCondition) { level, ids ->
        generateHierarchyCondition(level, ids, hierarchyFilter)
    }

    return query.select(
        OrtRunsTable.columns + IdentifiersTable.columns + VulnerabilitiesTable.externalId
    ).where(whereClause).map { row ->
        val ortRun = OrtRunDao.wrapRow(row).mapToModel()
        val packageId = Identifier(
            type = row[IdentifiersTable.type],
            namespace = row[IdentifiersTable.namespace],
            name = row[IdentifiersTable.name],
            version = row[IdentifiersTable.version]
        )
        RunWithVulnerability(
            organizationId = ortRun.organizationId,
            productId = ortRun.productId,
            repositoryId = ortRun.repositoryId,
            ortRunId = ortRun.id,
            ortRunIndex = ortRun.index,
            revision = ortRun.revision,
            createdAt = ortRun.createdAt,
            externalId = row[VulnerabilitiesTable.externalId],
            packageId = packageId,
            purl = null
        )
    }
}

/**
 * Search for vulnerabilities and return effective PURLs with curation resolution. Vulnerabilities of identifiers
 * without a PURL, like those of projects, or with an empty PURL are not returned.
 */
private fun findVulnerabilitiesWithPurl(
    externalId: String,
    query: Join,
    hierarchyFilter: HierarchyFilter
): List<RunWithVulnerability> {
    val externalIdCondition = VulnerabilitiesTable.externalId.applyIRegex(externalId)
    val vulnerabilityCondition = hierarchyFilter.apply(externalIdCondition) { level, ids ->
        generateHierarchyCondition(level, ids, hierarchyFilter)
    }
    val (queryWithPurls, effectivePurl) = query.joinPurls(vulnerabilityCondition)

    return queryWithPurls
        .select(OrtRunsTable.columns + VulnerabilitiesTable.externalId + effectivePurl)
        .where(vulnerabilityCondition and (effectivePurl neq stringLiteral("")))
        .map { row ->
            val ortRun = OrtRunDao.wrapRow(row).mapToModel()
            RunWithVulnerability(
                organizationId = ortRun.organizationId,
                productId = ortRun.productId,
                repositoryId = ortRun.repositoryId,
                ortRunId = ortRun.id,
                ortRunIndex = ortRun.index,
                revision = ortRun.revision,
                createdAt = ortRun.createdAt,
                externalId = row[VulnerabilitiesTable.externalId],
                packageId = null,
                purl = row[effectivePurl]
            )
        }
}

/**
 * Join this query with the effective PURLs of the packages of the ORT runs it contains, using the shared PURL query
 * builder. Only the (ORT run, identifier) pairs of rows matching the given [condition] are considered, so that the
 * PURLs are not determined for ORT runs outside the scope of the search. Return the joined query together with the
 * expression for the PURL.
 */
private fun Join.joinPurls(condition: Op<Boolean>): Pair<Join, ExpressionWithColumnType<String?>> {
    val riOrtRunId = OrtRunsTable.id.alias("ri_ort_run_id")
    val riIdentifierId = IdentifiersTable.id.alias("ri_identifier_id")
    val runIdPairs = select(riOrtRunId, riIdentifierId)
        .where(condition)
        .withDistinct()
        .alias("run_identifier_pairs")

    val purls = buildPurlByRunIdentifier(runIdPairs, runIdPairs[riOrtRunId], runIdPairs[riIdentifierId])
    val join = join(purls.alias, JoinType.INNER) {
        (OrtRunsTable.id eq purls.alias[purls.ortRunId]) and
            (IdentifiersTable.id eq purls.alias[purls.identifierId])
    }

    return join to purls.alias[purls.purl]
}

/** Generate a condition defined by a [HierarchyFilter] for the given [level] and [ids]. */
private fun generateHierarchyCondition(
    level: HierarchyLevel,
    ids: List<CompoundHierarchyId>,
    filter: HierarchyFilter
): Op<Boolean> =
    when (level) {
        HierarchyLevel.REPOSITORY ->
            OrtRunsTable.repositoryId inList (
                ids.extractIds(HierarchyLevel.REPOSITORY) +
                    filter.nonTransitiveIncludes[HierarchyLevel.REPOSITORY].orEmpty()
                        .extractIds(HierarchyLevel.REPOSITORY)
            )

        HierarchyLevel.PRODUCT ->
            RepositoriesTable.productId inList ids.extractIds(HierarchyLevel.PRODUCT)

        HierarchyLevel.ORGANIZATION ->
            ProductsTable.organizationId inList ids.extractIds(HierarchyLevel.ORGANIZATION)

        HierarchyLevel.WILDCARD -> Op.FALSE
    }
