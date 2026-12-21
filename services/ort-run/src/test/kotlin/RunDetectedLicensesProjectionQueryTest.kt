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
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicense
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseExpression
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFilters
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicensePackage
import org.eclipse.apoapsis.ortserver.model.runs.LicenseFindingStatus
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection
import org.eclipse.apoapsis.ortserver.model.util.OrderField
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class RunDetectedLicensesProjectionQueryTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    suspend fun createProjection(configured: Boolean = true) =
        DetectedLicensesTestData(dbExtension).createSampleProjection(configured)

    suspend fun licenses(
        projection: DetectedLicensesProjection,
        filters: DetectedLicenseFilters = DetectedLicenseFilters(),
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        search: String? = null
    ) = dbExtension.db.transaction { queryDetectedLicenses(projection, parameters, filters, search) }

    suspend fun expressions(
        projection: DetectedLicensesProjection,
        filters: DetectedLicenseFilters = DetectedLicenseFilters(),
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        search: String? = null
    ) = dbExtension.db.transaction { queryDetectedLicenseExpressions(projection, parameters, filters, search) }

    suspend fun packages(
        projection: DetectedLicensesProjection,
        filters: DetectedLicenseFilters = DetectedLicenseFilters(),
        parameters: ListQueryParameters = ListQueryParameters.DEFAULT,
        search: String? = null
    ) = dbExtension.db.transaction { queryDetectedLicensePackages(projection, parameters, filters, search) }

    "queryDetectedLicenses" should {
        "return the single licenses with the number of findings and packages" {
            val result = licenses(createProjection())

            result.totalCount shouldBe 4
            result.data should containExactly(
                DetectedLicense("Apache-2.0", permissive, findingCount = 2, packageCount = 2),
                DetectedLicense("BSD-3-Clause", permissive, findingCount = 1, packageCount = 1),
                DetectedLicense("LicenseRef-unknown", emptySet(), findingCount = 1, packageCount = 1),
                DetectedLicense("MIT", permissive, findingCount = 5, packageCount = 3)
            )
        }

        "return the detected licenses without categories if the configuration was not applied" {
            val filters = DetectedLicenseFilters(categories = setOf("copyleft"), uncategorized = true)

            licenses(createProjection(configured = false), filters).data should containExactly(
                DetectedLicense("Apache-2.0", emptySet(), findingCount = 2, packageCount = 2),
                DetectedLicense("GPL-2.0-only", emptySet(), findingCount = 1, packageCount = 1),
                DetectedLicense("LicenseRef-unknown", emptySet(), findingCount = 1, packageCount = 1),
                DetectedLicense("MIT", emptySet(), findingCount = 5, packageCount = 3)
            )
        }

        "filter by projects and packages" {
            val projection = createProjection()

            licenses(projection, DetectedLicenseFilters(isProject = true)).data.map { it.license } should
                containExactly("MIT")
            licenses(projection, DetectedLicenseFilters(isProject = false)).data.map { it.packageCount }.max() shouldBe
                2
        }

        "filter by scanner" {
            val projection = DetectedLicensesTestData(dbExtension).createScannersProjection()

            licenses(projection).data should containExactly(
                DetectedLicense("Apache-2.0", emptySet(), findingCount = 1, packageCount = 1),
                DetectedLicense("MIT", emptySet(), findingCount = 2, packageCount = 2)
            )
            licenses(projection, DetectedLicenseFilters(scanner = TEST_SCANNER)).data should containExactly(
                DetectedLicense("MIT", emptySet(), findingCount = 1, packageCount = 1)
            )
            expressions(projection, DetectedLicenseFilters(scanner = OTHER_SCANNER)).data.map { it.expression } should
                containExactlyInAnyOrder("Apache-2.0", "MIT")
            packages(projection, DetectedLicenseFilters(scanner = TEST_SCANNER)).data.map { it.identifier } should
                containExactly(lib1)
            packages(projection, DetectedLicenseFilters(scanner = "unknown")).data should beEmpty()
        }

        "filter by status and excluded packages" {
            val filters = DetectedLicenseFilters(
                statuses = setOf(LicenseFindingStatus.INCLUDED, LicenseFindingStatus.CURATED),
                includeExcluded = false
            )

            licenses(createProjection(), filters).data should containExactly(
                DetectedLicense("Apache-2.0", permissive, findingCount = 1, packageCount = 1),
                DetectedLicense("BSD-3-Clause", permissive, findingCount = 1, packageCount = 1),
                DetectedLicense("MIT", permissive, findingCount = 2, packageCount = 2)
            )
        }

        "not count findings for licenses that were not chosen if they are hidden" {
            val result = licenses(createProjection(), DetectedLicenseFilters(hideNotChosen = true))

            result.data.first() shouldBe DetectedLicense("Apache-2.0", permissive, findingCount = 1, packageCount = 1)
            result.data.last() shouldBe DetectedLicense("MIT", permissive, findingCount = 5, packageCount = 3)
        }

        "filter by categories" {
            val projection = createProjection()

            licenses(projection, DetectedLicenseFilters(categories = setOf("copyleft"))).data should beEmpty()
            licenses(projection, DetectedLicenseFilters(categories = setOf("copyleft", "permissive"))).data
                .map { it.license } should containExactly("Apache-2.0", "BSD-3-Clause", "MIT")
            licenses(projection, DetectedLicenseFilters(uncategorized = true)).data
                .map { it.license } should containExactly("LicenseRef-unknown")
            licenses(projection, DetectedLicenseFilters(categories = setOf("copyleft"), uncategorized = true)).data
                .map { it.license } should containExactly("LicenseRef-unknown")
        }

        "filter by the selected expression and package, but not by the selected license" {
            val projection = createProjection()

            licenses(projection, DetectedLicenseFilters(license = "BSD-3-Clause")).totalCount shouldBe 4
            licenses(projection, DetectedLicenseFilters(expression = "MIT")).data should containExactly(
                DetectedLicense("MIT", permissive, findingCount = 3, packageCount = 3)
            )
            licenses(projection, DetectedLicenseFilters(identifier = lib2)).data should containExactly(
                DetectedLicense("Apache-2.0", permissive, findingCount = 1, packageCount = 1),
                DetectedLicense("MIT", permissive, findingCount = 2, packageCount = 1)
            )
        }

        "search the licenses by name, ignoring case, together with the other filters" {
            val projection = createProjection()

            licenses(projection, search = "mit") should {
                it.totalCount shouldBe 1
                it.data.map { license -> license.license } should containExactly("MIT")
            }
            licenses(projection, DetectedLicenseFilters(uncategorized = true), search = "I").data
                .map { it.license } should containExactly("LicenseRef-unknown")
        }

        "sort and page the licenses" {
            val parameters = ListQueryParameters(
                sortFields = listOf(OrderField("findingCount", OrderDirection.DESCENDING)),
                limit = 2,
                offset = 1
            )

            val result = licenses(createProjection(), parameters = parameters)

            result.totalCount shouldBe 4
            result.data.map { it.license } should containExactly("Apache-2.0", "BSD-3-Clause")
        }

        "fail for an unsupported sort field" {
            val parameters = ListQueryParameters(sortFields = listOf(OrderField("unknown", OrderDirection.ASCENDING)))
            val projection = createProjection()

            shouldThrow<QueryParametersException> { licenses(projection, parameters = parameters) }
        }
    }

    "queryDetectedLicenseExpressions" should {
        "return the expressions with the number of findings and packages" {
            val result = expressions(createProjection())

            result.totalCount shouldBe 4
            result.data should containExactly(
                DetectedLicenseExpression("Apache-2.0 OR MIT", listOf("Apache-2.0", "MIT"), 2, 2),
                DetectedLicenseExpression("BSD-3-Clause", listOf("BSD-3-Clause"), 1, 1),
                DetectedLicenseExpression("LicenseRef-unknown", listOf("LicenseRef-unknown"), 1, 1),
                DetectedLicenseExpression("MIT", listOf("MIT"), 3, 3)
            )
        }

        "return the detected expressions if the configuration was not applied" {
            expressions(createProjection(configured = false)).data.map { it.expression } should containExactly(
                "Apache-2.0 OR MIT",
                "GPL-2.0-only",
                "LicenseRef-unknown",
                "MIT"
            )
        }

        "filter by the selected license" {
            val projection = createProjection()
            val expression = "Apache-2.0 OR MIT"
            val licenses = listOf("Apache-2.0", "MIT")

            expressions(projection, DetectedLicenseFilters(license = "Apache-2.0")).data should containExactly(
                DetectedLicenseExpression(expression, licenses, findingCount = 2, packageCount = 2)
            )

            val filters = DetectedLicenseFilters(license = "Apache-2.0", hideNotChosen = true)
            expressions(projection, filters).data should containExactly(
                DetectedLicenseExpression(expression, licenses, findingCount = 1, packageCount = 1)
            )
        }

        "filter by the categories of the licenses that are not hidden" {
            val projection = createProjection()

            expressions(projection, DetectedLicenseFilters(uncategorized = true)).data
                .map { it.expression } should containExactly("LicenseRef-unknown")
            expressions(projection, DetectedLicenseFilters(categories = setOf("permissive"), hideNotChosen = true)).data
                .map { it.expression } should containExactly("Apache-2.0 OR MIT", "BSD-3-Clause", "MIT")
        }

        "filter by status, excluded packages, and package, but not by the selected expression" {
            val projection = createProjection()
            val filters = DetectedLicenseFilters(
                statuses = setOf(LicenseFindingStatus.EXCLUDED, LicenseFindingStatus.REMOVED),
                includeExcluded = false,
                identifier = lib1,
                expression = "BSD-3-Clause"
            )

            expressions(projection, filters).data should containExactly(
                DetectedLicenseExpression("LicenseRef-unknown", listOf("LicenseRef-unknown"), 1, 1),
                DetectedLicenseExpression("MIT", listOf("MIT"), 1, 1)
            )
        }

        "search the expressions by name, ignoring case" {
            expressions(createProjection(), search = "or").data.map { it.expression } should
                containExactly("Apache-2.0 OR MIT")
        }

        "sort and page the expressions" {
            val parameters = ListQueryParameters(
                sortFields = listOf(
                    OrderField("packageCount", OrderDirection.DESCENDING),
                    OrderField("expression", OrderDirection.DESCENDING)
                ),
                limit = 3
            )

            val result = expressions(createProjection(), parameters = parameters)

            result.totalCount shouldBe 4
            result.data.map { it.expression } should containExactly("MIT", "Apache-2.0 OR MIT", "LicenseRef-unknown")
        }
    }

    "queryDetectedLicensePackages" should {
        "return the packages and projects with the number of findings and expressions" {
            val result = packages(createProjection())

            result.totalCount shouldBe 3
            result.data should containExactly(
                DetectedLicensePackage(sampleProject, null, isProject = true, excluded = false, 1, 1),
                DetectedLicensePackage(lib1, LIB1_PURL, isProject = false, excluded = false, 4, 4),
                DetectedLicensePackage(lib2, LIB2_PURL, isProject = false, excluded = true, 2, 2)
            )
        }

        "filter by status, excluded packages, license, and expression, but not by the selected package" {
            val projection = createProjection()

            packages(projection, DetectedLicenseFilters(includeExcluded = false, identifier = lib2)).data
                .map { it.identifier } should containExactly(sampleProject, lib1)
            packages(projection, DetectedLicenseFilters(statuses = setOf(LicenseFindingStatus.EXCLUDED))).data should
                containExactly(DetectedLicensePackage(lib1, LIB1_PURL, isProject = false, excluded = false, 1, 1))
            packages(projection, DetectedLicenseFilters(license = "Apache-2.0", hideNotChosen = true)).data
                .map { it.identifier } should containExactly(lib2)
            packages(projection, DetectedLicenseFilters(expression = "MIT")).data
                .map { it.identifier } should containExactly(sampleProject, lib1, lib2)
            packages(projection, DetectedLicenseFilters(uncategorized = true)).data
                .map { it.identifier } should containExactly(lib1)
        }

        "filter by projects and packages" {
            val projection = createProjection()

            packages(projection, DetectedLicenseFilters(isProject = true)).data.map { it.identifier } should
                containExactly(sampleProject)
            packages(projection, DetectedLicenseFilters(isProject = false)).data.map { it.identifier } should
                containExactly(lib1, lib2)
        }

        "search the packages by identifier or PURL, ignoring case" {
            val projection = createProjection()

            packages(projection, search = "MAVEN:COM.EXAMPLE:LIB1").data.map { it.identifier } should
                containExactly(lib1)
            packages(projection, search = "pkg:maven/com.example/lib2").data.map { it.identifier } should
                containExactly(lib2)
            packages(projection, search = "gradle::project").data.map { it.identifier } should
                containExactly(sampleProject)
        }

        "sort the packages by their package URL, with the projects last" {
            val projection = createProjection()

            suspend fun sorted(direction: OrderDirection) =
                packages(projection, parameters = ListQueryParameters(listOf(OrderField("purl", direction))))
                    .data.map { it.identifier }

            sorted(OrderDirection.ASCENDING) should containExactly(lib1, lib2, sampleProject)
            sorted(OrderDirection.DESCENDING) should containExactly(lib2, lib1, sampleProject)
        }

        "sort and page the packages" {
            val parameters = ListQueryParameters(
                sortFields = listOf(OrderField("findingCount", OrderDirection.DESCENDING)),
                limit = 2
            )

            val result = packages(createProjection(), parameters = parameters)

            result.totalCount shouldBe 3
            result.data.map { it.identifier } should containExactly(lib1, lib2)
        }
    }
})

private const val LIB1_PURL = "pkg:Maven/com.example/lib1@1.0"
private const val LIB2_PURL = "pkg:Maven/com.example/lib2@1.0"

private val permissive = setOf("permissive")
