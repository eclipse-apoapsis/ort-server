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

import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PathExcludesTable

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

/**
 * A table to store the path excludes that match a [resolved file][ResolvedFilesTable], which mark all findings of the
 * file as excluded.
 */
object ResolvedFilePathExcludesTable : Table("resolved_file_path_excludes") {
    val resolvedFileId = reference("resolved_file_id", ResolvedFilesTable, onDelete = ReferenceOption.CASCADE)
    val pathExcludeId = reference("path_exclude_id", PathExcludesTable)

    override val primaryKey: PrimaryKey
        get() = PrimaryKey(resolvedFileId, pathExcludeId, name = "${tableName}_pkey")
}
