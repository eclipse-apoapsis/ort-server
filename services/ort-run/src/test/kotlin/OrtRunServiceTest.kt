/*
 * Copyright (C) 2023 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import com.github.michaelbull.result.Ok

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.collections.shouldBeIn
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.shouldContain
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNot

import io.mockk.Runs
import io.mockk.andThenJust
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs

import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

import kotlinx.coroutines.delay

import org.eclipse.apoapsis.ortserver.components.reportstorage.ReportNotFoundException
import org.eclipse.apoapsis.ortserver.components.reportstorage.ReportStorageService
import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionService
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerjob.AnalyzerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.AnalyzerRunDao
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.AnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackageDao
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsAnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.ProjectsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.OrtRunDao
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.CuratedPackagesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.PackageCurationProviderConfigsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedConfigurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedPackageCurationProvidersTable
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.ResolvedPackageCurationsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunDao
import org.eclipse.apoapsis.ortserver.dao.tables.NestedRepositoriesTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.VcsInfoDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.Fixtures
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.dao.utils.toDatabasePrecision
import org.eclipse.apoapsis.ortserver.model.Hierarchy
import org.eclipse.apoapsis.ortserver.model.JobStatus
import org.eclipse.apoapsis.ortserver.model.OrtRunFilters
import org.eclipse.apoapsis.ortserver.model.OrtRunStatus
import org.eclipse.apoapsis.ortserver.model.ReporterJobConfiguration
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.AppliedPackageCurationRef
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.PackageCurationProviderConfig
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedConfiguration
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedItemsResult
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedPackageCurations
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerRun
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraph
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraphNode
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.EvaluatorRun
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.LicenseSource
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.RuleViolation
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorRun
import org.eclipse.apoapsis.ortserver.model.runs.reporter.Report
import org.eclipse.apoapsis.ortserver.model.runs.reporter.ReporterRun
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCurationData
import org.eclipse.apoapsis.ortserver.model.runs.repository.ResolutionSource
import org.eclipse.apoapsis.ortserver.model.runs.repository.Resolutions
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ArtifactProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.CopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ProvenanceResolutionResult
import org.eclipse.apoapsis.ortserver.model.runs.scanner.RepositoryProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScanResult
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScanSummary
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerRun
import org.eclipse.apoapsis.ortserver.model.runs.scanner.SnippetFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation
import org.eclipse.apoapsis.ortserver.model.util.ComparisonOperator
import org.eclipse.apoapsis.ortserver.model.util.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.model.util.ListQueryParameters
import org.eclipse.apoapsis.ortserver.model.util.asPresent
import org.eclipse.apoapsis.ortserver.shared.orttestdata.OrtTestData
import org.eclipse.apoapsis.ortserver.storage.StorageException
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll

import org.ossreviewtoolkit.model.Hash
import org.ossreviewtoolkit.model.Identifier as OrtIdentifier
import org.ossreviewtoolkit.model.PackageCuration as OrtPackageCuration
import org.ossreviewtoolkit.model.PackageCurationData as OrtPackageCurationData
import org.ossreviewtoolkit.model.RemoteArtifact as OrtRemoteArtifact
import org.ossreviewtoolkit.model.Repository
import org.ossreviewtoolkit.model.ResolvedPackageCurations as OrtResolvedPackageCurations
import org.ossreviewtoolkit.model.VcsInfoCurationData
import org.ossreviewtoolkit.model.VcsType
import org.ossreviewtoolkit.model.config.Includes
import org.ossreviewtoolkit.model.config.LicenseFindingCuration
import org.ossreviewtoolkit.model.config.LicenseFindingCurationReason
import org.ossreviewtoolkit.model.config.PackageConfiguration as OrtPackageConfiguration
import org.ossreviewtoolkit.model.config.PathInclude
import org.ossreviewtoolkit.model.config.PathIncludeReason
import org.ossreviewtoolkit.model.config.ScopeInclude
import org.ossreviewtoolkit.model.config.ScopeIncludeReason
import org.ossreviewtoolkit.model.config.VcsMatcher
import org.ossreviewtoolkit.utils.common.gibibytes
import org.ossreviewtoolkit.utils.spdxexpression.SpdxExpression
import org.ossreviewtoolkit.utils.spdxexpression.toSpdx

@Suppress("LargeClass")
class OrtRunServiceTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    lateinit var db: Database
    lateinit var fixtures: Fixtures

    lateinit var service: OrtRunService

    fun createService(reportStorageService: ReportStorageService = mockk()) =
        OrtRunService(
            db,
            fixtures.advisorJobRepository,
            fixtures.advisorRunRepository,
            fixtures.analyzerJobRepository,
            fixtures.analyzerRunRepository,
            fixtures.evaluatorJobRepository,
            fixtures.evaluatorRunRepository,
            fixtures.ortRunRepository,
            fixtures.reporterJobRepository,
            fixtures.reporterRunRepository,
            fixtures.notifierJobRepository,
            fixtures.notifierRunRepository,
            fixtures.repositoryConfigurationRepository,
            fixtures.repositoryRepository,
            fixtures.resolvedConfigurationRepository,
            fixtures.scannerJobRepository,
            fixtures.scannerRunRepository,
            mockk(),
            reportStorageService
        )

    suspend fun createRepository(organizationName: String): Long {
        val organizationId = fixtures.createOrganization(organizationName).id
        val productId = fixtures.createProduct(organizationId = organizationId).id
        val repositoryId = fixtures.createRepository(productId = productId).id

        return repositoryId
    }

    suspend fun createOrtRun(): Long {
        val repositoryId = createRepository("org3")
        val ortRunId = fixtures.createOrtRun(repositoryId).id

        return ortRunId
    }

    suspend fun createOrtRuns(): List<Long> {
        val repository1Id = createRepository("org1")
        val repository2Id = createRepository("org2")

        val ortRunId1 = fixtures.createOrtRun(repository1Id).id
        val ortRunId2 = fixtures.createOrtRun(repository1Id).id
        val ortRunId3 = fixtures.createOrtRun(repository2Id).id
        fixtures.createOrtRun(repository2Id).id

        fixtures.ortRunRepository.update(ortRunId1, OrtRunStatus.FINISHED.asPresent())
        fixtures.ortRunRepository.update(ortRunId2, OrtRunStatus.FAILED.asPresent())
        fixtures.ortRunRepository.update(ortRunId3, OrtRunStatus.ACTIVE.asPresent())

        return listOf(ortRunId1, ortRunId2, ortRunId3)
    }

    suspend fun createReporterJob(ortRunId: Long): Long {
        val reporterJobId = fixtures.createReporterJob(ortRunId, ReporterJobConfiguration()).id
        val reports = listOf(
            Report("abc123", "https://example.com/report/abc123", Clock.System.now(), sizeInBytes = 100L),
            Report("def456", "https://example.com/report/def456", Clock.System.now(), sizeInBytes = 200L),
            Report("ghi789", "https://example.com/report/ghi789", Clock.System.now(), sizeInBytes = 300L)
        )

        fixtures.reporterRunRepository.create(
            reporterJobId = reporterJobId,
            startTime = Clock.System.now(),
            endTime = Clock.System.now(),
            reports = reports
        )

        return reporterJobId
    }

    beforeEach {
        db = dbExtension.db
        fixtures = dbExtension.fixtures
        service = createService()
    }

    "listOrtRuns" should {
        "return all ort runs" {
            createOrtRuns()

            val results = service.listOrtRuns().data

            results shouldHaveSize 4
        }

        "return ort runs filtered by status" {
            createOrtRuns()

            val filters = OrtRunFilters(
                status = FilterOperatorAndValue(
                    ComparisonOperator.IN,
                    setOf(OrtRunStatus.ACTIVE, OrtRunStatus.CREATED)
                )
            )

            val results = service.listOrtRuns(ListQueryParameters.DEFAULT, filters)

            results.data shouldHaveSize 2
            results.totalCount shouldBe 2

            results.data.first().status shouldBeIn setOf(OrtRunStatus.ACTIVE, OrtRunStatus.CREATED)
            results.data.last().status shouldBeIn setOf(OrtRunStatus.ACTIVE, OrtRunStatus.CREATED)
        }

        "return an empty list if no ORT runs with requested statuses are found" {
            createOrtRuns()

            val filters = OrtRunFilters(
                status = FilterOperatorAndValue(
                    ComparisonOperator.IN,
                    setOf(OrtRunStatus.FINISHED_WITH_ISSUES)
                )
            )

            val results = service.listOrtRuns(ListQueryParameters.DEFAULT, filters)

            results.data should beEmpty()
            results.totalCount shouldBe 0
        }
    }

    "deleteOrtRun" should {
        "delete an ORT run" {
            val ortRunId = createOrtRun(
                db = db,
                vcsInfo = null,
                processedVcsInfo = null,
                nestedVcsInfo1 = createVcsInfo("https://example.com/repo1.git"),
                nestedVcsInfo2 = createVcsInfo("https://example.com/repo2.git"),
                fixtures
            ).id
            val jobId = createReporterJob(ortRunId)

            val mockReportStorageService = mockk<ReportStorageService> {
                coEvery { deleteReport(any() as Long, any() as String) } just Runs
            }

            service = createService(mockReportStorageService)
            service.deleteOrtRun(ortRunId)

            coVerify(exactly = 3) {
                mockReportStorageService.deleteReport(
                    eq(ortRunId),
                    or(eq("abc123"), or(eq("def456"), eq("ghi789")))
                )
            }

            fixtures.reporterRunRepository.getByJobId(jobId) should beNull()
            fixtures.ortRunRepository.get(ortRunId) should beNull()
        }

        "delete an ORT run even if some reports are not found in storage" {
            val ortRunId = createOrtRun()
            val jobId = createReporterJob(ortRunId)

            val mockReportStorageService = mockk<ReportStorageService> {
                coEvery {
                    deleteReport(any() as Long, any() as String)
                } just Runs andThenThrows ReportNotFoundException(ortRunId, "def456") andThenJust runs
            }

            service = createService(mockReportStorageService)
            service.deleteOrtRun(ortRunId)

            // Check if the remaining reports were deleted, although one report was not found.
            coVerify(exactly = 2) {
                mockReportStorageService.deleteReport(
                    eq(ortRunId),
                    or(eq("abc123"), eq("ghi789"))
                )
            }

            fixtures.reporterRunRepository.getByJobId(jobId) should beNull()
            fixtures.ortRunRepository.get(ortRunId) should beNull()
        }

        "not delete an ORT run in case of technical issues of the report storage" {
            val ortRunId = createOrtRun()
            val jobId = createReporterJob(ortRunId)

            val mockReportStorageService = mockk<ReportStorageService> {
                coEvery {
                    deleteReport(any() as Long, any() as String)
                } just Runs andThenThrows StorageException("Simulated Exception")
            }

            service = createService(mockReportStorageService)

            shouldThrow<StorageException> {
                service.deleteOrtRun(ortRunId)
            }.message shouldBe "Simulated Exception"

            fixtures.reporterRunRepository.getByJobId(jobId) shouldNot beNull()
            fixtures.ortRunRepository.get(ortRunId) shouldNot beNull()
        }
    }

    "deleteRunsCreatedBefore" should {
        "delete all ORT runs older than the given timestamp" {
            val (ortRunId1, ortRunId2, ortRunId3) = createOrtRuns()
            val reporterjobId1 = createReporterJob(ortRunId1)
            val reporterjobId2 = createReporterJob(ortRunId2)
            val reporterjobId3 = createReporterJob(ortRunId3)

            val mockReportStorageService = mockk<ReportStorageService> {
                coEvery { deleteReport(any() as Long, any() as String) } just Runs
            }

            service = createService(mockReportStorageService)

            fixtures.ortRunRepository.update(ortRunId1, OrtRunStatus.FINISHED.asPresent())
            delay(1000.milliseconds)
            fixtures.ortRunRepository.update(ortRunId2, OrtRunStatus.FINISHED.asPresent())
            delay(1000.milliseconds)
            fixtures.ortRunRepository.update(ortRunId3, OrtRunStatus.FINISHED.asPresent())

            val finishedAt = fixtures.ortRunRepository.get(ortRunId3)?.finishedAt.shouldNotBeNull()
            val result = service.deleteRunsCreatedBefore(finishedAt - 500.milliseconds)

            result.totalCount shouldBe 1
            result.failedCount shouldBe 0

            fixtures.ortRunRepository.get(ortRunId1) should beNull()
            // Run 2 is the latest run in the repository and is intentionally retained.
            fixtures.ortRunRepository.get(ortRunId2) shouldNot beNull()
            fixtures.ortRunRepository.get(ortRunId3) shouldNot beNull()

            fixtures.reporterRunRepository.getByJobId(reporterjobId1) should beNull()
            fixtures.reporterRunRepository.getByJobId(reporterjobId2) shouldNot beNull()
            fixtures.reporterRunRepository.getByJobId(reporterjobId3) shouldNot beNull()
        }

        "delete only finished ORT runs older than the given timestamp" {
            val (ortRunId1, ortRunId2, ortRunId3) = createOrtRuns()
            val reporterjobId1 = createReporterJob(ortRunId1)
            val reporterjobId2 = createReporterJob(ortRunId2)
            val reporterjobId3 = createReporterJob(ortRunId3)

            val mockReportStorageService = mockk<ReportStorageService> {
                coEvery { deleteReport(any() as Long, any() as String) } just Runs
            }

            service = createService(mockReportStorageService)
            service.deleteRunsCreatedBefore(Clock.System.now())

            fixtures.ortRunRepository.get(ortRunId1) should beNull()
            // Run 2 is the latest run in the repository and is intentionally retained.
            fixtures.ortRunRepository.get(ortRunId2) shouldNot beNull()
            // Run 3 is active and should not be deleted
            fixtures.ortRunRepository.get(ortRunId3) shouldNot beNull()

            fixtures.reporterRunRepository.getByJobId(reporterjobId1) should beNull()
            fixtures.reporterRunRepository.getByJobId(reporterjobId2) shouldNot beNull()
            fixtures.reporterRunRepository.getByJobId(reporterjobId3) shouldNot beNull()
        }

        "return the number of failed delete operations" {
            val (ortRunId1, ortRunId2, ortRunId3) = (1..4).map {
                // Create 4 runs, since the last of the repository is kept.
                fixtures.createOrtRun().let { run ->
                    fixtures.ortRunRepository.update(run.id, OrtRunStatus.FINISHED.asPresent()).id
                }
            }
            createReporterJob(ortRunId1)
            createReporterJob(ortRunId2)
            createReporterJob(ortRunId3)

            val mockReportStorageService = mockk<ReportStorageService> {
                coEvery { deleteReport(any() as Long, any() as String) } just Runs
                coEvery {
                    deleteReport(ortRunId2, any() as String)
                } throws RuntimeException("Test exception: Cannot delete report.")
            }

            service = createService(mockReportStorageService)
            val result = service.deleteRunsCreatedBefore(Clock.System.now() + 1.minutes)

            result.totalCount shouldBe 3
            result.failedCount shouldBe 1
        }
    }

    "createScannerRun" should {
        "create an empty scanner run" {
            fixtures.scannerJob
            service.createScannerRun(fixtures.scannerJob.id).run {
                scannerJobId shouldBe fixtures.scannerJob.id
                startTime should beNull()
                endTime should beNull()
                environment should beNull()
                config should beNull()
                provenances should beEmpty()
                scanResults should beEmpty()
            }
        }

        "fail if the scanner job does not exist" {
            shouldThrow<ExposedSQLException> {
                service.createScannerRun(-1L)
            }
        }
    }

    "finalizeScannerRun" should {
        "update the run correctly" {
            val identifier1 = Identifier("type-1", "namespace-1", "name-1", "version-1")
            val identifier2 = Identifier("type-2", "namespace-2", "name-2", "version-2")
            val identifier3 = Identifier("type-3", "namespace-3", "name-3", "version-3")
            val scannerRun = ScannerRun(
                id = 1L,
                scannerJobId = fixtures.scannerJob.id,
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                config = ScannerConfiguration(
                    skipConcluded = true,
                    skipExcluded = true,
                    detectedLicenseMappings = mapOf("license-1" to "spdx-license-1"),
                    config = emptyMap(),
                    ignorePatterns = listOf("pattern-1")
                ),
                provenances = emptySet(),
                scanResults = emptySet(),
                scanners = mapOf(
                    identifier1 to setOf("scanner-1"),
                    identifier2 to setOf("scanner-2")
                ),
                issues = mapOf(
                    identifier3 to setOf(
                        Issue(
                            timestamp = Clock.System.now().minus(1.minutes).toDatabasePrecision(),
                            source = "TestScanner",
                            message = "some error message",
                            severity = Severity.WARNING,
                            identifier = identifier3,
                            worker = ScannerRunDao.ISSUE_WORKER_TYPE
                        )
                    )
                )
            )

            val issues = listOf(
                Issue(
                    timestamp = Clock.System.now().minus(2.minutes).toDatabasePrecision(),
                    source = "TestScanner",
                    message = "some error message",
                    severity = Severity.WARNING,
                    identifier = identifier1,
                    worker = ScannerRunDao.ISSUE_WORKER_TYPE
                ),
                Issue(
                    timestamp = Clock.System.now().minus(50.seconds).toDatabasePrecision(),
                    source = "TestScanner2",
                    message = "another error message",
                    severity = Severity.ERROR,
                    identifier = identifier2,
                    worker = ScannerRunDao.ISSUE_WORKER_TYPE
                )
            )

            service.createScannerRun(scannerRun.scannerJobId)
            service.finalizeScannerRun(scannerRun, issues)

            fixtures.scannerRunRepository.getByJobId(fixtures.scannerJob.id) shouldBe scannerRun.copy(
                issues = scannerRun.issues + issues.associate { it.identifier!! to setOf(it) }
            )
        }
    }

    "getAdvisorJob" should {
        "return the advisor job" {
            fixtures.advisorJob
            service.getAdvisorJob(fixtures.advisorJob.id) shouldBe fixtures.advisorJob
        }

        "return null if the job does not exist" {
            service.getAdvisorJob(-1L) should beNull()
        }
    }

    "getAdvisorJobForOrtRun" should {
        "return the advisor job for the ORT run" {
            fixtures.advisorJob
            service.getAdvisorJobForOrtRun(fixtures.ortRun.id) shouldBe fixtures.advisorJob
        }

        "return null if no advisor job for the ORT run exists" {
            service.getAdvisorJobForOrtRun(-1L) should beNull()
        }
    }

    "getAdvisorRunForOrtRun" should {
        "return the advisor run for the ORT run" {
            val createdAdvisorRun = dbExtension.fixtures.advisorRunRepository.create(
                advisorJobId = fixtures.advisorJob.id,
                startTime = Clock.System.now(),
                endTime = Clock.System.now(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                config = AdvisorConfiguration(emptyMap()),
                providerIssues = setOf(providerIssue),
                results = emptyMap()
            )

            service.getAdvisorRunForOrtRun(fixtures.ortRun.id) shouldBe createdAdvisorRun
        }

        "return null if no advisor run for the ORT run exists" {
            service.getAdvisorRunForOrtRun(-1L) should beNull()
        }
    }

    "getAnalyzerJob" should {
        "return the analyzer job" {
            fixtures.analyzerJob
            service.getAnalyzerJob(fixtures.analyzerJob.id) shouldBe fixtures.analyzerJob
        }

        "return null if the job does not exist" {
            service.getAnalyzerJob(-1L) should beNull()
        }
    }

    "getAnalyzerJobForOrtRun" should {
        "return the analyzer job for the ORT run" {
            fixtures.analyzerJob
            service.getAnalyzerJobForOrtRun(fixtures.ortRun.id) shouldBe fixtures.analyzerJob
        }

        "return null if no advisor job for the ORT run exists" {
            service.getAnalyzerJobForOrtRun(-1L) should beNull()
        }
    }

    "getAnalyzerRunForOrtRun" should {
        "return the analyzer run for the ORT run" {
            val createdAnalyzerRun = dbExtension.fixtures.analyzerRunRepository.create(
                analyzerJobId = fixtures.analyzerJob.id,
                startTime = Clock.System.now(),
                endTime = Clock.System.now(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                config = AnalyzerConfiguration(
                    allowDynamicVersions = true,
                    enabledPackageManagers = emptyList(),
                    disabledPackageManagers = emptyList(),
                    packageManagers = emptyMap(),
                    skipExcluded = true
                ),
                projects = emptySet(),
                packages = emptySet(),
                issues = emptyList(),
                dependencyGraphs = emptyMap()
            )

            service.getAnalyzerRunForOrtRun(fixtures.ortRun.id) shouldBe createdAnalyzerRun
        }

        "return null if the analyzer run for the ORT run exists" {
            service.getAnalyzerRunForOrtRun(-1L) should beNull()
        }
    }

    "getEvaluatorJob" should {
        "return the evaluator job" {
            fixtures.evaluatorJob
            service.getEvaluatorJob(fixtures.evaluatorJob.id) shouldBe fixtures.evaluatorJob
        }

        "return null if the job does not exist" {
            service.getEvaluatorJob(-1L) should beNull()
        }
    }

    "getEvaluatorJobForOrtRun" should {
        "return the evaluator job for the ORT run" {
            fixtures.evaluatorJob
            service.getEvaluatorJobForOrtRun(fixtures.ortRun.id) shouldBe fixtures.evaluatorJob
        }

        "return null if no evaluator job for the ORT run exists" {
            service.getEvaluatorJobForOrtRun(-1L) should beNull()
        }
    }

    "getEvaluatorRunForOrtRun" should {
        "return the evaluator run for the ORT run" {
            val createdEvaluatorRun = dbExtension.fixtures.evaluatorRunRepository.create(
                evaluatorJobId = fixtures.evaluatorJob.id,
                startTime = Clock.System.now(),
                endTime = Clock.System.now(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                violations = emptyList()
            )

            service.getEvaluatorRunForOrtRun(fixtures.ortRun.id) shouldBe createdEvaluatorRun
        }

        "return null if no evaluator run for the ORT run exists" {
            service.getEvaluatorRunForOrtRun(-1L) should beNull()
        }
    }

    "getHierarchy" should {
        "return the hierarchy for the ORT run" {
            service.getHierarchyForOrtRun(fixtures.ortRun.id) shouldBe
                    Hierarchy(fixtures.repository, fixtures.product, fixtures.organization)
        }

        "return null if the ORT run does not exist" {
            service.getHierarchyForOrtRun(-1L) should beNull()
        }
    }

    "getOrtRepositoryInformation" should {
        "return ORT repository object" {
            val vcsInfo = createVcsInfo("https://example.com/repo.git")
            val processedVcsInfo = createVcsInfo("https://example.com/repo-processed.git")
            val nestedVcsInfo1 = createVcsInfo("https://example.com/repo-nested-1.git")
            val nestedVcsInfo2 = createVcsInfo("https://example.com/repo-nested-2.git")

            val ortRun = createOrtRun(
                db,
                vcsInfo,
                processedVcsInfo,
                nestedVcsInfo1,
                nestedVcsInfo2,
                fixtures
            )

            service.getOrtRepositoryInformation(ortRun) shouldBe Repository(
                vcsInfo.mapToOrt(),
                processedVcsInfo.mapToOrt(),
                mapOf("nested-1" to nestedVcsInfo1.mapToOrt(), "nested-2" to nestedVcsInfo2.mapToOrt()),
                repositoryConfigurationWithIncludes
            )
        }

        "throw exception if VCS information is not present in ORT run" {
            val processedVcsInfo = createVcsInfo("https://example.com/repo-processed.git")
            val nestedVcsInfo1 = createVcsInfo("https://example.com/repo-nested-1.git")
            val nestedVcsInfo2 = createVcsInfo("https://example.com/repo-nested-2.git")

            val ortRun = createOrtRun(
                db,
                null,
                processedVcsInfo,
                nestedVcsInfo1,
                nestedVcsInfo2,
                fixtures
            )

            val exception = shouldThrow<IllegalArgumentException> {
                service.getOrtRepositoryInformation(ortRun)
            }

            exception.message shouldBe "VCS information is missing from ORT run '1'."
        }

        "throw exception if processed VCS information is not present in ORT run" {
            val vcsInfo = createVcsInfo("https://example.com/repo.git")
            val nestedVcsInfo1 = createVcsInfo("https://example.com/repo-nested-1.git")
            val nestedVcsInfo2 = createVcsInfo("https://example.com/repo-nested-2.git")

            val ortRun = createOrtRun(
                db,
                vcsInfo,
                null,
                nestedVcsInfo1,
                nestedVcsInfo2,
                fixtures
            )

            val exception = shouldThrow<IllegalArgumentException> {
                service.getOrtRepositoryInformation(ortRun)
            }

            exception.message shouldBe "VCS processed information is missing from ORT run '1'."
        }

        "return an empty Repository if no VCS information is present and failIfMissing is false" {
            val repository = service.getOrtRepositoryInformation(fixtures.ortRun, failIfMissing = false)

            repository shouldBe Repository.EMPTY
        }
    }

    "getOrtRun" should {
        "return the ORT run" {
            service.getOrtRun(fixtures.ortRun.id) shouldBe fixtures.ortRun
        }

        "return null if the ORT run does not exist" {
            service.getOrtRun(-1L) should beNull()
        }
    }

    "getReporterJob" should {
        "return the reporter job" {
            fixtures.reporterJob
            service.getReporterJob(fixtures.reporterJob.id) shouldBe fixtures.reporterJob
        }

        "return null if the job does not exist" {
            service.getReporterJob(-1L) should beNull()
        }
    }

    "getReporterJobForOrtRun" should {
        "return the reporter job for the ORT run" {
            fixtures.reporterJob
            service.getReporterJobForOrtRun(fixtures.ortRun.id) shouldBe fixtures.reporterJob
        }

        "return null if no reporter job for the ORT run exists" {
            service.getReporterJobForOrtRun(-1L) should beNull()
        }
    }

    "getReporterRunForOrtRun" should {
        "return the reporter run for the ORT run" {
            val createdReporterRun = dbExtension.fixtures.reporterRunRepository.create(
                reporterJobId = fixtures.reporterJob.id,
                startTime = Clock.System.now(),
                endTime = Clock.System.now(),
                reports = emptyList()
            )

            service.getReporterRunForOrtRun(fixtures.ortRun.id) shouldBe createdReporterRun
        }

        "return null if no reporter run for the ORT run exists" {
            service.getReporterRunForOrtRun(-1L) should beNull()
        }
    }

    "getResolvedConfiguration" should {
        "return the resolved configuration" {
            val ortRun = fixtures.ortRun

            val id = Identifier("type", "namespace", "name", "version")

            val packageConfigurations = listOf(PackageConfiguration(id = id))
            fixtures.resolvedConfigurationRepository.addPackageConfigurations(ortRun.id, packageConfigurations)

            val packageCurations = listOf(
                ResolvedPackageCurations(
                    provider = PackageCurationProviderConfig(name = "name"),
                    curations = listOf(PackageCuration(id = id, PackageCurationData()))
                )
            )
            fixtures.resolvedConfigurationRepository.addPackageCurations(ortRun.id, packageCurations)

            val issueResolution = IssueResolution(
                message = "message",
                reason = IssueResolutionReason.CANT_FIX_ISSUE,
                comment = "comment",
                source = ResolutionSource.REPOSITORY_FILE
            )
            val dummyIssue = Issue(
                timestamp = Clock.System.now(),
                source = "Test",
                message = "dummy",
                severity = Severity.WARNING
            )
            fixtures.resolvedConfigurationRepository.addResolutions(
                ortRun.id,
                ResolvedItemsResult(issues = mapOf(dummyIssue to listOf(issueResolution)))
            )

            val expectedResolutions = Resolutions(issues = listOf(issueResolution))
            service.getResolvedConfiguration(ortRun) shouldBe
                    ResolvedConfiguration(packageConfigurations, packageCurations, expectedResolutions)
        }

        "return an empty resolved configuration if no resolved configuration was stored" {
            service.getResolvedConfiguration(fixtures.ortRun) shouldBe ResolvedConfiguration()
        }
    }

    "getScannerJob" should {
        "return the scanner job" {
            fixtures.scannerJob
            service.getScannerJob(fixtures.scannerJob.id) shouldBe fixtures.scannerJob
        }

        "return null if the job does not exist" {
            service.getScannerJob(-1L) should beNull()
        }
    }

    "getScannerJobForOrtRun" should {
        "return the scanner job for the ORT run" {
            fixtures.scannerJob
            service.getScannerJobForOrtRun(fixtures.ortRun.id) shouldBe fixtures.scannerJob
        }

        "return null if no scanner job for the ORT run exists" {
            service.getScannerJobForOrtRun(-1L) should beNull()
        }
    }

    "getScannerRunForOrtRun" should {
        "return the scanner run for the ORT run" {
            val createdScannerRun = fixtures.scannerRunRepository.update(
                id = fixtures.scannerRunRepository.create(fixtures.scannerJob.id).id,
                startTime = Clock.System.now(),
                endTime = Clock.System.now(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                config = ScannerConfiguration(
                    skipConcluded = true,
                    skipExcluded = true,
                    detectedLicenseMappings = emptyMap(),
                    config = emptyMap(),
                    ignorePatterns = emptyList()
                ),
                scanners = emptyMap(),
                issues = emptyMap()
            )

            service.getScannerRunForOrtRun(fixtures.ortRun.id) shouldBe createdScannerRun
        }

        "return null if no scanner run for the ORT run exists" {
            service.getScannerRunForOrtRun(-1L) should beNull()
        }
    }

    "startAdvisorJob" should {
        "start the job" {
            service.startAdvisorJob(fixtures.advisorJob.id) shouldNotBeNull {
                startedAt shouldNot beNull()
                status shouldBe JobStatus.RUNNING
            }
        }

        "return null if the job was already started" {
            service.startAdvisorJob(fixtures.advisorJob.id)

            service.startAdvisorJob(fixtures.advisorJob.id) should beNull()
        }

        "fail if the job does not exist" {
            shouldThrow<IllegalArgumentException> {
                service.startAdvisorJob(-1) should beNull()
            }
        }
    }

    "startAnalyzerJob" should {
        "start the job" {
            service.startAnalyzerJob(fixtures.analyzerJob.id) shouldNotBeNull {
                startedAt shouldNot beNull()
                status shouldBe JobStatus.RUNNING
            }
        }

        "return null if the job was already started" {
            service.startAnalyzerJob(fixtures.analyzerJob.id)

            service.startAnalyzerJob(fixtures.analyzerJob.id) should beNull()
        }

        "fail if the job does not exist" {
            shouldThrow<IllegalArgumentException> {
                service.startAnalyzerJob(-1) should beNull()
            }
        }
    }

    "startEvaluatorJob" should {
        "start the job" {
            service.startEvaluatorJob(fixtures.evaluatorJob.id) shouldNotBeNull {
                startedAt shouldNot beNull()
                status shouldBe JobStatus.RUNNING
            }
        }

        "return null if the job was already started" {
            service.startEvaluatorJob(fixtures.evaluatorJob.id)

            service.startEvaluatorJob(fixtures.evaluatorJob.id) should beNull()
        }

        "fail if the job does not exist" {
            shouldThrow<IllegalArgumentException> {
                service.startEvaluatorJob(-1) should beNull()
            }
        }
    }

    "startReporterJob" should {
        "start the job" {
            service.startReporterJob(fixtures.reporterJob.id) shouldNotBeNull {
                startedAt shouldNot beNull()
                status shouldBe JobStatus.RUNNING
            }
        }

        "return null if the job was already started" {
            service.startReporterJob(fixtures.reporterJob.id)

            service.startReporterJob(fixtures.reporterJob.id) should beNull()
        }

        "fail if the job does not exist" {
            shouldThrow<IllegalArgumentException> {
                service.startReporterJob(-1) should beNull()
            }
        }
    }

    "startScannerJob" should {
        "start the job" {
            service.startScannerJob(fixtures.scannerJob.id) shouldNotBeNull {
                startedAt shouldNot beNull()
                status shouldBe JobStatus.RUNNING
            }
        }

        "return null if the job was already started" {
            service.startScannerJob(fixtures.scannerJob.id)

            service.startScannerJob(fixtures.scannerJob.id) should beNull()
        }

        "fail if the job does not exist" {
            shouldThrow<IllegalArgumentException> {
                service.startScannerJob(-1) should beNull()
            }
        }
    }

    "storeAdvisorRun" should {
        "store the run correctly" {
            val advisorRun = AdvisorRun(
                id = 1,
                advisorJobId = fixtures.advisorJob.id,
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                config = AdvisorConfiguration(emptyMap()),
                providerIssues = setOf(providerIssue),
                results = emptyMap()
            )

            service.storeAdvisorRun(advisorRun)

            fixtures.advisorRunRepository.getByJobId(fixtures.advisorJob.id) shouldBe advisorRun
        }
    }

    "storeAnalyzerRun" should {
        "store the run correctly" {
            val analyzerIssue = Issue(
                timestamp = Clock.System.now().minus(1.minutes).toDatabasePrecision(),
                source = "TestAnalyzer",
                message = "some error message",
                severity = Severity.WARNING
            )

            val graphIssue = Issue(
                timestamp = Instant.parse("2023-03-23T12:49:37Z"),
                source = "Maven",
                message = "Could not resolve package",
                severity = Severity.ERROR
            )
            val pkgId = Identifier("Maven", "com.example", "test", "3.11.9")
            val graph = DependencyGraph(
                packages = listOf(pkgId),
                nodes = listOf(
                    DependencyGraphNode(
                        pkg = 0,
                        fragment = 0,
                        linkage = "DYNAMIC",
                        issues = listOf(graphIssue)
                    )
                ),
                edges = emptySet(),
                scopes = emptyMap()
            )

            val analyzerRun = AnalyzerRun(
                id = 1L,
                analyzerJobId = fixtures.analyzerJob.id,
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                config = AnalyzerConfiguration(
                    allowDynamicVersions = true,
                    enabledPackageManagers = emptyList(),
                    disabledPackageManagers = null,
                    packageManagers = null,
                    skipExcluded = true
                ),
                projects = emptySet(),
                packages = emptySet(),
                issues = listOf(analyzerIssue),
                dependencyGraphs = mapOf("Maven" to graph)
            )

            service.storeAnalyzerRun(analyzerRun)

            val expectedAnalyzerIssue = analyzerIssue.copy(worker = AnalyzerRunDao.ISSUE_WORKER_TYPE)
            val expectedGraphIssue = graphIssue.copy(worker = AnalyzerRunDao.ISSUE_WORKER_TYPE, identifier = pkgId)
            val expectedRun = analyzerRun.copy(issues = listOf(expectedAnalyzerIssue))
            fixtures.analyzerRunRepository.getByJobId(fixtures.analyzerJob.id) shouldBe expectedRun

            val issuesService = IssueService(
                db,
                service,
                mockk<IssueResolutionService> {
                    coEvery { getResolutionsForRepository(any()) } returns Ok(emptyList())
                }
            )
            issuesService.listForOrtRunId(fixtures.ortRun.id).data should containExactlyInAnyOrder(
                listOf(expectedAnalyzerIssue, expectedGraphIssue)
            )
        }

        "store the curated packages as resolved packages" {
            val pkg = fixtures.generatePackage(Identifier("Maven", "com.example", "curated-package", "1.0"))
            val curatedPkg = pkg.copy(homepageUrl = "https://example.org/curated")
            val analyzerRun = fixtures.createAnalyzerRun(packages = setOf(pkg))

            service.storeAnalyzerRun(analyzerRun, curatedPackages = setOf(curatedPkg))

            db.transaction {
                val resolvedPackage = ResolvedPackagesTable.selectAll().single()

                resolvedPackage[ResolvedPackagesTable.ortRunId].value shouldBe fixtures.ortRun.id
                PackageDao[resolvedPackage[ResolvedPackagesTable.curatedPackageId]].mapToModel() shouldBe curatedPkg
            }
        }

        "store the excluded status for packages and projects" {
            val excludedProject = fixtures.getProject(Identifier("Gradle", "", "excluded-project", "1.0"))
            val includedProject = fixtures.getProject(Identifier("Gradle", "", "included-project", "1.0"))
            val excludedPackage = fixtures.generatePackage(
                Identifier("Maven", "com.example", "excluded-package", "1.0")
            )
            val includedPackage = fixtures.generatePackage(
                Identifier("Maven", "com.example", "included-package", "1.0")
            )

            // Only add the projects and packages to the run to store, as an ORT run has only one analyzer run.
            val analyzerRun = fixtures.createAnalyzerRun().copy(
                projects = setOf(excludedProject, includedProject),
                packages = setOf(excludedPackage, includedPackage)
            )

            service.storeAnalyzerRun(
                analyzerRun,
                excludedPackageIds = setOf(excludedPackage.identifier),
                excludedProjectIds = setOf(excludedProject.identifier)
            )

            db.transaction {
                val storedPackages = PackagesAnalyzerRunsTable
                    .innerJoin(PackagesTable)
                    .innerJoin(IdentifiersTable)
                    .select(
                        IdentifiersTable.type,
                        IdentifiersTable.namespace,
                        IdentifiersTable.name,
                        IdentifiersTable.version,
                        PackagesAnalyzerRunsTable.excluded
                    )
                    .associate { row ->
                        Identifier(
                            type = row[IdentifiersTable.type],
                            namespace = row[IdentifiersTable.namespace],
                            name = row[IdentifiersTable.name],
                            version = row[IdentifiersTable.version]
                        ) to row[PackagesAnalyzerRunsTable.excluded]
                    }

                val storedProjects = ProjectsAnalyzerRunsTable
                    .innerJoin(ProjectsTable)
                    .innerJoin(IdentifiersTable)
                    .select(
                        IdentifiersTable.type,
                        IdentifiersTable.namespace,
                        IdentifiersTable.name,
                        IdentifiersTable.version,
                        ProjectsAnalyzerRunsTable.excluded
                    )
                    .associate { row ->
                        Identifier(
                            type = row[IdentifiersTable.type],
                            namespace = row[IdentifiersTable.namespace],
                            name = row[IdentifiersTable.name],
                            version = row[IdentifiersTable.version]
                        ) to row[ProjectsAnalyzerRunsTable.excluded]
                    }

                storedPackages shouldBe mapOf(
                    excludedPackage.identifier to true,
                    includedPackage.identifier to false
                )
                storedProjects shouldBe mapOf(
                    excludedProject.identifier to true,
                    includedProject.identifier to false
                )
            }
        }
    }

    "storeEvaluatorRun" should {
        "store the run correctly" {
            val evaluatorRun = EvaluatorRun(
                id = 1L,
                evaluatorJobId = fixtures.evaluatorJob.id,
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                violations = listOf(
                    RuleViolation(
                        rule = "rule",
                        fixtures.identifier,
                        license = "license",
                        licenseSources = setOf(LicenseSource.CONCLUDED, LicenseSource.DECLARED),
                        severity = Severity.ERROR,
                        message = "the rule is violated",
                        howToFix = "how to fix info"
                    )
                )
            )

            service.storeEvaluatorRun(evaluatorRun)

            fixtures.evaluatorRunRepository.getByJobId(fixtures.evaluatorJob.id) shouldBe evaluatorRun
        }

        "store a run with a huge howToFix hint" {
            val howToFix = "how to fix info".repeat(25000)
            val evaluatorRun = EvaluatorRun(
                id = 1L,
                evaluatorJobId = fixtures.evaluatorJob.id,
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                violations = listOf(
                    RuleViolation(
                        rule = "rule",
                        fixtures.identifier,
                        license = "license",
                        licenseSources = setOf(LicenseSource.CONCLUDED),
                        severity = Severity.ERROR,
                        message = "the rule is violated",
                        howToFix = howToFix
                    )
                )
            )

            service.storeEvaluatorRun(evaluatorRun)

            fixtures.evaluatorRunRepository.getByJobId(fixtures.evaluatorJob.id) shouldBe evaluatorRun
        }
    }

    "storeReporterRun" should {
        "store the run correctly" {
            val reporterRun = ReporterRun(
                id = 1L,
                reporterJobId = fixtures.reporterJob.id,
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                reports = listOf(
                    Report("report1.zip", "token1", Clock.System.now().toDatabasePrecision(), sizeInBytes = 1024L),
                    Report("report2.zip", "token2", Clock.System.now().toDatabasePrecision(), sizeInBytes = 2048L)
                )
            )

            service.storeReporterRun(reporterRun)

            fixtures.reporterRunRepository.getByJobId(fixtures.reporterJob.id) shouldBe reporterRun
        }
    }

    "storeRepositoryInformation" should {
        "store repository information correctly" {
            val repository = db.transaction {
                val vcsInfo = VcsInfoDao.getOrPut(createVcsInfo("https://example.org/repo.git"))
                val processedVcsInfo = VcsInfoDao.getOrPut(createVcsInfo("https://example.org/processed-repo.git"))
                val nestedVcsInfo = VcsInfoDao.getOrPut(createVcsInfo("https://example.org/nested-repo.git"))
                val nestedVcsPath = "path"

                val ortRunDao = OrtRunDao[fixtures.ortRun.id]
                ortRunDao.vcsId = vcsInfo.id
                ortRunDao.vcsProcessedId = processedVcsInfo.id

                val licenseFindingCuration = LicenseFindingCuration(
                    path = "a/path",
                    lineCount = 5,
                    detectedLicense = SpdxExpression.parse("LicenseRef-scancode-free-unknown"),
                    concludedLicense = SpdxExpression.parse("BSD-3-Clause"),
                    reason = LicenseFindingCurationReason.INCORRECT,
                    comment = "Test license finding curation"
                )
                val packageConfiguration = OrtPackageConfiguration(
                    id = OrtIdentifier("type", "namespace", "name", "version"),
                    sourceArtifactUrl = "https://example.org/source.artifact.url",
                    licenseFindingCurations = listOf(licenseFindingCuration)
                )
                val repositoryConfig = OrtTestData.repository.config.copy(
                    packageConfigurations = listOf(packageConfiguration)
                )

                Repository(
                    vcsInfo.mapToModel().mapToOrt(),
                    processedVcsInfo.mapToModel().mapToOrt(),
                    mapOf(nestedVcsPath to nestedVcsInfo.mapToModel().mapToOrt()),
                    repositoryConfig
                )
            }

            service.storeRepositoryInformation(fixtures.ortRun.id, repository)

            // Reload ORT run to load VCS values updated above.
            val ortRun = fixtures.ortRunRepository.get(fixtures.ortRun.id).shouldNotBeNull()
            service.getOrtRepositoryInformation(ortRun) shouldBe repository
        }
    }

    "storeResolvedPackageConfigurations" should {
        "store the resolved package configurations" {
            val configurations = listOf(
                OrtPackageConfiguration(
                    id = OrtTestData.pkgIdentifier,
                    sourceArtifactUrl = OrtTestData.PKG_CURATED_SOURCE_ARTIFACT_URL,
                    pathExcludes = listOf(OrtTestData.pathExclude),
                    licenseFindingCurations = listOf(OrtTestData.licenseFindingCuration)
                ),
                OrtPackageConfiguration(
                    id = OrtTestData.pkgIdentifier,
                    vcs = VcsMatcher(
                        type = VcsType.GIT,
                        url = OrtTestData.PKG_CURATED_REPOSITORY_URL,
                        revision = OrtTestData.PKG_CURATED_REVISION
                    ),
                    pathExcludes = listOf(OrtTestData.pathExclude),
                    licenseFindingCurations = listOf(OrtTestData.licenseFindingCuration)
                )
            )

            service.storeResolvedPackageConfigurations(fixtures.ortRun.id, configurations)

            val resolvedConfiguration =
                dbExtension.fixtures.resolvedConfigurationRepository.getForOrtRun(fixtures.ortRun.id)

            resolvedConfiguration.shouldNotBeNull()
            resolvedConfiguration.packageConfigurations should containExactly(configurations.map { it.mapToModel() })
        }
    }

    "storeResolvedPackageCurations" should {
        "store the resolved package curations" {
            val curations = listOf(
                OrtResolvedPackageCurations(
                    OrtResolvedPackageCurations.Provider("provider1"),
                    curations = listOf(
                        OrtPackageCuration(
                            id = OrtIdentifier("Maven:org.example:package1:1.0"),
                            data = OrtPackageCurationData(
                                comment = "comment 1",
                                purl = "purl",
                                cpe = "cpe",
                                authors = setOf("author 1", "author 2"),
                                concludedLicense = "Apache-2.0".toSpdx(),
                                description = "description",
                                homepageUrl = "homepageUrl",
                                binaryArtifact = OrtRemoteArtifact(
                                    url = "binary URL",
                                    Hash.create("1234567890abcdef1234567890abcdef12345678")
                                ),
                                sourceArtifact = OrtRemoteArtifact(
                                    url = "source URL",
                                    Hash.create("abcdef1234567890abcdef1234567890abcdef12")
                                ),
                                vcs = VcsInfoCurationData(
                                    type = VcsType.GIT,
                                    url = "vcs URL",
                                    revision = "revision",
                                    path = "path"
                                ),
                                isMetadataOnly = false,
                                isModified = false,
                                declaredLicenseMapping = mapOf(
                                    "Apache 2.0" to "Apache-2.0".toSpdx(),
                                    "BSD 3" to "BSD-3-Clause".toSpdx()
                                )
                            )
                        ),
                        OrtPackageCuration(
                            id = OrtIdentifier("Maven:org.example:package1:1.0"),
                            data = OrtPackageCurationData(comment = "comment 2")
                        ),
                        OrtPackageCuration(
                            id = OrtIdentifier("Maven:org.example:package2:1.0"),
                            data = OrtPackageCurationData(comment = "comment 3")
                        )
                    )
                )
            )

            service.storeResolvedPackageCurations(fixtures.ortRun.id, curations)

            val resolvedConfiguration = fixtures.resolvedConfigurationRepository.getForOrtRun(fixtures.ortRun.id)

            resolvedConfiguration.shouldNotBeNull()
            resolvedConfiguration.packageCurations should containExactly(curations.map { it.mapToModel() })
        }
    }

    "storePackageCurationAssociations" should {
        "store the package curation associations" {
            val packageIdentifier = Identifier("Maven", "org.example", "package1", "1.0")
            val pkg = fixtures.generatePackage(packageIdentifier)

            fixtures.createAnalyzerRun(
                analyzerJobId = fixtures.analyzerJob.id,
                packages = setOf(pkg)
            )

            val curations = listOf(
                OrtResolvedPackageCurations(
                    provider = OrtResolvedPackageCurations.Provider("provider1"),
                    curations = listOf(
                        OrtPackageCuration(
                            id = OrtIdentifier("Maven:org.example:package1:1.0"),
                            data = OrtPackageCurationData(comment = "comment 1")
                        ),
                        OrtPackageCuration(
                            id = OrtIdentifier("Maven:org.example:package1:1.0"),
                            data = OrtPackageCurationData(comment = "comment 2")
                        )
                    )
                ),
                OrtResolvedPackageCurations(
                    provider = OrtResolvedPackageCurations.Provider("provider2"),
                    curations = listOf(
                        OrtPackageCuration(
                            id = OrtIdentifier("Maven:org.example:package1:1.0"),
                            data = OrtPackageCurationData(comment = "comment 3")
                        )
                    )
                )
            )

            service.storeResolvedPackageCurations(fixtures.ortRun.id, curations)

            service.storePackageCurationAssociations(
                ortRunId = fixtures.ortRun.id,
                packageCurationAssociations = mapOf(
                    packageIdentifier to listOf(
                        AppliedPackageCurationRef(providerName = "provider1", curationRank = 0),
                        AppliedPackageCurationRef(providerName = "provider2", curationRank = 0)
                    )
                )
            )

            val packageIds = dbExtension.db.transaction {
                PackagesTable
                    .innerJoin(IdentifiersTable)
                    .innerJoin(PackagesAnalyzerRunsTable)
                    .innerJoin(AnalyzerRunsTable)
                    .innerJoin(AnalyzerJobsTable)
                    .select(
                        PackagesTable.id,
                        IdentifiersTable.type,
                        IdentifiersTable.namespace,
                        IdentifiersTable.name,
                        IdentifiersTable.version
                    )
                    .where { AnalyzerJobsTable.ortRunId eq fixtures.ortRun.id }
                    .associate { row ->
                        Identifier(
                            type = row[IdentifiersTable.type],
                            namespace = row[IdentifiersTable.namespace],
                            name = row[IdentifiersTable.name],
                            version = row[IdentifiersTable.version]
                        ) to row[PackagesTable.id].value
                    }
            }

            val curationIds = dbExtension.db.transaction {
                ResolvedPackageCurationsTable
                    .innerJoin(ResolvedPackageCurationProvidersTable)
                    .innerJoin(PackageCurationProviderConfigsTable)
                    .innerJoin(ResolvedConfigurationsTable)
                    .select(
                        ResolvedPackageCurationsTable.id,
                        PackageCurationProviderConfigsTable.name,
                        ResolvedPackageCurationsTable.rank
                    )
                    .where { ResolvedConfigurationsTable.ortRunId eq fixtures.ortRun.id }
                    .associate { row ->
                        (row[PackageCurationProviderConfigsTable.name] to row[ResolvedPackageCurationsTable.rank]) to
                                row[ResolvedPackageCurationsTable.id].value
                    }
            }

            val storedRows = dbExtension.db.transaction {
                CuratedPackagesTable.selectAll()
                    .where { CuratedPackagesTable.ortRunId eq fixtures.ortRun.id }
                    .toList()
            }

            storedRows.map { row ->
                row[CuratedPackagesTable.packageId].value to row[CuratedPackagesTable.resolvedPackageCurationId].value
            } should containExactlyInAnyOrder(
                packageIds.getValue(packageIdentifier) to curationIds.getValue("provider1" to 0),
                packageIds.getValue(packageIdentifier) to curationIds.getValue("provider2" to 0)
            )
        }
    }

    "storeResolvedItems" should {
        "store the resolved items" {
            val issueResolution = IssueResolution(
                message = "message",
                reason = IssueResolutionReason.CANT_FIX_ISSUE,
                comment = "comment",
                source = ResolutionSource.REPOSITORY_FILE
            )
            val issue = Issue(
                timestamp = Clock.System.now(),
                source = "Test",
                message = "test issue",
                severity = Severity.WARNING
            )
            val resolvedItems = ResolvedItemsResult(
                issues = mapOf(issue to listOf(issueResolution))
            )

            service.storeResolvedItems(fixtures.ortRun.id, resolvedItems)

            val resolvedConfiguration =
                fixtures.resolvedConfigurationRepository.getForOrtRun(fixtures.ortRun.id)

            resolvedConfiguration.shouldNotBeNull()
            resolvedConfiguration.resolutions.issues should containExactly(issueResolution)
        }
    }

    "storeIssues" should {
        "store the issues" {
            val issues = listOf(
                Issue(
                    Instant.parse("2024-02-20T13:51:00Z"),
                    "issueSource",
                    "Some test issue",
                    Severity.HINT
                ),
                Issue(
                    Instant.parse("2024-02-20T13:52:00Z"),
                    "differentIssueSource",
                    "Some problematic issue",
                    Severity.WARNING
                )
            )

            service.storeIssues(fixtures.ortRun.id, issues)

            val storedIssues = fixtures.ortRunRepository.get(fixtures.ortRun.id)?.issues

            storedIssues shouldBe issues
        }
    }

    "updateIssueHowToFixTexts" should {
        "store the text and return the number of updated occurrences" {
            val ortRunId = fixtures.ortRun.id
            val issue = Issue(
                timestamp = Instant.parse("2026-01-01T12:00:00Z"),
                source = "Analyzer",
                message = "A test issue",
                severity = Severity.WARNING
            )
            service.storeIssues(ortRunId, listOf(issue))
            val updatedIssue = issue.copy(howToFix = "Upgrade to **2.0**.")

            service.updateIssueHowToFixTexts(ortRunId, listOf(updatedIssue)) shouldBe 1

            fixtures.ortRunRepository.get(ortRunId).shouldNotBeNull().issues.shouldBeSingleton {
                it shouldBe updatedIssue
            }
        }
    }

    "updateRevision" should {
        "update the revision" {
            val ortRun = fixtures.ortRun
            val revision = "main"

            service.updateRevision(ortRun.id, revision)

            val updatedOrtRun = fixtures.ortRunRepository.get(ortRun.id).shouldNotBeNull()
            updatedOrtRun.revision shouldBe revision
        }
    }

    "updateResolvedRevision" should {
        "update the resolved revision" {
            val ortRun = fixtures.ortRun
            val resolvedRevision = "0123456789abcdef0123456789abcdef01234567"

            service.updateResolvedRevision(ortRun.id, resolvedRevision)

            val updatedOrtRun = fixtures.ortRunRepository.get(ortRun.id).shouldNotBeNull()
            updatedOrtRun.resolvedRevision shouldBe resolvedRevision
        }
    }

    "generateOrtResult" should {
        "return repository information" {

            val vcsInfo = createVcsInfo("https://example.com/repo.git")
            val processedVcsInfo = createVcsInfo("https://example.com/repo-processed.git")
            val nestedVcsInfo1 = createVcsInfo("https://example.com/repo-nested-1.git")
            val nestedVcsInfo2 = createVcsInfo("https://example.com/repo-nested-2.git")

            val ortRun = createOrtRun(
                db,
                vcsInfo,
                processedVcsInfo,
                nestedVcsInfo1,
                nestedVcsInfo2,
                fixtures
            )

            val packageId = Identifier("Maven", "org.ossreviewtoolkit", "model", "1.0.0")
            val packageConfiguration = PackageConfiguration(id = packageId)
            service.storeResolvedPackageConfigurations(ortRun.id, listOf(packageConfiguration.mapToOrt()))

            val resolvedPackageCurations = listOf(
                ResolvedPackageCurations(
                    provider = PackageCurationProviderConfig(name = "test"),
                    curations = listOf(PackageCuration(packageId, PackageCurationData()))
                )
            )
            service.storeResolvedPackageCurations(
                ortRun.id,
                resolvedPackageCurations.map(ResolvedPackageCurations::mapToOrt)
            )

            val issue = Issue(Clock.System.now(), "test", "message", Severity.WARNING)
            val issueResolution = IssueResolution(
                message = "message",
                reason = IssueResolutionReason.CANT_FIX_ISSUE,
                comment = "comment",
                source = ResolutionSource.REPOSITORY_FILE
            )
            service.storeResolvedItems(ortRun.id, ResolvedItemsResult(issues = mapOf(issue to listOf(issueResolution))))

            service.generateOrtResult(ortRun).let { ortResult ->
                ortResult.repository.vcs shouldBe vcsInfo.mapToOrt()
                ortResult.repository.vcsProcessed shouldBe processedVcsInfo.mapToOrt()
                ortResult.repository.nestedRepositories["nested-1"] shouldBe nestedVcsInfo1.mapToOrt()
                ortResult.repository.nestedRepositories["nested-2"] shouldBe nestedVcsInfo2.mapToOrt()

                with(ortResult.resolvedConfiguration) {
                    licenseChoices shouldBe ortResult.repository.config.licenseChoices
                    packageConfigurations should containExactly(packageConfiguration.mapToOrt())
                    packageCurations should containExactly(
                        *resolvedPackageCurations.map(ResolvedPackageCurations::mapToOrt).toTypedArray()
                    )
                    resolutions.shouldNotBeNull().issues should containExactly(issueResolution.mapToOrt())
                }
            }
        }

        "throw IllegalArgumentException if repository info is required and does actually not exist" {
            shouldThrow<IllegalArgumentException> {
                service.generateOrtResult(fixtures.ortRun, failIfRepoInfoMissing = true)
            }
        }

        "contain common labels" {
            service.generateOrtResult(fixtures.ortRun, failIfRepoInfoMissing = false).let { ortResult ->
                ortResult.labels shouldContain ("runId" to fixtures.ortRun.id.toString())
            }
        }

        "filter out issues from the dependency graph" {
            val pkgId = Identifier("Maven", "org.apache.commons", "commons-configuration2", "2.13.0")
            val analyzerIssue = Issue(
                timestamp = Clock.System.now().minus(1.minutes).toDatabasePrecision(),
                source = "TestAnalyzer",
                message = "some error message",
                severity = Severity.WARNING,
                identifier = pkgId,
                worker = AnalyzerRunDao.ISSUE_WORKER_TYPE
            )
            val graphIssue = Issue(
                timestamp = Clock.System.now().minus(2.minutes).toDatabasePrecision(),
                source = "Maven",
                message = "Could not resolve package.",
                severity = Severity.ERROR,
                identifier = pkgId,
                worker = AnalyzerRunDao.ISSUE_WORKER_TYPE
            )

            val dependencyGraph = DependencyGraph(
                packages = listOf(pkgId),
                nodes = listOf(
                    DependencyGraphNode(
                        pkg = 0,
                        fragment = 0,
                        linkage = "DYNAMIC",
                        issues = listOf(graphIssue)
                    )
                ),
                edges = emptySet(),
                scopes = emptyMap()
            )

            val analyzerRun = AnalyzerRun(
                id = 1L,
                analyzerJobId = fixtures.analyzerJob.id,
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                environment = Environment(
                    ortVersion = "1.0.0",
                    javaVersion = "17",
                    os = "Linux",
                    processors = 8,
                    maxMemory = 16.gibibytes,
                    variables = emptyMap()
                ),
                config = AnalyzerConfiguration(
                    allowDynamicVersions = true,
                    enabledPackageManagers = emptyList(),
                    disabledPackageManagers = null,
                    packageManagers = null,
                    skipExcluded = true
                ),
                projects = emptySet(),
                packages = emptySet(),
                issues = listOf(analyzerIssue, graphIssue),
                dependencyGraphs = mapOf("Maven" to dependencyGraph)
            )

            val vcsInfo = createVcsInfo("https://example.com/repo.git")
            val processedVcsInfo = createVcsInfo("https://example.com/repo-processed.git")
            val nestedVcsInfo1 = createVcsInfo("https://example.com/repo-nested-1.git")
            val nestedVcsInfo2 = createVcsInfo("https://example.com/repo-nested-2.git")

            val ortRun = createOrtRun(
                db,
                vcsInfo,
                processedVcsInfo,
                nestedVcsInfo1,
                nestedVcsInfo2,
                fixtures
            )
            service.storeAnalyzerRun(analyzerRun)

            val ortResult = service.generateOrtResult(ortRun)
            ortResult.analyzer?.result?.issues?.get(pkgId.mapToOrt()).orEmpty().shouldBeSingleton {
                it shouldBe analyzerIssue.mapToOrt()
            }
        }
    }

    "filterScanResultsByVcsPath" should {
        "keep scan results unmodified if no VCS path is specified" {

            val provenances = createProvenances(vcsPath = "")
            val scanResults = createScanResults()

            service.filterScanResultsByVcsPath(provenances, scanResults).let { filteredOrtScanResults ->
                filteredOrtScanResults.shouldNotBeNull()
                with(filteredOrtScanResults) {
                    size shouldBe 1
                    first().apply {
                        summary.shouldNotBeNull()
                        with(summary) {
                            size shouldBe 1
                            first().apply {
                                // No findings are filtered out.
                                licenseFindings shouldHaveSize 2
                                copyrightFindings shouldHaveSize 2
                                snippetFindings shouldHaveSize 2
                            }
                        }
                    }
                }
            }
        }

        "filter out scan results that are not inside the VCS path" {

            val provenances = createProvenances(vcsPath = "npm/simple")
            val scanResults = createScanResults()

            service.filterScanResultsByVcsPath(provenances, scanResults).let { filteredOrtScanResults ->
                filteredOrtScanResults.shouldNotBeNull()
                with(filteredOrtScanResults) {
                    size shouldBe 1
                    first().apply {
                        summary.shouldNotBeNull()
                        with(summary) {
                            size shouldBe 1
                            first().apply {
                                // Only the findings within the VCS path are kept.
                                licenseFindings shouldHaveSize 1
                                copyrightFindings shouldHaveSize 1
                                snippetFindings shouldHaveSize 1
                            }
                        }
                    }
                }
            }
        }
    }
})

private suspend fun createOrtRun(
    db: Database,
    vcsInfo: VcsInfo?,
    processedVcsInfo: VcsInfo?,
    nestedVcsInfo1: VcsInfo,
    nestedVcsInfo2: VcsInfo,
    fixtures: Fixtures
) = db.transaction {
    val vcs = vcsInfo?.let(VcsInfoDao::getOrPut)
    val vcsProcessed = processedVcsInfo?.let(VcsInfoDao::getOrPut)
    val vcsNested = mapOf(
        "nested-1" to VcsInfoDao.getOrPut(nestedVcsInfo1),
        "nested-2" to VcsInfoDao.getOrPut(nestedVcsInfo2)
    )

    val ortRunDao = OrtRunDao[fixtures.ortRun.id]
    ortRunDao.vcsId = vcs?.id
    ortRunDao.vcsProcessedId = vcsProcessed?.id
    vcsNested.forEach { nestedRepository ->
        NestedRepositoriesTable.insert {
            it[ortRunId] = fixtures.ortRun.id
            it[vcsId] = nestedRepository.value.id
            it[path] = nestedRepository.key
        }
    }

    val repositoryConfiguration = repositoryConfigurationWithIncludes.mapToModel(fixtures.ortRun.id)

    fixtures.repositoryConfigurationRepository.create(
        ortRunId = ortRunDao.id.value,
        analyzerConfig = repositoryConfiguration.analyzerConfig,
        excludes = repositoryConfiguration.excludes,
        includes = repositoryConfiguration.includes,
        resolutions = repositoryConfiguration.resolutions,
        curations = repositoryConfiguration.curations,
        packageConfigurations = repositoryConfiguration.packageConfigurations,
        licenseChoices = repositoryConfiguration.licenseChoices,
        provenanceSnippetChoices = repositoryConfiguration.provenanceSnippetChoices
    )

    ortRunDao.mapToModel()
}

private fun createVcsInfo(url: String) = VcsInfo(RepositoryType.GIT, url, "revision", "path")

private fun createProvenances(vcsPath: String): Set<ProvenanceResolutionResult> = setOf(
    ProvenanceResolutionResult(
        id = Identifier("NPM", "", "accepts", "1.3.8"),
        packageProvenance = ArtifactProvenance(
            sourceArtifact = RemoteArtifact(
                url = "https://registry.npmjs.org/accepts/-/accepts-1.3.8.tgz",
                hashValue = "0bf0be125b67014adcb0b0921e62db7bffe16b2e",
                hashAlgorithm = "SHA-1"
            )
        )
    ),
    ProvenanceResolutionResult(
        id = Identifier("NPM", "", "ocaas-test-reference", "0.0.1"),
        packageProvenance = RepositoryProvenance(
            vcsInfo = VcsInfo(
                type = RepositoryType.GIT,
                url = "https://github.com/bosch-ocaas/ocaas-test-projects.git",
                revision = "05f320aff2e2b565f150a48a4f801382f6cf5987",
                path = vcsPath
            ),
            resolvedRevision = "05f320aff2e2b565f150a48a4f801382f6cf5987"
        )
    )
)

private fun createScanResults(): Set<ScanResult> = setOf(
    ScanResult(
        provenance = RepositoryProvenance(
            vcsInfo = VcsInfo(
                type = RepositoryType.GIT,
                url = "https://github.com/bosch-ocaas/ocaas-test-projects.git",
                revision = "05f320aff2e2b565f150a48a4f801382f6cf5987",
                path = ""
            ),
            resolvedRevision = "05f320aff2e2b565f150a48a4f801382f6cf5987"
        ),
        scanner = ScannerDetail("scanner", "1.0.0", ""),
        summary = ScanSummary(
            startTime = Clock.System.now(),
            endTime = Clock.System.now(),
            hash = Clock.System.now().toString(),
            licenseFindings = setOf(
                LicenseFinding(
                    spdxLicense = "Apache-2.0",
                    location = TextLocation(
                        path = "gradle-inspector/bootstrap-java17/.ort.yml",
                        startLine = 20,
                        endLine = 20
                    )
                ),
                LicenseFinding(
                    spdxLicense = "ISC",
                    location = TextLocation(
                        path = "npm/simple/package.json",
                        startLine = 6,
                        endLine = 6
                    )
                )
            ),
            copyrightFindings = setOf(
                CopyrightFinding(
                    statement = "Copyright (c) 2015-2021 the original",
                    location = TextLocation(
                        path = "gradle-inspector/bootstrap-java17/gradlew",
                        startLine = 4,
                        endLine = 4
                    )
                ),
                CopyrightFinding(
                    statement = "Copyright (c) 2024 the test team",
                    location = TextLocation(
                        path = "npm/simple/README.md",
                        startLine = 1,
                        endLine = 1
                    )
                )
            ),
            snippetFindings = setOf(
                SnippetFinding(
                    location = TextLocation(
                        path = "gradle-inspector/bootstrap-java17/gradlew",
                        startLine = 1,
                        endLine = 10
                    ),
                    snippets = emptySet()
                ),
                SnippetFinding(
                    location = TextLocation(
                        path = "npm/simple/README.md",
                        startLine = 1,
                        endLine = 10
                    ),
                    snippets = emptySet()
                )
            )
        ),
        additionalData = emptyMap()
    )
)

private val pathInclude = PathInclude(
    pattern = "included/**",
    reason = PathIncludeReason.OTHER,
    comment = "Test path include."
)
private val scopeInclude = ScopeInclude(
    pattern = "compile",
    reason = ScopeIncludeReason.SOURCE_OF,
    comment = "Test scope include."
)
private val includes = Includes(listOf(pathInclude), listOf(scopeInclude))

/**
 * A repository configuration that contains path and scope includes to test that the includes are correctly processed
 * by the service under test.
 */
private val repositoryConfigurationWithIncludes = OrtTestData.repository.config.copy(includes = includes)

private val providerIssue = Issue(
    timestamp = Clock.System.now().toDatabasePrecision(),
    source = "Advisor",
    message = "Failed to create provider 'OSS Index'",
    severity = Severity.ERROR,
    worker = "advisor"
)
