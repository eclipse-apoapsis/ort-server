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

import java.util.SortedSet

import org.eclipse.apoapsis.ortserver.dao.QueryParametersException
import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.purlOrIdentifier
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorjob.AdvisorJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.AdvisorResultsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.AdvisorRunsIdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.AdvisorRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.HealthMetricDefinitionsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.HealthMetricsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.HealthSummariesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.dao.utils.applyILike
import org.eclipse.apoapsis.ortserver.dao.utils.toSortOrder
import org.eclipse.apoapsis.ortserver.model.HealthMetricFilters
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorDetails
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorHealthMetrics
import org.eclipse.apoapsis.ortserver.model.runs.advisor.Criticality
import org.eclipse.apoapsis.ortserver.model.runs.advisor.PackageHealthMetrics
import org.eclipse.apoapsis.ortserver.model.util.ComparisonOperator
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField

import org.jetbrains.exposed.v1.core.Case
import org.jetbrains.exposed.v1.core.DoubleColumnType
import org.jetbrains.exposed.v1.core.Expression
import org.jetbrains.exposed.v1.core.ExpressionWithColumnType
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.Min
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.alias
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.div
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.longLiteral
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.core.minus
import org.jetbrains.exposed.v1.core.notInList
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.core.sum
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.select

/** A service to get the project health metrics that advisors reported for the packages of a run. */
class HealthMetricService(private val db: Database) {
    /**
     * Return a page of the packages of the ORT run with the given [ortRunId] that have health data, after applying the
     * given [filters]. Supported sort fields are 'identifier', 'purl', 'criticalityCounts' and 'overallScore'.
     */
    suspend fun listForOrtRunId(
        ortRunId: Long,
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        filters: HealthMetricFilters = HealthMetricFilters()
    ): ListQueryResult<PackageHealthMetrics> = db.transaction {
        // Resolve the sort fields first, so that an unsupported one is rejected also for a run without health data.
        val orders = parameters.sortFields.flatMap { it.toOrders() }

        val advisorRunId = getAdvisorRunId(ortRunId)
            ?: return@transaction ListQueryResult(emptyList(), parameters, 0)

        val query = buildPackagesQuery(ortRunId, advisorRunId, filters)
        val totalCount = query.count()

        applySortAndPaging(query, orders, parameters)

        val packageRows = query.toList()
        val identifierIds = packageRows.map { it[IdentifiersTable.id].value }
        val advisorResultsByIdentifierId = getAdvisorResults(advisorRunId, identifierIds, filters)

        val packages = packageRows.map { row ->
            val identifier = Identifier(
                type = row[IdentifiersTable.type],
                namespace = row[IdentifiersTable.namespace],
                name = row[IdentifiersTable.name],
                version = row[IdentifiersTable.version]
            )

            PackageHealthMetrics(
                identifier = identifier,
                purl = row.getOrNull(PackagesTable.purl)?.ifEmpty { null },
                criticalityCounts = criticalityCountExpressions
                    .mapValues { (_, count) -> row[count] ?: 0L }
                    .filterValues { it > 0 }
                    .mapValues { (_, count) -> count.toInt() },
                advisorResults = advisorResultsByIdentifierId[row[IdentifiersTable.id].value].orEmpty()
            )
        }

        ListQueryResult(packages, parameters, totalCount)
    }

    /** Return the names of the advisors that reported health data for the ORT run with the given [ortRunId]. */
    suspend fun getAdvisorsForOrtRunId(ortRunId: Long): SortedSet<String> = db.transaction {
        val advisorNames = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
        val advisorRunId = getAdvisorRunId(ortRunId) ?: return@transaction advisorNames

        AdvisorRunsIdentifiersTable
            .join(
                AdvisorResultsTable,
                JoinType.INNER,
                AdvisorRunsIdentifiersTable.id,
                AdvisorResultsTable.advisorRunIdentifierId
            )
            .join(HealthMetricsTable, JoinType.LEFT, AdvisorResultsTable.id, HealthMetricsTable.advisorResultId)
            .join(HealthSummariesTable, JoinType.LEFT, AdvisorResultsTable.id, HealthSummariesTable.advisorResultId)
            .select(AdvisorResultsTable.advisorName)
            .withDistinct()
            .where { (AdvisorRunsIdentifiersTable.advisorRunId eq advisorRunId) and hasHealthData() }
            .mapTo(advisorNames) { it[AdvisorResultsTable.advisorName] }
    }
}

/** The number of metrics of a package for each criticality. */
private val criticalityCountExpressions = Criticality.entries.associateWith { criticality ->
    Case()
        .When(HealthMetricsTable.criticality eq criticality, longLiteral(1))
        .Else(longLiteral(0))
        .sum()
}

/** The overall scores of the summaries, which are stored in the same table as the metrics. */
private val overallScores = HealthMetricsTable.alias("overall_scores")

