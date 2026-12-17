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

import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultsTable

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

/** A table to store which copyright findings ORT assigns to a [resolved file][ResolvedFilesTable]. */
object ResolvedCopyrightFindingsTable : Table("resolved_copyright_findings") {
    val resolvedFileId = reference("resolved_file_id", ResolvedFilesTable, onDelete = ReferenceOption.CASCADE)
    val copyrightFindingId = reference("copyright_finding_id", CopyrightFindingsTable)

    /** The scan result the finding comes from, as the scan summary of a finding can be shared by scan results. */
    val scanResultId = reference("scan_result_id", ScanResultsTable)

    /** Whether the statement of the finding is copyright garbage according to the configuration of the ORT run. */
    val garbage = bool("garbage").default(false)

    override val primaryKey: PrimaryKey
        get() = PrimaryKey(resolvedFileId, copyrightFindingId, name = "${tableName}_pkey")
}
