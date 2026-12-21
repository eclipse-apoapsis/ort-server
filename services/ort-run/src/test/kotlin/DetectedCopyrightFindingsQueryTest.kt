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
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.dao.QueryParametersException
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.testScanResultProvenance
import org.eclipse.apoapsis.ortserver.dao.test.testScanner
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.CopyrightFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.DetectedCopyrightFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedCopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class DetectedCopyrightFindingsQueryTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    suspend fun createProjection(configured: Boolean = true) =
        DetectedLicensesTestData(dbExtension).createSampleProjection(configured)

    suspend fun findings(
        projection: DetectedLicensesProjection,
        filters: DetectedCopyrightFilters = DetectedCopyrightFilters(),
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        search: String? = null
    ) = dbExtension.db.transaction { queryDetectedCopyrightFindings(projection, parameters, filters, search) }

    /** Return the statements of the findings that match the [filters]. */
    suspend fun statements(projection: DetectedLicensesProjection, filters: DetectedCopyrightFilters) =
        findings(projection, filters).data.map { it.statement }

    "queryDetectedCopyrightFindings" should {
        "return the findings with their status and the expressions they are matched to" {
            val result = findings(createProjection())

            result.totalCount shouldBe 7
            result.data should containExactly(
                finding(sampleProject, "LICENSE", "Copyright (C) Project", CopyrightFindingStatus.MATCHED, "MIT"),
                finding(lib1, "LICENSE", "Copyright (C) Lib", CopyrightFindingStatus.UNMATCHED),
                finding(lib1, "LICENSE", "Copyright garbage", CopyrightFindingStatus.GARBAGE).copy(
                    startLine = 2,
                    endLine = 2
                ),
                finding(lib1, "src/a.c", "Copyright (C) Author", CopyrightFindingStatus.MATCHED, "BSD-3-Clause"),
                finding(lib1, "src/b.c", "Copyright (C) Unknown", CopyrightFindingStatus.UNMATCHED),
                finding(lib1, "src/test/t.c", "Copyright (C) Tester", CopyrightFindingStatus.EXCLUDED, "MIT").copy(
                    pathExcludes = listOf(PathExclude("src/test/**", "TEST_OF"))
                ),
                finding(lib2, "LICENSE", "Copyright (C) Other", CopyrightFindingStatus.UNMATCHED)
            )
        }

        "return the findings without a status if the configuration was not applied" {
            val filters = DetectedCopyrightFilters(statuses = setOf(CopyrightFindingStatus.GARBAGE))

            val result = findings(createProjection(configured = false), filters)

            result.totalCount shouldBe 7
            result.data.take(2) should containExactly(
                finding(sampleProject, "LICENSE", "Copyright (C) Project", status = null),
                finding(lib1, "LICENSE", "Copyright (C) Lib", status = null)
            )
        }

        "filter by status" {
            val projection = createProjection()

            suspend fun statementsWithStatus(vararg statuses: CopyrightFindingStatus) =
                statements(projection, DetectedCopyrightFilters(statuses = statuses.toSet()))

            statementsWithStatus(CopyrightFindingStatus.MATCHED) should
                containExactly("Copyright (C) Project", "Copyright (C) Author")
            statementsWithStatus(CopyrightFindingStatus.UNMATCHED) should
                containExactly("Copyright (C) Lib", "Copyright (C) Unknown", "Copyright (C) Other")
            statementsWithStatus(CopyrightFindingStatus.GARBAGE) should containExactly("Copyright garbage")
            statementsWithStatus(CopyrightFindingStatus.EXCLUDED) should containExactly("Copyright (C) Tester")
            statementsWithStatus(CopyrightFindingStatus.GARBAGE, CopyrightFindingStatus.EXCLUDED) should
                containExactly("Copyright garbage", "Copyright (C) Tester")
        }

        "search the findings by their statement, ignoring case, together with the other filters" {
            val projection = createProjection()
            val unmatched = DetectedCopyrightFilters(statuses = setOf(CopyrightFindingStatus.UNMATCHED))

            findings(projection, search = "(c) l").data.map { it.statement } should containExactly("Copyright (C) Lib")
            findings(projection, unmatched, search = "OTHER").data.map { it.statement } should
                containExactly("Copyright (C) Other")
            findings(projection, unmatched, search = "author").data should beEmpty()
        }

        "filter by excluded packages and package" {
            val projection = createProjection()

            findings(projection, DetectedCopyrightFilters(includeExcluded = false)).totalCount shouldBe 6
            statements(projection, DetectedCopyrightFilters(identifier = lib2)) should
                containExactly("Copyright (C) Other")
        }

        "filter by projects and packages" {
            val projection = createProjection()

            statements(projection, DetectedCopyrightFilters(isProject = true)) should
                containExactly("Copyright (C) Project")
            findings(projection, DetectedCopyrightFilters(isProject = false)).totalCount shouldBe 6
        }

        "return the scanner and the scanned provenance of each finding" {
            val projection = DetectedLicensesTestData(dbExtension).createScannersProjection()

            val result = findings(projection).data

            result.associate { it.statement to it.scanner } shouldBe mapOf(
                "Copyright (C) $TEST_SCANNER" to testScanner(TEST_SCANNER),
                "Copyright (C) $OTHER_SCANNER" to testScanner(OTHER_SCANNER)
            )
            result.map { it.provenance }.distinct() should containExactly(testScanResultProvenance)
        }

        "filter by scanner" {
            val projection = DetectedLicensesTestData(dbExtension).createScannersProjection()

            statements(projection, DetectedCopyrightFilters()) should
                containExactlyInAnyOrder("Copyright (C) $TEST_SCANNER", "Copyright (C) $OTHER_SCANNER")
            statements(projection, DetectedCopyrightFilters(scanner = OTHER_SCANNER)) should
                containExactly("Copyright (C) $OTHER_SCANNER")
            statements(projection, DetectedCopyrightFilters(scanner = "unknown")) should beEmpty()
        }

        "sort the findings by the package URL, with those of projects last" {
            val projection = createProjection()

            suspend fun sorted(direction: OrderDirection) =
                findings(projection, parameters = ListQueryParameters(listOf(OrderField("purl", direction))))
                    .data.map { it.identifier }.distinct()

            sorted(OrderDirection.ASCENDING) should containExactly(lib1, lib2, sampleProject)
            sorted(OrderDirection.DESCENDING) should containExactly(lib2, lib1, sampleProject)
        }

        "hide the findings of excluded packages that have no license findings" {
            val run = DetectedLicensesTestData(dbExtension).createRun(
                files = listOf(
                    TestFile(lib1, "LICENSE", copyrights = listOf("Copyright (C) Lib")),
                    TestFile(lib2, "NOTICE", copyrights = listOf("Copyright (C) Other"))
                ),
                excluded = setOf(lib2)
            )
            val projection = DetectedLicensesProjection(run.ortRunId, configured = false)

            statements(projection, DetectedCopyrightFilters(includeExcluded = false)) should
                containExactly("Copyright (C) Lib")
            statements(projection, DetectedCopyrightFilters(includeExcluded = true)) should
                containExactly("Copyright (C) Lib", "Copyright (C) Other")
        }

        "filter by the license and expression of the license findings the findings are matched to" {
            val projection = createProjection()

            statements(projection, DetectedCopyrightFilters(license = "MIT")) should
                containExactly("Copyright (C) Project", "Copyright (C) Tester")
            statements(projection, DetectedCopyrightFilters(expression = "BSD-3-Clause")) should
                containExactly("Copyright (C) Author")
            statements(projection, DetectedCopyrightFilters(license = "BSD-3-Clause")) should
                containExactly("Copyright (C) Author")
            statements(projection, DetectedCopyrightFilters(expression = "GPL-2.0-only")) should beEmpty()
            statements(projection, DetectedCopyrightFilters(license = "MIT", expression = "BSD-3-Clause")) should
                beEmpty()
        }

        "ignore the license and expression if the configuration was not applied" {
            val filters = DetectedCopyrightFilters(license = "MIT", expression = "MIT")

            findings(createProjection(configured = false), filters).totalCount shouldBe 7
        }

        "sort and page the findings" {
            val parameters = ListQueryParameters(
                sortFields = listOf(OrderField("statement", OrderDirection.DESCENDING)),
                limit = 2,
                offset = 1
            )

            val result = findings(createProjection(), parameters = parameters)

            result.totalCount shouldBe 7
            result.data.map { it.statement } should containExactly("Copyright (C) Unknown", "Copyright (C) Tester")
        }

        "fail for an unsupported sort field" {
            val parameters = ListQueryParameters(sortFields = listOf(OrderField("unknown", OrderDirection.ASCENDING)))
            val projection = createProjection()

            shouldThrow<QueryParametersException> { findings(projection, parameters = parameters) }
        }
    }
})

/** Return a finding with the given properties as the test data creates it. */
private fun finding(
    identifier: Identifier,
    path: String,
    statement: String,
    status: CopyrightFindingStatus?,
    vararg matchedExpressions: String
) = DetectedCopyrightFinding(
    identifier = identifier,
    path = path,
    startLine = 1,
    endLine = 1,
    sha1 = null,
    sha1git = null,
    purl = testPurl(identifier),
    scanner = testScanner(),
    provenance = testScanResultProvenance,
    subRepositoryPath = "",
    statement = statement,
    status = status,
    matchedExpressions = matchedExpressions.asList(),
    pathExcludes = emptyList()
)