/**
 * The worst overall score of a package, as the lowest fraction of its scale, turned around for scores where lower is
 * better. Advisors rate on different scales, so the scores can only be compared this way. A score without a value or
 * without both bounds of its scale is null and is not taken into account.
 */
private val worstOverallScore: ExpressionWithColumnType<Double?> = run {
    val value = overallScores[HealthMetricsTable.value]
    val minValue = HealthMetricDefinitionsTable.minValue
    val maxValue = HealthMetricDefinitionsTable.maxValue
    val range = maxValue - minValue

    val fraction = Case()
        .When(
            (maxValue greater minValue) and (HealthMetricDefinitionsTable.higherIsBetter eq false),
            (maxValue - value) / range
        )
        .When(maxValue greater minValue, (value - minValue) / range)
        .Else(Op.nullOp())

    Min(fraction, DoubleColumnType())
}

/**
 * The PURL of a package, or the identifier of a project, which has no PURL. The PURL filter and sorting use it, like
 * they do for issues and rule violations.
 */
private val purlOrProjectIdentifier = purlOrIdentifier(PackagesTable.purl, IdentifiersTable.coordinates)

/** Return the ID of the advisor run of the ORT run with the given [ortRunId], or null if it has none. */
private fun getAdvisorRunId(ortRunId: Long): Long? =
    AdvisorJobsTable
        .join(AdvisorRunsTable, JoinType.INNER, AdvisorJobsTable.id, AdvisorRunsTable.advisorJobId)
        .select(AdvisorRunsTable.id)
        .where { AdvisorJobsTable.ortRunId eq ortRunId }
        .firstOrNull()
        ?.get(AdvisorRunsTable.id)
        ?.value

/** A condition for the advisor results that have at least one metric or a summary. */
private fun hasHealthData(): Op<Boolean> = HealthMetricsTable.id.isNotNull() or HealthSummariesTable.id.isNotNull()

/** A condition for the advisor results that pass the advisors filter of these [filters], or null if there is none. */
private fun HealthMetricFilters.advisorsCondition(): Op<Boolean>? =
    advisors?.let { filter ->
        // Plugin IDs are case-insensitive, so the advisor names are compared ignoring case.
        val advisorNames = filter.value.map { it.lowercase() }
        when (filter.operator) {
            ComparisonOperator.IN -> AdvisorResultsTable.advisorName.lowerCase() inList advisorNames
            else -> AdvisorResultsTable.advisorName.lowerCase() notInList advisorNames
        }
    }

/**
 * Build a query with one row per package of the advisor run with the given [advisorRunId] that has health data after
 * applying the given [filters]. Each row has the identifier, the package URL, the number of metrics for each
 * criticality, and the worst overall score of the package.
 */
private fun buildPackagesQuery(ortRunId: Long, advisorRunId: Long, filters: HealthMetricFilters): Query {
    val query = AdvisorRunsIdentifiersTable
        .join(
            AdvisorResultsTable,
            JoinType.INNER,
            AdvisorRunsIdentifiersTable.id,
            AdvisorResultsTable.advisorRunIdentifierId
        )
        .join(IdentifiersTable, JoinType.INNER, AdvisorRunsIdentifiersTable.identifierId, IdentifiersTable.id)
        .join(
            ResolvedPackagesTable,
            JoinType.LEFT,
            AdvisorRunsIdentifiersTable.identifierId,
            ResolvedPackagesTable.identifierId
        ) { ResolvedPackagesTable.ortRunId eq ortRunId }
        .join(PackagesTable, JoinType.LEFT, ResolvedPackagesTable.curatedPackageId, PackagesTable.id)
        .join(HealthMetricsTable, JoinType.LEFT, AdvisorResultsTable.id, HealthMetricsTable.advisorResultId)
        .join(HealthSummariesTable, JoinType.LEFT, AdvisorResultsTable.id, HealthSummariesTable.advisorResultId)
        .join(overallScores, JoinType.LEFT, HealthSummariesTable.id, overallScores[HealthMetricsTable.healthSummaryId])
        .join(
            HealthMetricDefinitionsTable,
            JoinType.LEFT,
            overallScores[HealthMetricsTable.healthMetricDefinitionId],
            HealthMetricDefinitionsTable.id
        )
        .select(
            listOf(
                IdentifiersTable.id,
                IdentifiersTable.type,
                IdentifiersTable.namespace,
                IdentifiersTable.name,
                IdentifiersTable.version,
                PackagesTable.purl,
                worstOverallScore
            ) + criticalityCountExpressions.values
        )
        .where { (AdvisorRunsIdentifiersTable.advisorRunId eq advisorRunId) and hasHealthData() }
        .groupBy(
            IdentifiersTable.id,
            IdentifiersTable.type,
            IdentifiersTable.namespace,
            IdentifiersTable.name,
            IdentifiersTable.version,
            PackagesTable.purl
        )

    filters.advisorsCondition()?.let { condition -> query.andWhere { condition } }

    filters.identifier?.let { filter ->
        require(filter.operator == ComparisonOperator.ILIKE) {
            "Unsupported operator for identifier filter: ${filter.operator}"
        }

        query.andWhere { IdentifiersTable.coordinates.applyILike(filter.value) }
    }

    filters.purl?.let { filter ->
        require(filter.operator == ComparisonOperator.ILIKE) {
            "Unsupported operator for PURL filter: ${filter.operator}"
        }

        query.andWhere { purlOrProjectIdentifier.applyILike(filter.value) }
    }

    return query
}

