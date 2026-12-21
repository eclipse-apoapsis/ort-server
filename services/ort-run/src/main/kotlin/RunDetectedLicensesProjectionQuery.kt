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
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseCategorizationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseExpressionLicensesTable
import org.eclipse.apoapsis.ortserver.dao.utils.applyILike
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicense
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseExpression
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicensePackage
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.services.utils.toSortOrder
import org.eclipse.apoapsis.ortserver.services.utils.toSortOrderWithNullsLast

import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.Expression
import org.jetbrains.exposed.v1.core.IntegerColumnType
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.concat
import org.jetbrains.exposed.v1.core.countDistinct
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.exists
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.stringLiteral
import org.jetbrains.exposed.v1.core.stringParam
import org.jetbrains.exposed.v1.core.sum
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.select

private val table = ProjectedRunDetectedLicensesTable
private val expressionLicenses = ResolvedLicenseExpressionLicensesTable

/**
 * Return the single licenses of the findings of the given [projection] that match the given [filters], with the
 * number of findings and packages they are detected in. The [license][DetectedLicenseFilters.license] of the filters
 * is ignored, so that the other licenses remain visible when a license is selected. If a [search] text is given, only
 * the licenses that contain it, ignoring case, are returned. The result can be sorted by "license", "findingCount",
 * and "packageCount".
 */
internal fun queryDetectedLicenses(
    projection: DetectedLicensesProjection,
    parameters: ListQueryParameters,
    filters: DetectedLicenseFilters,
    search: String? = null
): ListQueryResult<DetectedLicense> {
    val license = expressionLicenses.license
    val findingCount = table.findingCount.sum()
    val packageCount = table.identifierId.countDistinct()

    val query = table
        .join(expressionLicenses, JoinType.INNER) {
            (expressionLicenses.ortRunId eq table.ortRunId) and (expressionLicenses.expression eq table.expression)
        }
        .select(license, findingCount, packageCount)
        .where {
            projection.matches(filters.copy(license = null), withCategories = false) and
                isVisible(license, projection, filters) and
                (search?.let { license.applyILike(it) } ?: Op.TRUE)
        }
        .groupBy(license)

    val totalCount = query.count()

    query.applyOrder(parameters, default = "license", tieBreaker = license) { name ->
        when (name) {
            "license" -> license
            "findingCount" -> findingCount
            "packageCount" -> packageCount
            else -> null
        }
    }

    val rows = query.toList()
    val categories = if (projection.configured) {
        getCategories(projection.ortRunId, rows.map { it[license] })
    } else {
        emptyMap()
    }

    val licenses = rows.map { row ->
        DetectedLicense(
            license = row[license],
            categories = categories[row[license]].orEmpty(),
            findingCount = row[findingCount] ?: 0,
            packageCount = row[packageCount]
        )
    }

    return ListQueryResult(licenses, parameters, totalCount)
}

/**
 * Return the license expressions of the findings of the given [projection] that match the given [filters], with the
 * number of findings and packages they are detected in. The [expression][DetectedLicenseFilters.expression] of the
 * filters is ignored, so that the other expressions remain visible when an expression is selected. If a [search] text
 * is given, only the expressions that contain it, ignoring case, are returned. The result can be sorted by
 * "expression", "findingCount", and "packageCount".
 */
internal fun queryDetectedLicenseExpressions(
    projection: DetectedLicensesProjection,
    parameters: ListQueryParameters,
    filters: DetectedLicenseFilters,
    search: String? = null
): ListQueryResult<DetectedLicenseExpression> {
    val findingCount = table.findingCount.sum()
    val packageCount = table.identifierId.countDistinct()

    val query = table
        .select(table.expression, table.licenses, findingCount, packageCount)
        .where {
            projection.matches(filters.copy(expression = null)) and
                (search?.let { table.expression.applyILike(it) } ?: Op.TRUE)
        }
        .groupBy(table.expression, table.licenses)

    val totalCount = query.count()

    query.applyOrder(parameters, default = "expression", tieBreaker = table.expression) { name ->
        when (name) {
            "expression" -> table.expression
            "findingCount" -> findingCount
            "packageCount" -> packageCount
            else -> null
        }
    }

    val expressions = query.map { row ->
        DetectedLicenseExpression(
            expression = row[table.expression],
            licenses = row[table.licenses],
            findingCount = row[findingCount] ?: 0,
            packageCount = row[packageCount]
        )
    }

    return ListQueryResult(expressions, parameters, totalCount)
}

