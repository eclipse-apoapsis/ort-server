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

import org.eclipse.apoapsis.ortserver.api.v1.model.Licenses
import org.eclipse.apoapsis.ortserver.api.v1.model.Package as ApiPackage
import org.eclipse.apoapsis.ortserver.components.projections.PreparedResult
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionService
import org.eclipse.apoapsis.ortserver.components.projections.requestPrepared
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerjob.AnalyzerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.AnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedPackageLicenseChoicesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.EcosystemStats
import org.eclipse.apoapsis.ortserver.model.runs.PackageFilters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult

import org.jetbrains.exposed.v1.core.Count
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select

/** A service to interact with packages. */
class PackageService(private val db: Database, private val projectionService: ProjectionService) {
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
            listForOrtRunId(ortRunId, parameters, filters)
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

    /**
     * List the packages of the ORT run with the given [ortRunId] from its projection, which must have been built with
     * the [RunPackagesProjectionBuilder] before, using the given [parameters] and [filters]. Filters and sorting use
     * the values with the curations applied. The license information that ORT resolved for the packages is read from
     * the resolved packages of the run, so it is available as soon as it was stored.
     */
    suspend fun listForOrtRunId(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: PackageFilters = PackageFilters()
    ): ListQueryResult<ApiPackage> = db.transaction {
        val (query, totalCount) = queryProjectedRunPackages(ortRunId, parameters, filters)

        val rows = query.toList()
        val resolvedLicenses = rows.toApiResolvedLicenses(ResolvedPackagesTable, ResolvedPackageLicenseChoicesTable)
        val packages = rows.zip(resolvedLicenses) { row, licenses ->
            row.toApiPackage().copy(resolvedLicenses = licenses)
        }

        ListQueryResult(data = packages, params = parameters, totalCount = totalCount)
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
}

/** Return the key of the projection of the packages of the ORT run with the given [ortRunId]. */
private fun runPackagesProjectionKey(ortRunId: Long) = ProjectionKey(ortRunId, RunPackagesProjectionBuilder.TYPE)

private fun PackagesTable.joinAnalyzerTables() =
    innerJoin(PackagesAnalyzerRunsTable)
        .innerJoin(AnalyzerRunsTable)
        .innerJoin(AnalyzerJobsTable)
