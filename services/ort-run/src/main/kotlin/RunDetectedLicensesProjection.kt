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
package org.eclipse.apoapsis.ortserver.services.ortrun

import org.eclipse.apoapsis.ortserver.components.projections.ProjectionBuilder
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedFilePathExcludesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedFilesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseFindingCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedNotChosenLicensesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.getResolvedLicenseExpressions
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.LicenseFindingCurationsTable
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.model.runs.LicenseFindingStatus

import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.exists
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select

/**
 * The table of the projection of the detected licenses of an ORT run. It contains one row for each combination of a
 * package or project, the license expression of its license findings, the status of these findings, and the name of
 * the scanner that created them. The table has
 * no primary key, as license expressions can be longer than an index entry allows: The rows are kept unique by an
 * index on the hash of the expression instead.
 */
internal object ProjectedRunDetectedLicensesTable : Table("projected_run_detected_licenses") {
    val ortRunId = long("ort_run_id")
    val projectionType = text("projection_type")
    val identifierId = long("identifier_id")
    val identifierType = text("identifier_type")
    val identifierNamespace = text("identifier_namespace")
    val identifierName = text("identifier_name")
    val identifierVersion = text("identifier_version")
    val purl = text("purl").nullable()
    val isProject = bool("is_project")
    val excluded = bool("excluded")
    val expression = text("expression")
    val status = text("status").transform({ enumValueOf<LicenseFindingStatus>(it) }, { it.name })
    val scannerName = text("scanner_name")
    val findingCount = long("finding_count")
    val licenses = array<String>("licenses")
    val notChosenLicenses = array<String>("not_chosen_licenses")
}

/**
 * A [ProjectionBuilder] for the projection of the detected licenses of an ORT run. The projection aggregates the
 * license findings that ORT assigns to the packages and projects of the run. Expressions are not parsed, their single
 * licenses are taken from the data stored for the run by the workers.
 *
 * There is one builder for each of the two types of the projection, so that neither projection becomes stale: If
 * [configured] is false, the projection contains only data stored by the scanner, so it can be built as soon as the
 * findings of the run were resolved. All findings then have the status [LicenseFindingStatus.INCLUDED]. If
 * [configured] is true, the projection also contains how ORT applied the configuration of the run to the findings,
 * so it can be built as soon as this was stored by the evaluator or the reporter.
 */
class RunDetectedLicensesProjectionBuilder(private val configured: Boolean) : ProjectionBuilder {
    companion object {
        /** The type of the projection that contains only data stored by the scanner. */
        const val RESOLVED_TYPE = "run-detected-licenses-resolved"

        /** The type of the projection that also contains the configuration ORT applied to the findings. */
        const val CONFIGURED_TYPE = "run-detected-licenses-configured"

        /** The current version of the schema of the projection. */
        const val SCHEMA_VERSION = 2
    }

    override val type = if (configured) CONFIGURED_TYPE else RESOLVED_TYPE
    override val schemaVersion = SCHEMA_VERSION

    override suspend fun build(ortRunId: Long) {
        val table = ProjectedRunDetectedLicensesTable
        val projectionType = type
        table.deleteWhere { (table.ortRunId eq ortRunId) and (table.projectionType eq projectionType) }

        val findingCounts = if (configured) countConfiguredFindings(ortRunId) else countResolvedFindings(ortRunId)
        val subjects = getSubjects(ortRunId, findingCounts.keys.mapTo(mutableSetOf()) { it.identifierId })
        val licensesByExpression = getResolvedLicenseExpressions(ortRunId)
        val notChosenLicenses = if (configured) getNotChosenLicenses(ortRunId) else emptyMap()

        table.batchInsert(findingCounts.entries, shouldReturnGeneratedValues = false) { (key, count) ->
            val subject = subjects.getValue(key.identifierId)
            val licenses = licensesByExpression[key.expression].orEmpty()
            val hasChoices = key.status == LicenseFindingStatus.INCLUDED || key.status == LicenseFindingStatus.CURATED
            val notChosen = notChosenLicenses[key.identifierId].orEmpty().takeIf { hasChoices }.orEmpty()

            this[table.ortRunId] = ortRunId
            this[table.projectionType] = projectionType
            this[table.identifierId] = key.identifierId
            this[table.identifierType] = subject.type
            this[table.identifierNamespace] = subject.namespace
            this[table.identifierName] = subject.name
            this[table.identifierVersion] = subject.version
            this[table.purl] = subject.purl
            this[table.isProject] = subject.isProject
            this[table.excluded] = subject.excluded
            this[table.expression] = key.expression
            this[table.status] = key.status
            this[table.scannerName] = key.scannerName
            this[table.findingCount] = count
            this[table.licenses] = licenses.sorted()
            this[table.notChosenLicenses] = licenses.filter { it in notChosen }.sorted()
        }
    }

