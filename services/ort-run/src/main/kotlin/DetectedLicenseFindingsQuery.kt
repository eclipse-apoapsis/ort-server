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

import org.eclipse.apoapsis.ortserver.dao.QueryParametersException
import org.eclipse.apoapsis.ortserver.dao.queries.scannerrun.toScanResultProvenance
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedFilePathExcludesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedFilesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseExpressionLicensesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseFindingCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedNotChosenLicensesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.LicenseFindingCurationDao
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.LicenseFindingCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PathExcludesTable
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.LicenseFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.runs.scanner.KnownProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.services.utils.toSortOrder
import org.eclipse.apoapsis.ortserver.services.utils.toSortOrderWithNullsLast

import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.ColumnSet
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.Expression
import org.jetbrains.exposed.v1.core.ExpressionWithColumnType
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.exists
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.not
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.stringLiteral
import org.jetbrains.exposed.v1.core.wrapAsExpression
import org.jetbrains.exposed.v1.jdbc.select

private val files = ResolvedFilesTable
private val findings = ResolvedLicenseFindingsTable
private val curations = LicenseFindingCurationsTable
private val expressionLicenses = ResolvedLicenseExpressionLicensesTable
private val notChosenLicenses = ResolvedNotChosenLicensesTable

/**
 * Return the license findings that ORT assigns to the packages and projects of the ORT run of the given [projection]
 * and that match the given [filters]. The findings are read from the data stored by the workers, as they are too many
 * to be part of the projection, and paged by the database. The projection is only used to find out which packages
 * and projects are excluded, but it defines whether the configuration of the run is applied to the findings. The
 * result can be sorted by "identifier", "path", and "expression".
 */
internal fun queryDetectedLicenseFindings(
    projection: DetectedLicensesProjection,
    parameters: ListQueryParameters,
    filters: DetectedLicenseFilters
): ListQueryResult<DetectedLicenseFinding> {
    val source = FindingsSource(projection)

    val query = source.columnSet
        .select(
            files.id,
            files.identifierId,
            files.path,
            files.sha1,
            files.sha1git,
            files.subRepositoryPath,
            findings.scanResultId,
            IdentifiersTable.type,
            IdentifiersTable.namespace,
            IdentifiersTable.name,
            IdentifiersTable.version,
            LicenseFindingsTable.id,
            LicenseFindingsTable.license,
            LicenseFindingsTable.startLine,
            LicenseFindingsTable.endLine,
            LicenseFindingsTable.score,
            *source.curationColumns.toTypedArray()
        )
        .where { (files.ortRunId eq projection.ortRunId) and source.matches(filters) }

    val totalCount = query.count()

    val sortFields = parameters.sortFields.ifEmpty {
        listOf(OrderField("identifier", OrderDirection.ASCENDING), OrderField("path", OrderDirection.ASCENDING))
    }

    sortFields.forEach { orderField ->
        val sortOrder = orderField.direction.toSortOrder()

        when (orderField.name) {
            "identifier" -> query.orderBy(
                IdentifiersTable.type to sortOrder,
                IdentifiersTable.namespace to sortOrder,
                IdentifiersTable.name to sortOrder,
                IdentifiersTable.version to sortOrder
            )

            // Projects have no package URL, so they are sorted by their identifier after the packages.
            "purl" -> query.orderBy(
                purlExpression(projection.ortRunId) to orderField.direction.toSortOrderWithNullsLast(),
                IdentifiersTable.type to sortOrder,
                IdentifiersTable.namespace to sortOrder,
                IdentifiersTable.name to sortOrder,
                IdentifiersTable.version to sortOrder
            )

            "path" -> query.orderBy(files.path to sortOrder)

            "expression" -> query.orderBy(source.expression to sortOrder)

            else -> throw QueryParametersException("Unsupported field for sorting: '${orderField.name}'.")
        }
    }

    // Sort findings with the same values by their location, so that the order is deterministic and paging neither
    // repeats nor skips findings.
    query.orderBy(
        files.id to SortOrder.ASC,
        LicenseFindingsTable.startLine to SortOrder.ASC,
        LicenseFindingsTable.id to SortOrder.ASC
    ).applyPaging(parameters)

    val rows = query.toList()

    val pathExcludes = if (projection.configured) getPathExcludes(rows.map { it[files.id].value }) else emptyMap()
    val appliedCurations = getCurations(rows.mapNotNull { it.getOrNull(curations.id)?.value })
    val purls = getPurls(projection.ortRunId, rows.map { it[files.identifierId].value })
    val scans = getScans(rows.map { it[findings.scanResultId].value })

    val detectedFindings = rows.map { row ->
        val fileExcludes = pathExcludes[row[files.id].value].orEmpty()
        val curation = row.getOrNull(curations.id)?.let { appliedCurations.getValue(it.value) }
        val detectedExpression = row[LicenseFindingsTable.license]

        val status = when {
            curation?.concludedLicense == REMOVED_LICENSE -> LicenseFindingStatus.REMOVED
            fileExcludes.isNotEmpty() -> LicenseFindingStatus.EXCLUDED
            curation != null -> LicenseFindingStatus.CURATED
            else -> LicenseFindingStatus.INCLUDED
        }

        DetectedLicenseFinding(
            identifier = Identifier(
                type = row[IdentifiersTable.type],
                namespace = row[IdentifiersTable.namespace],
                name = row[IdentifiersTable.name],
                version = row[IdentifiersTable.version]
            ),
            path = row[files.path],
            startLine = row[LicenseFindingsTable.startLine],
            endLine = row[LicenseFindingsTable.endLine],
            score = row[LicenseFindingsTable.score],
            sha1 = row[files.sha1],
            sha1git = row[files.sha1git],
            purl = purls[row[files.identifierId].value],
            scanner = scans.getValue(row[findings.scanResultId].value).scanner,
            provenance = scans.getValue(row[findings.scanResultId].value).provenance,
            subRepositoryPath = row[files.subRepositoryPath],
            expression = curation?.concludedLicense?.takeUnless { it == REMOVED_LICENSE } ?: detectedExpression,
            detectedExpression = detectedExpression,
            status = status,
            licenses = emptyList(),
            notChosenLicenses = emptyList(),
            curation = curation,
            pathExcludes = fileExcludes
        ) to row[files.identifierId].value
    }

    return ListQueryResult(detectedFindings.withLicenses(projection), parameters, totalCount)
}

