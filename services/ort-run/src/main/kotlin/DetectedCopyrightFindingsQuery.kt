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
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedCopyrightFindingMatchesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedCopyrightFindingsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedFilePathExcludesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedFilesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseExpressionLicensesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseFindingCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.LicenseFindingCurationsTable
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.utils.applyILike
import org.eclipse.apoapsis.ortserver.model.runs.CopyrightFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.DetectedCopyrightFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedCopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.services.utils.toSortOrder
import org.eclipse.apoapsis.ortserver.services.utils.toSortOrderWithNullsLast

import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.exists
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.not
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.stringLiteral
import org.jetbrains.exposed.v1.jdbc.select

private val files = ResolvedFilesTable
private val findings = ResolvedCopyrightFindingsTable
private val matches = ResolvedCopyrightFindingMatchesTable

/**
 * Return the copyright findings that ORT assigns to the packages and projects of the ORT run of the given [projection]
 * and that match the given [filters]. Like the license findings, they are read from the data stored by the workers
 * and paged by the database. The status of the findings and the license findings they are matched to are only known
 * if the configuration of the run is applied to the findings. If a [search] text is given, only the findings whose
 * statement contains it, ignoring case, are returned. The result can be sorted by "identifier", "path", and
 * "statement".
 */
internal fun queryDetectedCopyrightFindings(
    projection: DetectedLicensesProjection,
    parameters: ListQueryParameters,
    filters: DetectedCopyrightFilters,
    search: String? = null
): ListQueryResult<DetectedCopyrightFinding> {
    val query = files.innerJoin(IdentifiersTable).innerJoin(findings).innerJoin(CopyrightFindingsTable)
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
            findings.garbage,
            CopyrightFindingsTable.id,
            CopyrightFindingsTable.statement,
            CopyrightFindingsTable.startLine,
            CopyrightFindingsTable.endLine
        )
        .where {
            (files.ortRunId eq projection.ortRunId) and projection.matches(filters) and
                (search?.let { CopyrightFindingsTable.statement.applyILike(it) } ?: Op.TRUE)
        }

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

            "statement" -> query.orderBy(CopyrightFindingsTable.statement to sortOrder)

            else -> throw QueryParametersException("Unsupported field for sorting: '${orderField.name}'.")
        }
    }

    // Sort findings with the same values by their location, so that the order is deterministic and paging neither
    // repeats nor skips findings.
    query.orderBy(
        files.id to SortOrder.ASC,
        CopyrightFindingsTable.startLine to SortOrder.ASC,
        CopyrightFindingsTable.id to SortOrder.ASC
    ).applyPaging(parameters)

    val rows = query.toList()
    val fileIds = rows.map { it[files.id].value }

    val configured = projection.configured
    val pathExcludes = if (configured) getPathExcludes(fileIds) else emptyMap()
    val findingKeys = rows.map { it[files.id] to it[CopyrightFindingsTable.id] }
    val matchedExpressions = if (configured) getMatchedExpressions(findingKeys) else emptyMap()
    val purls = getPurls(projection.ortRunId, rows.map { it[files.identifierId].value })
    val scans = getScans(rows.map { it[findings.scanResultId].value })

    val copyrightFindings = rows.map { row ->
        val fileId = row[files.id].value
        val fileExcludes = pathExcludes[fileId].orEmpty()
        val expressions = matchedExpressions[fileId to row[CopyrightFindingsTable.id].value].orEmpty()

        val status = when {
            !configured -> null
            row[findings.garbage] -> CopyrightFindingStatus.GARBAGE
            fileExcludes.isNotEmpty() -> CopyrightFindingStatus.EXCLUDED
            expressions.isNotEmpty() -> CopyrightFindingStatus.MATCHED
            else -> CopyrightFindingStatus.UNMATCHED
        }

        DetectedCopyrightFinding(
            identifier = Identifier(
                type = row[IdentifiersTable.type],
                namespace = row[IdentifiersTable.namespace],
                name = row[IdentifiersTable.name],
                version = row[IdentifiersTable.version]
            ),
            path = row[files.path],
            startLine = row[CopyrightFindingsTable.startLine],
            endLine = row[CopyrightFindingsTable.endLine],
            sha1 = row[files.sha1],
            sha1git = row[files.sha1git],
            purl = purls[row[files.identifierId].value],
            scanner = scans.getValue(row[findings.scanResultId].value).scanner,
            provenance = scans.getValue(row[findings.scanResultId].value).provenance,
            subRepositoryPath = row[files.subRepositoryPath],
            statement = row[CopyrightFindingsTable.statement],
            status = status,
            matchedExpressions = expressions.distinct().sorted(),
            pathExcludes = fileExcludes
        )
    }

    return ListQueryResult(copyrightFindings, parameters, totalCount)
}

