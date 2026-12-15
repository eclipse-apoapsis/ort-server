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

import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

/**
 * A table to store the files of the packages and projects of an ORT run that have at least one license or copyright
 * finding, as resolved by ORT.
 */
object ResolvedFilesTable : LongIdTable("resolved_files") {
    val ortRunId = reference("ort_run_id", OrtRunsTable, onDelete = ReferenceOption.CASCADE)
    val identifierId = reference("identifier_id", IdentifiersTable)

    /** The path of the sub-repository the file is part of, or an empty string for a file of the root repository. */
    val subRepositoryPath = text("sub_repository_path")

    /** The path of the file as ORT reports it, which includes the [subRepositoryPath]. */
    val path = text("path")

    val sha1 = text("sha1").nullable()
    val sha1git = text("sha1git").nullable()
}
