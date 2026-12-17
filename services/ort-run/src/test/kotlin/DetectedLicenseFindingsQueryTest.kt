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
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.LicenseFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class DetectedLicenseFindingsQueryTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    suspend fun createProjection(configured: Boolean = true) =
        DetectedLicensesTestData(dbExtension).createSampleProjection(configured)

    suspend fun findings(
        projection: DetectedLicensesProjection,
        filters: DetectedLicenseFilters = DetectedLicenseFilters(),
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT
    ) = dbExtension.db.transaction { queryDetectedLicenseFindings(projection, parameters, filters) }

    /** Return the paths of the files of the findings that match the [filters], with the name of their package. */
    suspend fun paths(projection: DetectedLicensesProjection, filters: DetectedLicenseFilters) =
        findings(projection, filters).data.map { "${it.identifier.name}:${it.path}" }.distinct()

    "queryDetectedLicenseFindings" should {
        "return the findings with the configuration that ORT applied to them" {
            val result = findings(createProjection())

            result.totalCount shouldBe 7
            result.data should containExactly(
                finding(sampleProject, "LICENSE", "MIT"),
                finding(lib1, "LICENSE", "Apache-2.0 OR MIT").copy(
                    licenses = listOf("Apache-2.0", "MIT"),
                    notChosenLicenses = listOf("Apache-2.0")
                ),
                finding(lib1, "src/a.c", "BSD-3-Clause").copy(
                    detectedExpression = "GPL-2.0-only",
                    status = LicenseFindingStatus.CURATED,
                    curation = curate("BSD-3-Clause")
                ),
                finding(lib1, "src/b.c", "LicenseRef-unknown").copy(
                    status = LicenseFindingStatus.REMOVED,
                    curation = curate("NONE")
                ),
                finding(lib1, "src/test/t.c", "MIT").copy(
                    status = LicenseFindingStatus.EXCLUDED,
                    pathExcludes = listOf(PathExclude("src/test/**", "TEST_OF"))
                ),
                finding(lib2, "LICENSE", "MIT"),
                finding(lib2, "LICENSE", "Apache-2.0 OR MIT").copy(
                    startLine = 2,
                    endLine = 3,
                    licenses = listOf("Apache-2.0", "MIT")
                )
            )
        }

        "return the findings as detected if the configuration was not applied" {
            val result = findings(createProjection(configured = false))

            result.totalCount shouldBe 7
            result.data should containExactly(
                finding(sampleProject, "LICENSE", "MIT"),
                finding(lib1, "LICENSE", "Apache-2.0 OR MIT").copy(licenses = listOf("Apache-2.0", "MIT")),
                finding(lib1, "src/a.c", "GPL-2.0-only"),
                finding(lib1, "src/b.c", "LicenseRef-unknown"),
                finding(lib1, "src/test/t.c", "MIT"),
                finding(lib2, "LICENSE", "MIT"),
                finding(lib2, "LICENSE", "Apache-2.0 OR MIT").copy(
                    startLine = 2,
                    endLine = 3,
                    licenses = listOf("Apache-2.0", "MIT")
                )
            )
        }

        "filter by status" {
            val projection = createProjection()

            suspend fun pathsWithStatus(vararg statuses: LicenseFindingStatus) =
                paths(projection, DetectedLicenseFilters(statuses = statuses.toSet()))

            pathsWithStatus(LicenseFindingStatus.INCLUDED) should
                containExactly("project:LICENSE", "lib1:LICENSE", "lib2:LICENSE")
            pathsWithStatus(LicenseFindingStatus.CURATED) should containExactly("lib1:src/a.c")
            pathsWithStatus(LicenseFindingStatus.REMOVED) should containExactly("lib1:src/b.c")
            pathsWithStatus(LicenseFindingStatus.EXCLUDED) should containExactly("lib1:src/test/t.c")
            pathsWithStatus(LicenseFindingStatus.CURATED, LicenseFindingStatus.EXCLUDED) should
                containExactly("lib1:src/a.c", "lib1:src/test/t.c")
        }

        "only match included findings by status if the configuration was not applied" {
            val projection = createProjection(configured = false)

            findings(projection, DetectedLicenseFilters(statuses = setOf(LicenseFindingStatus.INCLUDED)))
                .totalCount shouldBe 7
            findings(projection, DetectedLicenseFilters(statuses = setOf(LicenseFindingStatus.EXCLUDED)))
                .data should beEmpty()
        }

        "filter by excluded packages, package, and expression" {
            val projection = createProjection()

            findings(projection, DetectedLicenseFilters(includeExcluded = false)).totalCount shouldBe 5
            findings(projection, DetectedLicenseFilters(identifier = lib2)).totalCount shouldBe 2
            paths(projection, DetectedLicenseFilters(expression = "BSD-3-Clause")) should containExactly("lib1:src/a.c")
            paths(projection, DetectedLicenseFilters(expression = "GPL-2.0-only")) should beEmpty()
            paths(projection, DetectedLicenseFilters(expression = "LicenseRef-unknown")) should
                containExactly("lib1:src/b.c")

            paths(createProjection(configured = false), DetectedLicenseFilters(expression = "GPL-2.0-only")) should
                containExactly("lib1:src/a.c")
        }

        "filter by projects and packages" {
            val projection = createProjection()

            paths(projection, DetectedLicenseFilters(isProject = true)) should containExactly("project:LICENSE")
            paths(projection, DetectedLicenseFilters(isProject = false, expression = "MIT")) should
                containExactly("lib1:src/test/t.c", "lib2:LICENSE")
        }

        "return the scanner and the scanned provenance of each finding" {
            val projection = DetectedLicensesTestData(dbExtension).createScannersProjection()

            val result = findings(projection, DetectedLicenseFilters(identifier = lib1)).data

            result.associate { it.expression to it.scanner } shouldBe mapOf(
                "MIT" to testScanner(TEST_SCANNER),
                "Apache-2.0" to testScanner(OTHER_SCANNER)
            )
            result.map { it.provenance }.distinct() should containExactly(testScanResultProvenance)
        }

        "filter by scanner" {
            val projection = DetectedLicensesTestData(dbExtension).createScannersProjection()

            suspend fun expressions(scanner: String?) =
                findings(projection, DetectedLicenseFilters(scanner = scanner)).data
                    .map { "${it.identifier.name}:${it.expression}" }

            expressions(null) should containExactlyInAnyOrder("lib1:MIT", "lib1:Apache-2.0", "lib2:MIT")
            expressions(TEST_SCANNER) should containExactly("lib1:MIT")
            expressions(OTHER_SCANNER) should containExactlyInAnyOrder("lib1:Apache-2.0", "lib2:MIT")
            expressions("unknown") should beEmpty()
        }

        "sort the findings by the package URL, with those of projects last" {
            val projection = createProjection()

            suspend fun sorted(direction: OrderDirection) =
                findings(
                    projection,
                    DetectedLicenseFilters(expression = "MIT"),
                    ListQueryParameters(listOf(OrderField("purl", direction)))
                ).data.map { it.identifier }

            sorted(OrderDirection.ASCENDING) should containExactly(lib1, lib2, sampleProject)
            sorted(OrderDirection.DESCENDING) should containExactly(lib2, lib1, sampleProject)
        }

        "filter by license and hide licenses that were not chosen" {
            val projection = createProjection()

            paths(projection, DetectedLicenseFilters(license = "Apache-2.0")) should
                containExactly("lib1:LICENSE", "lib2:LICENSE")
            paths(projection, DetectedLicenseFilters(license = "Apache-2.0", hideNotChosen = true)) should
                containExactly("lib2:LICENSE")
            paths(projection, DetectedLicenseFilters(license = "BSD-3-Clause")) should containExactly("lib1:src/a.c")
            paths(projection, DetectedLicenseFilters(license = "GPL-2.0-only")) should beEmpty()
            findings(projection, DetectedLicenseFilters(hideNotChosen = true)).totalCount shouldBe 7
        }

        "filter by categories" {
            val projection = createProjection()

            paths(projection, DetectedLicenseFilters(uncategorized = true)) should containExactly("lib1:src/b.c")
            paths(projection, DetectedLicenseFilters(categories = setOf("copyleft"))) should beEmpty()
            findings(projection, DetectedLicenseFilters(categories = setOf("permissive"))).totalCount shouldBe 6

            val filters = DetectedLicenseFilters(categories = setOf("copyleft"))
            findings(createProjection(configured = false), filters).totalCount shouldBe 7
        }

        "match the selected license and the categories independently" {
            val testData = DetectedLicensesTestData(dbExtension)
            val run = testData.createRun(
                files = listOf(
                    TestFile(lib1, "LICENSE", listOf("GPL-2.0-only OR MIT")),
                    TestFile(lib1, "NOTICE", listOf("MIT"))
                )
            )
            testData.configure(
                run,
                classifications = ResolvedLicenseClassifications(
                    categories = setOf(ResolvedLicenseCategory("permissive"), ResolvedLicenseCategory("copyleft")),
                    categorizations = mapOf("GPL-2.0-only" to setOf("copyleft"), "MIT" to setOf("permissive"))
                )
            )
            val projection = DetectedLicensesProjection(run.ortRunId, configured = true)

            // The expression of the license file has the selected license and a license with the category.
            paths(projection, DetectedLicenseFilters(license = "MIT", categories = setOf("copyleft"))) should
                containExactly("lib1:LICENSE")
            paths(projection, DetectedLicenseFilters(license = "MIT", categories = setOf("permissive"))) should
                containExactly("lib1:LICENSE", "lib1:NOTICE")
        }

        "sort and page the findings" {
            val parameters = ListQueryParameters(
                sortFields = listOf(OrderField("expression", OrderDirection.DESCENDING)),
                limit = 2,
                offset = 1
            )

            val result = findings(createProjection(), parameters = parameters)

            result.totalCount shouldBe 7
            result.data should containExactly(
                finding(lib1, "src/test/t.c", "MIT").copy(
                    status = LicenseFindingStatus.EXCLUDED,
                    pathExcludes = listOf(PathExclude("src/test/**", "TEST_OF"))
                ),
                finding(lib2, "LICENSE", "MIT")
            )
        }

        "fail for an unsupported sort field" {
            val parameters = ListQueryParameters(sortFields = listOf(OrderField("unknown", OrderDirection.ASCENDING)))
            val projection = createProjection()

            shouldThrow<QueryParametersException> { findings(projection, parameters = parameters) }
        }
    }
})

/** Return an included finding with the given properties as the test data creates it. */
private fun finding(identifier: Identifier, path: String, expression: String) =
    DetectedLicenseFinding(
        identifier = identifier,
        path = path,
        startLine = 1,
        endLine = 2,
        score = 100f,
        sha1 = null,
        sha1git = null,
        purl = testPurl(identifier),
        scanner = testScanner(),
        provenance = testScanResultProvenance,
        subRepositoryPath = "",
        expression = expression,
        detectedExpression = expression,
        status = LicenseFindingStatus.INCLUDED,
        licenses = listOf(expression),
        notChosenLicenses = emptyList(),
        curation = null,
        pathExcludes = emptyList()
    )
