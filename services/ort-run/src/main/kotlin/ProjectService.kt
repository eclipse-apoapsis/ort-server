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

package org.eclipse.apoapsis.ortserver.services.ortrun

import org.eclipse.apoapsis.ortserver.api.v1.model.Licenses
import org.eclipse.apoapsis.ortserver.api.v1.model.Project as ApiProject
import org.eclipse.apoapsis.ortserver.components.projections.PreparedResult
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionService
import org.eclipse.apoapsis.ortserver.components.projections.requestPrepared
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.ProjectFilters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult

import org.jetbrains.exposed.v1.jdbc.Database

/** A service to interact with projects. */
class ProjectService(private val db: Database, private val projectionService: ProjectionService) {
    /**
     * Get the projects of the ORT run with the given [ortRunId] from its projection, using the given [parameters] and
     * [filters]. If the projection is not ready yet, its build is requested and the request waits for it, for a
     * shorter time if the caller can handle an asynchronous response, as indicated by [respondAsync]. If the build is
     * still running after that time, [PreparedResult.Preparing] is returned. As long as the analyzer has not stored its
     * run, there are no projects, and an empty result is returned without building the projection.
     */
    suspend fun getForOrtRunId(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: ProjectFilters = ProjectFilters(),
        respondAsync: Boolean = false
    ): PreparedResult<ListQueryResult<ApiProject>> {
        if (!db.hasAnalyzerRun(ortRunId)) {
            return PreparedResult.Available(ListQueryResult(emptyList(), parameters, 0))
        }

        return projectionService.requestPrepared(runProjectsProjectionKey(ortRunId), respondAsync) {
            db.transaction { listProjectedRunProjects(ortRunId, parameters, filters) }
        }
    }

    /**
     * Get the distinct processed and unmapped declared licenses of the projects of the ORT run with the given
     * [ortRunId] from its projection. The projection is requested as in [getForOrtRunId].
     */
    suspend fun getLicensesForOrtRunId(ortRunId: Long, respondAsync: Boolean = false): PreparedResult<Licenses> {
        if (!db.hasAnalyzerRun(ortRunId)) return PreparedResult.Available(Licenses(emptyList(), emptyList()))

        return projectionService.requestPrepared(runProjectsProjectionKey(ortRunId), respondAsync) {
            db.transaction {
                Licenses(
                    processedDeclaredLicenses = queryProjectedProjectProcessedDeclaredLicenses(ortRunId),
                    unmappedDeclaredLicenses = queryProjectedProjectUnmappedDeclaredLicenses(ortRunId)
                )
            }
        }
    }
}

/** Return the key of the projection of the projects of the ORT run with the given [ortRunId]. */
private fun runProjectsProjectionKey(ortRunId: Long) = ProjectionKey(ortRunId, RunProjectsProjectionBuilder.TYPE)
