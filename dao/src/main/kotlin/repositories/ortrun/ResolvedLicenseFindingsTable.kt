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

import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultsTable

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

/** A table to store which license findings ORT assigns to a [resolved file][ResolvedFilesTable]. */
object ResolvedLicenseFindingsTable : Table("resolved_license_findings") {
    val resolvedFileId = reference("resolved_file_id", ResolvedFilesTable, onDelete = ReferenceOption.CASCADE)
    val licenseFindingId = reference("license_finding_id", LicenseFindingsTable)

    /** The scan result the finding comes from, as the scan summary of a finding can be shared by scan results. */
    val scanResultId = reference("scan_result_id", ScanResultsTable)

    override val primaryKey: PrimaryKey
        get() = PrimaryKey(resolvedFileId, licenseFindingId, name = "${tableName}_pkey")
}
