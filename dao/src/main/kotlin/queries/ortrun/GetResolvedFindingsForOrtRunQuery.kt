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
package org.eclipse.apoapsis.ortserver.dao.queries.ortrun

import org.eclipse.apoapsis.ortserver.dao.Query
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedCopyrightFindingsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedFilesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerjob.ScannerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsTable
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.scanner.CopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.jdbc.select

/**
 * The license and copyright findings that ORT assigns to a file of a package or project, associated by their database
 * IDs.
 */
data class ResolvedFileFindings(
    /** The identifier of the package or project. */
    val identifier: Identifier,

    /** The path of the file as ORT reports it for the package or project. */
    val path: String,

    /**
     * The license findings of the file by their IDs. The path of their location is the [path] of the file, which can
     * differ from the stored path of a finding if the file is part of a sub-repository.
     */
    val licenseFindings: Map<Long, LicenseFinding>,

    /** The copyright findings of the file by their IDs. The path of their location is the [path] of the file. */
    val copyrightFindings: Map<Long, CopyrightFinding>
)

/**
 * A query to get the resolved files of the ORT run with the given [ortRunId] with their license and copyright
 * findings. It returns null if the findings of the run were not resolved. The findings are loaded with a fixed number
 * of statements, independent of the number of files.
 */
class GetResolvedFindingsForOrtRunQuery(
    /** The ID of the ORT run to get the resolved findings for. */
    val ortRunId: Long
) : Query<List<ResolvedFileFindings>?> {
    override fun execute(): List<ResolvedFileFindings>? {
        val scannerJobIds = ScannerJobsTable.select(ScannerJobsTable.id).where { ScannerJobsTable.ortRunId eq ortRunId }

        val findingsResolved = ScannerRunsTable.select(ScannerRunsTable.findingsResolved)
            .where { ScannerRunsTable.scannerJobId inSubQuery scannerJobIds }
            .any { it[ScannerRunsTable.findingsResolved] }

        if (!findingsResolved) return null

        val files = ResolvedFilesTable.innerJoin(IdentifiersTable)
            .select(ResolvedFilesTable.id, ResolvedFilesTable.path, *IdentifiersTable.columns.toTypedArray())
            .where { ResolvedFilesTable.ortRunId eq ortRunId }
            .toList()

        val paths = files.associate { it[ResolvedFilesTable.id].value to it[ResolvedFilesTable.path] }
        val fileIds = ResolvedFilesTable.select(ResolvedFilesTable.id).where { ResolvedFilesTable.ortRunId eq ortRunId }

        val licenseFindings = ResolvedLicenseFindingsTable.innerJoin(LicenseFindingsTable)
            .select(
                ResolvedLicenseFindingsTable.resolvedFileId,
                LicenseFindingsTable.id,
                LicenseFindingsTable.license,
                LicenseFindingsTable.startLine,
                LicenseFindingsTable.endLine,
                LicenseFindingsTable.score
            )
            .where { ResolvedLicenseFindingsTable.resolvedFileId inSubQuery fileIds }
            .groupBy({ it[ResolvedLicenseFindingsTable.resolvedFileId].value }) {
                it[LicenseFindingsTable.id].value to LicenseFinding(
                    spdxLicense = it[LicenseFindingsTable.license],
                    location = TextLocation(
                        path = paths.getValue(it[ResolvedLicenseFindingsTable.resolvedFileId].value),
                        startLine = it[LicenseFindingsTable.startLine],
                        endLine = it[LicenseFindingsTable.endLine]
                    ),
                    score = it[LicenseFindingsTable.score]
                )
            }

        val copyrightFindings = ResolvedCopyrightFindingsTable.innerJoin(CopyrightFindingsTable)
            .select(
                ResolvedCopyrightFindingsTable.resolvedFileId,
                CopyrightFindingsTable.id,
                CopyrightFindingsTable.statement,
                CopyrightFindingsTable.startLine,
                CopyrightFindingsTable.endLine
            )
            .where { ResolvedCopyrightFindingsTable.resolvedFileId inSubQuery fileIds }
            .groupBy({ it[ResolvedCopyrightFindingsTable.resolvedFileId].value }) {
                it[CopyrightFindingsTable.id].value to CopyrightFinding(
                    statement = it[CopyrightFindingsTable.statement],
                    location = TextLocation(
                        path = paths.getValue(it[ResolvedCopyrightFindingsTable.resolvedFileId].value),
                        startLine = it[CopyrightFindingsTable.startLine],
                        endLine = it[CopyrightFindingsTable.endLine]
                    )
                )
            }

        return files.map { row ->
            val fileId = row[ResolvedFilesTable.id].value

            ResolvedFileFindings(
                identifier = Identifier(
                    type = row[IdentifiersTable.type],
                    namespace = row[IdentifiersTable.namespace],
                    name = row[IdentifiersTable.name],
                    version = row[IdentifiersTable.version]
                ),
                path = row[ResolvedFilesTable.path],
                licenseFindings = licenseFindings[fileId].orEmpty().toMap(),
                copyrightFindings = copyrightFindings[fileId].orEmpty().toMap()
            )
        }
    }
}