/**
 * The tables the license findings of the given [projection] are read from, with the expressions that depend on
 * whether the configuration of the run is applied to the findings.
 */
private class FindingsSource(private val projection: DetectedLicensesProjection) {
    private val base = files.innerJoin(IdentifiersTable).innerJoin(findings).innerJoin(LicenseFindingsTable)

    val columnSet: ColumnSet = if (projection.configured) {
        val findingCurations = ResolvedLicenseFindingCurationsTable

        base
            .join(findingCurations, JoinType.LEFT) {
                (findingCurations.resolvedFileId eq findings.resolvedFileId) and
                    (findingCurations.licenseFindingId eq findings.licenseFindingId)
            }
            .join(curations, JoinType.LEFT) { curations.id eq findingCurations.licenseFindingCurationId }
    } else {
        base
    }

    /** The columns of the applied license finding curation, which are only available with the configuration. */
    val curationColumns: List<Expression<*>> = if (projection.configured) listOf(curations.id) else emptyList()

    /** The license expression of a finding after a license finding curation was applied. */
    val expression: ExpressionWithColumnType<String> = if (projection.configured) {
        val curatedLicense = CustomFunction<String?>(
            "NULLIF",
            TextColumnType(),
            curations.concludedLicense,
            stringLiteral(REMOVED_LICENSE)
        )

        CustomFunction("COALESCE", TextColumnType(), curatedLicense, LicenseFindingsTable.license)
    } else {
        LicenseFindingsTable.license
    }

    // The conditions for the status are never NULL, so that they can be negated.
    private val isCurated = curations.id.isNotNull()
    private val isRemoved = isCurated and (curations.concludedLicense eq REMOVED_LICENSE)
    private val isExcluded = exists(
        ResolvedFilePathExcludesTable.select(ResolvedFilePathExcludesTable.resolvedFileId)
            .where { ResolvedFilePathExcludesTable.resolvedFileId eq files.id }
    )

