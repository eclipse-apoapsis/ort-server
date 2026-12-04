/*
 * Copyright (C) 2024 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.services.ortrun

import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApi
import org.eclipse.apoapsis.ortserver.api.v1.model.Licenses
import org.eclipse.apoapsis.ortserver.api.v1.model.Package as ApiPackage
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageCuration as ApiPackageCuration
import org.eclipse.apoapsis.ortserver.components.projections.PreparedResult
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionService
import org.eclipse.apoapsis.ortserver.components.projections.requestPrepared
import org.eclipse.apoapsis.ortserver.dao.QueryParametersException
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerjob.AnalyzerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.AnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackageDao
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProcessedDeclaredLicensesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProcessedDeclaredLicensesUnmappedDeclaredLicensesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ShortestDependencyPathsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.UnmappedDeclaredLicensesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PackageCurationDataTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PackageCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.CuratedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedPackageCurationProvidersTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedPackageCurationsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.dao.utils.applyFilter
import org.eclipse.apoapsis.ortserver.dao.utils.applyILike
import org.eclipse.apoapsis.ortserver.model.EcosystemStats
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.PackageFilters
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration
import org.eclipse.apoapsis.ortserver.model.util.ComparisonOperator
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection

import org.jetbrains.exposed.v1.core.Count
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.not
import org.jetbrains.exposed.v1.core.notInList
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.wrapAsExpression
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.select

/** A service to interact with packages. */
class PackageService(
    private val db: Database,
    private val ortRunService: OrtRunService,
    private val projectionService: ProjectionService
) {
    /**
     * Get the packages of the ORT run with the given [ortRunId] from its projection, using the given [parameters] and
     * [filters]. If the projection is not ready yet, its build is requested and the request waits for it, for a
     * shorter time if the caller can handle an asynchronous response, as indicated by [respondAsync]. If the build is
     * still running after that time, [PreparedResult.Preparing] is returned. As long as the analyzer has not stored its
     * run, there are no packages, and an empty result is returned without building the projection.
     */
    suspend fun getForOrtRunId(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: PackageFilters = PackageFilters(),
        respondAsync: Boolean = false
    ): PreparedResult<ListQueryResult<ApiPackage>> {
        if (!db.hasAnalyzerRun(ortRunId)) {
            return PreparedResult.Available(ListQueryResult(emptyList(), parameters, 0))
        }

        return projectionService.requestPrepared(runPackagesProjectionKey(ortRunId), respondAsync) {
            listProjectedForOrtRunId(ortRunId, parameters, filters)
        }
    }

    /**
     * Get the distinct processed and unmapped declared licenses of the packages of the ORT run with the given
     * [ortRunId] from its projection. The projection is requested as in [getForOrtRunId].
     */
    suspend fun getLicensesForOrtRunId(ortRunId: Long, respondAsync: Boolean = false): PreparedResult<Licenses> {
        if (!db.hasAnalyzerRun(ortRunId)) return PreparedResult.Available(Licenses(emptyList(), emptyList()))

        return projectionService.requestPrepared(runPackagesProjectionKey(ortRunId), respondAsync) {
            db.transaction {
                Licenses(
                    processedDeclaredLicenses = queryProjectedProcessedDeclaredLicenses(ortRunId),
                    unmappedDeclaredLicenses = queryProjectedUnmappedDeclaredLicenses(ortRunId)
                )
            }
        }
    }

    @Suppress("LongMethod")
    suspend fun listForOrtRunId(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: PackageFilters = PackageFilters()
    ): ListQueryResult<ApiPackage> {
        ortRunService.getOrtRun(ortRunId) ?: return ListQueryResult(emptyList(), parameters, 0)

        return db.transaction {
            val query = PackagesTable.joinAnalyzerTables()
                .innerJoin(IdentifiersTable)
                .innerJoin(ProcessedDeclaredLicensesTable)
                .select(PackagesTable.id)
                .where { AnalyzerJobsTable.ortRunId eq ortRunId }

            val curationsMap by lazy { CuratedPackagesTable.getForOrtRunId(ortRunId) }

            filters.identifier?.let { filter ->
                require(filter.operator == ComparisonOperator.ILIKE || filter.operator == ComparisonOperator.EQUALS) {
                    "Unsupported operator for identifier filter: ${filter.operator}"
                }

                query.andWhere { IdentifiersTable.coordinates.applyFilter(filter.operator, filter.value) }
            }

            filters.purl?.let { filter ->
                require(filter.operator == ComparisonOperator.ILIKE) {
                    "Unsupported operator for identifier filter: ${filter.operator}"
                }

                query.andWhere { PackagesTable.purl.applyILike(filter.value) }
            }

            filters.declaredLicense?.let { filter ->
                require(filter.operator == ComparisonOperator.IN || filter.operator == ComparisonOperator.NOT_IN) {
                    "Unsupported operator for declared license filter: ${filter.operator}"
                }

                // The SQL query uses the declared license values stored by the analyzer.
                // This is sufficient for packages whose declared license is not changed by curations.
                val packageIdsSubquery = PackagesTable.joinAnalyzerTables()
                    .innerJoin(ProcessedDeclaredLicensesTable)
                    .leftJoin(ProcessedDeclaredLicensesUnmappedDeclaredLicensesTable)
                    .leftJoin(UnmappedDeclaredLicensesTable)
                    .select(PackagesTable.id)
                    .where {
                        (AnalyzerJobsTable.ortRunId eq ortRunId) and
                            (
                                (ProcessedDeclaredLicensesTable.spdxExpression inList filter.value) or
                                    (UnmappedDeclaredLicensesTable.unmappedLicense inList filter.value)
                            )
                    }

                val curatedDeclaredLicenses = getCuratedDeclaredLicenses(ortRunId, curationsMap)
                val packageIdsWithDeclaredLicenseCurations = curatedDeclaredLicenses.map { it.first }
                val curatedPackageIdsMatchingFilter = curatedDeclaredLicenses.filter { (_, curatedDeclared) ->
                    val matches = curatedDeclared.spdxExpression in filter.value ||
                            curatedDeclared.unmappedLicenses.any { it in filter.value }
                    if (filter.operator == ComparisonOperator.IN) matches else !matches
                }.map { it.first }

                // Combine the SQL result for packages without declared license curations with the curated values
                // calculated above. This prevents matching a package by an analyzer value that was changed by a
                // curation.
                query.andWhere {
                    val sqlFilter = if (filter.operator == ComparisonOperator.IN) {
                        PackagesTable.id inSubQuery packageIdsSubquery
                    } else {
                        not(PackagesTable.id inSubQuery packageIdsSubquery)
                    }

                    val unaffected = if (packageIdsWithDeclaredLicenseCurations.isEmpty()) {
                        sqlFilter
                    } else {
                        (PackagesTable.id notInList packageIdsWithDeclaredLicenseCurations) and sqlFilter
                    }

                    if (curatedPackageIdsMatchingFilter.isEmpty()) {
                        unaffected
                    } else {
                        unaffected or (PackagesTable.id inList curatedPackageIdsMatchingFilter)
                    }
                }
            }

            filters.isDirectDependency?.let { filter ->
                 // The subquery keeps the existing query shape unchanged and applies the new filter as an
                 // existence check, rather than joining a one-to-many-per-package table into the main query,
                 // because extending the main join tree would duplicate package rows and make counting,
                 // pagination, and sorting more fragile.
                val directPackageIdsSubquery = ShortestDependencyPathsTable
                    .innerJoin(AnalyzerRunsTable)
                    .innerJoin(AnalyzerJobsTable)
                    .select(ShortestDependencyPathsTable.packageId)
                    .where {
                        (AnalyzerJobsTable.ortRunId eq ortRunId) and
                            (ShortestDependencyPathsTable.path eq emptyList())
                    }

                when (filter) {
                    true -> query.andWhere { PackagesTable.id inSubQuery directPackageIdsSubquery }
                    false -> query.andWhere { not(PackagesTable.id inSubQuery directPackageIdsSubquery) }
                }
            }

            val totalCount = query.count()

            parameters.sortFields.forEach { orderField ->
                val sortOrder = when (orderField.direction) {
                    OrderDirection.ASCENDING -> SortOrder.ASC
                    OrderDirection.DESCENDING -> SortOrder.DESC
                }

                when (orderField.name) {
                    "identifier" -> {
                        query.orderBy(IdentifiersTable.type to sortOrder)
                        query.orderBy(IdentifiersTable.namespace to sortOrder)
                        query.orderBy(IdentifiersTable.name to sortOrder)
                        query.orderBy(IdentifiersTable.version to sortOrder)
                    }

                    "purl" -> query.orderBy(PackagesTable.purl to sortOrder)

                    "processedDeclaredLicense" ->
                        query.orderBy(ProcessedDeclaredLicensesTable.spdxExpression to sortOrder)

                    "publishedAt" -> {
                        val nullsLastSortOrder = when (orderField.direction) {
                            OrderDirection.ASCENDING -> SortOrder.ASC_NULLS_LAST
                            OrderDirection.DESCENDING -> SortOrder.DESC_NULLS_LAST
                        }

                        query.orderBy(createEffectivePublishedAtExpression(ortRunId) to nullsLastSortOrder)
                    }

                    else -> throw QueryParametersException("Unsupported field for sorting: '${orderField.name}'.")
                }
            }

            // Many packages can have the same publication date or none at all, and the database may return those in
            // any order. Sort them by the package ID as well, so that each package appears on exactly one page.
            if (parameters.sortFields.any { it.name == "publishedAt" }) {
                query.orderBy(PackagesTable.id to SortOrder.ASC)
            }

            val limit = parameters.limit ?: ListQueryParameters.DEFAULT_LIMIT
            val offset = parameters.offset ?: 0L
            query.limit(limit).offset(offset)

            val packageIds = query.map { it[PackagesTable.id] }

            if (packageIds.isEmpty()) {
                return@transaction ListQueryResult(emptyList(), parameters, totalCount)
            }

            val packagesById = PackageDao.find { PackagesTable.id inList packageIds }
                .associateBy { it.id }
            val packages = packageIds.map { packagesById.getValue(it) }

            val shortestPathsByPackage = ShortestDependencyPathsTable.getForOrtRunId(ortRunId)

            val finalResult = packages.map { packageDao ->
                val modelPackage = packageDao.mapToModel()
                val shortestDependencyPaths = shortestPathsByPackage[modelPackage.identifier].orEmpty()

                val packageCurations = curationsMap[modelPackage.identifier].orEmpty()
                val curatedModelPackage = modelPackage.applyCurations(curationsMap)

                val apiCurations = packageCurations.map { (providerName, curation) ->
                    ApiPackageCuration(providerName, curation.data.mapToApi())
                }

                curatedModelPackage.mapToApi(shortestDependencyPaths, apiCurations)
            }

            ListQueryResult(
                data = finalResult,
                params = parameters,
                totalCount = totalCount
            )
        }
    }

    /** Count packages found in provided ORT runs. */
    suspend fun countForOrtRunIds(vararg ortRunIds: Long): Long = db.transaction {
        PackagesTable.joinAnalyzerTables()
            .select(PackagesTable.id)
            .where { AnalyzerJobsTable.ortRunId inList ortRunIds.asList() }
            .withDistinct()
            .count()
    }

    /** Count packages by ecosystem found in provided ORT runs. */
    suspend fun countEcosystemsForOrtRunIds(vararg ortRunIds: Long): List<EcosystemStats> =
        db.transaction {
            val countAlias = Count(PackagesTable.id, true)
            PackagesTable.joinAnalyzerTables()
                .innerJoin(IdentifiersTable)
                .select(IdentifiersTable.type, countAlias)
                .where { AnalyzerJobsTable.ortRunId inList ortRunIds.asList() }
                .groupBy(IdentifiersTable.type)
                .map { row ->
                    EcosystemStats(
                        row[IdentifiersTable.type],
                        row[countAlias]
                    )
                }
        }

    /** Return distinct processed declared SPDX license expressions for the ORT run. */
    suspend fun getProcessedDeclaredLicenses(ortRunId: Long): List<String> =
        db.transaction {
            val curationsMap = CuratedPackagesTable.getForOrtRunId(ortRunId)
            val curatedDeclaredLicenses = getCuratedDeclaredLicenses(ortRunId, curationsMap)
            val packageIdsWithDeclaredLicenseCurations = curatedDeclaredLicenses.map { it.first }

            val rawQuery = PackagesTable.joinAnalyzerTables()
                .innerJoin(ProcessedDeclaredLicensesTable)
                .select(ProcessedDeclaredLicensesTable.spdxExpression)
                .withDistinct()
                .where { AnalyzerJobsTable.ortRunId eq ortRunId }

            if (packageIdsWithDeclaredLicenseCurations.isNotEmpty()) {
                rawQuery.andWhere { PackagesTable.id notInList packageIdsWithDeclaredLicenseCurations }
            }

            val licenses = rawQuery.mapNotNullTo(mutableSetOf()) {
                it[ProcessedDeclaredLicensesTable.spdxExpression]
            }

            curatedDeclaredLicenses.mapNotNullTo(licenses) { it.second.spdxExpression }

            licenses.sortedWith(String.CASE_INSENSITIVE_ORDER)
        }

    /** Return distinct unmapped declared license strings for the ORT run. */
    suspend fun getUnmappedDeclaredLicenses(ortRunId: Long): List<String> =
        db.transaction {
            val curationsMap = CuratedPackagesTable.getForOrtRunId(ortRunId)
            val curatedDeclaredLicenses = getCuratedDeclaredLicenses(ortRunId, curationsMap)
            val packageIdsWithDeclaredLicenseCurations = curatedDeclaredLicenses.map { it.first }

            val rawQuery = PackagesTable.joinAnalyzerTables()
                .innerJoin(ProcessedDeclaredLicensesTable)
                .innerJoin(ProcessedDeclaredLicensesUnmappedDeclaredLicensesTable)
                .innerJoin(UnmappedDeclaredLicensesTable)
                .select(UnmappedDeclaredLicensesTable.unmappedLicense)
                .withDistinct()
                .where { AnalyzerJobsTable.ortRunId eq ortRunId }

            if (packageIdsWithDeclaredLicenseCurations.isNotEmpty()) {
                rawQuery.andWhere { PackagesTable.id notInList packageIdsWithDeclaredLicenseCurations }
            }

            val licenses = rawQuery.mapTo(mutableSetOf()) { it[UnmappedDeclaredLicensesTable.unmappedLicense] }

            curatedDeclaredLicenses.flatMapTo(licenses) { it.second.unmappedLicenses }

            licenses.sortedWith(String.CASE_INSENSITIVE_ORDER)
        }

    /**
     * List the packages of the ORT run with the given [ortRunId] from its projection, which must have been built with
     * the [RunPackagesProjectionBuilder] before, using the given [parameters] and [filters]. Filters and sorting use
     * the values with the curations applied.
     */
    suspend fun listProjectedForOrtRunId(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: PackageFilters = PackageFilters()
    ): ListQueryResult<ApiPackage> = db.transaction {
        val (query, totalCount) = queryProjectedRunPackages(ortRunId, parameters, filters)

        ListQueryResult(data = query.map { it.toApiPackage() }, params = parameters, totalCount = totalCount)
    }
}

