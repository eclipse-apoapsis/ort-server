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

import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.LicenseFindingCurationDao
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.LicenseFindingCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PathExcludeDao
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PathExcludesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsTable
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.NotChosenLicense
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFinding
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.update

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("ResolvedFindingConfigurations")

/** The number of copyright findings that are marked as garbage with one statement. */
private const val GARBAGE_CHUNK_SIZE = 1000

/**
 * Store how ORT applies the configuration of the ORT run with the given [ortRunId] to the findings of its
 * [resolved files][storeResolvedFiles], and mark the findings of the scanner run as configured. The latter is also
 * done if there are no [configurations], as the configuration of a run can apply to none of its findings. Entries for
 * files that are not resolved files of the run are skipped. This function must be called in a transaction.
 */
fun storeResolvedFindingConfigurations(ortRunId: Long, configurations: Collection<ResolvedFindingConfigurations>) {
    val fileIds = getFiles(ortRunId).entries.associate { (id, file) -> file to id }
    var skippedCount = 0

    /** Return the entries with the path replaced by the ID of the file, skipping those without a resolved file. */
    fun <T> Map<String, T>.byFileId(identifier: Identifier): List<Pair<Long, T>> =
        mapNotNull { (path, value) ->
            val fileId = fileIds[identifier to path]
            if (fileId == null) skippedCount++
            fileId?.let { it to value }
        }

    /** Return the entries with the path of the findings replaced by the ID of the file. */
    fun <T> Map<ResolvedFinding, T>.byFinding(identifier: Identifier): List<Triple<Long, Long, T>> =
        entries.groupBy({ it.key.path }) { it.key.findingId to it.value }
            .byFileId(identifier)
            .flatMap { (fileId, findings) -> findings.map { (findingId, value) -> Triple(fileId, findingId, value) } }

    val curations = configurations.flatMap { it.licenseFindingCurations.byFinding(it.identifier) }
    val curationIds = curations.mapTo(mutableSetOf()) { it.third }
        .associateWith { LicenseFindingCurationDao.getOrPut(it).id }

    ResolvedLicenseFindingCurationsTable.batchInsert(curations, shouldReturnGeneratedValues = false) {
        val (fileId, findingId, curation) = it
        this[ResolvedLicenseFindingCurationsTable.resolvedFileId] = fileId
        this[ResolvedLicenseFindingCurationsTable.licenseFindingId] = findingId
        this[ResolvedLicenseFindingCurationsTable.licenseFindingCurationId] = curationIds.getValue(curation)
    }

    val pathExcludes = configurations.flatMap { configuration ->
        configuration.pathExcludes.byFileId(configuration.identifier)
            .flatMap { (fileId, excludes) -> excludes.map { fileId to it } }
    }
    val pathExcludeIds = pathExcludes.mapTo(mutableSetOf()) { it.second }
        .associateWith { PathExcludeDao.getOrPut(it).id }

    ResolvedFilePathExcludesTable.batchInsert(pathExcludes, shouldReturnGeneratedValues = false) {
        val (fileId, pathExclude) = it
        this[ResolvedFilePathExcludesTable.resolvedFileId] = fileId
        this[ResolvedFilePathExcludesTable.pathExcludeId] = pathExcludeIds.getValue(pathExclude)
    }

    val matches = configurations.flatMap { configuration ->
        configuration.copyrightFindingMatches.byFinding(configuration.identifier)
            .flatMap { (fileId, copyrightFindingId, licenseFindings) ->
                licenseFindings.associateWith { }.byFinding(configuration.identifier)
                    .map { (licenseFileId, licenseFindingId) ->
                        CopyrightFindingMatch(fileId, copyrightFindingId, licenseFileId, licenseFindingId)
                    }
            }
    }

    ResolvedCopyrightFindingMatchesTable.batchInsert(matches, shouldReturnGeneratedValues = false) {
        this[ResolvedCopyrightFindingMatchesTable.resolvedFileId] = it.fileId
        this[ResolvedCopyrightFindingMatchesTable.copyrightFindingId] = it.copyrightFindingId
        this[ResolvedCopyrightFindingMatchesTable.licenseResolvedFileId] = it.licenseFileId
        this[ResolvedCopyrightFindingMatchesTable.licenseFindingId] = it.licenseFindingId
    }

    val garbageKey = with(ResolvedCopyrightFindingsTable) { resolvedFileId to copyrightFindingId }

    // Update the findings in chunks instead of with one statement per file, as an ORT run can have thousands of files
    // with copyright garbage.
    configurations.flatMap { configuration ->
        configuration.garbageCopyrightFindings.associateWith { }.byFinding(configuration.identifier)
    }.map { (fileId, findingId) ->
        EntityID(fileId, ResolvedFilesTable) to EntityID(findingId, CopyrightFindingsTable)
    }.chunked(GARBAGE_CHUNK_SIZE).forEach { chunk ->
        ResolvedCopyrightFindingsTable.update({ garbageKey inList chunk }) { it[garbage] = true }
    }

    if (skippedCount > 0) {
        logger.warn(
            "Skipped the configurations applied to the findings of {} files that are not resolved in ORT run {}.",
            skippedCount,
            ortRunId
        )
    }

    val notChosenLicenses = configurations.flatMap { configuration ->
        configuration.notChosenLicenses.map { configuration.identifier to it }
    }
    val identifierIds = getOrPutIdentifierIds(notChosenLicenses.mapTo(mutableSetOf()) { it.first })

    ResolvedNotChosenLicensesTable.batchInsert(notChosenLicenses, shouldReturnGeneratedValues = false) {
        val (identifier, notChosenLicense) = it
        this[ResolvedNotChosenLicensesTable.ortRunId] = ortRunId
        this[ResolvedNotChosenLicensesTable.identifierId] = identifierIds.getValue(identifier)
        this[ResolvedNotChosenLicensesTable.license] = notChosenLicense.license
        this[ResolvedNotChosenLicensesTable.given] = notChosenLicense.given
        this[ResolvedNotChosenLicensesTable.choice] = notChosenLicense.choice
    }

    ScannerRunsTable.update({ ScannerRunsTable.scannerJobId inSubQuery scannerJobIds(ortRunId) }) {
        it[findingsConfigured] = true
    }
}

