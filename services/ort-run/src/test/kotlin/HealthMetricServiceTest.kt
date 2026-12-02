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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.dao.QueryParametersException
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.model.HealthMetricFilters
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorDetails
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorHealthMetrics
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorResult
import org.eclipse.apoapsis.ortserver.model.runs.advisor.Criticality
import org.eclipse.apoapsis.ortserver.model.runs.advisor.HealthMetric
import org.eclipse.apoapsis.ortserver.model.runs.advisor.HealthSummary
import org.eclipse.apoapsis.ortserver.model.runs.advisor.PackageHealthMetrics
import org.eclipse.apoapsis.ortserver.model.util.ComparisonOperator
import org.eclipse.apoapsis.ortserver.model.util.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class HealthMetricServiceTest : WordSpec() {
    private val dbExtension = extension(DatabaseTestExtension())

    private lateinit var fixtures: Fixtures
    private lateinit var service: HealthMetricService

    init {
        tags(Integration)

        beforeEach {
            fixtures = dbExtension.fixtures
            service = HealthMetricService(dbExtension.db)

            val packages = setOf(alpha, delta, beta, gamma).mapTo(mutableSetOf()) { id -> fixtures.generatePackage(id) }

            fixtures.createAnalyzerRun(
                projects = setOf(fixtures.getProject(project)),
                packages = packages,
                curatedPackages = packages.mapTo(mutableSetOf()) { pkg ->
                    pkg.copy(purl = curatedPurls.getValue(pkg.identifier))
                }
            )

            fixtures.createAdvisorRun(
                results = mapOf(
                    alpha to listOf(
                        advisorResult(
                            SCORECARD,
                            metrics = listOf(criticalMetric, highMetric, uncomputedMetric),
                            summary = summary(overallScore(value = 6.0))
                        ),
                        advisorResult(CROSSD, metrics = listOf(mediumMetric))
                    ),
                    beta to listOf(
                        advisorResult(SCORECARD, metrics = listOf(lowMetric), summary = summary(overallScore(9.0)))
                    ),
                    project to listOf(
                        advisorResult(
                            CROSSD,
                            metrics = listOf(highMetric),
                            summary = summary(overallScore(value = 2.0, higherIsBetter = false))
                        )
                    ),
                    delta to listOf(advisorResult(SCORECARD, summary = summary(overallScore = null))),
                    gamma to listOf(advisorResult(OSV))
                )
            )
        }

        "listForOrtRunId" should {
            "return the health data of the packages, grouped by advisor" {
                val result = service.listForOrtRunId(fixtures.ortRun.id, sortedBy("identifier"))

                result.totalCount shouldBe 4
                result.data.map { it.identifier } shouldContainExactly listOf(project, alpha, delta, beta)
                result.data[1] shouldBe PackageHealthMetrics(
                    identifier = alpha,
                    purl = CURATED_ALPHA_PURL,
                    criticalityCounts = mapOf(
                        Criticality.CRITICAL to 1,
                        Criticality.HIGH to 1,
                        Criticality.MEDIUM to 1
                    ),
                    advisorResults = listOf(
                        AdvisorHealthMetrics(AdvisorDetails(CROSSD), summary = null, metrics = listOf(mediumMetric)),
                        AdvisorHealthMetrics(
                            AdvisorDetails(SCORECARD),
                            summary = summary(overallScore(value = 6.0)),
                            metrics = listOf(criticalMetric, highMetric, uncomputedMetric)
                        )
                    )
                )
                result.data[2].advisorResults shouldContainExactly listOf(
                    AdvisorHealthMetrics(
                        AdvisorDetails(SCORECARD),
                        summary = summary(overallScore = null),
                        metrics = emptyList()
                    )
                )
                result.data[2].criticalityCounts.shouldBeEmpty()
            }

            "return the PURL of the curated package, and no PURL for a project" {
                val result = service.listForOrtRunId(fixtures.ortRun.id, sortedBy("identifier"))

                result.data.map { it.purl } shouldContainExactly listOf(
                    null,
                    CURATED_ALPHA_PURL,
                    curatedPurls.getValue(delta),
                    curatedPurls.getValue(beta)
                )
            }

            "filter by a substring of the identifier ignoring case" {
                val result = service.listForOrtRunId(
                    fixtures.ortRun.id,
                    filters = HealthMetricFilters(identifier = ilike("ALPHA"))
                )

                result.data.map { it.identifier } shouldContainExactly listOf(alpha)
            }

            "filter by a substring of the PURL ignoring case" {
                val result = service.listForOrtRunId(
                    fixtures.ortRun.id,
                    filters = HealthMetricFilters(purl = ilike("CURATED"))
                )

                result.data.map { it.identifier } shouldContainExactly listOf(alpha)
            }

            "filter a project by a substring of its identifier when filtering by PURL" {
                val result = service.listForOrtRunId(
                    fixtures.ortRun.id,
                    filters = HealthMetricFilters(purl = ilike("GRADLE::PROJ"))
                )

                result.data.map { it.identifier } shouldContainExactly listOf(project)
            }

            "leave out the results of other advisors when filtering by advisor" {
                val result = service.listForOrtRunId(
                    fixtures.ortRun.id,
                    sortedBy("identifier"),
                    HealthMetricFilters(advisors = FilterOperatorAndValue(ComparisonOperator.IN, setOf("crossd")))
                )

                result.data.map { it.identifier } shouldContainExactly listOf(project, alpha)
                result.data[1].criticalityCounts shouldBe mapOf(Criticality.MEDIUM to 1)
                result.data[1].advisorResults.map { it.advisor.name } shouldContainExactly listOf(CROSSD)
            }

            "leave out the results of excluded advisors" {
                val result = service.listForOrtRunId(
                    fixtures.ortRun.id,
                    sortedBy("identifier"),
                    HealthMetricFilters(advisors = FilterOperatorAndValue(ComparisonOperator.NOT_IN, setOf("crossd")))
                )

                result.data.map { it.identifier } shouldContainExactly listOf(alpha, delta, beta)
                result.data[0].criticalityCounts shouldBe mapOf(Criticality.CRITICAL to 1, Criticality.HIGH to 1)
                result.data[0].advisorResults.map { it.advisor.name } shouldContainExactly listOf(SCORECARD)
            }

            "sort by the worst overall score as a fraction of its scale, with packages without one last" {
                service.listForOrtRunId(fixtures.ortRun.id, sortedBy("overallScore")).data
                    .map { it.identifier } shouldContainExactly listOf(alpha, project, beta, delta)

                service.listForOrtRunId(fixtures.ortRun.id, sortedBy("overallScore", OrderDirection.DESCENDING)).data
                    .map { it.identifier } shouldContainExactly listOf(beta, project, alpha, delta)
            }

            "sort by the number of critical, then high, then medium metrics" {
                service.listForOrtRunId(fixtures.ortRun.id, sortedBy("criticalityCounts")).data
                    .map { it.identifier } shouldContainExactly listOf(delta, beta, project, alpha)

                service.listForOrtRunId(fixtures.ortRun.id, sortedBy("criticalityCounts", OrderDirection.DESCENDING))
                    .data.map { it.identifier } shouldContainExactly listOf(alpha, project, delta, beta)
            }

            "sort by the PURL, and a project by its identifier" {
                service.listForOrtRunId(fixtures.ortRun.id, sortedBy("purl")).data
                    .map { it.identifier } shouldContainExactly listOf(project, alpha, delta, beta)

                service.listForOrtRunId(fixtures.ortRun.id, sortedBy("purl", OrderDirection.DESCENDING)).data
                    .map { it.identifier } shouldContainExactly listOf(beta, delta, alpha, project)
            }

            "return the requested page and the total number of packages" {
                val result = service.listForOrtRunId(
                    fixtures.ortRun.id,
                    sortedBy("identifier").copy(limit = 2, offset = 1)
                )

                result.totalCount shouldBe 4
                result.data.map { it.identifier } shouldContainExactly listOf(alpha, delta)
            }

            "throw an exception for an unsupported sort field" {
                shouldThrow<QueryParametersException> {
                    service.listForOrtRunId(fixtures.ortRun.id, sortedBy("unknown"))
                }
            }

            "throw an exception for an unsupported sort field also for a run without an advisor run" {
                val otherRun = fixtures.createOrtRun()

                shouldThrow<QueryParametersException> {
                    service.listForOrtRunId(otherRun.id, sortedBy("unknown"))
                }
            }

            "return an empty page for a run without an advisor run" {
                val otherRun = fixtures.createOrtRun()

                val result = service.listForOrtRunId(otherRun.id)

                result.data should beEmpty()
                result.totalCount shouldBe 0
            }
        }

        "getAdvisorsForOrtRunId" should {
            "return the advisors that reported health data" {
                service.getAdvisorsForOrtRunId(fixtures.ortRun.id) shouldContainExactly listOf(CROSSD, SCORECARD)
            }

            "return no advisors for a run without an advisor run" {
                val otherRun = fixtures.createOrtRun()

                service.getAdvisorsForOrtRunId(otherRun.id) should beEmpty()
            }
        }
    }
}