    /** Return a condition for the findings that match the given [filters]. */
    fun matches(filters: DetectedLicenseFilters): Op<Boolean> {
        var condition: Op<Boolean> = Op.TRUE

        if (filters.statuses.isNotEmpty()) {
            condition = condition and filters.statuses.fold(Op.FALSE as Op<Boolean>) { op, status ->
                op or hasStatus(status)
            }
        }

        if (!filters.includeExcluded) {
            val table = ProjectedRunDetectedLicensesTable

            condition = condition and notExists(
                table.select(table.identifierId).where {
                    (table.ortRunId eq projection.ortRunId) and (table.projectionType eq projection.type) and
                        (table.identifierId eq files.identifierId) and (table.excluded eq true)
                }
            )
        }

        filters.isProject?.also { isProject ->
            val table = ProjectedRunDetectedLicensesTable

            condition = condition and exists(
                table.select(table.identifierId).where {
                    (table.ortRunId eq projection.ortRunId) and (table.projectionType eq projection.type) and
                        (table.identifierId eq files.identifierId) and (table.isProject eq isProject)
                }
            )
        }

        filters.scanner?.also { condition = condition and isFromScanner(findings.scanResultId, it) }

        filters.expression?.also { condition = condition and (expression eq it) }

        filters.identifier?.also {
            condition = condition and (IdentifiersTable.type eq it.type) and
                (IdentifiersTable.namespace eq it.namespace) and (IdentifiersTable.name eq it.name) and
                (IdentifiersTable.version eq it.version)
        }

        // Like in the projection, the selected license and the categories are matched independently, so that a
        // finding is returned if its expression has the selected license and any visible license with the categories.
        filters.license?.also { selected -> condition = condition and hasLicense(filters) { it eq selected } }

        if (filters.hideNotChosen || projection.hasCategoryFilter(filters)) {
            condition = condition and hasLicense(filters) {
                if (projection.hasCategoryFilter(filters)) projection.hasCategory(it, filters) else Op.TRUE
            }
        }

        return condition
    }

    private fun hasStatus(status: LicenseFindingStatus): Op<Boolean> =
        if (projection.configured) {
            when (status) {
                LicenseFindingStatus.REMOVED -> isRemoved
                LicenseFindingStatus.EXCLUDED -> not(isRemoved) and isExcluded
                LicenseFindingStatus.CURATED -> isCurated and not(isRemoved) and not(isExcluded)
                LicenseFindingStatus.INCLUDED -> curations.id.isNull() and not(isExcluded)
            }
        } else {
            if (status == LicenseFindingStatus.INCLUDED) Op.TRUE else Op.FALSE
        }

    /**
     * Return a condition for the findings whose expression has a single license that matches the given [condition],
     * and that was chosen if not chosen licenses are hidden by the [filters].
     */
    private fun hasLicense(filters: DetectedLicenseFilters, condition: (Column<String>) -> Op<Boolean>): Op<Boolean> {
        val license = expressionLicenses.license
        var matches = (expressionLicenses.ortRunId eq projection.ortRunId) and
            (expressionLicenses.expression eq expression) and condition(license)

        if (filters.hideNotChosen && projection.configured) {
            // ORT applies license choices last, so they do not apply to findings that are removed or excluded.
            val isNotChosen = exists(
                notChosenLicenses.select(notChosenLicenses.license).where {
                    (notChosenLicenses.ortRunId eq projection.ortRunId) and
                        (notChosenLicenses.identifierId eq files.identifierId) and
                        (notChosenLicenses.license eq license)
                }
            )

            matches = matches and (isRemoved or isExcluded or not(isNotChosen))
        }

        return exists(expressionLicenses.select(license).where { matches })
    }
}

/**
 * Return the findings with the single licenses of their expressions and those that were not chosen for the package
 * or project. The findings are given with the ID of the identifier of their package or project.
 */
private fun List<Pair<DetectedLicenseFinding, Long>>.withLicenses(
    projection: DetectedLicensesProjection
): List<DetectedLicenseFinding> {
    if (isEmpty()) return emptyList()

    val licensesByExpression = expressionLicenses
        .select(expressionLicenses.expression, expressionLicenses.license)
        .where {
            (expressionLicenses.ortRunId eq projection.ortRunId) and
                (expressionLicenses.expression inList mapTo(mutableSetOf()) { it.first.expression })
        }
        .groupBy({ it[expressionLicenses.expression] }) { it[expressionLicenses.license] }

    val notChosenByIdentifier = if (projection.configured) {
        notChosenLicenses
            .select(notChosenLicenses.identifierId, notChosenLicenses.license)
            .where {
                (notChosenLicenses.ortRunId eq projection.ortRunId) and
                    (notChosenLicenses.identifierId inList mapTo(mutableSetOf()) { it.second })
            }
            .groupBy({ it[notChosenLicenses.identifierId].value }) { it[notChosenLicenses.license] }
    } else {
        emptyMap()
    }

    return map { (finding, identifierId) ->
        val licenses = licensesByExpression[finding.expression].orEmpty().sorted()
        val hasChoices = finding.status == LicenseFindingStatus.INCLUDED ||
            finding.status == LicenseFindingStatus.CURATED
        val notChosen = notChosenByIdentifier[identifierId].orEmpty().takeIf { hasChoices }.orEmpty()

        finding.copy(licenses = licenses, notChosenLicenses = licenses.filter { it in notChosen })
    }
}

