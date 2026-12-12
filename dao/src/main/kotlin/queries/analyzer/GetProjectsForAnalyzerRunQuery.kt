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

package org.eclipse.apoapsis.ortserver.dao.queries.analyzer

import org.eclipse.apoapsis.ortserver.dao.Query
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.model.runs.Project

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select

/** A query to get the [Project]s for a given [analyzerRunId]. Returns an empty set if no projects are found. */
class GetProjectsForAnalyzerRunQuery(
    /** The ID of the analyzer run to retrieve projects for. */
    val analyzerRunId: Long
) : Query<Set<Project>> {
    override fun execute(): Set<Project> {
        val projectIds = ProjectsAnalyzerRunsTable
            .select(ProjectsAnalyzerRunsTable.projectId)
            .where { ProjectsAnalyzerRunsTable.analyzerRunId eq analyzerRunId }
            .mapTo(mutableSetOf()) { it[ProjectsAnalyzerRunsTable.projectId].value }

        return GetProjectsByIdsQuery(projectIds).execute().values.toSet()
    }
}