    /** The license findings of the resolved files with the scan results they come from. */
    private val resolvedLicenseFindings =
        ResolvedFilesTable.innerJoin(ResolvedLicenseFindingsTable).innerJoin(LicenseFindingsTable)
            .join(ScanResultsTable, JoinType.INNER, ResolvedLicenseFindingsTable.scanResultId, ScanResultsTable.id)

    /** Count the license findings of the resolved files of the ORT run with the given [ortRunId] as detected. */
    private fun countResolvedFindings(ortRunId: Long): Map<FindingsKey, Long> {
        val count = ResolvedLicenseFindingsTable.licenseFindingId.count()

        return resolvedLicenseFindings
            .select(ResolvedFilesTable.identifierId, LicenseFindingsTable.license, ScanResultsTable.scannerName, count)
            .where { ResolvedFilesTable.ortRunId eq ortRunId }
            .groupBy(ResolvedFilesTable.identifierId, LicenseFindingsTable.license, ScanResultsTable.scannerName)
            .associate { row ->
                val key = FindingsKey(
                    identifierId = row[ResolvedFilesTable.identifierId].value,
                    expression = row[LicenseFindingsTable.license],
                    status = LicenseFindingStatus.INCLUDED,
                    scannerName = row[ScanResultsTable.scannerName]
                )

                key to row[count]
            }
    }

    /**
     * Count the license findings of the resolved files of the ORT run with the given [ortRunId] after applying the
     * license finding curations and path excludes that ORT applied to them. ORT applies the curations first, so a
     * finding that was removed by a curation is removed, even if its file is excluded.
     */
    private fun countConfiguredFindings(ortRunId: Long): Map<FindingsKey, Long> {
        val curations = ResolvedLicenseFindingCurationsTable
        val isExcluded = exists(
            ResolvedFilePathExcludesTable.select(ResolvedFilePathExcludesTable.resolvedFileId)
                .where { ResolvedFilePathExcludesTable.resolvedFileId eq ResolvedFilesTable.id }
        ).alias("is_excluded")

        // Use a subquery for the findings, so that they can be grouped by whether their file is excluded.
        val findings = resolvedLicenseFindings
            .join(curations, JoinType.LEFT) {
                (curations.resolvedFileId eq ResolvedLicenseFindingsTable.resolvedFileId) and
                    (curations.licenseFindingId eq ResolvedLicenseFindingsTable.licenseFindingId)
            }
            .join(LicenseFindingCurationsTable, JoinType.LEFT) {
                LicenseFindingCurationsTable.id eq curations.licenseFindingCurationId
            }
            .select(
                ResolvedFilesTable.identifierId,
                LicenseFindingsTable.license,
                LicenseFindingCurationsTable.concludedLicense,
                ScanResultsTable.scannerName,
                isExcluded
            )
            .where { ResolvedFilesTable.ortRunId eq ortRunId }
            .alias("findings")

        val identifierId = findings[ResolvedFilesTable.identifierId]
        val license = findings[LicenseFindingsTable.license]
        val concludedLicense = findings[LicenseFindingCurationsTable.concludedLicense]
        val scannerName = findings[ScanResultsTable.scannerName]
        val excluded = findings[isExcluded]
        val count = license.count()

        val counts = mutableMapOf<FindingsKey, Long>()

        findings.select(identifierId, license, concludedLicense, scannerName, excluded, count)
            .groupBy(identifierId, license, concludedLicense, scannerName, excluded)
            .forEach { row ->
                val concluded: String? = row[concludedLicense]
                val status = when {
                    concluded == REMOVED_LICENSE -> LicenseFindingStatus.REMOVED
                    row[excluded] -> LicenseFindingStatus.EXCLUDED
                    concluded != null -> LicenseFindingStatus.CURATED
                    else -> LicenseFindingStatus.INCLUDED
                }

                val key = FindingsKey(
                    identifierId = row[identifierId].value,
                    expression = concluded?.takeUnless { status == LicenseFindingStatus.REMOVED } ?: row[license],
                    status = status,
                    scannerName = row[scannerName]
                )

                // Different detected licenses can be curated to the same license.
                counts.merge(key, row[count], Long::plus)
            }

        return counts
    }

