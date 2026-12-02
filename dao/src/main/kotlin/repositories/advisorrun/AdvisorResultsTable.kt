/*
 * Copyright (C) 2022 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun

import org.eclipse.apoapsis.ortserver.dao.utils.transformToDatabasePrecision
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorResult
import org.eclipse.apoapsis.ortserver.model.runs.advisor.HealthMetric
import org.eclipse.apoapsis.ortserver.model.runs.advisor.HealthSummary

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.selectAll

/** A table to represent a result of an advisor for a single identifier. */
object AdvisorResultsTable : LongIdTable("advisor_results") {
    val advisorRunIdentifierId = reference("advisor_run_identifier_id", AdvisorRunsIdentifiersTable)

    val advisorName = text("advisor_name")
    val startTime = timestamp("start_time")
    val endTime = timestamp("end_time")
}

class AdvisorResultDao(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<AdvisorResultDao>(AdvisorResultsTable)

    var advisorRunIdentifier by AdvisorRunIdentifierDao referencedOn AdvisorResultsTable.advisorRunIdentifierId

    var advisorName by AdvisorResultsTable.advisorName
    var startTime by AdvisorResultsTable.startTime.transformToDatabasePrecision()
    var endTime by AdvisorResultsTable.endTime.transformToDatabasePrecision()

    fun mapToModel(
        identifierIssues: List<Issue>,
        healthMetrics: List<HealthMetric>,
        healthSummary: HealthSummary?
    ): AdvisorResult {
        val ratedVulnerabilities = VulnerabilitiesTable
            .innerJoin(AdvisorResultsVulnerabilitiesTable)
            .selectAll()
            .where { AdvisorResultsVulnerabilitiesTable.advisorResultId eq id }
            .map { row ->
                VulnerabilityDao.wrapRow(row).mapToModel() to row[AdvisorResultsVulnerabilitiesTable.rating]
            }

        return AdvisorResult(
            advisorName = advisorName,
            startTime = startTime,
            endTime = endTime,
            issues = filterResultIssues(identifierIssues),
            vulnerabilities = ratedVulnerabilities.map { (vulnerability, _) -> vulnerability },
            healthMetrics = healthMetrics,
            healthSummary = healthSummary,
            vulnerabilityRatings = ratedVulnerabilities.mapNotNull { (vulnerability, rating) ->
                rating?.let { vulnerability to it }
            }.toMap()
        )
    }

    /**
     * Filter the given [identifierIssues] for the issues belonging to this result. This is done based on the
     * assumption that the source of the issues contains the advisor name. This solution is a bit hacky, but it
     * should work if the advisors follow default conventions. Note that the primary use case is to fetch the issues
     * for a whole ORT run and not necessarily drilling this down to single advisor results.
     */
    private fun filterResultIssues(identifierIssues: List<Issue>): List<Issue> =
        identifierIssues.filter { it.source.contains(advisorName, ignoreCase = true) }
}