/**
 * Return the packages and projects of the given [projection] with findings that match the given [filters], with the
 * number of these findings and of their license expressions. The [identifier][DetectedLicenseFilters.identifier] of
 * the filters is ignored, so that the other packages remain visible when a package is selected. If a [search] text is
 * given, only the packages and projects whose identifier or PURL contains it, ignoring case, are returned. The result
 * can be sorted by "identifier", "purl", "findingCount", and "expressionCount".
 */
internal fun queryDetectedLicensePackages(
    projection: DetectedLicensesProjection,
    parameters: ListQueryParameters,
    filters: DetectedLicenseFilters,
    search: String? = null
): ListQueryResult<DetectedLicensePackage> {
    val findingCount = table.findingCount.sum()
    val expressionCount = table.expression.countDistinct()
    val identifierColumns = listOf(
        table.identifierType,
        table.identifierNamespace,
        table.identifierName,
        table.identifierVersion
    )
    val groupColumns = identifierColumns + listOf(table.identifierId, table.purl, table.isProject, table.excluded)
    val identifier = concat(
        table.identifierType, stringLiteral(":"),
        table.identifierNamespace, stringLiteral(":"),
        table.identifierName, stringLiteral(":"),
        table.identifierVersion
    )

    val query = table
        .select(groupColumns + listOf(findingCount, expressionCount))
        .where {
            // Projects have no PURL, so they only match by their identifier.
            projection.matches(filters.copy(identifier = null)) and
                (search?.let { identifier.applyILike(it) or table.purl.applyILike(it) } ?: Op.TRUE)
        }
        .groupBy(*groupColumns.toTypedArray())

    val totalCount = query.count()

    val sortFields = parameters.sortFields.ifEmpty { listOf(OrderField("identifier", OrderDirection.ASCENDING)) }
    sortFields.forEach { orderField ->
        val sortOrder = orderField.direction.toSortOrder()

        when (orderField.name) {
            "identifier" -> query.orderBy(*identifierColumns.map { it to sortOrder }.toTypedArray())

            // Projects have no package URL, so they are sorted by their identifier after the packages.
            "purl" -> query.orderBy(
                table.purl to orderField.direction.toSortOrderWithNullsLast(),
                *identifierColumns.map { it to sortOrder }.toTypedArray()
            )

            "findingCount" -> query.orderBy(findingCount to sortOrder)

            "expressionCount" -> query.orderBy(expressionCount to sortOrder)

            else -> throw QueryParametersException("Unsupported field for sorting: '${orderField.name}'.")
        }
    }

    query.orderBy(table.identifierId to SortOrder.ASC).applyPaging(parameters)

    val packages = query.map { row ->
        DetectedLicensePackage(
            identifier = Identifier(
                type = row[table.identifierType],
                namespace = row[table.identifierNamespace],
                name = row[table.identifierName],
                version = row[table.identifierVersion]
            ),
            purl = row[table.purl],
            isProject = row[table.isProject],
            excluded = row[table.excluded],
            findingCount = row[findingCount] ?: 0,
            expressionCount = row[expressionCount]
        )
    }

    return ListQueryResult(packages, parameters, totalCount)
}

/**
 * Return a condition for the rows of this projection that match the given [filters]. The categories are checked for
 * the row if [withCategories] is true, otherwise they have to be checked for each license of the row.
 */
private fun DetectedLicensesProjection.matches(
    filters: DetectedLicenseFilters,
    withCategories: Boolean = true
): Op<Boolean> {
    var condition = (table.ortRunId eq ortRunId) and (table.projectionType eq type)

    if (filters.statuses.isNotEmpty()) condition = condition and (table.status inList filters.statuses)
    if (!filters.includeExcluded) condition = condition and (table.excluded eq false)

    filters.isProject?.also { condition = condition and (table.isProject eq it) }
    filters.scanner?.also { condition = condition and (table.scannerName eq it) }

    filters.expression?.also { condition = condition and (table.expression eq it) }

    filters.identifier?.also {
        condition = condition and (table.identifierType eq it.type) and (table.identifierNamespace eq it.namespace) and
            (table.identifierName eq it.name) and (table.identifierVersion eq it.version)
    }

    filters.license?.also {
        var hasLicense: Op<Boolean> = arrayPosition(table.licenses, stringParam(it)).isNotNull()

        if (filters.hideNotChosen) {
            hasLicense = hasLicense and arrayPosition(table.notChosenLicenses, stringParam(it)).isNull()
        }

        condition = condition and hasLicense
    }

    // Rows without a visible license do not match, and the categories are checked for the visible licenses.
    if (withCategories && (filters.hideNotChosen || hasCategoryFilter(filters))) {
        condition = condition and exists(
            expressionLicenses.select(expressionLicenses.license).where {
                (expressionLicenses.ortRunId eq table.ortRunId) and
                    (expressionLicenses.expression eq table.expression) and
                    isVisible(expressionLicenses.license, this@matches, filters)
            }
        )
    }

    return condition
}