private const val CROSSD = "Crossd"
private const val OSV = "OSV"
private const val SCORECARD = "Scorecard"

private const val CURATED_ALPHA_PURL = "pkg:maven/com.example/alpha-curated@1.0"

private val alpha = Identifier("Maven", "com.example", "alpha", "1.0")
private val beta = Identifier("NPM", "", "beta", "2.0")
private val delta = Identifier("Maven", "com.example", "delta", "1.0")
private val gamma = Identifier("Maven", "com.example", "gamma", "1.0")
private val project = Identifier("Gradle", "", "project", "1.0")

private val curatedPurls = mapOf(
    alpha to CURATED_ALPHA_PURL,
    beta to "pkg:npm/beta@2.0",
    delta to "pkg:maven/com.example/delta@1.0",
    gamma to "pkg:maven/com.example/gamma@1.0"
)

private fun metric(name: String, value: Double?, criticality: Criticality?) = HealthMetric(
    name = name,
    documentation = "Documentation of $name.",
    documentationLink = "https://example.com/$name",
    minValue = 0.0,
    maxValue = 10.0,
    higherIsBetter = true,
    value = value,
    referenceValue = 5.0,
    criticality = criticality,
    reason = "Reason for $name.",
    details = listOf("Details of $name.")
)

private val criticalMetric = metric("Code-Review", 0.0, Criticality.CRITICAL)
private val highMetric = metric("Maintained", 2.0, Criticality.HIGH)
private val mediumMetric = metric("Elephant-Factor", 5.0, Criticality.MEDIUM)
private val lowMetric = metric("License", 10.0, Criticality.LOW)
private val uncomputedMetric = metric("Fuzzing", null, null)

private fun overallScore(value: Double, higherIsBetter: Boolean = true) = HealthMetric(
    name = "Overall-Score",
    documentation = null,
    documentationLink = null,
    minValue = 0.0,
    maxValue = 10.0,
    higherIsBetter = higherIsBetter,
    value = value,
    referenceValue = null,
    criticality = null,
    reason = null,
    details = emptyList()
)

private fun summary(overallScore: HealthMetric?) = HealthSummary(
    overallScore = overallScore,
    analyzedAt = null,
    analyzedRevision = "revision",
    toolVersion = "1.0"
)

private fun advisorResult(
    advisorName: String,
    metrics: List<HealthMetric> = emptyList(),
    summary: HealthSummary? = null
) = AdvisorResult(
    advisorName = advisorName,
    startTime = Clock.System.now(),
    endTime = Clock.System.now(),
    issues = emptyList(),
    vulnerabilities = emptyList(),
    healthMetrics = metrics,
    healthSummary = summary
)

private fun sortedBy(field: String, direction: OrderDirection = OrderDirection.ASCENDING) =
    ListQueryParameters(sortFields = listOf(OrderField(field, direction)))

private fun ilike(value: String) = FilterOperatorAndValue(ComparisonOperator.ILIKE, value)
