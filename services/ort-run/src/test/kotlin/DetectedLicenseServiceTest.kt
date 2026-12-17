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

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.beInstanceOf
import io.kotest.matchers.types.shouldBeInstanceOf

import kotlin.time.Duration

import org.eclipse.apoapsis.ortserver.components.projections.PreparedResult
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionConfig
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionKey
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionRegistry
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionService
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionStatus
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.model.runs.CopyrightFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.DetectedLicenseFilters
import org.eclipse.apoapsis.ortserver.model.runs.LicenseFindingStatus
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.util.ListQueryResult
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class DetectedLicenseServiceTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())
    val testData = DetectedLicensesTestData(dbExtension)

    lateinit var projectionService: ProjectionService
    lateinit var service: DetectedLicenseService

    beforeEach {
        projectionService = ProjectionService(
            dbExtension.db,
            ProjectionRegistry(dbExtension.db),
            listOf(RunDetectedLicensesProjectionBuilder(false), RunDetectedLicensesProjectionBuilder(true)),
            ProjectionConfig()
        )

        service = DetectedLicenseService(dbExtension.db, projectionService)
    }

    afterEach {
        projectionService.stop()
    }

    suspend fun projectionStatus(ortRunId: Long, type: String) =
        ProjectionRegistry(dbExtension.db).get(ProjectionKey(ortRunId, type))?.status

    /** Create an ORT run with an included and an excluded finding for MIT that have a copyright finding each. */
    suspend fun createRun() =
        testData.createRun(
            listOf(
                TestFile(lib1, "LICENSE", listOf("MIT"), listOf("Copyright (C) Lib")),
                TestFile(lib1, "src/test/t.c", listOf("MIT"), listOf("Copyright (C) Tester"))
            )
        )

    suspend fun configure(run: TestRun) =
        testData.configure(
            run,
            ResolvedFindingConfigurations(
                identifier = lib1,
                pathExcludes = mapOf("src/test/t.c" to setOf(PathExclude("src/test/**", "TEST_OF")))
            ),
            classifications = ResolvedLicenseClassifications(
                categories = setOf(ResolvedLicenseCategory("permissive"), ResolvedLicenseCategory("notice")),
                categorizations = mapOf("MIT" to setOf("permissive", "notice"))
            )
        )

    "The service" should {
        "return nothing without building a projection if the findings were not resolved" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id

            service.getState(ortRunId) shouldBe DetectedLicensesState.NOT_AVAILABLE
            service.getCategories(ortRunId) should beEmpty()
            service.getScanners(ortRunId) should beEmpty()
            service.getLicenses(ortRunId).data() should beEmpty()
            service.getExpressions(ortRunId).data() should beEmpty()
            service.getPackages(ortRunId).data() should beEmpty()
            service.getLicenseFindings(ortRunId).data() should beEmpty()
            service.getCopyrightFindings(ortRunId).data() should beEmpty()

            projectionStatus(ortRunId, RunDetectedLicensesProjectionBuilder.RESOLVED_TYPE) should beNull()
            projectionStatus(ortRunId, RunDetectedLicensesProjectionBuilder.CONFIGURED_TYPE) should beNull()
        }

        "return the scanners that created the license and copyright findings" {
            val run = testData.createRun(
                listOf(
                    TestFile(lib1, "LICENSE", listOf("MIT")),
                    TestFile(lib1, "NOTICE", copyrights = listOf("Copyright (C) Lib"), scanner = OTHER_SCANNER),
                    TestFile(lib2, "LICENSE", listOf("MIT"))
                )
            )
            val otherRun = testData.createRun(listOf(TestFile(lib1, "LICENSE", listOf("MIT"), scanner = "SCANOSS")))

            service.getScanners(run.ortRunId) should containExactly(OTHER_SCANNER, TEST_SCANNER)
            service.getScanners(otherRun.ortRunId) should containExactly("SCANOSS")
        }

        "return the findings as detected if the configuration was not applied" {
            val ortRunId = createRun().ortRunId
            val filters = DetectedLicenseFilters(statuses = setOf(LicenseFindingStatus.INCLUDED))

            service.getState(ortRunId) shouldBe DetectedLicensesState.RESOLVED
            service.getCategories(ortRunId) should beEmpty()
            service.getLicenses(ortRunId, filters = filters).data().map { it.license to it.findingCount } should
                containExactly("MIT" to 2L)
            service.getExpressions(ortRunId, filters = filters).data().map { it.findingCount } should containExactly(2L)
            service.getPackages(ortRunId, filters = filters).data().map { it.findingCount } should containExactly(2L)
            service.getLicenseFindings(ortRunId, filters = filters).data().map { it.status } should
                containExactly(LicenseFindingStatus.INCLUDED, LicenseFindingStatus.INCLUDED)
            service.getCopyrightFindings(ortRunId).data().map { it.status } should containExactly(null, null)

            projectionStatus(ortRunId, RunDetectedLicensesProjectionBuilder.RESOLVED_TYPE) shouldBe
                ProjectionStatus.READY
            projectionStatus(ortRunId, RunDetectedLicensesProjectionBuilder.CONFIGURED_TYPE) should beNull()
        }

        "return the findings with the configuration once it was applied" {
            val run = createRun()
            val ortRunId = run.ortRunId
            val filters = DetectedLicenseFilters(statuses = setOf(LicenseFindingStatus.INCLUDED))

            // Build the projection without the configuration first, as it happens if the detected licenses are
            // requested before the evaluator has finished.
            service.getLicenses(ortRunId).data().map { it.findingCount } should containExactly(2L)

            configure(run)

            service.getState(ortRunId) shouldBe DetectedLicensesState.CONFIGURED
            service.getCategories(ortRunId) should
                containExactly(ResolvedLicenseCategory("notice"), ResolvedLicenseCategory("permissive"))
            service.getLicenses(ortRunId, filters = filters).data().map { it.license to it.findingCount } should
                containExactly("MIT" to 1L)
            service.getLicenses(ortRunId).data().single().categories shouldBe setOf("permissive", "notice")
            service.getExpressions(ortRunId, filters = filters).data().map { it.findingCount } should containExactly(1L)
            service.getPackages(ortRunId, filters = filters).data().map { it.findingCount } should containExactly(1L)
            service.getLicenseFindings(ortRunId).data().map { it.status } should
                containExactly(LicenseFindingStatus.INCLUDED, LicenseFindingStatus.EXCLUDED)
            service.getCopyrightFindings(ortRunId).data().map { it.status } should
                containExactly(CopyrightFindingStatus.UNMATCHED, CopyrightFindingStatus.EXCLUDED)

            projectionStatus(ortRunId, RunDetectedLicensesProjectionBuilder.CONFIGURED_TYPE) shouldBe
                ProjectionStatus.READY
        }

        "tell that the projection is being prepared if its build takes longer than the request waits" {
            val ortRunId = createRun().ortRunId
            val slowProjectionService = ProjectionService(
                dbExtension.db,
                ProjectionRegistry(dbExtension.db),
                listOf(RunDetectedLicensesProjectionBuilder(false)),
                ProjectionConfig(asyncRequestWait = Duration.ZERO, syncRequestWait = Duration.ZERO)
            )

            try {
                val result = DetectedLicenseService(dbExtension.db, slowProjectionService).getLicenses(ortRunId)

                result should beInstanceOf<PreparedResult.Preparing>()
            } finally {
                slowProjectionService.stop()
            }
        }
    }
})

/** Return the data of this result, which must be available. */
private fun <T> PreparedResult<ListQueryResult<T>>.data(): List<T> =
    shouldBeInstanceOf<PreparedResult.Available<ListQueryResult<T>>>().data.shouldNotBeNull().data