/** Return whether the given [filters] filter by category for this projection. */
internal fun DetectedLicensesProjection.hasCategoryFilter(filters: DetectedLicenseFilters): Boolean =
    configured && (filters.categories.isNotEmpty() || filters.uncategorized)

/**
 * Return a condition for whether the given [license] of a row of the [projection] is visible with the given [filters],
 * which means that it was chosen if not chosen licenses are hidden, and that it matches the categories.
 */
private fun isVisible(
    license: Expression<String>,
    projection: DetectedLicensesProjection,
    filters: DetectedLicenseFilters
): Op<Boolean> {
    var condition: Op<Boolean> = Op.TRUE

    if (filters.hideNotChosen) {
        condition = condition and arrayPosition(table.notChosenLicenses, license).isNull()
    }

    if (projection.hasCategoryFilter(filters)) condition = condition and projection.hasCategory(license, filters)

    return condition
}

/**
 * Return a condition for whether the given [license] has one of the categories of the given [filters] in the license
 * classifications of the ORT run of this projection.
 */
internal fun DetectedLicensesProjection.hasCategory(
    license: Expression<String>,
    filters: DetectedLicenseFilters
): Op<Boolean> {
    val categorizations = ResolvedLicenseCategorizationsTable
    val isOfLicense = (categorizations.ortRunId eq ortRunId) and (categorizations.license eq license)

    var hasCategory: Op<Boolean> = Op.FALSE

    if (filters.categories.isNotEmpty()) {
        hasCategory = exists(
            categorizations.select(categorizations.category)
                .where { isOfLicense and (categorizations.category inList filters.categories) }
        )
    }

    if (filters.uncategorized) {
        hasCategory = hasCategory or notExists(categorizations.select(categorizations.category).where { isOfLicense })
    }

    return hasCategory
}

/** Return the names of the categories of the given [licenses] of the ORT run with the given [ortRunId]. */
private fun getCategories(ortRunId: Long, licenses: Collection<String>): Map<String, Set<String>> {
    val categorizations = ResolvedLicenseCategorizationsTable

    return categorizations.select(categorizations.license, categorizations.category)
        .where { (categorizations.ortRunId eq ortRunId) and (categorizations.license inList licenses) }
        .groupBy({ it[categorizations.license] }) { it[categorizations.category] }
        .mapValues { it.value.toSet() }
}

/** Return the position of the [element] in the [array], which is NULL if the array does not contain it. */
private fun arrayPosition(array: Expression<List<String>>, element: Expression<String>) =
    CustomFunction<Int?>("array_position", IntegerColumnType(), array, element)

/**
 * Sort this query by the sort fields of the given [parameters], or by the [default] field, and apply the paging. The
 * expression for the name of a sort field is returned by [getExpression]. Rows with the same values are sorted by the
 * [tieBreaker], so that the order is deterministic and paging neither repeats nor skips rows.
 */
private fun Query.applyOrder(
    parameters: ListQueryParameters,
    default: String,
    tieBreaker: Expression<*>,
    getExpression: (String) -> Expression<*>?
) {
    val sortFields = parameters.sortFields.ifEmpty { listOf(OrderField(default, OrderDirection.ASCENDING)) }

    sortFields.forEach { orderField ->
        val expression = getExpression(orderField.name)
            ?: throw QueryParametersException("Unsupported field for sorting: '${orderField.name}'.")

        orderBy(expression to orderField.direction.toSortOrder())
    }

    orderBy(tieBreaker to SortOrder.ASC).applyPaging(parameters)
}

/** Apply the limit and offset of the given [parameters] to this query. */
internal fun Query.applyPaging(parameters: ListQueryParameters) {
    limit(parameters.limit ?: ListQueryParameters.DEFAULT_LIMIT).offset(parameters.offset ?: 0L)
}