/**
 * Return a condition for whether the package or project of a file is excluded in the ORT run with the given
 * [ortRunId]. This is read from the analyzer run instead of the projection, as the projection has no rows for packages
 * and projects that have only copyright findings. Like in the projection, an identifier that is both a project and a
 * package of the run is handled as a project.
 */
private fun isExcludedSubject(ortRunId: Long): Op<Boolean> {
    val analyzerRunId = OrtRunsTable.getAnalyzerRunIdById(ortRunId) ?: return Op.FALSE

    fun projects(excluded: Boolean?) =
        ProjectsAnalyzerRunsTable.innerJoin(ProjectsTable).select(ProjectsTable.identifierId).where {
            var condition = (ProjectsAnalyzerRunsTable.analyzerRunId eq analyzerRunId) and
                (ProjectsTable.identifierId eq files.identifierId)

            excluded?.also { condition = condition and (ProjectsAnalyzerRunsTable.excluded eq it) }

            condition
        }

    val excludedPackages =
        PackagesAnalyzerRunsTable.innerJoin(PackagesTable).select(PackagesTable.identifierId).where {
            (PackagesAnalyzerRunsTable.analyzerRunId eq analyzerRunId) and
                (PackagesTable.identifierId eq files.identifierId) and (PackagesAnalyzerRunsTable.excluded eq true)
        }

    return exists(projects(excluded = true)) or (notExists(projects(excluded = null)) and exists(excludedPackages))
}

/**
 * Return a condition for whether a file belongs to a project of the ORT run with the given [ortRunId]. Like for the
 * excluded packages and projects, this is read from the analyzer run.
 */
private fun isProject(ortRunId: Long): Op<Boolean> {
    val analyzerRunId = OrtRunsTable.getAnalyzerRunIdById(ortRunId) ?: return Op.FALSE

    return exists(
        ProjectsAnalyzerRunsTable.innerJoin(ProjectsTable).select(ProjectsTable.identifierId).where {
            (ProjectsAnalyzerRunsTable.analyzerRunId eq analyzerRunId) and
                (ProjectsTable.identifierId eq files.identifierId)
        }
    )
}

/** Return a condition for the copyright findings of this projection that match the given [filters]. */
private fun DetectedLicensesProjection.matches(filters: DetectedCopyrightFilters): Op<Boolean> {
    var condition: Op<Boolean> = Op.TRUE

    if (configured && filters.statuses.isNotEmpty()) {
        condition = condition and filters.statuses.fold(Op.FALSE as Op<Boolean>) { op, status ->
            op or hasStatus(status)
        }
    }

    if (!filters.includeExcluded) condition = condition and not(isExcludedSubject(ortRunId))

    filters.isProject?.also { condition = condition and if (it) isProject(ortRunId) else not(isProject(ortRunId)) }

    filters.scanner?.also { condition = condition and isFromScanner(findings.scanResultId, it) }

    filters.identifier?.also {
        condition = condition and (IdentifiersTable.type eq it.type) and
            (IdentifiersTable.namespace eq it.namespace) and (IdentifiersTable.name eq it.name) and
            (IdentifiersTable.version eq it.version)
    }

    if (configured && (filters.license != null || filters.expression != null)) {
        condition = condition and isMatchedTo(filters.license, filters.expression)
    }

    return condition
}

/**
 * Return a condition for the copyright findings of this projection that ORT matched to a license finding whose
 * expression, after applying license finding curations, is the given [expression] and contains the given [license].
 */