private fun getCuratedDeclaredLicenses(
    ortRunId: Long,
    curationsByIdentifier: Map<Identifier, List<Pair<String, PackageCuration>>>
): List<Pair<EntityID<Long>, ProcessedDeclaredLicense>> {
    // Only curations with a declared license mapping can change the processed declared license.
    val identifierIds = curationsByIdentifier
        .filterValues { curations ->
            curations.any { (_, curation) ->
                curation.data.declaredLicenseMapping.isNotEmpty()
            }
        }
        .keys
        .mapNotNull { IdentifierDao.findByIdentifier(it)?.id }

    if (identifierIds.isEmpty()) return emptyList()

    // Apply curations only to packages from this ORT run that can be affected by these curations.
    val packageIds = PackagesTable.joinAnalyzerTables()
        .select(PackagesTable.id)
        .where {
            (AnalyzerJobsTable.ortRunId eq ortRunId) and (PackagesTable.identifierId inList identifierIds)
        }
        .map { it[PackagesTable.id] }

    if (packageIds.isEmpty()) return emptyList()

    return PackageDao.find { PackagesTable.id inList packageIds }.map { dao ->
        val modelPackage = dao.mapToModel()
        val curatedModelPackage = modelPackage.applyCurations(curationsByIdentifier)

        dao.id to curatedModelPackage.processedDeclaredLicense
    }
}

