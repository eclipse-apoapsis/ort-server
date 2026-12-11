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

import org.eclipse.apoapsis.ortserver.api.v1.model.ProcessedDeclaredLicense as ApiProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.api.v1.model.Project as ApiProject
import org.eclipse.apoapsis.ortserver.dao.QueryParametersException
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedProjectLicenseChoicesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedProjectsTable
import org.eclipse.apoapsis.ortserver.dao.utils.applyFilter
import org.eclipse.apoapsis.ortserver.dao.utils.applyILike
import org.eclipse.apoapsis.ortserver.model.runs.ProjectFilters
import org.eclipse.apoapsis.ortserver.model.util.ComparisonOperator
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult
import org.eclipse.apoapsis.ortserver.services.utils.toSortOrder
import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier

import org.jetbrains.exposed.v1.core.BooleanColumnType
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.CustomOperator
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.arrayLiteral
import org.jetbrains.exposed.v1.core.concat
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.not
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.stringLiteral
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll

/**
 * List the projects of the ORT run with the given [ortRunId] from its projection, which must have been built with the
 * [RunProjectsProjectionBuilder] before, using the given [parameters] and [filters]. The license information that ORT
 * resolved for the projects is read from the resolved projects of the run, so it is available as soon as it was
 * stored. This function must be called inside a database transaction.
 */
internal fun listProjectedRunProjects(
    ortRunId: Long,
    parameters: ListQueryParameters,
    filters: ProjectFilters
): ListQueryResult<ApiProject> {
    val table = ProjectedRunProjectsTable
    val query = table.leftJoinResolvedLicenses(ResolvedProjectsTable, table.ortRunId, table.identifierId)
        .selectAll()
        .where { (table.ortRunId eq ortRunId) and filters.toCondition() }
    val totalCount = query.count()

    parameters.sortFields.forEach { orderField ->
        val sortOrder = orderField.direction.toSortOrder()

        when (orderField.name) {
            // The ID that projects were sorted by before they were read from the projection was the one of the stored
            // project. It is still supported to not break existing requests, and sorts by the ID of the identifier.
            "id" -> query.orderBy(table.identifierId to sortOrder)

            "identifier" -> query.orderBy(
                table.identifierType to sortOrder,
                table.identifierNamespace to sortOrder,
                table.identifierName to sortOrder,
                table.identifierVersion to sortOrder
            )

            "declaredLicense" -> query.orderBy(table.processedDeclaredLicense to sortOrder)

            "definitionFilePath" -> query.orderBy(table.definitionFilePath to sortOrder)

            // Projects without an effective license come last in both directions.
            "effectiveLicense" -> query.orderBy(
                ResolvedProjectsTable.effectiveLicense to orderField.direction.toNullsLastSortOrder()
            )

            else -> throw QueryParametersException("Unsupported field for sorting: '${orderField.name}'.")
        }
    }

    // Many projects can have the same value for a sort field, and the database may return those in any order. Sort
    // them by their identifier as well, so that the order is deterministic and paging neither repeats nor skips
    // projects.
    query.orderBy(table.identifierId to SortOrder.ASC)

    query.limit(parameters.limit ?: ListQueryParameters.DEFAULT_LIMIT).offset(parameters.offset ?: 0L)

    val rows = query.toList()
    val resolvedLicenses = rows.toApiResolvedLicenses(ResolvedProjectsTable, ResolvedProjectLicenseChoicesTable)
    val projects = rows.zip(resolvedLicenses) { row, licenses -> row.toApiProject().copy(resolvedLicenses = licenses) }

    return ListQueryResult(data = projects, params = parameters, totalCount = totalCount)
}

/** Return the distinct processed declared licenses of the projected projects of the ORT run with [ortRunId]. */
internal fun queryProjectedProjectProcessedDeclaredLicenses(ortRunId: Long): List<String> {
    val license = ProjectedRunProjectsTable.processedDeclaredLicense

    return ProjectedRunProjectsTable
        .select(license)
        .withDistinct()
        .where { (ProjectedRunProjectsTable.ortRunId eq ortRunId) and license.isNotNull() }
        .mapNotNull { it[license] }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
}

