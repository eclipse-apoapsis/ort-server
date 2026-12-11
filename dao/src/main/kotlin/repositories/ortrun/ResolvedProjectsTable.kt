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

package org.eclipse.apoapsis.ortserver.dao.repositories.ortrun

import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsTable

/**
 * A table to store the projects of an ORT run as resolved by ORT, the counterpart of [ResolvedPackagesTable] for
 * projects. As projects cannot be curated, each row only references the project as found by the analyzer. Whether a
 * project is excluded is not stored here, but with the relation of the project to the analyzer run.
 *
 * Later workers store the data they resolve for a project in further columns, or in tables that reference this table
 * for data with multiple values.
 */
object ResolvedProjectsTable : ResolvedLicensesTable("resolved_projects") {
    /** The project as found by the analyzer. */
    val projectId = reference("project_id", ProjectsTable)
}