/**
 * Return how ORT applies the configuration of the ORT run with the given [ortRunId] to the findings of its
 * [resolved files][getResolvedFiles], or null if this was not stored for the run. Only packages and projects the
 * configuration applies to are contained. This function must be called in a transaction.
 */
fun getResolvedFindingConfigurations(ortRunId: Long): List<ResolvedFindingConfigurations>? {
    val findingsConfigured = ScannerRunsTable.select(ScannerRunsTable.findingsConfigured)
        .where { ScannerRunsTable.scannerJobId inSubQuery scannerJobIds(ortRunId) }
        .any { it[ScannerRunsTable.findingsConfigured] }

    if (!findingsConfigured) return null

    val files = getFiles(ortRunId)
    val fileIds = ResolvedFilesTable.select(ResolvedFilesTable.id).where { ResolvedFilesTable.ortRunId eq ortRunId }
    val builders = mutableMapOf<Identifier, Builder>()

    /** Return the builder for the package or project the file with the given [fileId] belongs to, and its path. */
    fun file(fileId: Long): Pair<Builder, String> {
        val (identifier, path) = files.getValue(fileId)
        return builders.getOrPut(identifier) { Builder() } to path
    }

    ResolvedLicenseFindingCurationsTable.innerJoin(LicenseFindingCurationsTable)
        .select(ResolvedLicenseFindingCurationsTable.columns + LicenseFindingCurationsTable.columns)
        .where { ResolvedLicenseFindingCurationsTable.resolvedFileId inSubQuery fileIds }
        .forEach { row ->
            val (builder, path) = file(row[ResolvedLicenseFindingCurationsTable.resolvedFileId].value)
            val finding = ResolvedFinding(path, row[ResolvedLicenseFindingCurationsTable.licenseFindingId].value)
            builder.licenseFindingCurations[finding] = LicenseFindingCurationDao.wrapRow(row).mapToModel()
        }

    ResolvedFilePathExcludesTable.innerJoin(PathExcludesTable)
        .select(ResolvedFilePathExcludesTable.columns + PathExcludesTable.columns)
        .where { ResolvedFilePathExcludesTable.resolvedFileId inSubQuery fileIds }
        .forEach { row ->
            val (builder, path) = file(row[ResolvedFilePathExcludesTable.resolvedFileId].value)
            builder.pathExcludes.getOrPut(path) { mutableSetOf() } += PathExcludeDao.wrapRow(row).mapToModel()
        }

    ResolvedCopyrightFindingMatchesTable.select(ResolvedCopyrightFindingMatchesTable.columns)
        .where { ResolvedCopyrightFindingMatchesTable.resolvedFileId inSubQuery fileIds }
        .forEach { row ->
            val (builder, path) = file(row[ResolvedCopyrightFindingMatchesTable.resolvedFileId].value)
            val (_, licensePath) = file(row[ResolvedCopyrightFindingMatchesTable.licenseResolvedFileId].value)
            val finding = ResolvedFinding(path, row[ResolvedCopyrightFindingMatchesTable.copyrightFindingId].value)

            builder.copyrightFindingMatches.getOrPut(finding) { mutableSetOf() } +=
                ResolvedFinding(licensePath, row[ResolvedCopyrightFindingMatchesTable.licenseFindingId].value)
        }

    ResolvedCopyrightFindingsTable.select(ResolvedCopyrightFindingsTable.columns)
        .where {
            (ResolvedCopyrightFindingsTable.resolvedFileId inSubQuery fileIds) and
                (ResolvedCopyrightFindingsTable.garbage eq true)
        }
        .forEach { row ->
            val (builder, path) = file(row[ResolvedCopyrightFindingsTable.resolvedFileId].value)
            builder.garbageCopyrightFindings +=
                ResolvedFinding(path, row[ResolvedCopyrightFindingsTable.copyrightFindingId].value)
        }

    ResolvedNotChosenLicensesTable.innerJoin(IdentifiersTable)
        .select(ResolvedNotChosenLicensesTable.columns + IdentifiersTable.columns)
        .where { ResolvedNotChosenLicensesTable.ortRunId eq ortRunId }
        .forEach { row ->
            builders.getOrPut(row.toIdentifier()) { Builder() }.notChosenLicenses += NotChosenLicense(
                license = row[ResolvedNotChosenLicensesTable.license],
                given = row[ResolvedNotChosenLicensesTable.given],
                choice = row[ResolvedNotChosenLicensesTable.choice]
            )
        }

    return builders.map { (identifier, builder) ->
        ResolvedFindingConfigurations(
            identifier = identifier,
            licenseFindingCurations = builder.licenseFindingCurations,
            pathExcludes = builder.pathExcludes,
            copyrightFindingMatches = builder.copyrightFindingMatches,
            garbageCopyrightFindings = builder.garbageCopyrightFindings,
            notChosenLicenses = builder.notChosenLicenses
        )
    }
}