    /**
     * Return the licenses of the packages and projects of the ORT run with the given [ortRunId] that are not part of
     * their effective license because of a license choice, by the ID of the identifier.
     */
    private fun getNotChosenLicenses(ortRunId: Long): Map<Long, Set<String>> =
        ResolvedNotChosenLicensesTable
            .select(ResolvedNotChosenLicensesTable.identifierId, ResolvedNotChosenLicensesTable.license)
            .where { ResolvedNotChosenLicensesTable.ortRunId eq ortRunId }
            .groupBy({ it[ResolvedNotChosenLicensesTable.identifierId].value }) {
                it[ResolvedNotChosenLicensesTable.license]
            }
            .mapValues { it.value.toSet() }

    /**
     * Return the packages and projects of the ORT run with the given [ortRunId] that have one of the given
     * [identifierIds], by the ID of their identifier. If a project is also a package of the run, it is a project,
     * which has no package URL.
     */
    private fun getSubjects(ortRunId: Long, identifierIds: Set<Long>): Map<Long, Subject> {
        val analyzerRunId = OrtRunsTable.getAnalyzerRunIdById(ortRunId)

        val excludedProjects = ProjectsAnalyzerRunsTable.innerJoin(ProjectsTable)
            .select(ProjectsTable.identifierId, ProjectsAnalyzerRunsTable.excluded)
            .where { ProjectsAnalyzerRunsTable.analyzerRunId eq analyzerRunId }
            .associate { it[ProjectsTable.identifierId].value to it[ProjectsAnalyzerRunsTable.excluded] }

        val packages = PackagesAnalyzerRunsTable.innerJoin(PackagesTable)
            .select(PackagesTable.identifierId, PackagesTable.purl, PackagesAnalyzerRunsTable.excluded)
            .where { PackagesAnalyzerRunsTable.analyzerRunId eq analyzerRunId }
            .associate { row ->
                row[PackagesTable.identifierId].value to
                    (row[PackagesTable.purl] to row[PackagesAnalyzerRunsTable.excluded])
            }

        return identifierIds.chunked(IDENTIFIER_CHUNK_SIZE).flatMap { chunk ->
            IdentifiersTable
                .select(
                    IdentifiersTable.id,
                    IdentifiersTable.type,
                    IdentifiersTable.namespace,
                    IdentifiersTable.name,
                    IdentifiersTable.version
                )
                .where { IdentifiersTable.id inList chunk }
                .map { row ->
                    val id = row[IdentifiersTable.id].value

                    id to Subject(
                        type = row[IdentifiersTable.type],
                        namespace = row[IdentifiersTable.namespace],
                        name = row[IdentifiersTable.name],
                        version = row[IdentifiersTable.version],
                        purl = packages[id]?.first.takeUnless { id in excludedProjects },
                        isProject = id in excludedProjects,
                        excluded = excludedProjects[id] ?: packages[id]?.second ?: false
                    )
                }
        }.toMap()
    }
}

/**
 * The projection of the detected licenses of an ORT run that is queried. If [configured] is true, the projection
 * contains how ORT applied the configuration of the run to the findings, see [RunDetectedLicensesProjectionBuilder].
 */
internal data class DetectedLicensesProjection(val ortRunId: Long, val configured: Boolean) {
    val type = if (configured) {
        RunDetectedLicensesProjectionBuilder.CONFIGURED_TYPE
    } else {
        RunDetectedLicensesProjectionBuilder.RESOLVED_TYPE
    }
}

/** The concluded license of a license finding curation that removes the finding. */
internal const val REMOVED_LICENSE = "NONE"

/** The number of identifiers that are read at once. */
private const val IDENTIFIER_CHUNK_SIZE = 1000

/** The properties by which the license findings of an ORT run are aggregated. */
private data class FindingsKey(
    val identifierId: Long,
    val expression: String,
    val status: LicenseFindingStatus,
    val scannerName: String
)

/** A package or project of an ORT run. */
private data class Subject(
    val type: String,
    val namespace: String,
    val name: String,
    val version: String,
    val purl: String?,
    val isProject: Boolean,
    val excluded: Boolean
)
