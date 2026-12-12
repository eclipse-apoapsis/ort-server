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

import org.eclipse.apoapsis.ortserver.api.v1.model.Package as ApiPackage
import org.eclipse.apoapsis.ortserver.api.v1.model.ProcessedDeclaredLicense as ApiProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.dao.QueryParametersException
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.utils.applyFilter
import org.eclipse.apoapsis.ortserver.dao.utils.applyILike
import org.eclipse.apoapsis.ortserver.model.runs.PackageFilters
import org.eclipse.apoapsis.ortserver.model.util.ComparisonOperator
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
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
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll

/**
 * Return a [Query] for the projected packages of the ORT run with the given [ortRunId], filtered by the given
 * [filters], and the total number of matching rows. The query is sorted and paged according to the given
 * [parameters]. The rows also contain the columns of the [ResolvedPackagesTable], which are null for packages whose
 * license information was not resolved.
 */
internal fun queryProjectedRunPackages(
    ortRunId: Long,
    parameters: ListQueryParameters,
    filters: PackageFilters
): Pair<Query, Long> {
    val table = ProjectedRunPackagesTable
    val query = table.leftJoinResolvedLicenses(ResolvedPackagesTable, table.ortRunId, table.identifierId)
        .selectAll()
        .where { (table.ortRunId eq ortRunId) and filters.toCondition() }
    val totalCount = query.count()

    val sortFields = parameters.sortFields.ifEmpty { listOf(OrderField("purl", OrderDirection.ASCENDING)) }

    sortFields.forEach { orderField ->
        val sortOrder = orderField.direction.toSortOrder()

        when (orderField.name) {
            "identifier" -> query.orderBy(
                table.identifierType to sortOrder,
                table.identifierNamespace to sortOrder,
                table.identifierName to sortOrder,
                table.identifierVersion to sortOrder
            )

            "purl" -> query.orderBy(table.purl to sortOrder)

            "processedDeclaredLicense" -> query.orderBy(table.processedDeclaredLicense to sortOrder)

            // Packages without a publication date come last in both directions.
            "publishedAt" -> query.orderBy(table.publishedAt to orderField.direction.toNullsLastSortOrder())

            // Packages without an effective license come last in both directions.
            "effectiveLicense" -> query.orderBy(
                ResolvedPackagesTable.effectiveLicense to orderField.direction.toNullsLastSortOrder()
            )

            else -> throw QueryParametersException("Unsupported field for sorting: '${orderField.name}'.")
        }
    }

    // Many packages can have the same value for a sort field, and the database may return those in any order. Sort
    // them by their identifier as well, so that the order is deterministic and paging neither repeats nor skips
    // packages.
    query.orderBy(table.identifierId to SortOrder.ASC)

    query.limit(parameters.limit ?: ListQueryParameters.DEFAULT_LIMIT).offset(parameters.offset ?: 0L)

    return query to totalCount
}

/** Return the distinct processed declared licenses of the projected packages of the ORT run with [ortRunId]. */
internal fun queryProjectedProcessedDeclaredLicenses(ortRunId: Long): List<String> {
    val license = ProjectedRunPackagesTable.processedDeclaredLicense

    return ProjectedRunPackagesTable
        .select(license)
        .withDistinct()
        .where { (ProjectedRunPackagesTable.ortRunId eq ortRunId) and license.isNotNull() }
        .mapNotNull { it[license] }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
}

/** Return the distinct unmapped declared licenses of the projected packages of the ORT run with [ortRunId]. */
internal fun queryProjectedUnmappedDeclaredLicenses(ortRunId: Long): List<String> {
    val license = CustomFunction<String>("unnest", TextColumnType(), ProjectedRunPackagesTable.unmappedDeclaredLicenses)

    return ProjectedRunPackagesTable
        .select(license)
        .withDistinct()
        .where { ProjectedRunPackagesTable.ortRunId eq ortRunId }
        .map { it[license] }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
}