/** A match of a copyright finding of a file to a license finding of a file. */
private data class CopyrightFindingMatch(
    val fileId: Long,
    val copyrightFindingId: Long,
    val licenseFileId: Long,
    val licenseFindingId: Long
)

/** A builder to collect the configurations applied to the findings of a package or project. */
private class Builder {
    val licenseFindingCurations = mutableMapOf<ResolvedFinding, LicenseFindingCuration>()
    val pathExcludes = mutableMapOf<String, MutableSet<PathExclude>>()
    val copyrightFindingMatches = mutableMapOf<ResolvedFinding, MutableSet<ResolvedFinding>>()
    val garbageCopyrightFindings = mutableSetOf<ResolvedFinding>()
    val notChosenLicenses = mutableSetOf<NotChosenLicense>()
}

/**
 * Return the identifier of the package or project and the path of the resolved files of the ORT run with the given
 * [ortRunId] by the IDs of the files.
 */
private fun getFiles(ortRunId: Long): Map<Long, Pair<Identifier, String>> =
    ResolvedFilesTable.innerJoin(IdentifiersTable)
        .select(ResolvedFilesTable.id, ResolvedFilesTable.path, *IdentifiersTable.columns.toTypedArray())
        .where { ResolvedFilesTable.ortRunId eq ortRunId }
        .associate { row -> row[ResolvedFilesTable.id].value to (row.toIdentifier() to row[ResolvedFilesTable.path]) }

private fun ResultRow.toIdentifier() =
    Identifier(
        type = this[IdentifiersTable.type],
        namespace = this[IdentifiersTable.namespace],
        name = this[IdentifiersTable.name],
        version = this[IdentifiersTable.version]
    )