/**
 * Create an expression for the publication date of a package as shown after applying the curations of the ORT run
 * with the given [ortRunId]: `COALESCE(curated_date, published_at)`. Like ORT, the curated date comes from the applied
 * curation with the highest priority that has a date, i.e. the lowest provider rank and then the lowest curation rank.
 */
private fun createEffectivePublishedAtExpression(ortRunId: Long): CustomFunction<Instant?> {
    val curatedPublishedAtSubquery = CuratedPackagesTable
        .innerJoin(ResolvedPackageCurationsTable)
        .innerJoin(ResolvedPackageCurationProvidersTable)
        .innerJoin(PackageCurationsTable)
        .innerJoin(PackageCurationDataTable)
        .select(PackageCurationDataTable.publishedAt)
        .where {
            (CuratedPackagesTable.ortRunId eq ortRunId) and
                    (CuratedPackagesTable.packageId eq PackagesTable.id) and
                    PackageCurationDataTable.publishedAt.isNotNull()
        }
        .orderBy(ResolvedPackageCurationProvidersTable.rank)
        .orderBy(ResolvedPackageCurationsTable.rank)
        .limit(1)

    return CustomFunction(
        "COALESCE",
        PackagesTable.publishedAt.columnType,
        wrapAsExpression<Instant>(curatedPublishedAtSubquery),
        PackagesTable.publishedAt
    )
}

/** Return the key of the projection of the packages of the ORT run with the given [ortRunId]. */
private fun runPackagesProjectionKey(ortRunId: Long) = ProjectionKey(ortRunId, RunPackagesProjectionBuilder.TYPE)

/**
 * Return whether the analyzer has stored its run for the ORT run with the given [ortRunId]. The analyzer stores its
 * run together with the resolved packages and the applied curations in a single transaction, so the data needed for
 * the projection is complete once the run exists.
 */
private suspend fun Database.hasAnalyzerRun(ortRunId: Long): Boolean = transaction {
    AnalyzerRunsTable.innerJoin(AnalyzerJobsTable)
        .select(AnalyzerRunsTable.id)
        .where { AnalyzerJobsTable.ortRunId eq ortRunId }
        .limit(1)
        .any()
}

private fun PackagesTable.joinAnalyzerTables() =
    innerJoin(PackagesAnalyzerRunsTable)
        .innerJoin(AnalyzerRunsTable)
        .innerJoin(AnalyzerJobsTable)
