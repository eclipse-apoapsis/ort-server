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
package org.eclipse.apoapsis.ortserver.services.ortrun

import org.eclipse.apoapsis.ortserver.components.projections.PreparedResult
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionService
import org.eclipse.apoapsis.ortserver.components.projections.requestPrepared
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedCopyrightFindingsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedFilesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.getResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerjob.ScannerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.DetectedCopyrightFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedCopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicense
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseExpression
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicensePackage
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.union

/** Which data is available for the detected licenses of an ORT run. */
enum class DetectedLicensesState {
    /**
     * The findings that ORT assigns to the packages and projects were not stored, because the scanner has not
     * finished yet, or because the run was created before this data was stored.
     */
    NOT_AVAILABLE,

    /**
     * The findings that ORT assigns to the packages and projects are available as detected. The configuration of the
     * run was not applied to them, because neither the evaluator nor the reporter have finished yet, or because the
     * run has none of them.
     */
    RESOLVED,

    /** The findings are available with the configuration of the run that ORT applied to them. */
    CONFIGURED
}

/**
 * A service for the detected licenses of an ORT run: the license and copyright findings that ORT assigns to the
 * packages and projects of the run, with the configuration of the run that ORT applied to them.
 *
 * The overviews are read from a projection. If it is not ready yet, its build is requested and the request waits for
 * it, for a shorter time if the caller can handle an asynchronous response, as indicated by the `respondAsync`
 * parameters. If the build is still running after that time, [PreparedResult.Preparing] is returned. There is one
 * projection for each [state][DetectedLicensesState] with data, so that a projection never becomes stale. If the
 * findings are [not available][DetectedLicensesState.NOT_AVAILABLE], empty results are returned without building a
 * projection.
 */
class DetectedLicenseService(private val db: Database, private val projectionService: ProjectionService) {
    /** Return which data is available for the detected licenses of the ORT run with the given [ortRunId]. */
    suspend fun getState(ortRunId: Long): DetectedLicensesState = db.transaction {
        val row = ScannerRunsTable.innerJoin(ScannerJobsTable)
            .select(ScannerRunsTable.findingsResolved, ScannerRunsTable.findingsConfigured)
            .where { ScannerJobsTable.ortRunId eq ortRunId }
            .firstOrNull()

        when {
            row == null || !row[ScannerRunsTable.findingsResolved] -> DetectedLicensesState.NOT_AVAILABLE
            row[ScannerRunsTable.findingsConfigured] -> DetectedLicensesState.CONFIGURED
            else -> DetectedLicensesState.RESOLVED
        }
    }

    /**
     * Return the license categories of the ORT run with the given [ortRunId] that are assigned to at least one license
     * of its findings, sorted by name. They are only known in the state [DetectedLicensesState.CONFIGURED].
     */
    suspend fun getCategories(ortRunId: Long): List<ResolvedLicenseCategory> = db.transaction {
        getResolvedLicenseClassifications(ortRunId).categories.sortedBy { it.name }
    }

    /**
     * Return the names of the scanners that created the license and copyright findings of the ORT run with the given
     * [ortRunId], sorted by name. These are the scanners the findings can be filtered by.
     */
    suspend fun getScanners(ortRunId: Long): List<String> = db.transaction {
        val licenseFindings = ResolvedFilesTable.innerJoin(ResolvedLicenseFindingsTable)
            .select(ResolvedLicenseFindingsTable.scanResultId)
            .where { ResolvedFilesTable.ortRunId eq ortRunId }

        val copyrightFindings = ResolvedFilesTable.innerJoin(ResolvedCopyrightFindingsTable)
            .select(ResolvedCopyrightFindingsTable.scanResultId)
            .where { ResolvedFilesTable.ortRunId eq ortRunId }

        // Use a single subquery, as PostgreSQL only then starts from the scan results of the run instead of checking
        // all scan results.
        ScanResultsTable.select(ScanResultsTable.scannerName)
            .withDistinct()
            .where { ScanResultsTable.id inSubQuery licenseFindings.union(copyrightFindings) }
            .map { it[ScanResultsTable.scannerName] }
            .sorted()
    }

    /**
     * Return the single licenses of the findings of the ORT run with the given [ortRunId] that match the given
     * [filters] and contain the given [search] text, see [queryDetectedLicenses].
     */
    suspend fun getLicenses(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: DetectedLicenseFilters = DetectedLicenseFilters(),
        respondAsync: Boolean = false,
        search: String? = null
    ): PreparedResult<ListQueryResult<DetectedLicense>> =
        query(ortRunId, parameters, respondAsync) { queryDetectedLicenses(it, parameters, filters, search) }

    /**
     * Return the license expressions of the findings of the ORT run with the given [ortRunId] that match the given
     * [filters] and contain the given [search] text, see [queryDetectedLicenseExpressions].
     */
    suspend fun getExpressions(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: DetectedLicenseFilters = DetectedLicenseFilters(),
        respondAsync: Boolean = false,
        search: String? = null
    ): PreparedResult<ListQueryResult<DetectedLicenseExpression>> =
        query(ortRunId, parameters, respondAsync) { queryDetectedLicenseExpressions(it, parameters, filters, search) }

    /**
     * Return the packages and projects of the ORT run with the given [ortRunId] with findings that match the given
     * [filters], and whose identifier or PURL contains the given [search] text, see [queryDetectedLicensePackages].
     */
    suspend fun getPackages(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: DetectedLicenseFilters = DetectedLicenseFilters(),
        respondAsync: Boolean = false,
        search: String? = null
    ): PreparedResult<ListQueryResult<DetectedLicensePackage>> =
        query(ortRunId, parameters, respondAsync) { queryDetectedLicensePackages(it, parameters, filters, search) }

    /**
     * Return the license findings of the ORT run with the given [ortRunId] that match the given [filters], see
     * [queryDetectedLicenseFindings].
     */
    suspend fun getLicenseFindings(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: DetectedLicenseFilters = DetectedLicenseFilters(),
        respondAsync: Boolean = false
    ): PreparedResult<ListQueryResult<DetectedLicenseFinding>> =
        query(ortRunId, parameters, respondAsync) { queryDetectedLicenseFindings(it, parameters, filters) }

    /**
     * Return the copyright findings of the ORT run with the given [ortRunId] that match the given [filters] and whose
     * statement contains the given [search] text, see [queryDetectedCopyrightFindings].
     */
    suspend fun getCopyrightFindings(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: DetectedCopyrightFilters = DetectedCopyrightFilters(),
        respondAsync: Boolean = false,
        search: String? = null
    ): PreparedResult<ListQueryResult<DetectedCopyrightFinding>> =
        query(ortRunId, parameters, respondAsync) { queryDetectedCopyrightFindings(it, parameters, filters, search) }

    /**
     * Request the projection for the current state of the ORT run with the given [ortRunId] and return the result of
     * [read] for it, or an empty result if the findings are not available.
     */
    private suspend fun <T> query(
        ortRunId: Long,
        parameters: ListQueryParameters,
        respondAsync: Boolean,
        read: (DetectedLicensesProjection) -> ListQueryResult<T>
    ): PreparedResult<ListQueryResult<T>> {
        val state = getState(ortRunId)

        if (state == DetectedLicensesState.NOT_AVAILABLE) {
            return PreparedResult.Available(ListQueryResult(emptyList(), parameters, 0))
        }

        val projection = DetectedLicensesProjection(ortRunId, configured = state == DetectedLicensesState.CONFIGURED)

        return projectionService.requestPrepared(ProjectionKey(ortRunId, projection.type), respondAsync) {
            db.transaction { read(projection) }
        }
    }
}