/**
 * Return the expressions and sort orders to sort by for this [OrderField], or throw a [QueryParametersException] if the
 * field is not supported.
 */
private fun OrderField.toOrders(): List<Pair<Expression<*>, SortOrder>> {
    val sortOrder = direction.toSortOrder()

    // Packages without an overall score come last in both directions.
    val nullsLastSortOrder = when (direction) {
        OrderDirection.ASCENDING -> SortOrder.ASC_NULLS_LAST
        OrderDirection.DESCENDING -> SortOrder.DESC_NULLS_LAST
    }

    return when (name) {
        "identifier" -> listOf(
            IdentifiersTable.type to sortOrder,
            IdentifiersTable.namespace to sortOrder,
            IdentifiersTable.name to sortOrder,
            IdentifiersTable.version to sortOrder
        )

        "purl" -> listOf(purlOrProjectIdentifier to sortOrder)

        "criticalityCounts" -> listOf(
            criticalityCountExpressions.getValue(Criticality.CRITICAL) to sortOrder,
            criticalityCountExpressions.getValue(Criticality.HIGH) to sortOrder,
            criticalityCountExpressions.getValue(Criticality.MEDIUM) to sortOrder
        )

        "overallScore" -> listOf(worstOverallScore to nullsLastSortOrder)

        else -> throw QueryParametersException("Unsupported field for sorting: '$name'.")
    }
}

/** Apply the given [orders], then the limit and offset of the given [parameters] to the given [query]. */
private fun applySortAndPaging(
    query: Query,
    orders: List<Pair<Expression<*>, SortOrder>>,
    parameters: ListQueryParameters
) {
    query.orderBy(*orders.toTypedArray())

    query.orderBy(
        IdentifiersTable.type to SortOrder.ASC,
        IdentifiersTable.namespace to SortOrder.ASC,
        IdentifiersTable.name to SortOrder.ASC,
        IdentifiersTable.version to SortOrder.ASC
    )

    query.limit(parameters.limit ?: ListQueryParameters.DEFAULT_LIMIT).offset(parameters.offset ?: 0L)
}

/**
 * Return the advisor results with health data of the packages with the given [identifierIds] in the advisor run with
 * the given [advisorRunId] that pass the advisors filter of the given [filters], by identifier ID. The results of a
 * package are ordered by advisor name.
 */
private fun getAdvisorResults(
    advisorRunId: Long,
    identifierIds: List<Long>,
    filters: HealthMetricFilters
): Map<Long, List<AdvisorHealthMetrics>> {
    if (identifierIds.isEmpty()) return emptyMap()

    val query = AdvisorRunsIdentifiersTable
        .join(
            AdvisorResultsTable,
            JoinType.INNER,
            AdvisorRunsIdentifiersTable.id,
            AdvisorResultsTable.advisorRunIdentifierId
        )
        .select(AdvisorResultsTable.id, AdvisorResultsTable.advisorName, AdvisorRunsIdentifiersTable.identifierId)
        .where {
            (AdvisorRunsIdentifiersTable.advisorRunId eq advisorRunId) and
                (AdvisorRunsIdentifiersTable.identifierId inList identifierIds)
        }
        .orderBy(AdvisorResultsTable.advisorName.lowerCase() to SortOrder.ASC)

    filters.advisorsCondition()?.let { condition -> query.andWhere { condition } }

    val advisorResultRows = query.toList()
    val advisorResultIds = advisorResultRows.map { it[AdvisorResultsTable.id].value }
    val metricsByAdvisorResultId = HealthMetricsTable.getByAdvisorResultIds(advisorResultIds)
    val summariesByAdvisorResultId = HealthSummariesTable.getByAdvisorResultIds(advisorResultIds)

    return advisorResultRows.mapNotNull { row ->
        val advisorResultId = row[AdvisorResultsTable.id].value
        val metrics = metricsByAdvisorResultId[advisorResultId].orEmpty()
        val summary = summariesByAdvisorResultId[advisorResultId]

        if (metrics.isEmpty() && summary == null) return@mapNotNull null

        row[AdvisorRunsIdentifiersTable.identifierId].value to AdvisorHealthMetrics(
            advisor = AdvisorDetails(row[AdvisorResultsTable.advisorName]),
            summary = summary,
            metrics = metrics
        )
    }.groupBy({ it.first }, { it.second })
}
