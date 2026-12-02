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

import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.dao.getEntityOrNull
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorjob.AdvisorJobDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.EnvironmentDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.OrtRunIssueDao
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.dao.transactionCatching
import org.eclipse.apoapsis.ortserver.model.repositories.AdvisorRunRepository
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorResult
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorRun
import org.eclipse.apoapsis.ortserver.model.runs.advisor.HealthMetric

import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.insert

/** An implementation of [AdvisorRunRepository] that stores the advisor runs in [AdvisorRunsTable]. */
class DaoAdvisorRunRepository(private val db: Database) : AdvisorRunRepository {
    override suspend fun create(
        advisorJobId: Long,
        startTime: Instant,
        endTime: Instant,
        environment: Environment,
        config: AdvisorConfiguration,
        providerIssues: Set<Issue>,
        results: Map<Identifier, List<AdvisorResult>>
    ): AdvisorRun = db.transaction {
        val environmentDao = EnvironmentDao.getOrPut(environment)
        val advisorJobDao = AdvisorJobDao[advisorJobId]

        val advisorRunDao = AdvisorRunDao.new {
            this.advisorJob = advisorJobDao
            this.startTime = startTime
            this.endTime = endTime
            this.environment = environmentDao
        }

        createAdvisorConfiguration(advisorRunDao, config)

        // Every package rated by an advisor reports the same definitions, so remember the ones already looked up.
        val definitionIds = mutableMapOf<HealthMetric, EntityID<Long>>()
        fun getDefinitionId(metric: HealthMetric) =
            definitionIds.getOrPut(metric.withoutValues()) { HealthMetricDefinitionDao.getOrPut(metric).id }

        results.forEach { (id, advisorResults) ->
            val identifierDao = IdentifierDao.getOrPut(id)

            val advisorRunIdentifierDao = AdvisorRunIdentifierDao.new {
                this.advisorRun = advisorRunDao
                this.identifier = identifierDao
            }

            advisorResults.forEach { result ->
                val advisorResultDao = AdvisorResultDao.new {
                    this.advisorRunIdentifier = advisorRunIdentifierDao
                    this.advisorName = result.advisorName
                    this.startTime = result.startTime
                    this.endTime = result.endTime
                }

                insertVulnerabilities(advisorResultDao.id, result)

                result.healthMetrics.forEach { metric ->
                    HealthMetricsTable.insert(metric, getDefinitionId(metric), advisorResultId = advisorResultDao.id)
                }

                result.healthSummary?.let { summary ->
                    val healthSummaryId = HealthSummariesTable.insert(summary, advisorResultDao.id)

                    summary.overallScore?.let { overallScore ->
                        HealthMetricsTable.insert(
                            overallScore,
                            getDefinitionId(overallScore),
                            healthSummaryId = healthSummaryId
                        )
                    }
                }

                result.issues.forEach { issue ->
                    OrtRunIssueDao.createByIssue(
                        advisorJobDao.ortRun.id.value,
                        issue.copy(identifier = id, worker = AdvisorRunDao.ISSUE_WORKER_TYPE)
                    )
                }
            }
        }

        providerIssues.forEach { issue ->
            OrtRunIssueDao.createByIssue(
                advisorJobDao.ortRun.id.value,
                issue.copy(worker = AdvisorRunDao.ISSUE_WORKER_TYPE)
            )
        }

        advisorRunDao.mapToModel()
    }

    override suspend fun get(id: Long): AdvisorRun? =
        db.transactionCatching { AdvisorRunDao[id].mapToModel() }.getEntityOrNull()

    override suspend fun getByJobId(advisorJobId: Long): AdvisorRun? = db.transactionCatching {
        AdvisorRunDao.find { AdvisorRunsTable.advisorJobId eq advisorJobId }.firstOrNull()?.mapToModel()
    }.getEntityOrNull()
}

/**
 * Link the vulnerabilities of the given [result] to the advisor result with the given [advisorResultId] and store their
 * ratings. Vulnerabilities that are equal are stored only once, so they share a single link.
 */
private fun insertVulnerabilities(advisorResultId: EntityID<Long>, result: AdvisorResult) {
    val ratingsByVulnerabilityId = result.vulnerabilities.associate { vulnerability ->
        VulnerabilityDao.getOrPut(vulnerability).id to result.vulnerabilityRatings[vulnerability]
    }

    AdvisorResultsVulnerabilitiesTable.batchInsert(ratingsByVulnerabilityId.entries) { (vulnerabilityId, rating) ->
        this[AdvisorResultsVulnerabilitiesTable.advisorResultId] = advisorResultId
        this[AdvisorResultsVulnerabilitiesTable.vulnerabilityId] = vulnerabilityId
        this[AdvisorResultsVulnerabilitiesTable.rating] = rating
    }
}

/** Return a copy of this [HealthMetric] that keeps only the properties stored in its definition. */
private fun HealthMetric.withoutValues() =
    copy(value = null, referenceValue = null, criticality = null, reason = null, details = emptyList())

private fun createAdvisorConfiguration(
    advisorRunDao: AdvisorRunDao,
    advisorConfiguration: AdvisorConfiguration
): AdvisorConfigurationDao {
    val advisorConfigurationDao = AdvisorConfigurationDao.new {
        advisorRun = advisorRunDao
    }

    advisorConfiguration.config.forEach { (advisor, pluginConfig) ->
        pluginConfig.options.forEach { (option, value) ->
            val optionDao = AdvisorConfigurationOptionDao.getOrPut(advisor, option, value)

            AdvisorConfigurationsOptionsTable.insert {
                it[advisorConfigurationId] = advisorConfigurationDao.id
                it[advisorConfigurationOptionId] = optionDao.id
            }
        }

        pluginConfig.secrets.forEach { (secret, value) ->
            val secretDao = AdvisorConfigurationSecretDao.getOrPut(advisor, secret, value)

            AdvisorConfigurationsSecretsTable.insert {
                it[advisorConfigurationId] = advisorConfigurationDao.id
                it[advisorConfigurationSecretId] = secretDao.id
            }
        }
    }

    return advisorConfigurationDao
}