/** Return an expression for the identifier of a projected package in the format of ORT. */
private fun projectedIdentifier() =
    concat(
        ProjectedRunPackagesTable.identifierType,
        stringLiteral(":"),
        ProjectedRunPackagesTable.identifierNamespace,
        stringLiteral(":"),
        ProjectedRunPackagesTable.identifierName,
        stringLiteral(":"),
        ProjectedRunPackagesTable.identifierVersion
    )

private fun PackageFilters.toCondition(): Op<Boolean> {
    val table = ProjectedRunPackagesTable
    var condition: Op<Boolean> = Op.TRUE

    identifier?.also {
        require(it.operator == ComparisonOperator.ILIKE || it.operator == ComparisonOperator.EQUALS) {
            "Unsupported operator for identifier filter: ${it.operator}"
        }

        condition = condition and projectedIdentifier().applyFilter(it.operator, it.value)
    }

    purl?.also {
        require(it.operator == ComparisonOperator.ILIKE) { "Unsupported operator for purl filter: ${it.operator}" }

        condition = condition and table.purl.applyILike(it.value)
    }

    declaredLicense?.also {
        require(it.operator == ComparisonOperator.IN || it.operator == ComparisonOperator.NOT_IN) {
            "Unsupported operator for declared license filter: ${it.operator}"
        }

        val matches = hasDeclaredLicense(it.value)
        condition = condition and if (it.operator == ComparisonOperator.IN) matches else not(matches)
    }

    isDirectDependency?.also { condition = condition and (table.isDirectDependency eq it) }

    excluded?.also { condition = condition and (table.excluded eq it) }

    return condition
}

/**
 * Return a condition that matches packages whose processed declared license or one of whose unmapped declared
 * licenses is contained in the given [licenses]. It is never NULL, so that it can be negated.
 */
private fun hasDeclaredLicense(licenses: Set<String>): Op<Boolean> {
    if (licenses.isEmpty()) return Op.FALSE

    val table = ProjectedRunPackagesTable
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

/** Map a row of the [ProjectedRunPackagesTable] to an [ApiPackage]. */
internal fun ResultRow.toApiPackage() = ApiPackage(
    identifier = Identifier(
        type = this[ProjectedRunPackagesTable.identifierType],
        namespace = this[ProjectedRunPackagesTable.identifierNamespace],
        name = this[ProjectedRunPackagesTable.identifierName],
        version = this[ProjectedRunPackagesTable.identifierVersion]
    ),
    purl = this[ProjectedRunPackagesTable.purl],
    cpe = this[ProjectedRunPackagesTable.cpe],
    authors = this[ProjectedRunPackagesTable.authors],
    declaredLicenses = this[ProjectedRunPackagesTable.declaredLicenses],
    processedDeclaredLicense = ApiProcessedDeclaredLicense(
        spdxExpression = this[ProjectedRunPackagesTable.processedDeclaredLicense],
        mappedLicenses = this[ProjectedRunPackagesTable.mappedDeclaredLicenses],
        unmappedLicenses = this[ProjectedRunPackagesTable.unmappedDeclaredLicenses].toSet()
    ),
    description = this[ProjectedRunPackagesTable.description],
    homepageUrl = this[ProjectedRunPackagesTable.homepageUrl],
    binaryArtifact = this[ProjectedRunPackagesTable.binaryArtifact],
    sourceArtifact = this[ProjectedRunPackagesTable.sourceArtifact],
    vcs = this[ProjectedRunPackagesTable.vcs],
    vcsProcessed = this[ProjectedRunPackagesTable.vcsProcessed],
    isMetadataOnly = this[ProjectedRunPackagesTable.isMetadataOnly],
    isModified = this[ProjectedRunPackagesTable.isModified],
    shortestDependencyPaths = this[ProjectedRunPackagesTable.shortestDependencyPaths],
    curations = this[ProjectedRunPackagesTable.curations],
    sourceCodeOrigins = this[ProjectedRunPackagesTable.sourceCodeOrigins],
    labels = this[ProjectedRunPackagesTable.labels],
    publishedAt = this[ProjectedRunPackagesTable.publishedAt],
    excluded = this[ProjectedRunPackagesTable.excluded]
)