/** Return the distinct unmapped declared licenses of the projected projects of the ORT run with [ortRunId]. */
internal fun queryProjectedProjectUnmappedDeclaredLicenses(ortRunId: Long): List<String> {
    val license = CustomFunction<String>("unnest", TextColumnType(), ProjectedRunProjectsTable.unmappedDeclaredLicenses)

    return ProjectedRunProjectsTable
        .select(license)
        .withDistinct()
        .where { ProjectedRunProjectsTable.ortRunId eq ortRunId }
        .map { it[license] }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
}

/** Return an expression for the identifier of a projected project in the format of ORT. */
private fun projectedIdentifier() =
    concat(
        ProjectedRunProjectsTable.identifierType,
        stringLiteral(":"),
        ProjectedRunProjectsTable.identifierNamespace,
        stringLiteral(":"),
        ProjectedRunProjectsTable.identifierName,
        stringLiteral(":"),
        ProjectedRunProjectsTable.identifierVersion
    )

private fun ProjectFilters.toCondition(): Op<Boolean> {
    var condition: Op<Boolean> = Op.TRUE

    identifier?.also {
        require(it.operator == ComparisonOperator.ILIKE || it.operator == ComparisonOperator.EQUALS) {
            "Unsupported operator for identifier filter: ${it.operator}"
        }

        condition = condition and projectedIdentifier().applyFilter(it.operator, it.value)
    }

    declaredLicense?.also {
        require(it.operator == ComparisonOperator.IN || it.operator == ComparisonOperator.NOT_IN) {
            "Unsupported operator for declared license filter: ${it.operator}"
        }

        val matches = hasDeclaredLicense(it.value)
        condition = condition and if (it.operator == ComparisonOperator.IN) matches else not(matches)
    }

    definitionFilePath?.also {
        require(it.operator == ComparisonOperator.ILIKE) {
            "Unsupported operator for definition file path filter: ${it.operator}"
        }

        condition = condition and ProjectedRunProjectsTable.definitionFilePath.applyILike(it.value)
    }

    excluded?.also { condition = condition and (ProjectedRunProjectsTable.excluded eq it) }

    return condition
}

/**
 * Return a condition that matches projects whose processed declared license or one of whose unmapped declared
 * licenses is contained in the given [licenses]. It is never NULL, so that it can be negated.
 */
private fun hasDeclaredLicense(licenses: Set<String>): Op<Boolean> {
    if (licenses.isEmpty()) return Op.FALSE

    val table = ProjectedRunProjectsTable
    val hasProcessedDeclaredLicense =
        table.processedDeclaredLicense.isNotNull() and (table.processedDeclaredLicense inList licenses)
    val hasUnmappedDeclaredLicense = CustomOperator(
        "&&",
        BooleanColumnType(),
        table.unmappedDeclaredLicenses,
        arrayLiteral(licenses.toList(), TextColumnType())
    ) eq true

    return hasProcessedDeclaredLicense or hasUnmappedDeclaredLicense
}

/** Map a row of the [ProjectedRunProjectsTable] to an [ApiProject]. */
private fun ResultRow.toApiProject() = ApiProject(
    identifier = Identifier(
        type = this[ProjectedRunProjectsTable.identifierType],
        namespace = this[ProjectedRunProjectsTable.identifierNamespace],
        name = this[ProjectedRunProjectsTable.identifierName],
        version = this[ProjectedRunProjectsTable.identifierVersion]
    ),
    cpe = this[ProjectedRunProjectsTable.cpe],
    definitionFilePath = this[ProjectedRunProjectsTable.definitionFilePath],
    authors = this[ProjectedRunProjectsTable.authors],
    declaredLicenses = this[ProjectedRunProjectsTable.declaredLicenses],
    processedDeclaredLicense = ApiProcessedDeclaredLicense(
        spdxExpression = this[ProjectedRunProjectsTable.processedDeclaredLicense],
        mappedLicenses = this[ProjectedRunProjectsTable.mappedDeclaredLicenses],
        unmappedLicenses = this[ProjectedRunProjectsTable.unmappedDeclaredLicenses].toSet()
    ),
    vcs = this[ProjectedRunProjectsTable.vcs],
    vcsProcessed = this[ProjectedRunProjectsTable.vcsProcessed],
    description = this[ProjectedRunProjectsTable.description],
    homepageUrl = this[ProjectedRunProjectsTable.homepageUrl],
    scopeNames = this[ProjectedRunProjectsTable.scopeNames],
    excluded = this[ProjectedRunProjectsTable.excluded]
)