/** The scanner and the scanned provenance of a scan result. */
internal class FindingScan(val scanner: ScannerDetail, val provenance: KnownProvenance)

/**
 * Return the scanners and the scanned provenances of the scan results with the given [scanResultIds], by the ID of
 * the scan result. They are loaded for the findings of a page with a single query, as the findings of a package
 * usually come from the same few scan results.
 */
internal fun getScans(scanResultIds: Collection<Long>): Map<Long, FindingScan> {
    val ids = scanResultIds.toSet()
    if (ids.isEmpty()) return emptyMap()

    val table = ScanResultsTable

    return table
        .select(
            table.id,
            table.artifactUrl,
            table.artifactHash,
            table.artifactHashAlgorithm,
            table.vcsType,
            table.vcsUrl,
            table.vcsRevision,
            table.scannerName,
            table.scannerVersion,
            table.scannerConfiguration
        )
        .where { table.id inList ids }
        .associate { row ->
            val scan = FindingScan(
                scanner = ScannerDetail(
                    name = row[table.scannerName],
                    version = row[table.scannerVersion],
                    configuration = row[table.scannerConfiguration]
                ),
                provenance = checkNotNull(row.toScanResultProvenance()) {
                    "The scan result ${row[table.id].value} has no provenance."
                }
            )

            row[table.id].value to scan
        }
}

/** Return a condition for whether the scan result with the given [scanResultId] is from the [scanner]. */
internal fun isFromScanner(scanResultId: Expression<EntityID<Long>>, scanner: String): Op<Boolean> =
    exists(
        ScanResultsTable.select(ScanResultsTable.id).where {
            (ScanResultsTable.id eq scanResultId) and (ScanResultsTable.scannerName eq scanner)
        }
    )

/**
 * Return the package URLs of the packages of the ORT run with the given [ortRunId] that have one of the given
 * [identifierIds], by the ID of their identifier. Projects have no package URL.
 */
internal fun getPurls(ortRunId: Long, identifierIds: Collection<Long>): Map<Long, String> {
    if (identifierIds.isEmpty()) return emptyMap()

    val analyzerRunId = OrtRunsTable.getAnalyzerRunIdById(ortRunId) ?: return emptyMap()

    return PackagesAnalyzerRunsTable.innerJoin(PackagesTable)
        .select(PackagesTable.identifierId, PackagesTable.purl)
        .where {
            (PackagesAnalyzerRunsTable.analyzerRunId eq analyzerRunId) and
                (PackagesTable.identifierId inList identifierIds.toSet())
        }
        .associate { it[PackagesTable.identifierId].value to it[PackagesTable.purl] }
}

/**
 * Return an expression for the package URL of the package a resolved file belongs to in the ORT run with the given
 * [ortRunId], to sort findings by it. It is NULL for the files of projects.
 */
internal fun purlExpression(ortRunId: Long): Expression<String?> {
    val analyzerRunId = OrtRunsTable.getAnalyzerRunIdById(ortRunId) ?: return Op.nullOp()

    return wrapAsExpression(
        PackagesAnalyzerRunsTable.innerJoin(PackagesTable)
            .select(PackagesTable.purl.max())
            .where {
                (PackagesAnalyzerRunsTable.analyzerRunId eq analyzerRunId) and
                    (PackagesTable.identifierId eq ResolvedFilesTable.identifierId)
            }
    )
}

/** Return the license finding curations with the given [ids] by their ID. */
private fun getCurations(ids: Collection<Long>): Map<Long, LicenseFindingCuration> =
    if (ids.isEmpty()) {
        emptyMap()
    } else {
        LicenseFindingCurationDao.find { curations.id inList ids.toSet() }.associate { it.id.value to it.mapToModel() }
    }

/** Return the path excludes that match the resolved files with the given [fileIds] by the ID of the file. */
internal fun getPathExcludes(fileIds: Collection<Long>): Map<Long, List<PathExclude>> =
    ResolvedFilePathExcludesTable.innerJoin(PathExcludesTable)
        .select(
            ResolvedFilePathExcludesTable.resolvedFileId,
            PathExcludesTable.pattern,
            PathExcludesTable.reason,
            PathExcludesTable.comment
        )
        .where { ResolvedFilePathExcludesTable.resolvedFileId inList fileIds.toSet() }
        .orderBy(PathExcludesTable.pattern)
        .groupBy({ it[ResolvedFilePathExcludesTable.resolvedFileId].value }) {
            PathExclude(it[PathExcludesTable.pattern], it[PathExcludesTable.reason], it[PathExcludesTable.comment])
        }