private fun DetectedLicensesProjection.isMatchedTo(license: String?, expression: String?): Op<Boolean> {
    val findingCurations = ResolvedLicenseFindingCurationsTable
    val curations = LicenseFindingCurationsTable
    val expressionLicenses = ResolvedLicenseExpressionLicensesTable

    val curatedLicense = CustomFunction<String?>(
        "NULLIF",
        TextColumnType(),
        curations.concludedLicense,
        stringLiteral(REMOVED_LICENSE)
    )
    val matchedExpression =
        CustomFunction<String>("COALESCE", TextColumnType(), curatedLicense, LicenseFindingsTable.license)

    var isMatch = (matches.resolvedFileId eq findings.resolvedFileId) and
        (matches.copyrightFindingId eq findings.copyrightFindingId)

    expression?.also { isMatch = isMatch and (matchedExpression eq it) }

    license?.also {
        isMatch = isMatch and exists(
            expressionLicenses.select(expressionLicenses.license).where {
                (expressionLicenses.ortRunId eq ortRunId) and (expressionLicenses.expression eq matchedExpression) and
                    (expressionLicenses.license eq it)
            }
        )
    }

    return exists(
        matches
            .join(LicenseFindingsTable, JoinType.INNER) { LicenseFindingsTable.id eq matches.licenseFindingId }
            .join(findingCurations, JoinType.LEFT) {
                (findingCurations.resolvedFileId eq matches.licenseResolvedFileId) and
                    (findingCurations.licenseFindingId eq matches.licenseFindingId)
            }
            .join(curations, JoinType.LEFT) { curations.id eq findingCurations.licenseFindingCurationId }
            .select(matches.licenseFindingId)
            .where { isMatch }
    )
}

/**
 * Return a condition for the copyright findings with the given [status]. Like ORT, garbage is removed first, and
 * path excludes are applied to all remaining findings, no matter if they are matched to a license finding.
 */
private fun hasStatus(status: CopyrightFindingStatus): Op<Boolean> {
    val isGarbage = findings.garbage eq true

    val isExcluded = exists(
        ResolvedFilePathExcludesTable.select(ResolvedFilePathExcludesTable.resolvedFileId)
            .where { ResolvedFilePathExcludesTable.resolvedFileId eq files.id }
    )

    val isMatched = exists(
        matches.select(matches.licenseFindingId).where {
            (matches.resolvedFileId eq findings.resolvedFileId) and
                (matches.copyrightFindingId eq findings.copyrightFindingId)
        }
    )

    return when (status) {
        CopyrightFindingStatus.GARBAGE -> isGarbage
        CopyrightFindingStatus.EXCLUDED -> not(isGarbage) and isExcluded
        CopyrightFindingStatus.MATCHED -> not(isGarbage) and not(isExcluded) and isMatched
        CopyrightFindingStatus.UNMATCHED -> not(isGarbage) and not(isExcluded) and not(isMatched)
    }
}

/**
 * Return the license expressions of the license findings that ORT matched the copyright findings with the given
 * [findingKeys] to, after applying license finding curations. The keys are the IDs of the resolved file and of the
 * copyright finding, so that only the matches of the requested findings are read, not those of all findings of their
 * files.
 */
private fun getMatchedExpressions(
    findingKeys: Collection<Pair<EntityID<Long>, EntityID<Long>>>
): Map<Pair<Long, Long>, List<String>> {
    val findingCurations = ResolvedLicenseFindingCurationsTable
    val curations = LicenseFindingCurationsTable

    return matches
        .join(LicenseFindingsTable, JoinType.INNER) { LicenseFindingsTable.id eq matches.licenseFindingId }
        .join(findingCurations, JoinType.LEFT) {
            (findingCurations.resolvedFileId eq matches.licenseResolvedFileId) and
                (findingCurations.licenseFindingId eq matches.licenseFindingId)
        }
        .join(curations, JoinType.LEFT) { curations.id eq findingCurations.licenseFindingCurationId }
        .select(
            matches.resolvedFileId,
            matches.copyrightFindingId,
            LicenseFindingsTable.license,
            curations.concludedLicense
        )
        .where { (matches.resolvedFileId to matches.copyrightFindingId) inList findingKeys }
        .groupBy({ it[matches.resolvedFileId].value to it[matches.copyrightFindingId].value }) { row ->
            row.getOrNull(curations.concludedLicense)?.takeUnless { it == REMOVED_LICENSE }
                ?: row[LicenseFindingsTable.license]
        }
}
