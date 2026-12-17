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

import org.eclipse.apoapsis.ortserver.dao.repositories.scannerjob.ScannerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFileFinding

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** The number of identifiers that are looked up with one query. */
private const val IDENTIFIER_CHUNK_SIZE = 1000

/**
 * Store the [files] with the findings that ORT assigns to the packages and projects of the ORT run with the given
 * [ortRunId], and mark the findings of the scanner run as resolved. The latter is also done if there are no [files],
 * as the packages and projects can have no findings at all. This function must be called in a transaction.
 */
fun storeResolvedFiles(ortRunId: Long, files: Collection<ResolvedFile>) {
    val identifierIds = getOrPutIdentifierIds(files.mapTo(mutableSetOf()) { it.identifier })

    val fileIds = ResolvedFilesTable.batchInsert(files) { file ->
        this[ResolvedFilesTable.ortRunId] = ortRunId
        this[ResolvedFilesTable.identifierId] = identifierIds.getValue(file.identifier)
        this[ResolvedFilesTable.subRepositoryPath] = file.subRepositoryPath
        this[ResolvedFilesTable.path] = file.path
        this[ResolvedFilesTable.sha1] = file.sha1
        this[ResolvedFilesTable.sha1git] = file.sha1git
    }.map { it[ResolvedFilesTable.id] }

    val filesWithIds = fileIds.zip(files)

    ResolvedLicenseFindingsTable.batchInsert(
        filesWithIds.flatMap { (fileId, file) -> file.licenseFindings.map { fileId to it } },
        shouldReturnGeneratedValues = false
    ) { (fileId, finding) ->
        this[ResolvedLicenseFindingsTable.resolvedFileId] = fileId
        this[ResolvedLicenseFindingsTable.licenseFindingId] = finding.findingId
        this[ResolvedLicenseFindingsTable.scanResultId] = finding.scanResultId
    }

    ResolvedCopyrightFindingsTable.batchInsert(
        filesWithIds.flatMap { (fileId, file) -> file.copyrightFindings.map { fileId to it } },
        shouldReturnGeneratedValues = false
    ) { (fileId, finding) ->
        this[ResolvedCopyrightFindingsTable.resolvedFileId] = fileId
        this[ResolvedCopyrightFindingsTable.copyrightFindingId] = finding.findingId
        this[ResolvedCopyrightFindingsTable.scanResultId] = finding.scanResultId
    }

    ScannerRunsTable.update({ ScannerRunsTable.scannerJobId inSubQuery scannerJobIds(ortRunId) }) {
        it[findingsResolved] = true
    }
}

/**
 * Return the files with the findings that ORT assigns to the packages and projects of the ORT run with the given
 * [ortRunId], or null if the findings of the run were not resolved. This function must be called in a transaction.
 */
fun getResolvedFiles(ortRunId: Long): List<ResolvedFile>? {
    val findingsResolved = ScannerRunsTable.select(ScannerRunsTable.findingsResolved)
        .where { ScannerRunsTable.scannerJobId inSubQuery scannerJobIds(ortRunId) }
        .any { it[ScannerRunsTable.findingsResolved] }

    if (!findingsResolved) return null

    val fileIds = ResolvedFilesTable.select(ResolvedFilesTable.id).where { ResolvedFilesTable.ortRunId eq ortRunId }

    val licenseFindings = ResolvedLicenseFindingsTable.selectAll()
        .where { ResolvedLicenseFindingsTable.resolvedFileId inSubQuery fileIds }
        .groupBy({ it[ResolvedLicenseFindingsTable.resolvedFileId] }) {
            ResolvedFileFinding(
                findingId = it[ResolvedLicenseFindingsTable.licenseFindingId].value,
                scanResultId = it[ResolvedLicenseFindingsTable.scanResultId].value
            )
        }

    val copyrightFindings = ResolvedCopyrightFindingsTable.selectAll()
        .where { ResolvedCopyrightFindingsTable.resolvedFileId inSubQuery fileIds }
        .groupBy({ it[ResolvedCopyrightFindingsTable.resolvedFileId] }) {
            ResolvedFileFinding(
                findingId = it[ResolvedCopyrightFindingsTable.copyrightFindingId].value,
                scanResultId = it[ResolvedCopyrightFindingsTable.scanResultId].value
            )
        }

    return ResolvedFilesTable.innerJoin(IdentifiersTable)
        .select(ResolvedFilesTable.columns + IdentifiersTable.columns)
        .where { ResolvedFilesTable.ortRunId eq ortRunId }
        .map { row ->
            val fileId = row[ResolvedFilesTable.id]

            ResolvedFile(
                identifier = Identifier(
                    type = row[IdentifiersTable.type],
                    namespace = row[IdentifiersTable.namespace],
                    name = row[IdentifiersTable.name],
                    version = row[IdentifiersTable.version]
                ),
                subRepositoryPath = row[ResolvedFilesTable.subRepositoryPath],
                path = row[ResolvedFilesTable.path],
                sha1 = row[ResolvedFilesTable.sha1],
                sha1git = row[ResolvedFilesTable.sha1git],
                licenseFindings = licenseFindings[fileId].orEmpty().toSet(),
                copyrightFindings = copyrightFindings[fileId].orEmpty().toSet()
            )
        }
}

/**
 * Return the database IDs of the given [identifiers], and create the identifiers that do not exist yet. The existing
 * identifiers are read with one query per chunk instead of one query per identifier, as an ORT run can have thousands
 * of packages.
 */
internal fun getOrPutIdentifierIds(identifiers: Set<Identifier>): Map<Identifier, EntityID<Long>> {
    val columns = with(IdentifiersTable) { listOf(type, namespace, name, version) }

    val existingIds = identifiers.chunked(IDENTIFIER_CHUNK_SIZE).flatMap { chunk ->
        IdentifiersTable.selectAll()
            .where { columns inList chunk.map { listOf(it.type, it.namespace, it.name, it.version) } }
            .map { row -> IdentifierDao.wrapRow(row).let { it.mapToModel() to it.id } }
    }.toMap()

    return identifiers.associateWith { existingIds[it] ?: IdentifierDao.getOrPut(it).id }
}

/** Return a query for the IDs of the scanner jobs of the ORT run with the given [ortRunId]. */
internal fun scannerJobIds(ortRunId: Long) =
    ScannerJobsTable.select(ScannerJobsTable.id).where { ScannerJobsTable.ortRunId eq ortRunId }
