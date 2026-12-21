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

package org.eclipse.apoapsis.ortserver.core.api

import com.typesafe.config.ConfigFactory

import io.kotest.assertions.AssertionErrorBuilder
import io.kotest.assertions.ktor.client.haveHeader
import io.kotest.assertions.ktor.client.shouldHaveStatus
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.engine.spec.tempdir
import io.kotest.inspectors.forAll
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.collections.haveSize
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.file.aFile
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.jvm.javaio.copyTo

import io.mockk.mockk

import java.io.File
import java.io.IOException
import java.util.EnumSet

import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApi
import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApiFindingProvenance
import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApiFindingScanner
import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToApiSummary
import org.eclipse.apoapsis.ortserver.api.v1.mapping.mapToModel
import org.eclipse.apoapsis.ortserver.api.v1.model.ComparisonOperator
import org.eclipse.apoapsis.ortserver.api.v1.model.CopyrightFindingStatus
import org.eclipse.apoapsis.ortserver.api.v1.model.Criticality as ApiCriticality
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedCopyrightFinding
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicenseExpressionSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicenseFinding
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicensePackageSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicenseSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicensesInfo
import org.eclipse.apoapsis.ortserver.api.v1.model.DetectedLicensesState
import org.eclipse.apoapsis.ortserver.api.v1.model.EcosystemStats
import org.eclipse.apoapsis.ortserver.api.v1.model.FilterOperatorAndValue
import org.eclipse.apoapsis.ortserver.api.v1.model.Issue as ApiIssue
import org.eclipse.apoapsis.ortserver.api.v1.model.JobSummaries
import org.eclipse.apoapsis.ortserver.api.v1.model.Jobs
import org.eclipse.apoapsis.ortserver.api.v1.model.LicenseCategory
import org.eclipse.apoapsis.ortserver.api.v1.model.LicenseFindingStatus
import org.eclipse.apoapsis.ortserver.api.v1.model.LicenseSource as ApiLicenseSource
import org.eclipse.apoapsis.ortserver.api.v1.model.Licenses
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRun as ApiOrtRun
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatistics
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunStatus as ApiOrtRunStatus
import org.eclipse.apoapsis.ortserver.api.v1.model.OrtRunSummary
import org.eclipse.apoapsis.ortserver.api.v1.model.Package as ApiPackage
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.PackageHealthMetrics
import org.eclipse.apoapsis.ortserver.api.v1.model.PathExclude as ApiPathExclude
import org.eclipse.apoapsis.ortserver.api.v1.model.PathExcludeReason as ApiPathExcludeReason
import org.eclipse.apoapsis.ortserver.api.v1.model.PathInclude as ApiPathInclude
import org.eclipse.apoapsis.ortserver.api.v1.model.PathIncludeReason as ApiPathIncludeReason
import org.eclipse.apoapsis.ortserver.api.v1.model.PathIncludesExcludes as ApiPathIncludesExcludes
import org.eclipse.apoapsis.ortserver.api.v1.model.Project as ApiProject
import org.eclipse.apoapsis.ortserver.api.v1.model.ProjectFilters
import org.eclipse.apoapsis.ortserver.api.v1.model.RuleViolation as ApiRuleViolation
import org.eclipse.apoapsis.ortserver.api.v1.model.ScopeExclude as ApiScopeExclude
import org.eclipse.apoapsis.ortserver.api.v1.model.ScopeExcludeReason as ApiScopeExcludeReason
import org.eclipse.apoapsis.ortserver.api.v1.model.ScopeInclude as ApiScopeInclude
import org.eclipse.apoapsis.ortserver.api.v1.model.ScopeIncludeReason as ApiScopeIncludeReason
import org.eclipse.apoapsis.ortserver.api.v1.model.ScopeIncludesExcludes as ApiScopeIncludesExcludes
import org.eclipse.apoapsis.ortserver.api.v1.model.Severity as ApiSeverity
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityRating
import org.eclipse.apoapsis.ortserver.api.v1.model.VulnerabilityWithDetails
import org.eclipse.apoapsis.ortserver.components.authorization.rights.RepositoryRole
import org.eclipse.apoapsis.ortserver.config.ConfigManager
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedFiles
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedLicenseExpressions
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedPackageLicenses
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedProjectLicenses
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.test.createScanResult
import org.eclipse.apoapsis.ortserver.dao.test.testScanResultProvenance
import org.eclipse.apoapsis.ortserver.dao.test.testScanner
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.dao.utils.toDatabasePrecision
import org.eclipse.apoapsis.ortserver.logaccess.LogFileCriteria
import org.eclipse.apoapsis.ortserver.logaccess.LogFileProviderFactoryForTesting
import org.eclipse.apoapsis.ortserver.model.AdvisorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.AnalyzerJobConfiguration
import org.eclipse.apoapsis.ortserver.model.CompoundHierarchyId
import org.eclipse.apoapsis.ortserver.model.EvaluatorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.JobConfigurations
import org.eclipse.apoapsis.ortserver.model.JobStatus
import org.eclipse.apoapsis.ortserver.model.LogLevel
import org.eclipse.apoapsis.ortserver.model.LogSource
import org.eclipse.apoapsis.ortserver.model.OrganizationId
import org.eclipse.apoapsis.ortserver.model.OrtRun
import org.eclipse.apoapsis.ortserver.model.OrtRunStatus
import org.eclipse.apoapsis.ortserver.model.PluginConfig
import org.eclipse.apoapsis.ortserver.model.ProductId
import org.eclipse.apoapsis.ortserver.model.RepositoryId
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.ResolvablePluginConfig
import org.eclipse.apoapsis.ortserver.model.ResolvableSecret
import org.eclipse.apoapsis.ortserver.model.SecretSource
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.User
import org.eclipse.apoapsis.ortserver.model.VulnerabilityRating as ModelVulnerabilityRating
import org.eclipse.apoapsis.ortserver.model.repositories.OrtRunRepository
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.AppliedPackageCurationRef
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.PackageCurationProviderConfig
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedItemsResult
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedPackageCurations
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.LicenseSource
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.Project
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFileFinding
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.model.runs.RuleViolation
import org.eclipse.apoapsis.ortserver.model.runs.ShortestDependencyPath
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorResult
import org.eclipse.apoapsis.ortserver.model.runs.advisor.Criticality
import org.eclipse.apoapsis.ortserver.model.runs.advisor.HealthMetric
import org.eclipse.apoapsis.ortserver.model.runs.advisor.HealthSummary
import org.eclipse.apoapsis.ortserver.model.runs.advisor.Vulnerability
import org.eclipse.apoapsis.ortserver.model.runs.advisor.VulnerabilityReference
import org.eclipse.apoapsis.ortserver.model.runs.reporter.Report
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCurationData
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathInclude
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathIncludesExcludes
import org.eclipse.apoapsis.ortserver.model.runs.repository.ResolutionSource
import org.eclipse.apoapsis.ortserver.model.runs.repository.RuleViolationResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.RuleViolationResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.RunIncludesExcludes
import org.eclipse.apoapsis.ortserver.model.runs.repository.ScopeExclude
import org.eclipse.apoapsis.ortserver.model.runs.repository.ScopeInclude
import org.eclipse.apoapsis.ortserver.model.runs.repository.ScopeIncludesExcludes
import org.eclipse.apoapsis.ortserver.model.runs.repository.VulnerabilityResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.VulnerabilityResolutionReason
import org.eclipse.apoapsis.ortserver.model.util.asPresent
import org.eclipse.apoapsis.ortserver.services.OrganizationService
import org.eclipse.apoapsis.ortserver.services.ProductService
import org.eclipse.apoapsis.ortserver.shared.apimappings.mapToApi
import org.eclipse.apoapsis.ortserver.shared.apimodel.ErrorResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier as ApiIdentifier
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.PagedSearchResponse
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortDirection
import org.eclipse.apoapsis.ortserver.shared.apimodel.SortProperty
import org.eclipse.apoapsis.ortserver.shared.apimodel.VulnerabilityResolutionReason as ApiVulnerabilityResolutionReason
import org.eclipse.apoapsis.ortserver.shared.ktorutils.shouldHaveBody
import org.eclipse.apoapsis.ortserver.storage.Key
import org.eclipse.apoapsis.ortserver.storage.Storage
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.ossreviewtoolkit.utils.common.ArchiveType
import org.ossreviewtoolkit.utils.common.unpack

@Suppress("LargeClass")
class RunsRouteIntegrationTest : AbstractIntegrationTest({
    tags(Integration)

    lateinit var ortRunRepository: OrtRunRepository
    lateinit var organizationService: OrganizationService
    lateinit var productService: ProductService

    var repositoryId = -1L
    lateinit var hierarchyId: CompoundHierarchyId

    beforeEach {
        organizationService = OrganizationService(
            dbExtension.db,
            dbExtension.fixtures.organizationRepository,
            dbExtension.fixtures.productRepository,
            dbExtension.fixtures.repositoryRepository,
            mockk()
        )

        productService = ProductService(
            dbExtension.db,
            dbExtension.fixtures.productRepository,
            dbExtension.fixtures.repositoryRepository,
            dbExtension.fixtures.ortRunRepository,
            mockk()
        )

        ortRunRepository = dbExtension.fixtures.ortRunRepository

        val orgId = organizationService.createOrganization(name = "name", description = "description").id
        val productId =
            organizationService.createProduct(name = "name", description = "description", organizationId = orgId).id
        repositoryId = productService.createRepository(
            type = RepositoryType.GIT,
            url = "https://example.org/repo.git",
            productId = productId,
            name = "repo",
            description = "description"
        ).id
        hierarchyId = CompoundHierarchyId.forRepository(
            OrganizationId(orgId),
            ProductId(productId),
            RepositoryId(repositoryId)
        )

        LogFileProviderFactoryForTesting.reset()
    }

    val labelsMap = mapOf("label1" to "value1", "label2" to "value2")
    val reportFile = "disclosure-document-pdf"
    val reportData = "Data of the report to download".toByteArray()

    /** Create an [OrtRun] containing the given [projects]. */
    suspend fun createRunWithPackages(
        packages: Set<Package>,
        excludedPackageIds: Set<Identifier> = emptySet(),
        curatedPackageIds: Set<Identifier> = emptySet()
    ): OrtRun {
        val ortRun = dbExtension.fixtures.createOrtRun(
            repositoryId = repositoryId,
            revision = "revision",
            jobConfigurations = JobConfigurations()
        )
        val analyzerJob = dbExtension.fixtures.createAnalyzerJob(
            ortRunId = ortRun.id,
            configuration = AnalyzerJobConfiguration()
        )

        dbExtension.fixtures.createAnalyzerRun(
            analyzerJob.id,
            packages = packages,
            excludedPackageIds = excludedPackageIds,
            // Only packages with a curated package have a resolved package.
            curatedPackages = packages.filterTo(mutableSetOf()) { it.identifier in curatedPackageIds }
        )

        return ortRun
    }

    suspend fun createRunWithProjects(
        projects: Set<Project>,
        excludedProjectIds: Set<Identifier> = emptySet()
    ): OrtRun {
        val ortRun = dbExtension.fixtures.createOrtRun(
            repositoryId = repositoryId,
            revision = "revision",
            jobConfigurations = JobConfigurations()
        )
        val analyzerJob = dbExtension.fixtures.createAnalyzerJob(
            ortRunId = ortRun.id,
            configuration = AnalyzerJobConfiguration()
        )

        dbExtension.fixtures.createAnalyzerRun(
            analyzerJob.id,
            projects = projects,
            excludedProjectIds = excludedProjectIds
        )

        return ortRun
    }

    /**
     * Create an ORT run with health data for two packages: Scorecard and CrOSSD results for "alpha", with an overall
     * score of 8 of 10, and for "beta", with an overall score of 3 of 10.
     */
    suspend fun createRunWithHealthMetrics(): OrtRun {
        val ortRun = dbExtension.fixtures.createOrtRun(
            repositoryId = repositoryId,
            revision = "revision",
            jobConfigurations = JobConfigurations()
        )

        val alpha = Identifier("Maven", "com.example", "alpha", "1.0")
        val beta = Identifier("NPM", "", "beta", "2.0")
        val packages = setOf(alpha, beta).mapTo(mutableSetOf()) { dbExtension.fixtures.generatePackage(it) }

        dbExtension.fixtures.createAnalyzerRun(
            analyzerJobId = dbExtension.fixtures.createAnalyzerJob(ortRunId = ortRun.id).id,
            packages = packages,
            curatedPackages = packages.mapTo(mutableSetOf()) { pkg ->
                pkg.copy(purl = pkg.purl.replace("alpha", "alpha-curated"))
            }
        )

        val advisorJob = dbExtension.fixtures.createAdvisorJob(
            ortRunId = ortRun.id,
            configuration = AdvisorJobConfiguration(advisors = listOf("Crossd", "Scorecard"))
        )

        fun metric(name: String, value: Double?, criticality: Criticality?) = HealthMetric(
            name = name,
            documentation = null,
            documentationLink = null,
            minValue = 0.0,
            maxValue = 10.0,
            higherIsBetter = true,
            value = value,
            referenceValue = null,
            criticality = criticality,
            reason = null,
            details = emptyList()
        )

        fun result(advisorName: String, metrics: List<HealthMetric>, overallScore: Double? = null) = AdvisorResult(
            advisorName = advisorName,
            startTime = Clock.System.now().toDatabasePrecision(),
            endTime = Clock.System.now().toDatabasePrecision(),
            issues = emptyList(),
            vulnerabilities = emptyList(),
            healthMetrics = metrics,
            healthSummary = overallScore?.let {
                HealthSummary(
                    overallScore = metric("Aggregate-Score", it, null),
                    analyzedAt = null,
                    analyzedRevision = null,
                    toolVersion = null
                )
            }
        )

        dbExtension.fixtures.advisorRunRepository.create(
            advisorJobId = advisorJob.id,
            startTime = Clock.System.now().toDatabasePrecision(),
            endTime = Clock.System.now().toDatabasePrecision(),
            environment = generateAdvisorEnvironment(),
            config = generateAdvisorConfiguration(),
            providerIssues = emptySet(),
            results = mapOf(
                alpha to listOf(
                    result("Scorecard", listOf(metric("Code-Review", 0.0, Criticality.CRITICAL)), overallScore = 8.0),
                    result("Crossd", listOf(metric("Elephant-Factor", 5.0, Criticality.MEDIUM)))
                ),
                beta to listOf(
                    result("Scorecard", listOf(metric("License", 10.0, Criticality.LOW)), overallScore = 3.0),
                    result("Crossd", listOf(metric("Elephant-Factor", 2.0, Criticality.HIGH)))
                )
            )
        )

        return ortRun
    }

    /** Create an [OrtRun], store a report for the created run, and return the created run. */
    suspend fun createReport(): OrtRun {
        val run = dbExtension.fixtures.createOrtRun(repositoryId)
        val key = Key("${run.id}|$reportFile")

        val storage = Storage.create(
            "reportStorage",
            ConfigManager.create(ConfigFactory.load("application-test.conf")),
            dbExtension.db
        )
        storage.write(key, reportData, "application/pdf")

        val reporterJob = dbExtension.fixtures.createReporterJob(ortRunId = run.id)
        val report = Report(reportFile, "", Instant.fromEpochSeconds(0), sizeInBytes = 1024L)
        dbExtension.fixtures.reporterRunRepository.create(
            reporterJob.id,
            Clock.System.now() - 1.minutes,
            Clock.System.now(),
            listOf(report)
        )

        return run
    }

    /**
     * Create an [OrtRun] that can be used for a test for downloading log files. Log files for this run are
     * generated and added to the test log access provider expecting that they are queried for the given [levels].
     * By default, the run can be marked as [completed][complete].
     */
    suspend fun prepareLogTest(levels: Set<LogLevel>, complete: Boolean = true): OrtRun {
        val logFileDir = tempdir()
        val run = dbExtension.fixtures.createOrtRun(repositoryId)
        val updatedRun = if (complete) {
            dbExtension.fixtures.ortRunRepository.update(run.id, status = OrtRunStatus.FINISHED.asPresent())
        } else {
            run
        }

        LogSource.entries.forEach { source ->
            val logFile = logFileDir.resolve("${source.name}.log")
            logFile.writeText(logFileContent(source))

            val logCriteria = LogFileCriteria(
                ortRunId = run.id,
                source = source,
                levels = levels,
                startTime = updatedRun.createdAt,
                endTime = updatedRun.finishedAt
            )
            LogFileProviderFactoryForTesting.addLogFile(logCriteria, logFile)
        }

        return updatedRun
    }

    /**
     * Check the given [response] of a request to download a log file. In case of a failure, generate a helpful
     * error message. Otherwise, return the channel for downloading the archive file.
     */
    suspend fun checkLogFileResponse(response: HttpResponse): ByteReadChannel {
        if (!response.status.isSuccess()) {
            AssertionErrorBuilder.fail("Request failed: ${response.status} - ${response.body<ErrorResponse>()}")
        }

        return response.bodyAsChannel()
    }

    /**
     * Check whether the given [channel] from the response to download a log archive contains the log files for the
     * given [sources].
     */
    suspend fun checkLogArchiveChannel(channel: ByteReadChannel, sources: Set<LogSource>) {
        val downloadDir = tempdir()
        val downloadFile = downloadDir.resolve("logs.zip")

        downloadFile.outputStream().use { out ->
            channel.copyTo(out)
        }

        checkLogArchive(downloadFile, sources)
    }

    data class IssueRouteScenario(
        val ortRun: OrtRun,
        val resolvedIssue: Issue,
        val unresolvedIssue: Issue,
        val resolvedIssuePurl: String
    )

    suspend fun createIssueRouteScenario(): IssueRouteScenario {
        val ortRun = dbExtension.fixtures.createOrtRun(
            repositoryId = repositoryId,
            revision = "revision",
            jobConfigurations = JobConfigurations()
        )
        val resolvedPackage = dbExtension.fixtures.generatePackage(
            Identifier("Maven", "com.example", "alpha-lib", "1.0")
        )
        val unresolvedPackage = dbExtension.fixtures.generatePackage(
            Identifier("NPM", "org.example", "beta-lib", "2.0")
        )
        val now = Clock.System.now()
        val resolvedIssue = Issue(
            timestamp = now.toDatabasePrecision(),
            source = "Zulu",
            message = "resolved alpha issue",
            severity = Severity.ERROR,
            identifier = resolvedPackage.identifier,
            howToFix = "## How to fix\n\nUpgrade `alpha-lib` to **2.0**."
        )
        val unresolvedIssue = Issue(
            timestamp = now.plus(1.seconds).toDatabasePrecision(),
            source = "Alpha",
            message = "unresolved beta issue",
            severity = Severity.WARNING,
            identifier = unresolvedPackage.identifier
        )

        dbExtension.fixtures.ortRunRepository.update(
            ortRun.id,
            issues = listOf(resolvedIssue, unresolvedIssue).asPresent()
        )

        val analyzerJob = dbExtension.fixtures.createAnalyzerJob(ortRun.id)
        dbExtension.fixtures.createAnalyzerRun(
            analyzerJob.id,
            packages = setOf(resolvedPackage, unresolvedPackage)
        )

        val resolution = IssueResolution(
            message = resolvedIssue.message,
            reason = IssueResolutionReason.CANT_FIX_ISSUE,
            comment = "Known issue",
            source = ResolutionSource.REPOSITORY_FILE
        )
        dbExtension.fixtures.resolvedConfigurationRepository.addResolutions(
            ortRun.id,
            ResolvedItemsResult(issues = mapOf(resolvedIssue to listOf(resolution)))
        )

        return IssueRouteScenario(ortRun, resolvedIssue, unresolvedIssue, resolvedPackage.purl)
    }

    data class RuleViolationRouteScenario(
        val ortRun: OrtRun,
        val resolvedViolation: RuleViolation,
        val warningViolation: RuleViolation,
        val hintViolation: RuleViolation,
        val resolvedViolationPurl: String
    )

    suspend fun createRuleViolationRouteScenario(includeDuplicateRule: Boolean = false): RuleViolationRouteScenario {
        val ortRun = dbExtension.fixtures.createOrtRun(
            repositoryId = repositoryId,
            revision = "revision",
            jobConfigurations = JobConfigurations()
        )
        val resolvedPackage = dbExtension.fixtures.generatePackage(
            Identifier("Maven", "com.example", "alpha-lib", "1.0")
        )
        val warningPackage = dbExtension.fixtures.generatePackage(
            Identifier("NPM", "org.example", "beta-lib", "2.0")
        )
        val hintPackage = dbExtension.fixtures.generatePackage(
            Identifier("PyPI", "", "gamma-lib", "3.0")
        )
        val resolvedViolation = RuleViolation(
            rule = "zebra-rule",
            id = resolvedPackage.identifier,
            license = "MIT",
            licenseSources = setOf(LicenseSource.DECLARED),
            severity = Severity.ERROR,
            message = "resolved alpha violation",
            howToFix = "Fix alpha"
        )
        val warningViolation = RuleViolation(
            rule = "middle-rule",
            id = warningPackage.identifier,
            license = "Apache-2.0",
            licenseSources = setOf(LicenseSource.CONCLUDED),
            severity = Severity.WARNING,
            message = "unresolved beta violation",
            howToFix = "Fix beta"
        )
        val hintViolation = RuleViolation(
            rule = "Alpha-rule",
            id = hintPackage.identifier,
            license = "BSD-2-Clause",
            licenseSources = setOf(LicenseSource.DETECTED),
            severity = Severity.HINT,
            message = "unresolved gamma violation",
            howToFix = "Fix gamma"
        )

        val analyzerJob = dbExtension.fixtures.createAnalyzerJob(ortRun.id)
        dbExtension.fixtures.createAnalyzerRun(
            analyzerJob.id,
            packages = setOf(resolvedPackage, warningPackage, hintPackage)
        )

        val evaluatorJob = dbExtension.fixtures.createEvaluatorJob(
            ortRunId = ortRun.id,
            configuration = EvaluatorJobConfiguration()
        )
        val violations = listOf(resolvedViolation, warningViolation, hintViolation).toMutableList()
        if (includeDuplicateRule) {
            violations += hintViolation.copy(message = "another violation from the same rule")
        }

        dbExtension.fixtures.evaluatorRunRepository.create(
            evaluatorJobId = evaluatorJob.id,
            startTime = Clock.System.now().toDatabasePrecision(),
            endTime = Clock.System.now().toDatabasePrecision(),
            environment = Environment.EMPTY,
            violations = violations
        )

        val resolution = RuleViolationResolution(
            message = resolvedViolation.message,
            reason = RuleViolationResolutionReason.CANT_FIX_EXCEPTION,
            comment = "Known violation",
            source = ResolutionSource.REPOSITORY_FILE
        )
        dbExtension.fixtures.resolvedConfigurationRepository.addResolutions(
            ortRun.id,
            ResolvedItemsResult(ruleViolations = mapOf(resolvedViolation to listOf(resolution)))
        )

        return RuleViolationRouteScenario(
            ortRun,
            resolvedViolation,
            warningViolation,
            hintViolation,
            resolvedPackage.purl
        )
    }

    "GET /runs/{runId}" should {
        "return the requested ORT run" {
            integrationTestApplication {
                val run = ortRunRepository.create(
                    repositoryId,
                    "revision",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t1",
                    null
                )

                val issue = ApiIssue(
                    timestamp = Clock.System.now().toDatabasePrecision(),
                    source = "Integration-Test",
                    message = "This is a test issue",
                    severity = ApiSeverity.WARNING,
                    affectedPath = "test/path",
                    identifier = ApiIdentifier("test", "test-ns", "test-name", "test-version"),
                    worker = "Analyzer"
                )
                ortRunRepository.update(run.id, issues = listOf(issue.mapToModel()).asPresent())

                val response = superuserClient.get("/api/v1/runs/${run.id}")

                response shouldHaveStatus HttpStatusCode.OK
                val expectedBody = run.mapToApi(Jobs()).copy(issues = listOf(issue))
                response shouldHaveBody expectedBody
            }
        }

        "return the includes and excludes requested for the run" {
            integrationTestApplication {
                val run = ortRunRepository.create(
                    repositoryId,
                    "revision",
                    null,
                    JobConfigurations(),
                    null,
                    labelsMap,
                    traceId = "t1",
                    null,
                    includesExcludes = RunIncludesExcludes(
                        paths = PathIncludesExcludes(
                            includes = listOf(PathInclude("src/**", "SOURCE_OF", "Sources.")),
                            excludes = listOf(PathExclude("docs/**", "DOCUMENTATION_OF", ""))
                        ),
                        scopes = ScopeIncludesExcludes(
                            includes = listOf(ScopeInclude("compile", "SOURCE_OF", "")),
                            excludes = listOf(ScopeExclude("test.*", "TEST_DEPENDENCY_OF", "Tests."))
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${run.id}")

                response shouldHaveStatus HttpStatusCode.OK
                with(response.body<ApiOrtRun>()) {
                    paths shouldBe ApiPathIncludesExcludes(
                        includes = listOf(ApiPathInclude("src/**", ApiPathIncludeReason.SOURCE_OF, "Sources.")),
                        excludes = listOf(ApiPathExclude("docs/**", ApiPathExcludeReason.DOCUMENTATION_OF))
                    )
                    scopes shouldBe ApiScopeIncludesExcludes(
                        includes = listOf(ApiScopeInclude("compile", ApiScopeIncludeReason.SOURCE_OF)),
                        excludes = listOf(
                            ApiScopeExclude("test.*", ApiScopeExcludeReason.TEST_DEPENDENCY_OF, "Tests.")
                        )
                    )
                }
            }
        }

        "include job details" {
            integrationTestApplication {
                val run = ortRunRepository.create(
                    repositoryId,
                    "revision",
                    null,
                    JobConfigurations(),
                    "testContext",
                    labelsMap,
                    traceId = "trace",
                    null
                )

                val jobs = dbExtension.fixtures.createJobs(run.id).mapToApi()

                val response = superuserClient.get("/api/v1/runs/${run.id}")

                response shouldHaveStatus HttpStatusCode.OK
                response shouldHaveBody run.mapToApi(jobs)
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val run = ortRunRepository.create(
                repositoryId,
                "revision",
                null,
                JobConfigurations(),
                null,
                labelsMap,
                traceId = "test-trace-id",
                null
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${run.id}")
            }
        }

        "include name of the user that triggered this run" {
            val userDisplayName = User("user-id", "username", "full name")
            integrationTestApplication {
                val run = ortRunRepository.create(
                    repositoryId,
                    "revision",
                    null,
                    JobConfigurations(),
                    "testContext",
                    labelsMap,
                    traceId = "trace",
                    null,
                    userDisplayName
                )

                val response = superuserClient.get("/api/v1/runs/${run.id}")

                response shouldHaveStatus HttpStatusCode.OK

                val ortRun = response.body<ApiOrtRun>()
                ortRun shouldNotBeNull {
                    this.userDisplayName shouldNotBeNull {
                        this.username shouldBe userDisplayName.username
                        this.fullName shouldBe userDisplayName.fullName
                    }
                }
            }
        }

        "update the name of the user if user already exists" {
            val userDisplayName1 = User("user-id", "username", "full name")
            val userDisplayName2 = User("user-id", "new-username", "new full name")
            integrationTestApplication {
                val run1 = ortRunRepository.create(
                    repositoryId,
                    "revision",
                    null,
                    JobConfigurations(),
                    "testContext",
                    labelsMap,
                    traceId = "trace",
                    null,
                    userDisplayName1
                )

                val response1 = superuserClient.get("/api/v1/runs/${run1.id}")
                response1 shouldHaveStatus HttpStatusCode.OK

                // User is already created by the previous request, now do another request with different
                // username and full name and check if it is updated.
                val run2 = ortRunRepository.create(
                    repositoryId,
                    "revision",
                    null,
                    JobConfigurations(),
                    "testContext",
                    labelsMap,
                    traceId = "trace",
                    null,
                    userDisplayName2
                )

                val response2 = superuserClient.get("/api/v1/runs/${run2.id}")
                response2 shouldHaveStatus HttpStatusCode.OK

                val ortRun2 = response2.body<ApiOrtRun>()
                ortRun2 shouldNotBeNull {
                    this.userDisplayName shouldNotBeNull {
                        this.username shouldBe userDisplayName2.username
                        this.fullName shouldBe userDisplayName2.fullName
                    }
                }
            }
        }
    }

    "DELETE /runs/{runId}" should {
        "should require role RepositoryPermission.DELETE" {
            val run = ortRunRepository.create(
                repositoryId,
                "revision",
                null,
                JobConfigurations(),
                "jobConfigContext",
                labelsMap,
                traceId = "t1",
                null
            )

            requestShouldRequireRole(RepositoryRole.ADMIN, hierarchyId, HttpStatusCode.NoContent) {
                delete("/api/v1/runs/${run.id}")
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                val response = superuserClient.delete("/api/v1/runs/12345")

                response shouldHaveStatus HttpStatusCode.NotFound
            }
        }

        "delete an ORT run" {
            val run = ortRunRepository.create(
                repositoryId,
                "revision",
                null,
                JobConfigurations(),
                "jobConfigContext",
                labelsMap,
                traceId = "t1",
                null
            )

            integrationTestApplication {
                val response = superuserClient.delete("/api/v1/runs/${run.id}")

                response shouldHaveStatus HttpStatusCode.NoContent

                ortRunRepository.get(run.id) shouldBe beNull()
            }
        }
    }

    "GET /runs/{runId}/logs/" should {
        "download an archive with all logs" {
            integrationTestApplication {
                val run = prepareLogTest(EnumSet.of(LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO))

                val channel = checkLogFileResponse(superuserClient.get("/api/v1/runs/${run.id}/logs"))

                checkLogArchiveChannel(channel, EnumSet.allOf(LogSource::class.java))
            }
        }

        "set correct response headers" {
            integrationTestApplication {
                val run = prepareLogTest(EnumSet.of(LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO))

                val response = superuserClient.get("/api/v1/runs/${run.id}/logs")

                val expectedContentDispositionHeader = "attachment; filename=run-${run.id}-INFO-logs.zip"
                response.headers["Content-Disposition"] shouldBe expectedContentDispositionHeader
                response.headers["Content-Type"] shouldBe "application/zip"
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                val response = superuserClient.get("/api/v1/runs/12345/logs")

                response shouldHaveStatus HttpStatusCode.NotFound
            }
        }

        "handle a run that is not yet complete" {
            integrationTestApplication {
                val run = prepareLogTest(EnumSet.of(LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO), complete = false)

                val channel = checkLogFileResponse(superuserClient.get("/api/v1/runs/${run.id}/logs"))

                checkLogArchiveChannel(channel, EnumSet.allOf(LogSource::class.java))

                val logRequests = LogFileProviderFactoryForTesting.requests()
                logRequests shouldHaveSize LogSource.entries.size
                logRequests.forAll { request ->
                    val endTime = request.endTime.shouldNotBeNull()
                    val delta = Clock.System.now() - endTime
                    delta.inWholeMilliseconds shouldBeGreaterThan 0
                    delta.inWholeMilliseconds shouldBeLessThan 10000
                }
            }
        }

        "support specifying the log level" {
            integrationTestApplication {
                val run = prepareLogTest(EnumSet.of(LogLevel.ERROR, LogLevel.WARN))

                val channel = checkLogFileResponse(superuserClient.get("/api/v1/runs/${run.id}/logs?level=Warn"))

                checkLogArchiveChannel(channel, EnumSet.allOf(LogSource::class.java))
            }
        }

        "handle an invalid log level" {
            val invalidLevel = "i_want_it_all"

            integrationTestApplication {
                val run = prepareLogTest(EnumSet.of(LogLevel.ERROR, LogLevel.WARN))

                val response = superuserClient.get("/api/v1/runs/${run.id}/logs?level=$invalidLevel")

                response shouldHaveStatus HttpStatusCode.BadRequest
                val cause = response.body<ErrorResponse>().cause
                cause shouldContain invalidLevel
                cause shouldContain "INFO"
            }
        }

        "support specifying log sources" {
            integrationTestApplication {
                val run = prepareLogTest(EnumSet.of(LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO))

                val channel = checkLogFileResponse(
                    superuserClient.get("/api/v1/runs/${run.id}/logs?steps=Analyzer,scanner,REPORTER")
                )

                checkLogArchiveChannel(channel, EnumSet.of(LogSource.ANALYZER, LogSource.SCANNER, LogSource.REPORTER))
            }
        }

        "handle an invalid step" {
            val invalidStep = "nonExistingStep"

            integrationTestApplication {
                val run = prepareLogTest(EnumSet.of(LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO))

                val response = superuserClient.get("/api/v1/runs/${run.id}/logs?steps=Analyzer,$invalidStep")

                response shouldHaveStatus HttpStatusCode.BadRequest
                val cause = response.body<ErrorResponse>().cause
                cause shouldContain invalidStep
                cause shouldContain "ANALYZER"
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val run = prepareLogTest(EnumSet.of(LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO))

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${run.id}/logs")
            }
        }
    }

    "GET /runs/{runId}/reporter/{fileName}" should {
        "download a report" {
            integrationTestApplication {
                val run = createReport()

                val response = superuserClient.get("/api/v1/runs/${run.id}/reporter/$reportFile")

                response shouldHaveStatus HttpStatusCode.OK
                response should haveHeader("Content-Type", "application/pdf")
                response.body<ByteArray>() shouldBe reportData
            }
        }

        "handle a missing report" {
            integrationTestApplication {
                val missingReportFile = "nonExistingReport.pdf"
                val run = dbExtension.fixtures.createOrtRun(repositoryId)

                val response = superuserClient.get("/api/v1/runs/${run.id}/reporter/$missingReportFile")

                response shouldHaveStatus HttpStatusCode.NotFound
                response.body<ErrorResponse>().cause shouldContain missingReportFile
            }
        }

        "respond with NotFound if the ORT run does not exist" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/999/reporter/report.pdf") shouldHaveStatus HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val run = createReport()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${run.id}/reporter/$reportFile")
            }
        }
    }

    "GET /runs/{runId}/vulnerabilities" should {
        "show the vulnerabilities of an ORT run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val advisorJob = dbExtension.fixtures.createAdvisorJob(
                    ortRunId = ortRun.id,
                    configuration = AdvisorJobConfiguration(
                        config = mapOf(
                            "VulnerableCode" to ResolvablePluginConfig(
                                options = mapOf("serverUrl" to "https://public.vulnerablecode.io"),
                                secrets = mapOf("apiKey" to ResolvableSecret("key", SecretSource.ADMIN))
                            )
                        )
                    )
                )

                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities")

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.data shouldHaveSize 2
                vulnerabilities.pagination.sortProperties shouldBe
                    listOf(SortProperty("rating", SortDirection.DESCENDING))

                with(vulnerabilities.data[0]) {
                    vulnerability.externalId shouldBe "CVE-2021-1234"
                    rating shouldBe VulnerabilityRating.MEDIUM

                    with(identifier) {
                        type shouldBe "Maven"
                        namespace shouldBe "org.apache.logging.log4j"
                        name shouldBe "log4j-core"
                        version shouldBe "2.14.0"
                    }

                    firstFixedVersions should containExactlyInAnyOrder("2.22.0", "3.7.0")
                }

                with(vulnerabilities.data[1]) {
                    vulnerability.externalId shouldBe "CVE-2018-14721"
                    rating shouldBe VulnerabilityRating.MEDIUM

                    with(identifier) {
                        type shouldBe "Maven"
                        namespace shouldBe "com.fasterxml.jackson.core"
                        name shouldBe "jackson-databind"
                        version shouldBe "2.9.6"
                    }

                    firstFixedVersions should containExactlyInAnyOrder("2.14.5", "3.4.0")
                }
            }
        }

        "show only the resolved vulnerabilities of an ORT run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val advisorJob = dbExtension.fixtures.createAdvisorJob(
                    ortRunId = ortRun.id,
                    configuration = AdvisorJobConfiguration(
                        config = mapOf(
                            "VulnerableCode" to ResolvablePluginConfig(
                                options = mapOf("serverUrl" to "https://public.vulnerablecode.io"),
                                secrets = mapOf("apiKey" to ResolvableSecret("key", SecretSource.ADMIN))
                            )
                        )
                    )
                )

                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                // Add a resolution for one of the vulnerabilities.
                val vulnerabilityResolution = VulnerabilityResolution(
                    externalId = ".*CVE-2021-12.*", // Matching RegEx
                    reason = VulnerabilityResolutionReason.INEFFECTIVE_VULNERABILITY,
                    comment = "This is ineffective because of some reasons.",
                    source = ResolutionSource.REPOSITORY_FILE
                )

                // Match the vulnerability to its resolution
                val matchingVulnerability = Vulnerability(
                    externalId = "CVE-2021-1234",
                    summary = "A vulnerability",
                    description = "A description",
                    references = emptyList()
                )
                dbExtension.fixtures.resolvedConfigurationRepository.addResolutions(
                    ortRun.id,
                    ResolvedItemsResult(
                        vulnerabilities = mapOf(matchingVulnerability to listOf(vulnerabilityResolution))
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities?resolved=true")

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                with(vulnerabilities.data) {
                    shouldHaveSize(1)
                    first().vulnerability.externalId shouldBe "CVE-2021-1234"
                    first().rating shouldBe VulnerabilityRating.MEDIUM

                    with(first().identifier) {
                        type shouldBe "Maven"
                        namespace shouldBe "org.apache.logging.log4j"
                        name shouldBe "log4j-core"
                        version shouldBe "2.14.0"
                    }

                    with(first().resolutions.first()) {
                        externalId shouldBe ".*CVE-2021-12.*" // Matching RegEx
                        reason shouldBe ApiVulnerabilityResolutionReason.INEFFECTIVE_VULNERABILITY
                        comment shouldBe "This is ineffective because of some reasons."
                    }
                }
            }
        }

        "show only the unresolved vulnerabilities of an ORT run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val advisorJob = dbExtension.fixtures.createAdvisorJob(
                    ortRunId = ortRun.id,
                    configuration = AdvisorJobConfiguration(
                        config = mapOf(
                            "VulnerableCode" to ResolvablePluginConfig(
                                options = mapOf("serverUrl" to "https://public.vulnerablecode.io"),
                                secrets = mapOf("apiKey" to ResolvableSecret("key", SecretSource.ADMIN))
                            )
                        )
                    )
                )

                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                // Add a resolution for one of the vulnerabilities.
                val vulnerabilityResolution = VulnerabilityResolution(
                    externalId = ".*CVE-2021-12.*", // Matching RegEx
                    reason = VulnerabilityResolutionReason.INEFFECTIVE_VULNERABILITY,
                    comment = "This is ineffective because of some reasons.",
                    source = ResolutionSource.REPOSITORY_FILE
                )

                // Match the vulnerability to its resolution
                val matchingVulnerability = Vulnerability(
                    externalId = "CVE-2021-1234",
                    summary = "A vulnerability",
                    description = "A description",
                    references = emptyList()
                )
                dbExtension.fixtures.resolvedConfigurationRepository.addResolutions(
                    ortRun.id,
                    ResolvedItemsResult(
                        vulnerabilities = mapOf(matchingVulnerability to listOf(vulnerabilityResolution))
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities?resolved=false")

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                with(vulnerabilities.data) {
                    shouldHaveSize(1)
                    first().vulnerability.externalId shouldBe "CVE-2018-14721"
                    first().rating shouldBe VulnerabilityRating.MEDIUM

                    with(first().identifier) {
                        type shouldBe "Maven"
                        namespace shouldBe "com.fasterxml.jackson.core"
                        name shouldBe "jackson-databind"
                        version shouldBe "2.9.6"
                    }

                    first().resolutions should beEmpty()
                }
            }
        }

        "filter vulnerabilities by externalId" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?externalId=CVE-2018"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.data shouldHaveSize 1
                vulnerabilities.data.single().vulnerability.externalId shouldBe "CVE-2018-14721"
            }
        }

        "filter vulnerabilities by available fix" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResultWithFixAvailability()
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?fixAvailable=true"
                )

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedResponse<VulnerabilityWithDetails>>().data.shouldBeSingleton {
                    it.vulnerability.externalId shouldBe "CVE-2021-1234"
                }
            }
        }

        "filter vulnerabilities by unavailable fix" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResultWithFixAvailability()
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?fixAvailable=false"
                )

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedResponse<VulnerabilityWithDetails>>().data.shouldBeSingleton {
                    it.vulnerability.externalId shouldBe "CVE-2018-14721"
                }
            }
        }

        "filter vulnerabilities by identifier" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?identifier=jackson-databind"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.data shouldHaveSize 1
                vulnerabilities.data.single().identifier.name shouldBe "jackson-databind"
            }
        }

        "filter vulnerabilities by rating inclusion" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?rating=MEDIUM"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.data shouldHaveSize 2
                vulnerabilities.data.all { it.rating == VulnerabilityRating.MEDIUM } shouldBe true
            }
        }

        "sort vulnerabilities by rating" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = mapOf(
                        Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0") to listOf(
                            AdvisorResult(
                                advisorName = "advisor",
                                startTime = Clock.System.now().toDatabasePrecision(),
                                endTime = Clock.System.now().toDatabasePrecision(),
                                issues = emptyList(),
                                vulnerabilities = listOf(
                                    Vulnerability(
                                        externalId = "CVE-2021-1234",
                                        summary = "A vulnerability",
                                        description = "A description",
                                        references = listOf(
                                            VulnerabilityReference(
                                                url = "https://example.com",
                                                scoringSystem = "CVSS",
                                                severity = "LOW",
                                                score = 1.2f,
                                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                            )
                                        )
                                    )
                                ),
                                healthMetrics = emptyList(),
                                healthSummary = null
                            )
                        ),
                        Identifier("Maven", "com.fasterxml.jackson.core", "jackson-databind", "2.9.6") to listOf(
                            AdvisorResult(
                                advisorName = "advisor",
                                startTime = Clock.System.now().toDatabasePrecision(),
                                endTime = Clock.System.now().toDatabasePrecision(),
                                issues = emptyList(),
                                vulnerabilities = listOf(
                                    Vulnerability(
                                        externalId = "CVE-2018-14721",
                                        summary = "A vulnerability",
                                        description = "A description",
                                        references = listOf(
                                            VulnerabilityReference(
                                                url = "https://example.com",
                                                scoringSystem = "CVSS",
                                                severity = "HIGH",
                                                score = 8.2f,
                                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                            )
                                        )
                                    )
                                ),
                                healthMetrics = emptyList(),
                                healthSummary = null
                            )
                        )
                    )
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?sort=-rating"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.pagination.sortProperties shouldBe
                    listOf(SortProperty("rating", SortDirection.DESCENDING))
                vulnerabilities.data.map { it.rating } shouldBe
                    listOf(VulnerabilityRating.HIGH, VulnerabilityRating.LOW)
                vulnerabilities.data.map { it.vulnerability.externalId } shouldBe
                    listOf("CVE-2018-14721", "CVE-2021-1234")
            }
        }

        "sort vulnerabilities by identifier" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val log4jId = Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0")
                val jacksonId = Identifier("Maven", "com.fasterxml.jackson.core", "jackson-databind", "2.9.6")
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = mapOf(
                        log4jId to listOf(
                            AdvisorResult(
                                advisorName = "advisor",
                                startTime = Clock.System.now().toDatabasePrecision(),
                                endTime = Clock.System.now().toDatabasePrecision(),
                                issues = emptyList(),
                                vulnerabilities = listOf(
                                    Vulnerability(
                                        externalId = "CVE-2021-1234",
                                        summary = "A vulnerability",
                                        description = "A description",
                                        references = listOf(
                                            VulnerabilityReference(
                                                url = "https://example.com",
                                                scoringSystem = "CVSS",
                                                severity = "LOW",
                                                score = 1.2f,
                                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                            )
                                        )
                                    )
                                ),
                                healthMetrics = emptyList(),
                                healthSummary = null
                            )
                        ),
                        jacksonId to listOf(
                            AdvisorResult(
                                advisorName = "advisor",
                                startTime = Clock.System.now().toDatabasePrecision(),
                                endTime = Clock.System.now().toDatabasePrecision(),
                                issues = emptyList(),
                                vulnerabilities = listOf(
                                    Vulnerability(
                                        externalId = "CVE-2018-14721",
                                        summary = "A vulnerability",
                                        description = "A description",
                                        references = listOf(
                                            VulnerabilityReference(
                                                url = "https://example.com",
                                                scoringSystem = "CVSS",
                                                severity = "HIGH",
                                                score = 8.2f,
                                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                            )
                                        )
                                    )
                                ),
                                healthMetrics = emptyList(),
                                healthSummary = null
                            )
                        )
                    )
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?sort=identifier"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.pagination.sortProperties shouldBe
                    listOf(SortProperty("identifier", SortDirection.ASCENDING))
                vulnerabilities.data.map { it.identifier } shouldBe listOf(
                    ApiIdentifier(
                        type = jacksonId.type,
                        namespace = jacksonId.namespace,
                        name = jacksonId.name,
                        version = jacksonId.version
                    ),
                    ApiIdentifier(
                        type = log4jId.type,
                        namespace = log4jId.namespace,
                        name = log4jId.name,
                        version = log4jId.version
                    )
                )
            }
        }

        "filter vulnerabilities by rating exclusion" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?rating=-,MEDIUM"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.data should beEmpty()
            }
        }

        "filter vulnerabilities by purl" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val jacksonId = Identifier("Maven", "com.fasterxml.jackson.core", "jackson-databind", "2.9.6")
                val log4jId = Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0")
                val pkgJackson = dbExtension.fixtures.generatePackage(jacksonId)
                val pkgLog4j = dbExtension.fixtures.generatePackage(log4jId)

                val analyzerJob = dbExtension.fixtures.createAnalyzerJob(ortRunId = ortRun.id)
                dbExtension.fixtures.createAnalyzerRun(
                    analyzerJobId = analyzerJob.id,
                    packages = setOf(pkgJackson, pkgLog4j)
                )

                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?purl=jackson"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.data shouldHaveSize 1
                vulnerabilities.data.single().vulnerability.externalId shouldBe "CVE-2018-14721"
                vulnerabilities.data.single().purl shouldBe pkgJackson.purl
            }
        }

        "filter vulnerabilities by advisor" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = mapOf(
                        Identifier("Maven", "com.example", "lib-a", "1.0") to listOf(
                            AdvisorResult(
                                advisorName = "OSV",
                                startTime = Clock.System.now().toDatabasePrecision(),
                                endTime = Clock.System.now().toDatabasePrecision(),
                                issues = emptyList(),
                                vulnerabilities = listOf(
                                    Vulnerability(
                                        externalId = "CVE-2021-11111",
                                        summary = "A vulnerability",
                                        description = "A description",
                                        references = listOf(
                                            VulnerabilityReference(
                                                url = "https://example.com",
                                                scoringSystem = "CVSS",
                                                severity = "MEDIUM",
                                                score = 4.2f,
                                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                            )
                                        )
                                    )
                                ),
                                healthMetrics = emptyList(),
                                healthSummary = null
                            )
                        ),
                        Identifier("Maven", "com.example", "lib-b", "1.0") to listOf(
                            AdvisorResult(
                                advisorName = "VulnerableCode",
                                startTime = Clock.System.now().toDatabasePrecision(),
                                endTime = Clock.System.now().toDatabasePrecision(),
                                issues = emptyList(),
                                vulnerabilities = listOf(
                                    Vulnerability(
                                        externalId = "CVE-2021-22222",
                                        summary = "A vulnerability",
                                        description = "A description",
                                        references = listOf(
                                            VulnerabilityReference(
                                                url = "https://example.com",
                                                scoringSystem = "CVSS",
                                                severity = "LOW",
                                                score = 1.2f,
                                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                                            )
                                        )
                                    )
                                ),
                                healthMetrics = emptyList(),
                                healthSummary = null
                            )
                        )
                    )
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?advisors=OSV"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.data shouldHaveSize 1
                vulnerabilities.data.single().vulnerability.externalId shouldBe "CVE-2021-11111"
            }
        }

        "sort vulnerabilities by purl" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val jacksonId = Identifier("Maven", "com.fasterxml.jackson.core", "jackson-databind", "2.9.6")
                val log4jId = Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0")
                val pkgJackson = dbExtension.fixtures.generatePackage(jacksonId).copy(
                    purl = "pkg:maven/com.fasterxml.jackson.core/jackson-databind@2.9.6"
                )
                val pkgLog4j = dbExtension.fixtures.generatePackage(log4jId).copy(
                    purl = "pkg:maven/org.apache.logging.log4j/log4j-core@2.14.0"
                )

                val analyzerJob = dbExtension.fixtures.createAnalyzerJob(ortRunId = ortRun.id)
                dbExtension.fixtures.createAnalyzerRun(
                    analyzerJobId = analyzerJob.id,
                    packages = setOf(pkgJackson, pkgLog4j)
                )

                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = generateAdvisorEnvironment(),
                    config = generateAdvisorConfiguration(),
                    providerIssues = emptySet(),
                    results = generateAdvisorResult()
                )

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/vulnerabilities?sort=purl"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val vulnerabilities = response.body<PagedResponse<VulnerabilityWithDetails>>()

                vulnerabilities.pagination.sortProperties shouldBe
                    listOf(SortProperty("purl", SortDirection.ASCENDING))
                vulnerabilities.data.map { it.purl } shouldBe listOf(
                    pkgJackson.purl,
                    pkgLog4j.purl
                )
            }
        }

        "respond with Accepted while the vulnerabilities are being prepared if async responses are preferred" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.asyncRequestWaitMillis" to "0")) {
                val ortRun = dbExtension.fixtures.createOrtRun(repositoryId = repositoryId)
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.createAdvisorRun(advisorJob.id, generateAdvisorResult())

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities") {
                    header(HttpHeaders.Prefer, "respond-async")
                }

                response shouldHaveStatus HttpStatusCode.Accepted
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe "respond-async"

                val readyResponse = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities")

                readyResponse shouldHaveStatus HttpStatusCode.OK
                readyResponse.body<PagedResponse<VulnerabilityWithDetails>>().data shouldHaveSize 2
            }
        }

        "respond with Service Unavailable if the vulnerabilities are not prepared in time" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.syncRequestWaitMillis" to "0")) {
                val ortRun = dbExtension.fixtures.createOrtRun(repositoryId = repositoryId)
                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)
                dbExtension.fixtures.createAdvisorRun(advisorJob.id, generateAdvisorResult())

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities")

                response shouldHaveStatus HttpStatusCode.ServiceUnavailable
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe null
            }
        }

        "respond with no vulnerabilities as long as the advisor has not stored its results" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(repositoryId = repositoryId)
                dbExtension.fixtures.createAdvisorJob(ortRunId = ortRun.id)

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedResponse<VulnerabilityWithDetails>>().data should beEmpty()
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val run = ortRunRepository.create(
                repositoryId,
                "revision",
                null,
                JobConfigurations(),
                null,
                labelsMap,
                traceId = "test-trace-id",
                null
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${run.id}/vulnerabilities")
            }
        }
    }

    "GET /runs/{runId}/issues" should {
        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = dbExtension.fixtures.createOrtRun(
                repositoryId = repositoryId,
                revision = "revision",
                jobConfigurations = JobConfigurations()
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/issues")
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                val response = superuserClient.get("/api/v1/runs/12345/issues")

                response shouldHaveStatus HttpStatusCode.NotFound
            }
        }

        "return and empty list of issues if no issues exist" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/issues")

                response shouldHaveStatus HttpStatusCode.OK
                val pagedIssues = response.body<PagedResponse<ApiIssue>>()

                pagedIssues.pagination.totalCount shouldBe 0
                pagedIssues.data should beEmpty()

                // Applies a default sort order
                pagedIssues.pagination.sortProperties.firstOrNull()?.name shouldBe "timestamp"
                pagedIssues.pagination.sortProperties.firstOrNull()?.direction shouldBe SortDirection.DESCENDING
            }
        }

        "return how-to-fix Markdown and omit missing values" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()
                val path = "/api/v1/runs/${scenario.ortRun.id}/issues"

                val response = superuserClient.get(path)
                response shouldHaveStatus HttpStatusCode.OK

                val issues = response.body<PagedResponse<ApiIssue>>().data
                val resolvedIssue = issues.single { it.message == scenario.resolvedIssue.message }
                val unresolvedIssue = issues.single { it.message == scenario.unresolvedIssue.message }

                resolvedIssue.howToFix shouldBe scenario.resolvedIssue.howToFix
                resolvedIssue.message shouldBe scenario.resolvedIssue.message
                resolvedIssue.resolutions.shouldBeSingleton()
                unresolvedIssue.howToFix should beNull()
                unresolvedIssue.message shouldBe scenario.unresolvedIssue.message
                unresolvedIssue.resolutions should beEmpty()

                val rawResponse = superuserClient.get(path)
                val rawIssues = Json.parseToJsonElement(rawResponse.bodyAsText())
                    .jsonObject.getValue("data").jsonArray
                    .map { it.jsonObject }
                val rawResolvedIssue = rawIssues.single {
                    it.getValue("message").jsonPrimitive.content == scenario.resolvedIssue.message
                }
                val rawUnresolvedIssue = rawIssues.single {
                    it.getValue("message").jsonPrimitive.content == scenario.unresolvedIssue.message
                }

                rawResolvedIssue.getValue("howToFix").jsonPrimitive.content shouldBe scenario.resolvedIssue.howToFix
                rawUnresolvedIssue.containsKey("howToFix") shouldBe false
            }
        }

        "filter issues by identifier" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()

                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/issues?identifier=ALPHA-LIB"
                )

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedResponse<ApiIssue>>().data.shouldBeSingleton {
                    it.message shouldBe scenario.resolvedIssue.message
                }
            }
        }

        "filter issues by analyzer PURL" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()

                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/issues?purl=ALPHA-LIB"
                )

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedResponse<ApiIssue>>().data.shouldBeSingleton {
                    it.message shouldBe scenario.resolvedIssue.message
                    it.purl shouldBe scenario.resolvedIssuePurl
                }
            }
        }

        "include or exclude issues by severity" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()

                val includedResponse = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/issues?severity=error,warning"
                )
                val excludedResponse = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/issues?severity=-,warning"
                )

                includedResponse shouldHaveStatus HttpStatusCode.OK
                includedResponse.body<PagedResponse<ApiIssue>>().data.map { it.message }.shouldContainExactlyInAnyOrder(
                    scenario.resolvedIssue.message,
                    scenario.unresolvedIssue.message
                )

                excludedResponse shouldHaveStatus HttpStatusCode.OK
                excludedResponse.body<PagedResponse<ApiIssue>>().data.shouldBeSingleton {
                    it.message shouldBe scenario.resolvedIssue.message
                }
            }
        }

        "combine filters before pagination and counting" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()

                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/issues" +
                            "?identifier=example&purl=pkg:&severity=error,warning&sort=identifier&limit=1&offset=1"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val pagedIssues = response.body<PagedResponse<ApiIssue>>()
                pagedIssues.pagination.totalCount shouldBe 2
                pagedIssues.pagination.limit shouldBe 1
                pagedIssues.pagination.offset shouldBe 1
                pagedIssues.data.shouldBeSingleton {
                    it.message shouldBe scenario.unresolvedIssue.message
                }
            }
        }

        "reject an invalid severity" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()

                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/issues?severity=critical"
                )

                response shouldHaveStatus HttpStatusCode.BadRequest
            }
        }

        "sort issues by all table fields in both directions" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()
                val resolvedFirst = listOf(scenario.resolvedIssue.message, scenario.unresolvedIssue.message)
                val unresolvedFirst = resolvedFirst.reversed()
                val expectedAscending = mapOf(
                    "identifier" to resolvedFirst,
                    "purl" to resolvedFirst,
                    "status" to resolvedFirst,
                    "severity" to unresolvedFirst,
                    "source" to unresolvedFirst
                )

                expectedAscending.forEach { (field, expectedMessages) ->
                    val ascendingResponse = superuserClient.get(
                        "/api/v1/runs/${scenario.ortRun.id}/issues?sort=$field"
                    )
                    val descendingResponse = superuserClient.get(
                        "/api/v1/runs/${scenario.ortRun.id}/issues?sort=-$field"
                    )

                    ascendingResponse shouldHaveStatus HttpStatusCode.OK
                    ascendingResponse.body<PagedResponse<ApiIssue>>().data.map { it.message } shouldBe expectedMessages

                    descendingResponse shouldHaveStatus HttpStatusCode.OK
                    descendingResponse.body<PagedResponse<ApiIssue>>().data.map { it.message } shouldBe
                        expectedMessages.reversed()
                }
            }
        }

        "apply sorting with filtering and pagination" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()

                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/issues" +
                            "?severity=error,warning&sort=source&limit=1&offset=1"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val pagedIssues = response.body<PagedResponse<ApiIssue>>()
                pagedIssues.pagination.totalCount shouldBe 2
                pagedIssues.data.shouldBeSingleton {
                    it.message shouldBe scenario.resolvedIssue.message
                }
            }
        }

        "reject an unsupported sort field" {
            integrationTestApplication {
                val scenario = createIssueRouteScenario()

                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/issues?sort=category"
                )

                response shouldHaveStatus HttpStatusCode.BadRequest
            }
        }

        "return a paginated list of issues including analyzer issues" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val analyzerJob = dbExtension.fixtures.createAnalyzerJob(ortRun.id)

                val now = Clock.System.now()
                val identifier = Identifier("Maven", "namespace", "name", "1.0.0")
                dbExtension.fixtures.analyzerRunRepository.create(
                    analyzerJobId = analyzerJob.id,
                    startTime = now.toDatabasePrecision(),
                    endTime = now.toDatabasePrecision(),
                    environment = Environment(
                        ortVersion = "1.0",
                        javaVersion = "11.0.16",
                        os = "Linux",
                        processors = 8,
                        maxMemory = 8321499136,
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
                    issues = listOf(
                        Issue(
                            timestamp = now.minus(1.hours).toDatabasePrecision(),
                            source = "Maven",
                            message = "Issue 1",
                            severity = Severity.ERROR,
                            affectedPath = "path",
                            identifier = identifier
                        ),
                        Issue(
                            timestamp = now.toDatabasePrecision(),
                            source = "Maven",
                            message = "Issue 2",
                            severity = Severity.WARNING,
                            affectedPath = "path",
                            identifier = identifier
                        ),
                        Issue(
                            timestamp = now.plus(5.seconds).toDatabasePrecision(),
                            source = "Maven",
                            message = "Issue 3",
                            severity = Severity.HINT,
                            affectedPath = "path"
                        )
                    ),
                    dependencyGraphs = emptyMap()
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/issues?limit=2")

                response shouldHaveStatus HttpStatusCode.OK
                val pagedIssues = response.body<PagedResponse<ApiIssue>>()

                with(pagedIssues.pagination) {
                    totalCount shouldBe 3
                    offset shouldBe 0
                    limit shouldBe 2

                    // Default sort order applied?
                    sortProperties.firstOrNull()?.name shouldBe "timestamp"
                    sortProperties.firstOrNull()?.direction shouldBe SortDirection.DESCENDING
                }

                with(pagedIssues.data) {
                    shouldHaveSize(2)
                    with(get(1)) {
                        now.epochSeconds - timestamp.epochSeconds shouldBeLessThan 10
                        source shouldBe "Maven"
                        message shouldBe "Issue 2"
                        severity shouldBe ApiSeverity.WARNING
                        affectedPath shouldBe "path"
                        worker shouldBe "analyzer"

                        with(identifier) {
                            this.type shouldBe "Maven"
                            this.namespace shouldBe "namespace"
                            this.name shouldBe "name"
                            this.version shouldBe "1.0.0"
                        }
                    }
                    first().identifier should beNull()
                }
            }
        }

        "return a paginated list of issues including advisor issues" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRun.id)

                val now = Clock.System.now()
                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = now.toDatabasePrecision(),
                    endTime = now.toDatabasePrecision(),
                    environment = Environment(
                        ortVersion = "1.0",
                        javaVersion = "11.0.16",
                        os = "Linux",
                        processors = 8,
                        maxMemory = 8321499136,
                        variables = emptyMap()
                    ),
                    config = AdvisorConfiguration(
                        config = mapOf(
                            "VulnerableCode" to PluginConfig(
                                options = mapOf("serverUrl" to "https://public.vulnerablecode.io"),
                                secrets = mapOf("apiKey" to "key")
                            )
                        )
                    ),
                    providerIssues = emptySet(),
                    results = mapOf(
                        Identifier("Maven", "namespace", "name", "1.0.0") to listOf(
                            AdvisorResult(
                                advisorName = "Advisor",
                                startTime = now.toDatabasePrecision(),
                                endTime = now.toDatabasePrecision(),
                                issues = listOf(
                                    Issue(
                                        timestamp = now.minus(1.hours).toDatabasePrecision(),
                                        source = "Advisor",
                                        message = "Issue 1",
                                        severity = Severity.ERROR,
                                        affectedPath = "path"
                                    ),
                                    Issue(
                                        timestamp = now.toDatabasePrecision(),
                                        source = "Advisor",
                                        message = "Issue 2",
                                        severity = Severity.WARNING,
                                        affectedPath = "path"
                                    )
                                ),
                                vulnerabilities = emptyList(),
                                healthMetrics = emptyList(),
                                healthSummary = null
                            )
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/issues?limit=1")

                response shouldHaveStatus HttpStatusCode.OK
                val pagedIssues = response.body<PagedResponse<ApiIssue>>()

                with(pagedIssues.pagination) {
                    totalCount shouldBe 2
                    offset shouldBe 0
                    limit shouldBe 1

                    // Default sort order applied?
                    sortProperties.firstOrNull()?.name shouldBe "timestamp"
                    sortProperties.firstOrNull()?.direction shouldBe SortDirection.DESCENDING
                }

                with(pagedIssues.data) {
                    shouldHaveSize(1)
                    with(first()) {
                        timestamp.epochSeconds shouldBe now.epochSeconds
                        source shouldBe "Advisor"
                        message shouldBe "Issue 2"
                        severity shouldBe ApiSeverity.WARNING
                        affectedPath shouldBe "path"
                        worker shouldBe "advisor"

                        with(identifier) {
                            this?.type shouldBe "Maven"
                            this?.namespace shouldBe "namespace"
                            this?.name shouldBe "name"
                            this?.version shouldBe "1.0.0"
                        }
                    }
                }
            }
        }
    }

    "GET /runs/{runId}/packages" should {
        "show the packages found in an ORT run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val analyzerJob = dbExtension.fixtures.createAnalyzerJob(
                    ortRunId = ortRun.id,
                    configuration = AnalyzerJobConfiguration()
                )

                val project = dbExtension.fixtures.getProject()
                val identifier1 = Identifier("Maven", "com.example", "example", "1.0")
                val identifier2 = Identifier("Maven", "com.example", "example2", "1.0")

                dbExtension.fixtures.analyzerRunRepository.create(
                    analyzerJobId = analyzerJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = Environment(
                        ortVersion = "1.0",
                        javaVersion = "11.0.16",
                        os = "Linux",
                        processors = 8,
                        maxMemory = 8321499136,
                        variables = emptyMap()
                    ),
                    config = AnalyzerConfiguration(
                        allowDynamicVersions = true,
                        enabledPackageManagers = emptyList(),
                        disabledPackageManagers = emptyList(),
                        packageManagers = emptyMap(),
                        skipExcluded = true
                    ),
                    projects = setOf(project),
                    packages = setOf(
                        Package(
                            identifier = identifier1,
                            purl = "pkg:maven/com.example/example@1.0",
                            cpe = null,
                            authors = setOf("Author One", "Author Two"),
                            declaredLicenses = setOf("License1", "License2", "License3"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "Expression",
                                mappedLicenses = mapOf(
                                    "License 1" to "LicenseRef-mapped-1",
                                    "License 2" to "LicenseRef-mapped-2"
                                ),
                                unmappedLicenses = setOf("License 1", "License 2", "License 3", "License 4")
                            ),
                            description = "An example package",
                            homepageUrl = "https://example.com",
                            binaryArtifact = RemoteArtifact(
                                "https://example.com/example-1.0.jar",
                                "0123456789abcdef0123456789abcdef01234567",
                                "SHA-1"
                            ),
                            sourceArtifact = RemoteArtifact(
                                "https://example.com/example-1.0-sources.jar",
                                "0123456789abcdef0123456789abcdef01234567",
                                "SHA-1"
                            ),
                            vcs = VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            vcsProcessed = VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            isMetadataOnly = false,
                            isModified = false
                        ),
                        Package(
                            identifier = identifier2,
                            purl = "pkg:maven/com.example/example2@1.0",
                            cpe = null,
                            authors = emptySet(),
                            declaredLicenses = emptySet(),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "Expression",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = emptySet()
                            ),
                            description = "Another example package",
                            homepageUrl = "https://example.com",
                            binaryArtifact = RemoteArtifact(
                                "https://example.com/example2-1.0.jar",
                                "0123456789abcdef0123456789abcdef01234567",
                                "SHA-1"
                            ),
                            sourceArtifact = RemoteArtifact(
                                "https://example.com/example2-1.0-sources.jar",
                                "0123456789abcdef0123456789abcdef01234567",
                                "SHA-1"
                            ),
                            vcs = VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            vcsProcessed = VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            isMetadataOnly = false,
                            isModified = false
                        )
                    ),
                    issues = emptyList(),
                    dependencyGraphs = emptyMap(),
                    shortestDependencyPaths = mapOf(
                        identifier1 to listOf(
                            ShortestDependencyPath(
                                project.identifier,
                                "compileClassPath",
                                emptyList()
                            )
                        ),
                        identifier2 to listOf(
                            ShortestDependencyPath(
                                project.identifier,
                                "compileClassPath",
                                listOf(identifier1)
                            )
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages")

                response shouldHaveStatus HttpStatusCode.OK
                val packages = response.body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                with(packages.data) {
                    shouldHaveSize(2)

                    with(first()) {
                        identifier.name shouldBe "example"
                        authors shouldHaveSize 2
                        declaredLicenses shouldHaveSize 3
                        processedDeclaredLicense.mappedLicenses shouldHaveSize 2
                        processedDeclaredLicense.unmappedLicenses shouldHaveSize 4

                        shortestDependencyPaths.shouldBeSingleton {
                            it.projectIdentifier shouldBe project.identifier.mapToApi()
                            it.scope shouldBe "compileClassPath"
                            it.path should beEmpty()
                        }
                    }

                    last().shortestDependencyPaths.shouldBeSingleton {
                        it.projectIdentifier shouldBe project.identifier.mapToApi()
                        it.scope shouldBe "compileClassPath"
                        it.path shouldBe listOf(identifier1.mapToApi())
                    }
                    last().identifier.name shouldBe "example2"
                }
            }
        }

        "return known publication dates of packages and their curations and leave out unknown ones" {
            integrationTestApplication {
                val curated = dbExtension.fixtures.generatePackage(Identifier("Maven", "com.example", "curated", "1.0"))
                val ortRun = createRunWithPackages(
                    setOf(
                        dbExtension.fixtures.generatePackage(Identifier("Maven", "com.example", "dated", "1.0"))
                            .copy(publishedAt = Instant.parse("2024-05-06T07:08:09.123456Z")),
                        dbExtension.fixtures.generatePackage(Identifier("Maven", "com.example", "undated", "1.0")),
                        curated
                    )
                )

                dbExtension.fixtures.resolvedConfigurationRepository.addPackageCurations(
                    ortRun.id,
                    listOf(
                        ResolvedPackageCurations(
                            PackageCurationProviderConfig("provider"),
                            listOf(
                                PackageCuration(
                                    curated.identifier,
                                    PackageCurationData(
                                        comment = "dated",
                                        publishedAt = Instant.parse("2024-06-07T08:09:10.123456Z")
                                    )
                                ),
                                PackageCuration(curated.identifier, PackageCurationData(comment = "undated"))
                            )
                        )
                    )
                )
                dbExtension.fixtures.resolvedConfigurationRepository.addPackageCurationAssociations(
                    ortRun.id,
                    mapOf(
                        curated.identifier to listOf(
                            AppliedPackageCurationRef(providerName = "provider", curationRank = 0),
                            AppliedPackageCurationRef(providerName = "provider", curationRank = 1)
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages")

                response shouldHaveStatus HttpStatusCode.OK
                val rawPackages = Json.parseToJsonElement(response.bodyAsText())
                    .jsonObject.getValue("data").jsonArray
                    .map { it.jsonObject }
                    .associateBy { it.getValue("identifier").jsonObject.getValue("name").jsonPrimitive.content }

                rawPackages.getValue("dated").getValue("publishedAt").jsonPrimitive.content shouldBe
                        "2024-05-06T07:08:09.123456Z"
                rawPackages.getValue("undated").containsKey("publishedAt") shouldBe false

                val rawCurationData = rawPackages.getValue("curated").getValue("curations").jsonArray
                    .map { it.jsonObject.getValue("data").jsonObject }
                    .associateBy { it.getValue("comment").jsonPrimitive.content }

                rawCurationData.getValue("dated").getValue("publishedAt").jsonPrimitive.content shouldBe
                        "2024-06-07T08:09:10.123456Z"
                rawCurationData.getValue("undated").containsKey("publishedAt") shouldBe false
            }
        }

        "sort packages by publication date in both directions across pages" {
            integrationTestApplication {
                val ortRun = createRunWithPackages(
                    setOf(
                        dbExtension.fixtures.generatePackage(Identifier("Maven", "com.example", "unknown", "1.0")),
                        dbExtension.fixtures.generatePackage(Identifier("Maven", "com.example", "march", "1.0"))
                            .copy(publishedAt = Instant.parse("2024-03-01T00:00:00Z")),
                        dbExtension.fixtures.generatePackage(Identifier("Maven", "com.example", "january", "1.0"))
                            .copy(publishedAt = Instant.parse("2024-01-01T00:00:00Z"))
                    )
                )

                suspend fun sortedNames(sort: String) = listOf(0, 2).flatMap { offset ->
                    val response = superuserClient.get(
                        "/api/v1/runs/${ortRun.id}/packages?sort=$sort&limit=2&offset=$offset"
                    )
                    response shouldHaveStatus HttpStatusCode.OK
                    response.body<PagedSearchResponse<ApiPackage, PackageFilters>>().data.map { it.identifier.name }
                }

                sortedNames("publishedAt") shouldBe listOf("january", "march", "unknown")
                sortedNames("-publishedAt") shouldBe listOf("march", "january", "unknown")
            }
        }

        "allow filtering by declared license" {
            integrationTestApplication {
                val licenseUrl = "https://www.nuget.org/packages/CommandLineParser/2.9.1/license"
                val ortRunId = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                ).id

                val analyzerJobId = dbExtension.fixtures.createAnalyzerJob(
                    ortRunId = ortRunId,
                    configuration = AnalyzerJobConfiguration()
                ).id

                val identifier1 = Identifier("Maven", "com.example", "processed", "1.0")
                val identifier2 = Identifier("Maven", "com.example", "unmapped", "1.0")
                val identifier3 = Identifier("Maven", "com.example", "other", "1.0")

                dbExtension.fixtures.createAnalyzerRun(
                    analyzerJobId,
                    packages = setOf(
                        dbExtension.fixtures.generatePackage(
                            identifier1,
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "Apache-2.0 OR LGPL-2.1-or-later",
                                emptyMap(),
                                emptySet()
                            )
                        ),
                        dbExtension.fixtures.generatePackage(
                            identifier2,
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "Apache-2.0",
                                emptyMap(),
                                setOf(licenseUrl)
                            )
                        ),
                        dbExtension.fixtures.generatePackage(
                            identifier3,
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "BSD-2-Clause",
                                emptyMap(),
                                emptySet()
                            )
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/$ortRunId/packages") {
                    url {
                        parameters.append("declaredLicense", "Apache-2.0 OR LGPL-2.1-or-later,$licenseUrl")
                    }
                }

                response shouldHaveStatus HttpStatusCode.OK
                val packages = response.body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                packages.data.map { it.identifier } should containExactly(
                    identifier1.mapToApi(),
                    identifier2.mapToApi()
                )
                packages.filters shouldBe PackageFilters(
                    declaredLicense = FilterOperatorAndValue(
                        ComparisonOperator.IN,
                        setOf("Apache-2.0 OR LGPL-2.1-or-later", licenseUrl)
                    )
                )
            }
        }

        "allow filtering by direct dependencies" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val analyzerJob = dbExtension.fixtures.createAnalyzerJob(
                    ortRunId = ortRun.id,
                    configuration = AnalyzerJobConfiguration()
                )

                val identifier1 = Identifier("Maven", "com.example", "example", "1.0")
                val identifier2 = Identifier("Maven", "com.example", "example2", "1.0")

                val project = dbExtension.fixtures.getProject()

                dbExtension.fixtures.createAnalyzerRun(
                    analyzerJobId = analyzerJob.id,
                    projects = setOf(project),
                    packages = setOf(
                        dbExtension.fixtures.generatePackage(identifier1),
                        dbExtension.fixtures.generatePackage(identifier2)
                    ),
                    issues = emptyList(),
                    dependencyGraphs = emptyMap(),
                    shortestDependencyPaths = mapOf(
                        identifier1 to listOf(
                            ShortestDependencyPath(
                                project.identifier,
                                "compileClassPath",
                                emptyList()
                            )
                        ),
                        identifier2 to listOf(
                            ShortestDependencyPath(
                                project.identifier,
                                "compileClassPath",
                                listOf(identifier1)
                            )
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages?isDirectDependency=true")

                response shouldHaveStatus HttpStatusCode.OK
                val packages = response.body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                packages.data.map { it.identifier } should containExactly(identifier1.mapToApi())
                packages.filters shouldBe PackageFilters(isDirectDependency = true)
            }
        }

        "allow filtering by transitive dependencies" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val analyzerJob = dbExtension.fixtures.createAnalyzerJob(
                    ortRunId = ortRun.id,
                    configuration = AnalyzerJobConfiguration()
                )

                val identifier1 = Identifier("Maven", "com.example", "example", "1.0")
                val identifier2 = Identifier("Maven", "com.example", "example2", "1.0")

                val project = dbExtension.fixtures.getProject()

                dbExtension.fixtures.createAnalyzerRun(
                    analyzerJobId = analyzerJob.id,
                    projects = setOf(project),
                    packages = setOf(
                        dbExtension.fixtures.generatePackage(identifier1),
                        dbExtension.fixtures.generatePackage(identifier2)
                    ),
                    issues = emptyList(),
                    dependencyGraphs = emptyMap(),
                    shortestDependencyPaths = mapOf(
                        identifier1 to listOf(
                            ShortestDependencyPath(
                                project.identifier,
                                "compileClassPath",
                                emptyList()
                            )
                        ),
                        identifier2 to listOf(
                            ShortestDependencyPath(
                                project.identifier,
                                "compileClassPath",
                                listOf(identifier1)
                            )
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages?isDirectDependency=false")

                response shouldHaveStatus HttpStatusCode.OK
                val packages = response.body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                packages.data.map { it.identifier } should containExactly(identifier2.mapToApi())
                packages.filters shouldBe PackageFilters(isDirectDependency = false)
            }
        }

        "allow filtering by purl" {
            integrationTestApplication {
                val ortRunId = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                ).id

                val analyzerJobId = dbExtension.fixtures.createAnalyzerJob(
                    ortRunId = ortRunId,
                    configuration = AnalyzerJobConfiguration()
                ).id

                val identifier1 = Identifier("Maven", "com.example", "example", "1.0")
                val identifier2 = Identifier("Maven", "com.example", "example2", "1.0")
                val identifier3 = Identifier("NPM", "com.example", "example3", "1.0")

                dbExtension.fixtures.createAnalyzerRun(
                    analyzerJobId,
                    packages = setOf(
                        dbExtension.fixtures.generatePackage(identifier1),
                        dbExtension.fixtures.generatePackage(identifier2),
                        dbExtension.fixtures.generatePackage(identifier3)
                    )
                )

                val response = superuserClient.get("/api/v1/runs/$ortRunId/packages") {
                    url {
                        parameters.append("purl", "pkg:Maven/com.example/example")
                    }
                }

                response shouldHaveStatus HttpStatusCode.OK
                val packages = response.body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                packages.data shouldHaveSize 2

                packages.data.first().purl shouldBe "pkg:Maven/com.example/example@1.0"
                packages.data.last().purl shouldBe "pkg:Maven/com.example/example2@1.0"

                packages.filters shouldBe PackageFilters(
                    purl = FilterOperatorAndValue(
                        ComparisonOperator.ILIKE, "pkg:Maven/com.example/example"
                    )
                )
            }
        }

        "filter packages by an exact identifier if requested" {
            integrationTestApplication {
                val target = Identifier("Maven", "com.example", "core", "1.0")
                val ortRun = createRunWithPackages(
                    setOf(
                        dbExtension.fixtures.generatePackage(target),
                        dbExtension.fixtures.generatePackage(target.copy(version = "1.0.1")),
                        dbExtension.fixtures.generatePackage(target.copy(version = "1.0-SNAPSHOT"))
                    )
                )

                suspend fun getPackages(vararg parameters: Pair<String, String>) =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/packages") {
                        url { parameters.forEach { (name, value) -> this.parameters.append(name, value) } }
                    }.also { it shouldHaveStatus HttpStatusCode.OK }
                        .body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                val exact = getPackages("identifier" to "Maven:com.example:core:1.0", "identifierMatchType" to "exact")
                exact.data.map { it.identifier } should containExactly(target.mapToApi())
                exact.pagination.totalCount shouldBe 1
                exact.filters shouldBe PackageFilters(
                    identifier = FilterOperatorAndValue(ComparisonOperator.EQUALS, "Maven:com.example:core:1.0")
                )

                val substring = getPackages("identifier" to "Maven:com.example:core:1.0")
                substring.pagination.totalCount shouldBe 3
                substring.filters shouldBe PackageFilters(
                    identifier = FilterOperatorAndValue(ComparisonOperator.ILIKE, "Maven:com.example:core:1.0")
                )
            }
        }

        "reject an unsupported identifier match type" {
            integrationTestApplication {
                val ortRun = createRunWithPackages(emptySet())

                superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/packages?identifier=core&identifierMatchType=regex"
                ) shouldHaveStatus HttpStatusCode.BadRequest
            }
        }

        "return and sort by the licenses that ORT resolved for the packages" {
            integrationTestApplication {
                val apache = Identifier("Maven", "com.example", "apache", "1.0")
                val mit = Identifier("Maven", "com.example", "mit", "1.0")
                val ortRun = createRunWithPackages(
                    packages = setOf(
                        dbExtension.fixtures.generatePackage(apache),
                        dbExtension.fixtures.generatePackage(mit)
                    ),
                    curatedPackageIds = setOf(apache, mit)
                )

                fun licenses(identifier: Identifier, license: String) = ResolvedLicenses(
                    identifier = identifier,
                    concludedLicense = null,
                    declaredLicense = license,
                    detectedLicense = null,
                    effectiveLicense = license,
                    appliedLicenseChoices = emptyList()
                )

                dbExtension.db.transaction {
                    storeResolvedPackageLicenses(
                        ortRun.id,
                        listOf(licenses(apache, "Apache-2.0"), licenses(mit, "MIT"))
                    )
                }

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages?sort=-effectiveLicense")

                response shouldHaveStatus HttpStatusCode.OK
                val packages = response.body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                packages.data.map { it.identifier.name to it.resolvedLicenses?.effectiveLicense } should
                    containExactly("mit" to "MIT", "apache" to "Apache-2.0")
            }
        }

        "return and filter by the excluded status of packages" {
            integrationTestApplication {
                val included = Identifier("Maven", "com.example", "included", "1.0")
                val excluded = Identifier("Maven", "com.example", "excluded", "1.0")
                val ortRun = createRunWithPackages(
                    packages = setOf(
                        dbExtension.fixtures.generatePackage(included),
                        dbExtension.fixtures.generatePackage(excluded)
                    ),
                    excludedPackageIds = setOf(excluded)
                )

                val allPackages = superuserClient.get("/api/v1/runs/${ortRun.id}/packages?sort=identifier")
                    .body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                allPackages.data.map { it.identifier.name to it.excluded } should
                    containExactly("excluded" to true, "included" to false)

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages?excluded=true")

                response shouldHaveStatus HttpStatusCode.OK
                val packages = response.body<PagedSearchResponse<ApiPackage, PackageFilters>>()

                packages.data.map { it.identifier } should containExactly(excluded.mapToApi())
                packages.filters shouldBe PackageFilters(excluded = true)
            }
        }

        "respond with Accepted while the packages are being prepared if async responses are preferred" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.asyncRequestWaitMillis" to "0")) {
                val ortRun = createRunWithPackages(
                    setOf(dbExtension.fixtures.generatePackage(Identifier("Maven", "com.example", "lib", "1.0")))
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages") {
                    header(HttpHeaders.Prefer, "respond-async")
                }

                response shouldHaveStatus HttpStatusCode.Accepted
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe "respond-async"

                val readyResponse = superuserClient.get("/api/v1/runs/${ortRun.id}/packages")

                readyResponse shouldHaveStatus HttpStatusCode.OK
                readyResponse.body<PagedSearchResponse<ApiPackage, PackageFilters>>().data shouldHaveSize 1
            }
        }

        "respond with Service Unavailable if the packages are not prepared in time" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.syncRequestWaitMillis" to "0")) {
                val ortRun = createRunWithPackages(
                    setOf(dbExtension.fixtures.generatePackage(Identifier("Maven", "com.example", "lib", "1.0")))
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages")

                response shouldHaveStatus HttpStatusCode.ServiceUnavailable
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe null

                // Wait for the build to finish, so that it does not conflict with cleaning up the database.
                eventually(10.seconds) {
                    superuserClient.get("/api/v1/runs/${ortRun.id}/packages") shouldHaveStatus HttpStatusCode.OK
                }
            }
        }

        "respond with no packages as long as the analyzer has not stored its run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(repositoryId = repositoryId)
                dbExtension.fixtures.createAnalyzerJob(ortRunId = ortRun.id)

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedSearchResponse<ApiPackage, PackageFilters>>().data should beEmpty()
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val run = ortRunRepository.create(
                repositoryId,
                "revision",
                null,
                JobConfigurations(),
                null,
                labelsMap,
                traceId = "test-trace-id",
                null
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${run.id}/packages")
            }
        }
    }

    "GET /runs/{runId}/projects" should {
        "show the projects found in an ORT run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val analyzerJob = dbExtension.fixtures.createAnalyzerJob(
                    ortRunId = ortRun.id,
                    configuration = AnalyzerJobConfiguration()
                )

                dbExtension.fixtures.analyzerRunRepository.create(
                    analyzerJobId = analyzerJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = Environment(
                        ortVersion = "1.0",
                        javaVersion = "11.0.16",
                        os = "Linux",
                        processors = 8,
                        maxMemory = 8321499136,
                        variables = emptyMap()
                    ),
                    config = AnalyzerConfiguration(
                        allowDynamicVersions = true,
                        enabledPackageManagers = emptyList(),
                        disabledPackageManagers = emptyList(),
                        packageManagers = emptyMap(),
                        skipExcluded = true
                    ),
                    projects = setOf(
                        Project(
                            Identifier("Maven", "com.example", "example", "1.0"),
                            null,
                            "pom.xml",
                            setOf("Author One", "Author Two"),
                            declaredLicenses = setOf("License1", "License2", "License3"),
                            ProcessedDeclaredLicense(
                                spdxExpression = "Expression",
                                mappedLicenses = mapOf(
                                    "License 1" to "LicenseRef-mapped-1",
                                    "License 2" to "LicenseRef-mapped-2"
                                ),
                                unmappedLicenses = setOf("License 1", "License 2", "License 3", "License 4")
                            ),
                            VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            "ExampleDescription",
                            "https://example.com",
                            emptySet()
                        )
                    ),
                    packages = emptySet(),
                    issues = emptyList(),
                    dependencyGraphs = emptyMap()
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects")

                response shouldHaveStatus HttpStatusCode.OK
                val projects = response.body<PagedSearchResponse<ApiProject, ProjectFilters>>()

                with(projects.data) {
                    shouldHaveSize(1)
                    first().identifier.name shouldBe "example"
                    first().authors shouldHaveSize 2
                    first().declaredLicenses shouldHaveSize 3
                    first().processedDeclaredLicense.mappedLicenses shouldHaveSize 2
                    first().processedDeclaredLicense.unmappedLicenses shouldHaveSize 4
                }
            }
        }

        "filter projects and apply pagination after filtering" {
            integrationTestApplication {
                val processedLicense = "Apache-2.0 OR LGPL-2.1-or-later"
                val unmappedLicense = "custom-license"
                val projects = linkedSetOf(
                    dbExtension.fixtures.getProject(Identifier("Maven", "org.example", "zebra", "1.0")).copy(
                        definitionFilePath = "apps/middle/pom.xml",
                        processedDeclaredLicense = ProcessedDeclaredLicense(
                            processedLicense,
                            emptyMap(),
                            setOf(unmappedLicense)
                        )
                    ),
                    dbExtension.fixtures.getProject(Identifier("Maven", "org.example", "alpha", "1.0")).copy(
                        definitionFilePath = "apps/zeta/pom.xml",
                        processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                    ),
                    dbExtension.fixtures.getProject(Identifier("Maven", "org.other", "middle", "1.0")).copy(
                        definitionFilePath = "lib/alpha/build.gradle.kts",
                        processedDeclaredLicense = ProcessedDeclaredLicense("BSD-2-Clause", emptyMap(), emptySet())
                    )
                )
                val ortRun = createRunWithProjects(projects)

                suspend fun getProjects(vararg parameters: Pair<String, String>) =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/projects") {
                        url { parameters.forEach { (name, value) -> this.parameters.append(name, value) } }
                    }.also { it shouldHaveStatus HttpStatusCode.OK }
                        .body<PagedSearchResponse<ApiProject, ProjectFilters>>()

                getProjects("identifier" to "ORG.EXAMPLE").data.map { it.identifier.name } should
                    containExactly("zebra", "alpha")
                getProjects("definitionFilePath" to "ZETA/POM").data.map { it.identifier.name } should
                    containExactly("alpha")
                getProjects("declaredLicense" to processedLicense).data.map { it.identifier.name } should
                    containExactly("zebra")
                getProjects("declaredLicense" to unmappedLicense).data.map { it.identifier.name } should
                    containExactly("zebra")
                getProjects("declaredLicense" to "-,MIT").data.map { it.identifier.name } should
                    containExactly("zebra", "middle")

                val response = getProjects(
                    "identifier" to "org.example",
                    "declaredLicense" to "$processedLicense,MIT",
                    "definitionFilePath" to "apps/",
                    "limit" to "1",
                    "offset" to "1"
                )

                response.data.map { it.identifier.name } should containExactly("alpha")
                response.pagination.totalCount shouldBe 2
                response.filters shouldBe ProjectFilters(
                    identifier = FilterOperatorAndValue(ComparisonOperator.ILIKE, "org.example"),
                    declaredLicense = FilterOperatorAndValue(
                        ComparisonOperator.IN,
                        setOf(processedLicense, "MIT")
                    ),
                    definitionFilePath = FilterOperatorAndValue(ComparisonOperator.ILIKE, "apps/")
                )
            }
        }

        "filter projects by an exact identifier if requested" {
            integrationTestApplication {
                val target = Identifier("Maven", "com.example", "core", "1.0")
                val ortRun = createRunWithProjects(
                    linkedSetOf(
                        dbExtension.fixtures.getProject(target.copy(version = "1.0.1")),
                        dbExtension.fixtures.getProject(target.copy(version = "1.0-SNAPSHOT")),
                        dbExtension.fixtures.getProject(target)
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects") {
                    url {
                        parameters.append("identifier", "Maven:com.example:core:1.0")
                        parameters.append("identifierMatchType", "exact")
                    }
                }

                response shouldHaveStatus HttpStatusCode.OK
                val projects = response.body<PagedSearchResponse<ApiProject, ProjectFilters>>()

                projects.data.map { it.identifier.version } should containExactly("1.0")
                projects.pagination.totalCount shouldBe 1
                projects.filters shouldBe ProjectFilters(
                    identifier = FilterOperatorAndValue(ComparisonOperator.EQUALS, "Maven:com.example:core:1.0")
                )
            }
        }

        "sort projects by all supported fields in both directions" {
            integrationTestApplication {
                val projects = linkedSetOf(
                    dbExtension.fixtures.getProject(Identifier("Maven", "org.example", "zebra", "1.0")).copy(
                        definitionFilePath = "middle/pom.xml",
                        processedDeclaredLicense = ProcessedDeclaredLicense("Apache-2.0", emptyMap(), emptySet())
                    ),
                    dbExtension.fixtures.getProject(Identifier("Maven", "org.example", "alpha", "1.0")).copy(
                        definitionFilePath = "zeta/pom.xml",
                        processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                    ),
                    dbExtension.fixtures.getProject(Identifier("Maven", "org.example", "middle", "1.0")).copy(
                        definitionFilePath = "alpha/pom.xml",
                        processedDeclaredLicense = ProcessedDeclaredLicense("BSD-2-Clause", emptyMap(), emptySet())
                    )
                )
                val ortRun = createRunWithProjects(projects)

                suspend fun sortedNames(sort: String): List<String> {
                    val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects?sort=$sort")
                    response shouldHaveStatus HttpStatusCode.OK
                    return response.body<PagedSearchResponse<ApiProject, ProjectFilters>>()
                        .data.map { it.identifier.name }
                }

                sortedNames("identifier") shouldBe listOf("alpha", "middle", "zebra")
                sortedNames("-identifier") shouldBe listOf("zebra", "middle", "alpha")
                sortedNames("declaredLicense") shouldBe listOf("zebra", "middle", "alpha")
                sortedNames("-declaredLicense") shouldBe listOf("alpha", "middle", "zebra")
                sortedNames("definitionFilePath") shouldBe listOf("middle", "zebra", "alpha")
                sortedNames("-definitionFilePath") shouldBe listOf("alpha", "zebra", "middle")

                val filteredPage = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/projects?identifier=org.example&sort=identifier&limit=1&offset=1"
                )
                filteredPage shouldHaveStatus HttpStatusCode.OK
                filteredPage.body<PagedSearchResponse<ApiProject, ProjectFilters>>().data
                    .map { it.identifier.name } should containExactly("middle")
            }
        }

        "return and sort by the licenses that ORT resolved for the projects" {
            integrationTestApplication {
                val apache = Identifier("Maven", "com.example", "apache", "1.0")
                val mit = Identifier("Maven", "com.example", "mit", "1.0")
                val ortRun = createRunWithProjects(
                    setOf(dbExtension.fixtures.getProject(apache), dbExtension.fixtures.getProject(mit))
                )

                fun licenses(identifier: Identifier, license: String) = ResolvedLicenses(
                    identifier = identifier,
                    concludedLicense = null,
                    declaredLicense = license,
                    detectedLicense = null,
                    effectiveLicense = license,
                    appliedLicenseChoices = emptyList()
                )

                dbExtension.db.transaction {
                    storeResolvedProjectLicenses(
                        ortRun.id,
                        listOf(licenses(apache, "Apache-2.0"), licenses(mit, "MIT"))
                    )
                }

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects?sort=-effectiveLicense")

                response shouldHaveStatus HttpStatusCode.OK
                val projects = response.body<PagedSearchResponse<ApiProject, ProjectFilters>>()

                projects.data.map { it.identifier.name to it.resolvedLicenses?.effectiveLicense } should
                    containExactly("mit" to "MIT", "apache" to "Apache-2.0")
            }
        }

        "return and filter by the excluded status of projects" {
            integrationTestApplication {
                val included = Identifier("Maven", "com.example", "included", "1.0")
                val excluded = Identifier("Maven", "com.example", "excluded", "1.0")
                val ortRun = createRunWithProjects(
                    projects = setOf(
                        dbExtension.fixtures.getProject(included),
                        dbExtension.fixtures.getProject(excluded)
                    ),
                    excludedProjectIds = setOf(excluded)
                )

                val allProjects = superuserClient.get("/api/v1/runs/${ortRun.id}/projects?sort=identifier")
                    .body<PagedSearchResponse<ApiProject, ProjectFilters>>()

                allProjects.data.map { it.identifier.name to it.excluded } should
                    containExactly("excluded" to true, "included" to false)

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects?excluded=true")

                response shouldHaveStatus HttpStatusCode.OK
                val projects = response.body<PagedSearchResponse<ApiProject, ProjectFilters>>()

                projects.data.map { it.identifier } should containExactly(excluded.mapToApi())
                projects.filters shouldBe ProjectFilters(excluded = true)
            }
        }

        "respond with Accepted while the projects are being prepared if async responses are preferred" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.asyncRequestWaitMillis" to "0")) {
                val ortRun = createRunWithProjects(setOf(dbExtension.fixtures.getProject()))

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects") {
                    header(HttpHeaders.Prefer, "respond-async")
                }

                response shouldHaveStatus HttpStatusCode.Accepted
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe "respond-async"

                val readyResponse = superuserClient.get("/api/v1/runs/${ortRun.id}/projects")

                readyResponse shouldHaveStatus HttpStatusCode.OK
                readyResponse.body<PagedSearchResponse<ApiProject, ProjectFilters>>().data should haveSize(1)
            }
        }

        "respond with Service Unavailable if the projects are not prepared in time" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.syncRequestWaitMillis" to "0")) {
                val ortRun = createRunWithProjects(setOf(dbExtension.fixtures.getProject()))

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects")

                response shouldHaveStatus HttpStatusCode.ServiceUnavailable
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] should beNull()

                // Wait for the build to finish, so that it does not conflict with cleaning up the database.
                eventually(10.seconds) {
                    superuserClient.get("/api/v1/runs/${ortRun.id}/projects") shouldHaveStatus HttpStatusCode.OK
                }
            }
        }

        "respond with no projects as long as the analyzer has not stored its run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(repositoryId = repositoryId)
                dbExtension.fixtures.createAnalyzerJob(ortRunId = ortRun.id)

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedSearchResponse<ApiProject, ProjectFilters>>().data should beEmpty()
            }
        }

        "reject unsupported sort fields" {
            integrationTestApplication {
                val ortRun = createRunWithProjects(setOf(dbExtension.fixtures.getProject()))

                superuserClient.get("/api/v1/runs/${ortRun.id}/projects?sort=purl") shouldHaveStatus
                    HttpStatusCode.BadRequest
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/projects") shouldHaveStatus HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val run = ortRunRepository.create(
                repositoryId,
                "revision",
                null,
                JobConfigurations(),
                null,
                labelsMap,
                traceId = "test-trace-id",
                null
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${run.id}/projects")
            }
        }
    }

    "GET /runs/{runId}/projects/licenses" should {
        "return distinct sorted licenses scoped to the requested run" {
            integrationTestApplication {
                val licenseUrl = "https://example.org/custom-license"
                val ortRun = createRunWithProjects(
                    linkedSetOf(
                        dbExtension.fixtures.getProject(Identifier("Maven", "org.example", "one", "1.0")).copy(
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "MIT",
                                emptyMap(),
                                setOf("z-license", licenseUrl)
                            )
                        ),
                        dbExtension.fixtures.getProject(Identifier("Maven", "org.example", "two", "1.0")).copy(
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "apache-2.0",
                                emptyMap(),
                                setOf("Alpha-license", licenseUrl)
                            )
                        ),
                        dbExtension.fixtures.getProject(Identifier("Maven", "org.example", "three", "1.0")).copy(
                            processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                        )
                    )
                )
                createRunWithProjects(
                    setOf(
                        dbExtension.fixtures.getProject(Identifier("Maven", "org.other", "other", "1.0")).copy(
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                "BSD-2-Clause",
                                emptyMap(),
                                setOf("other-license")
                            )
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects/licenses")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<Licenses>() shouldBe Licenses(
                    processedDeclaredLicenses = listOf("apache-2.0", "MIT"),
                    unmappedDeclaredLicenses = listOf("Alpha-license", licenseUrl, "z-license")
                )
            }
        }

        "respond with Accepted while the licenses are being prepared if async responses are preferred" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.asyncRequestWaitMillis" to "0")) {
                val ortRun = createRunWithProjects(
                    setOf(
                        dbExtension.fixtures.getProject().copy(
                            processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects/licenses") {
                    header(HttpHeaders.Prefer, "respond-async")
                }

                response shouldHaveStatus HttpStatusCode.Accepted
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe "respond-async"

                val readyResponse = superuserClient.get("/api/v1/runs/${ortRun.id}/projects/licenses")

                readyResponse shouldHaveStatus HttpStatusCode.OK
                readyResponse.body<Licenses>() shouldBe Licenses(listOf("MIT"), emptyList())
            }
        }

        "return empty lists if the run has no project licenses" {
            integrationTestApplication {
                val ortRun = createRunWithProjects(setOf(dbExtension.fixtures.getProject()))

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/projects/licenses")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<Licenses>() shouldBe Licenses(emptyList(), emptyList())
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/projects/licenses") shouldHaveStatus HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = dbExtension.fixtures.createOrtRun(
                repositoryId = repositoryId,
                revision = "revision",
                jobConfigurations = JobConfigurations()
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/projects/licenses")
            }
        }
    }

    val findingsLib1 = Identifier("Maven", "com.example", "lib1", "1.0")
    val findingsLib2 = Identifier("Maven", "com.example", "lib2", "1.0")

    /**
     * Create an [OrtRun] with the findings resolved by ORT: The first library has a license finding for
     * "Apache-2.0 OR MIT" and a copyright finding, and the second library, which is excluded, has a license finding
     * for MIT. The configuration of the run is applied to the findings, and both licenses are permissive. If an
     * [additionalPath] is given, the first library has another file with this path that is stored after the first one,
     * with a license finding for MIT and a copyright finding.
     */
    suspend fun createRunWithFindings(additionalPath: String? = null): OrtRun {
        val ortRun = createRunWithPackages(
            packages = setOf(
                dbExtension.fixtures.generatePackage(findingsLib1),
                dbExtension.fixtures.generatePackage(findingsLib2)
            ),
            excludedPackageIds = setOf(findingsLib2)
        )

        dbExtension.fixtures.scannerRunRepository.create(dbExtension.fixtures.createScannerJob(ortRun.id).id)

        dbExtension.db.transaction {
            val summary = ScanSummaryDao.new {
                startTime = Clock.System.now()
                endTime = Clock.System.now()
                hash = "hash-${ortRun.id}"
            }

            val scanResultId = createScanResult(summary)

            fun createLicenseFinding(findingLicense: String) =
                LicenseFindingDao.new {
                    scanSummary = summary
                    license = findingLicense
                    path = "LICENSE"
                    startLine = 1
                    endLine = 2
                    score = 100f
                }.let { ResolvedFileFinding(it.id.value, scanResultId) }

            fun createCopyrightFinding(findingStatement: String) =
                CopyrightFindingDao.new {
                    scanSummary = summary
                    statement = findingStatement
                    path = "LICENSE"
                    startLine = 3
                    endLine = 3
                }.let { ResolvedFileFinding(it.id.value, scanResultId) }

            storeResolvedFiles(
                ortRun.id,
                listOf(
                    ResolvedFile(
                        identifier = findingsLib1,
                        subRepositoryPath = "",
                        path = "LICENSE",
                        sha1 = null,
                        sha1git = null,
                        licenseFindings = setOf(createLicenseFinding("Apache-2.0 OR MIT")),
                        copyrightFindings = setOf(createCopyrightFinding("Copyright (C) Lib"))
                    ),
                    ResolvedFile(
                        identifier = findingsLib2,
                        subRepositoryPath = "",
                        path = "LICENSE",
                        sha1 = null,
                        sha1git = null,
                        licenseFindings = setOf(createLicenseFinding("MIT")),
                        copyrightFindings = emptySet()
                    )
                ) + listOfNotNull(
                    additionalPath?.let {
                        ResolvedFile(
                            identifier = findingsLib1,
                            subRepositoryPath = "",
                            path = it,
                            sha1 = null,
                            sha1git = null,
                            licenseFindings = setOf(createLicenseFinding("MIT")),
                            copyrightFindings = setOf(createCopyrightFinding("Copyright (C) Other"))
                        )
                    }
                )
            )

            storeResolvedLicenseExpressions(
                ortRun.id,
                mapOf("Apache-2.0 OR MIT" to setOf("Apache-2.0", "MIT"), "MIT" to setOf("MIT"))
            )
            storeResolvedFindingConfigurations(ortRun.id, emptyList())
            storeResolvedLicenseClassifications(
                ortRun.id,
                ResolvedLicenseClassifications(
                    categories = setOf(ResolvedLicenseCategory("permissive", "Permissive licenses.")),
                    categorizations = mapOf("Apache-2.0" to setOf("permissive"), "MIT" to setOf("permissive"))
                )
            )
        }

        return ortRun
    }

    /** Create an [OrtRun] of the repository without any findings, to test the required permissions. */
    suspend fun createRunWithoutFindings(): OrtRun =
        dbExtension.fixtures.createOrtRun(
            repositoryId = repositoryId,
            revision = "revision",
            jobConfigurations = JobConfigurations()
        )

    "GET /runs/{runId}/detected-licenses/info" should {
        "return the state of the findings and the license categories" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/info")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<DetectedLicensesInfo>() shouldBe DetectedLicensesInfo(
                    state = DetectedLicensesState.CONFIGURED,
                    categories = listOf(LicenseCategory("permissive", "Permissive licenses.")),
                    scanners = listOf("ScanCode")
                )
            }
        }

        "return that the findings are not available if they were not resolved" {
            integrationTestApplication {
                val ortRun = createRunWithoutFindings()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/info")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<DetectedLicensesInfo>() shouldBe
                    DetectedLicensesInfo(DetectedLicensesState.NOT_AVAILABLE, emptyList(), emptyList())
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/detected-licenses/info") shouldHaveStatus
                    HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = createRunWithoutFindings()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/detected-licenses/info")
            }
        }
    }

    "GET /runs/{runId}/detected-licenses/licenses" should {
        "filter by scanner" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/licenses"

                suspend fun count(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicenseSummary>>()
                        .pagination.totalCount

                count("scanner=ScanCode") shouldBe count("")
                count("scanner=Provenant") shouldBe 0
            }
        }

        "return the licenses of the findings" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/licenses")

                response shouldHaveStatus HttpStatusCode.OK
                val body = response.body<PagedResponse<DetectedLicenseSummary>>()
                body.pagination.totalCount shouldBe 2
                body.data should containExactly(
                    DetectedLicenseSummary("Apache-2.0", setOf("permissive"), findingCount = 1, packageCount = 1),
                    DetectedLicenseSummary("MIT", setOf("permissive"), findingCount = 2, packageCount = 2)
                )
            }
        }

        "apply the filters, the search, the sort order, and the paging" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/licenses"

                suspend fun licenses(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicenseSummary>>()

                licenses("includeExcluded=false").data should containExactly(
                    DetectedLicenseSummary("Apache-2.0", setOf("permissive"), findingCount = 1, packageCount = 1),
                    DetectedLicenseSummary("MIT", setOf("permissive"), findingCount = 1, packageCount = 1)
                )
                licenses("status=included,curated").data.map { it.license } should containExactly("Apache-2.0", "MIT")
                licenses("status=removed").data should beEmpty()
                licenses("category=copyleft").data should beEmpty()
                licenses("uncategorized=true").data should beEmpty()
                licenses("identifier=Maven:com.example:lib2:1.0").data.map { it.license } should containExactly("MIT")
                licenses("search=mit").data.map { it.license } should containExactly("MIT")
                licenses("search=").pagination.totalCount shouldBe 2
                licenses("search=%20").data should beEmpty()

                val page = licenses("sort=-license&limit=1")
                page.pagination.totalCount shouldBe 2
                page.data.map { it.license } should containExactly("MIT")
            }
        }

        "respond with Accepted while the licenses are being prepared if async responses are preferred" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.asyncRequestWaitMillis" to "0")) {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/licenses"

                val response = superuserClient.get(path) {
                    header(HttpHeaders.Prefer, "respond-async")
                }

                response shouldHaveStatus HttpStatusCode.Accepted
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe "respond-async"

                val readyResponse = superuserClient.get(path)

                readyResponse shouldHaveStatus HttpStatusCode.OK
                readyResponse.body<PagedResponse<DetectedLicenseSummary>>().pagination.totalCount shouldBe 2
            }
        }

        "respond with BadRequest for an invalid status" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/licenses?status=included,invalid")

                response shouldHaveStatus HttpStatusCode.BadRequest
                val cause = response.body<ErrorResponse>().cause
                cause shouldContain "invalid"
                cause shouldContain "INCLUDED, CURATED, EXCLUDED, REMOVED"
            }
        }

        "respond with BadRequest for an invalid identifier" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/licenses?identifier=Maven:lib1")

                response shouldHaveStatus HttpStatusCode.BadRequest
                response.body<ErrorResponse>().cause shouldContain "type:namespace:name:version"
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/detected-licenses/licenses") shouldHaveStatus
                    HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = createRunWithoutFindings()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/detected-licenses/licenses")
            }
        }
    }

    "GET /runs/{runId}/detected-licenses/expressions" should {
        "filter by scanner" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/expressions"

                suspend fun count(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicenseExpressionSummary>>()
                        .pagination.totalCount

                count("scanner=ScanCode") shouldBe count("")
                count("scanner=Provenant") shouldBe 0
            }
        }

        "return the license expressions of the findings" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/expressions")

                response shouldHaveStatus HttpStatusCode.OK
                val body = response.body<PagedResponse<DetectedLicenseExpressionSummary>>()
                body.pagination.totalCount shouldBe 2
                body.data should containExactly(
                    DetectedLicenseExpressionSummary(
                        expression = "Apache-2.0 OR MIT",
                        licenses = listOf("Apache-2.0", "MIT"),
                        findingCount = 1,
                        packageCount = 1
                    ),
                    DetectedLicenseExpressionSummary("MIT", listOf("MIT"), findingCount = 1, packageCount = 1)
                )
            }
        }

        "filter by license" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/expressions?license=Apache-2.0")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedResponse<DetectedLicenseExpressionSummary>>().data.map { it.expression } should
                    containExactly("Apache-2.0 OR MIT")
            }
        }

        "respond with BadRequest for an invalid status" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/expressions?status=invalid")

                response shouldHaveStatus HttpStatusCode.BadRequest
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/detected-licenses/expressions") shouldHaveStatus
                    HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = createRunWithoutFindings()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/detected-licenses/expressions")
            }
        }
    }

    "GET /runs/{runId}/detected-licenses/packages" should {
        "filter by scanner" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/packages"

                suspend fun count(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicensePackageSummary>>()
                        .pagination.totalCount

                count("scanner=ScanCode") shouldBe count("")
                count("scanner=Provenant") shouldBe 0
            }
        }

        "return the packages of the findings" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/packages")

                response shouldHaveStatus HttpStatusCode.OK
                val body = response.body<PagedResponse<DetectedLicensePackageSummary>>()
                body.pagination.totalCount shouldBe 2
                body.data should containExactly(
                    DetectedLicensePackageSummary(
                        identifier = findingsLib1.mapToApi(),
                        purl = "pkg:Maven/com.example/lib1@1.0",
                        isProject = false,
                        excluded = false,
                        findingCount = 1,
                        expressionCount = 1
                    ),
                    DetectedLicensePackageSummary(
                        identifier = findingsLib2.mapToApi(),
                        purl = "pkg:Maven/com.example/lib2@1.0",
                        isProject = false,
                        excluded = true,
                        findingCount = 1,
                        expressionCount = 1
                    )
                )
            }
        }

        "filter by expression and excluded packages" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/packages"

                suspend fun packageNames(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicensePackageSummary>>()
                        .data.map { it.identifier.name }

                packageNames("expression=MIT") should containExactly("lib2")
                packageNames("includeExcluded=false") should containExactly("lib1")
                packageNames("license=MIT&hideNotChosen=true") should containExactly("lib1", "lib2")
            }
        }

        "filter by projects and packages and sort by the package URL" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/packages"

                suspend fun names(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicensePackageSummary>>()
                        .data.map { it.identifier.name }

                names("isProject=true") should beEmpty()
                names("isProject=false&sort=-purl") should containExactly("lib2", "lib1")
            }
        }

        "respond with BadRequest for an invalid project filter" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/packages?isProject=maybe")

                response shouldHaveStatus HttpStatusCode.BadRequest
                response.body<ErrorResponse>().cause shouldContain "isProject"
            }
        }

        "respond with BadRequest for an invalid identifier" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/packages?identifier=lib1")

                response shouldHaveStatus HttpStatusCode.BadRequest
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/detected-licenses/packages") shouldHaveStatus
                    HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = createRunWithoutFindings()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/detected-licenses/packages")
            }
        }
    }

    "GET /runs/{runId}/detected-licenses/findings" should {
        "filter by scanner" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/findings"

                suspend fun count(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicenseFinding>>()
                        .pagination.totalCount

                count("scanner=ScanCode") shouldBe count("")
                count("scanner=Provenant") shouldBe 0
            }
        }

        "return the license findings" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/findings")

                response shouldHaveStatus HttpStatusCode.OK
                val body = response.body<PagedResponse<DetectedLicenseFinding>>()
                body.pagination.totalCount shouldBe 2
                body.data should containExactly(
                    DetectedLicenseFinding(
                        identifier = findingsLib1.mapToApi(),
                        path = "LICENSE",
                        startLine = 1,
                        endLine = 2,
                        score = 100f,
                        purl = "pkg:Maven/com.example/lib1@1.0",
                        scanner = testScanner().mapToApiFindingScanner(),
                        provenance = testScanResultProvenance.mapToApiFindingProvenance(""),
                        expression = "Apache-2.0 OR MIT",
                        detectedExpression = "Apache-2.0 OR MIT",
                        status = LicenseFindingStatus.INCLUDED,
                        licenses = listOf("Apache-2.0", "MIT"),
                        notChosenLicenses = emptyList(),
                        pathExcludes = emptyList()
                    ),
                    DetectedLicenseFinding(
                        identifier = findingsLib2.mapToApi(),
                        path = "LICENSE",
                        startLine = 1,
                        endLine = 2,
                        score = 100f,
                        purl = "pkg:Maven/com.example/lib2@1.0",
                        scanner = testScanner().mapToApiFindingScanner(),
                        provenance = testScanResultProvenance.mapToApiFindingProvenance(""),
                        expression = "MIT",
                        detectedExpression = "MIT",
                        status = LicenseFindingStatus.INCLUDED,
                        licenses = listOf("MIT"),
                        notChosenLicenses = emptyList(),
                        pathExcludes = emptyList()
                    )
                )
            }
        }

        "filter by expression, package, and status" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/findings"

                suspend fun expressions(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicenseFinding>>()
                        .data.map { it.expression }

                expressions("expression=MIT") should containExactly("MIT")
                expressions("identifier=Maven:com.example:lib1:1.0") should containExactly("Apache-2.0 OR MIT")
                expressions("license=MIT&category=permissive") should containExactly("Apache-2.0 OR MIT", "MIT")
                expressions("status=excluded,removed") should beEmpty()
            }
        }

        "filter by projects and packages and sort by the package URL" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/findings"

                suspend fun names(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicenseFinding>>()
                        .data.map { it.identifier.name }

                names("isProject=true") should beEmpty()
                names("isProject=false&sort=-purl") should containExactly("lib2", "lib1")
            }
        }

        "sort the findings by package and path by default" {
            integrationTestApplication {
                // The additional file is stored last, but its path is sorted first.
                val ortRun = createRunWithFindings(additionalPath = "COPYING")
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/findings"

                suspend fun paths(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedLicenseFinding>>()
                        .data.map { "${it.identifier.name}:${it.path}" }

                paths("") should containExactly("lib1:COPYING", "lib1:LICENSE", "lib2:LICENSE")
                paths("sort=-identifier") should containExactly("lib2:LICENSE", "lib1:LICENSE", "lib1:COPYING")
            }
        }

        "respond with Accepted while the findings are being prepared if async responses are preferred" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.asyncRequestWaitMillis" to "0")) {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/findings"

                val response = superuserClient.get(path) {
                    header(HttpHeaders.Prefer, "respond-async")
                }

                response shouldHaveStatus HttpStatusCode.Accepted
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe "respond-async"

                // This request waits for the build, so that it is finished before the test ends.
                val readyResponse = superuserClient.get(path)

                readyResponse shouldHaveStatus HttpStatusCode.OK
                readyResponse.body<PagedResponse<DetectedLicenseFinding>>().pagination.totalCount shouldBe 2
            }
        }

        "respond with BadRequest for an invalid status" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/findings?status=invalid")

                response shouldHaveStatus HttpStatusCode.BadRequest
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/detected-licenses/findings") shouldHaveStatus
                    HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = createRunWithoutFindings()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/detected-licenses/findings")
            }
        }
    }

    "GET /runs/{runId}/detected-licenses/copyrights" should {
        "filter by scanner" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/copyrights"

                suspend fun count(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedCopyrightFinding>>()
                        .pagination.totalCount

                count("scanner=ScanCode") shouldBe count("")
                count("scanner=Provenant") shouldBe 0
            }
        }

        "return the copyright findings" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/copyrights")

                response shouldHaveStatus HttpStatusCode.OK
                val body = response.body<PagedResponse<DetectedCopyrightFinding>>()
                body.pagination.totalCount shouldBe 1
                body.data should containExactly(
                    DetectedCopyrightFinding(
                        identifier = findingsLib1.mapToApi(),
                        path = "LICENSE",
                        startLine = 3,
                        endLine = 3,
                        purl = "pkg:Maven/com.example/lib1@1.0",
                        scanner = testScanner().mapToApiFindingScanner(),
                        provenance = testScanResultProvenance.mapToApiFindingProvenance(""),
                        statement = "Copyright (C) Lib",
                        status = CopyrightFindingStatus.UNMATCHED,
                        matchedExpressions = emptyList(),
                        pathExcludes = emptyList()
                    )
                )
            }
        }

        "filter by projects and packages and sort by the package URL" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/copyrights"

                suspend fun statements(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedCopyrightFinding>>()
                        .data.map { it.statement }

                statements("isProject=true") should beEmpty()
                statements("isProject=false&sort=purl") should containExactly("Copyright (C) Lib")
            }
        }

        "sort the findings by package and path by default" {
            integrationTestApplication {
                // The additional file is stored last, but its path is sorted first.
                val ortRun = createRunWithFindings(additionalPath = "COPYING")

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/copyrights")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<PagedResponse<DetectedCopyrightFinding>>().data.map { it.path } should
                    containExactly("COPYING", "LICENSE")
            }
        }

        "filter by status, package, and the matched license, and search the statements" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()
                val path = "/api/v1/runs/${ortRun.id}/detected-licenses/copyrights"

                suspend fun statements(query: String) =
                    superuserClient.get("$path?$query").body<PagedResponse<DetectedCopyrightFinding>>()
                        .data.map { it.statement }

                statements("status=unmatched,garbage") should containExactly("Copyright (C) Lib")
                statements("status=matched") should beEmpty()
                statements("identifier=Maven:com.example:lib2:1.0") should beEmpty()
                statements("includeExcluded=false") should containExactly("Copyright (C) Lib")
                statements("license=MIT") should beEmpty()
                statements("expression=MIT") should beEmpty()
                statements("search=(c) lib") should containExactly("Copyright (C) Lib")
                statements("search=other") should beEmpty()
            }
        }

        "respond with BadRequest for an invalid status" {
            integrationTestApplication {
                val ortRun = createRunWithFindings()

                val response =
                    superuserClient.get("/api/v1/runs/${ortRun.id}/detected-licenses/copyrights?status=included")

                response shouldHaveStatus HttpStatusCode.BadRequest
                response.body<ErrorResponse>().cause shouldContain "MATCHED, UNMATCHED, GARBAGE, EXCLUDED"
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/detected-licenses/copyrights") shouldHaveStatus
                    HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = createRunWithoutFindings()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/detected-licenses/copyrights")
            }
        }
    }

    "GET /runs" should {
        "return a paginated list of ORT runs from all organizations" {
            integrationTestApplication {
                val orgId2 = organizationService.createOrganization(name = "name2", description = "description").id
                val productId2 =
                    organizationService.createProduct(
                        name = "name",
                        description = "description",
                        organizationId = orgId2
                    ).id
                val repositoryId2 = productService.createRepository(
                    type = RepositoryType.GIT,
                    url = "https://example2.org/repo.git",
                    productId = productId2,
                    name = "repo2",
                    description = "description"
                ).id

                val run1 = ortRunRepository.create(
                    repositoryId,
                    "revision",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t1",
                    null
                )

                val run2 = ortRunRepository.create(
                    repositoryId2,
                    "revision",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t2",
                    null
                )

                val response = superuserClient.get("/api/v1/runs")

                response shouldHaveStatus HttpStatusCode.OK

                val body = response.body<PagedSearchResponse<OrtRunSummary, OrtRunFilters>>()

                with(body.data) {
                    shouldHaveSize(2)
                    first() shouldBe run2.mapToApiSummary(JobSummaries())
                    last() shouldBe run1.mapToApiSummary(JobSummaries())
                }

                body.pagination.sortProperties shouldBe listOf(SortProperty("createdAt", SortDirection.DESCENDING))
                body.filters shouldBe OrtRunFilters()
            }
        }

        "return a sorted and filtered list of ORT runs" {
            integrationTestApplication {
                ortRunRepository.create(
                    repositoryId,
                    "revision1",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t1",
                    null
                )

                val run2 = ortRunRepository.create(
                    repositoryId,
                    "revision2",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t2",
                    null
                )

                val run3 = ortRunRepository.create(
                    repositoryId,
                    "revision3",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t3",
                    null
                )

                val updatedRun2 = ortRunRepository.update(run2.id, OrtRunStatus.FAILED.asPresent())
                val updatedRun3 = ortRunRepository.update(run3.id, OrtRunStatus.FINISHED_WITH_ISSUES.asPresent())

                val response = superuserClient.get("/api/v1/runs?status=failed,finished_with_issues&sort=revision")

                response shouldHaveStatus HttpStatusCode.OK

                val body = response.body<PagedSearchResponse<OrtRunSummary, OrtRunFilters>>()

                with(body.data) {
                    shouldHaveSize(2)
                    first() shouldBe updatedRun2.mapToApiSummary(JobSummaries())
                    last() shouldBe updatedRun3.mapToApiSummary(JobSummaries())
                }

                with(body.pagination) {
                    sortProperties shouldBe listOf(SortProperty("revision", SortDirection.ASCENDING))
                    totalCount shouldBe 2
                }

                body.filters shouldBe OrtRunFilters(
                    status = FilterOperatorAndValue(
                        ComparisonOperator.IN,
                        setOf(ApiOrtRunStatus.FAILED, ApiOrtRunStatus.FINISHED_WITH_ISSUES)
                    )
                )
            }
        }

        "exclude specified statuses if requested" {
            integrationTestApplication {
                val run1 = ortRunRepository.create(
                    repositoryId,
                    "revision1",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t1",
                    ".custom.ort.env.yml"
                )

                val run2 = ortRunRepository.create(
                    repositoryId,
                    "revision2",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t2",
                    null
                )

                val run3 = ortRunRepository.create(
                    repositoryId,
                    "revision3",
                    null,
                    JobConfigurations(),
                    "jobConfigContext",
                    labelsMap,
                    traceId = "t3",
                    null
                )

                ortRunRepository.update(run2.id, OrtRunStatus.FAILED.asPresent())
                ortRunRepository.update(run3.id, OrtRunStatus.FINISHED_WITH_ISSUES.asPresent())

                val response = superuserClient.get("/api/v1/runs?status=-,failed,finished_with_issues&sort=revision")

                response shouldHaveStatus HttpStatusCode.OK

                val body = response.body<PagedSearchResponse<OrtRunSummary, OrtRunFilters>>()

                with(body.data) {
                    shouldHaveSize(1)
                    first() shouldBe run1.mapToApiSummary(JobSummaries())
                }

                with(body.pagination) {
                    sortProperties shouldBe listOf(SortProperty("revision", SortDirection.ASCENDING))
                    totalCount shouldBe 1
                }

                body.filters shouldBe OrtRunFilters(
                    status = FilterOperatorAndValue(
                        ComparisonOperator.NOT_IN,
                        setOf(ApiOrtRunStatus.FAILED, ApiOrtRunStatus.FINISHED_WITH_ISSUES)
                    )
                )
            }
        }

        "require superuser role" {
            requestShouldRequireSuperuser {
                get("/api/v1/runs")
            }
        }
    }

    "GET /runs/{runId}/rule-violations" should {
        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = dbExtension.fixtures.createOrtRun(
                repositoryId = repositoryId,
                revision = "revision",
                jobConfigurations = JobConfigurations()
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/rule-violations")
            }
        }

        "return a paginated and properly sorted list of rule violations for given runId" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val evaluatorJob = dbExtension.fixtures.createEvaluatorJob(
                    ortRunId = ortRun.id,
                    configuration = EvaluatorJobConfiguration()
                )

                val ruleViolations = listOf(
                    // 4th record after sort by "rule"
                    RuleViolation(
                        "z-Rule-1",
                        Identifier(
                            "Maven",
                            "org.apache.logging.log4j",
                            "log4j-core",
                            "2.14.0"
                        ),
                        "License-1",
                        setOf(LicenseSource.CONCLUDED),
                        Severity.WARNING,
                        "Message-1",
                        "How_to_fix-1"
                    ),
                    // 3rd record after sort by "rule"
                    RuleViolation(
                        "b-Rule-2",
                        Identifier(
                            "Maven",
                            "com.fasterxml.jackson.core",
                            "jackson-databind",
                            "2.9.6"
                        ),
                        "License-2",
                        setOf(LicenseSource.DECLARED, LicenseSource.DETECTED),
                        Severity.ERROR,
                        "Message-2",
                        "How_to_fix-2"
                    ),
                    // 1st record after sort by "rule"
                    RuleViolation(
                        "1-Rule-3",
                        Identifier(
                            "Maven",
                            "org.apache.logging.log4j.api",
                            "log4j-core-api",
                            "2.20.0"
                        ),
                        "License-3",
                        setOf(LicenseSource.CONCLUDED),
                        Severity.WARNING,
                        "Message-3",
                        "How_to_fix-3"
                    ),
                    // 2nd record after sort by "rule", without package identifier
                    RuleViolation(
                        "a-Rule-4",
                        null,
                        "License-4",
                        setOf(LicenseSource.CONCLUDED),
                        Severity.WARNING,
                        "Message-4",
                        "How_to_fix-4"
                    )
                )

                ruleViolations.forEach {
                    it.id?.let { identifier ->
                        dbExtension.fixtures.createIdentifier(
                            identifier
                        )
                    }
                }

                dbExtension.fixtures.evaluatorRunRepository.create(
                    evaluatorJobId = evaluatorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = Environment.EMPTY,
                    violations = ruleViolations
                )

                // 2nd ortRun just to check if filtering is working OK
                val obsoleteOrtRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val obsoleteEvaluatorJob = dbExtension.fixtures.createEvaluatorJob(
                    ortRunId = obsoleteOrtRun.id,
                    configuration = EvaluatorJobConfiguration()
                )

                val obsoleteRuleViolations = listOf(
                    RuleViolation(
                        "Rule-1-obsolete",
                        Identifier(
                            "Maven",
                            "org.apache.logging.log4j.obsolete",
                            "log4j-core",
                            "2.14.0"
                        ),
                        "License-1-obsolete",
                        setOf(LicenseSource.CONCLUDED),
                        Severity.WARNING,
                        "Message-1-obsolete",
                        "How_to_fix-1-obsolete"
                    ),
                    RuleViolation(
                        "Rule-2-obsolete",
                        null,
                        "License-2-obsolete",
                        setOf(LicenseSource.DETECTED),
                        Severity.ERROR,
                        "Message-2-obsolete",
                        "How_to_fix-2-obsolete"
                    )
                )

                obsoleteRuleViolations.forEach {
                    it.id?.let { identifier ->
                        dbExtension.fixtures.createIdentifier(
                            identifier
                        )
                    }
                }

                dbExtension.fixtures.evaluatorRunRepository.create(
                    evaluatorJobId = obsoleteEvaluatorJob.id,
                    startTime = Clock.System.now().toDatabasePrecision(),
                    endTime = Clock.System.now().toDatabasePrecision(),
                    environment = Environment.EMPTY,
                    violations = obsoleteRuleViolations
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/rule-violations")

                response shouldHaveStatus HttpStatusCode.OK

                val ruleViolationsResponse = response.body<PagedResponse<ApiRuleViolation>>()

                ruleViolationsResponse.data shouldHaveSize 4

                with(ruleViolationsResponse.pagination) {
                    sortProperties shouldBe listOf(SortProperty("rule", SortDirection.ASCENDING))
                    totalCount shouldBe 4
                }

                ruleViolationsResponse.data[0] shouldBe ruleViolations[2].mapToApi()
                ruleViolationsResponse.data[1] shouldBe ruleViolations[3].mapToApi()
                ruleViolationsResponse.data[2] shouldBe ruleViolations[1].mapToApi()
                ruleViolationsResponse.data[3] shouldBe ruleViolations[0].mapToApi()
                ruleViolationsResponse.data[2].licenseSources should containExactlyInAnyOrder(
                    ApiLicenseSource.DECLARED,
                    ApiLicenseSource.DETECTED
                )
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/rule-violations") shouldHaveStatus HttpStatusCode.NotFound
            }
        }

        "filter rule violations by identifier and analyzer PURL" {
            integrationTestApplication {
                val scenario = createRuleViolationRouteScenario()
                val baseUrl = "/api/v1/runs/${scenario.ortRun.id}/rule-violations"

                val identifierResponse = superuserClient.get("$baseUrl?identifier=ALPHA-LIB")
                val purlResponse = superuserClient.get("$baseUrl?purl=ALPHA-LIB")

                identifierResponse shouldHaveStatus HttpStatusCode.OK
                identifierResponse.body<PagedResponse<ApiRuleViolation>>().data.shouldBeSingleton {
                    it.message shouldBe scenario.resolvedViolation.message
                }
                purlResponse shouldHaveStatus HttpStatusCode.OK
                purlResponse.body<PagedResponse<ApiRuleViolation>>().data.shouldBeSingleton {
                    it.message shouldBe scenario.resolvedViolation.message
                    it.purl shouldBe scenario.resolvedViolationPurl
                }
            }
        }

        "include or exclude rule violations by severity and rule" {
            integrationTestApplication {
                val scenario = createRuleViolationRouteScenario()
                val baseUrl = "/api/v1/runs/${scenario.ortRun.id}/rule-violations"

                val includedSeverities = superuserClient.get("$baseUrl?severity=error,warning")
                val excludedSeverity = superuserClient.get("$baseUrl?severity=-,warning")
                val includedRules = superuserClient.get("$baseUrl?rule=zebra-rule,middle-rule")
                val excludedRule = superuserClient.get("$baseUrl?rule=-,middle-rule")

                includedSeverities.body<PagedResponse<ApiRuleViolation>>().data.map { it.message }
                    .shouldContainExactlyInAnyOrder(
                        scenario.resolvedViolation.message,
                        scenario.warningViolation.message
                    )
                excludedSeverity.body<PagedResponse<ApiRuleViolation>>().data.map { it.message }
                    .shouldContainExactlyInAnyOrder(
                        scenario.resolvedViolation.message,
                        scenario.hintViolation.message
                    )
                includedRules.body<PagedResponse<ApiRuleViolation>>().data.map { it.message }
                    .shouldContainExactlyInAnyOrder(
                        scenario.resolvedViolation.message,
                        scenario.warningViolation.message
                    )
                excludedRule.body<PagedResponse<ApiRuleViolation>>().data.map { it.message }
                    .shouldContainExactlyInAnyOrder(
                        scenario.resolvedViolation.message,
                        scenario.hintViolation.message
                    )
            }
        }

        "combine filters before pagination and counting" {
            integrationTestApplication {
                val scenario = createRuleViolationRouteScenario()
                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/rule-violations" +
                            "?identifier=example&purl=pkg:&severity=error,warning&rule=zebra-rule,middle-rule" +
                            "&sort=identifier&limit=1&offset=1"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val body = response.body<PagedResponse<ApiRuleViolation>>()
                body.pagination.totalCount shouldBe 2
                body.pagination.limit shouldBe 1
                body.pagination.offset shouldBe 1
                body.data.shouldBeSingleton {
                    it.message shouldBe scenario.warningViolation.message
                }
            }
        }

        "reject an invalid severity" {
            integrationTestApplication {
                val scenario = createRuleViolationRouteScenario()
                superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/rule-violations?severity=critical"
                ) shouldHaveStatus HttpStatusCode.BadRequest
            }
        }

        "sort rule violations by all table fields in both directions" {
            integrationTestApplication {
                val scenario = createRuleViolationRouteScenario()
                val identifierOrder = listOf(
                    scenario.resolvedViolation.message,
                    scenario.warningViolation.message,
                    scenario.hintViolation.message
                )
                val expectedAscending = mapOf(
                    "identifier" to identifierOrder,
                    "purl" to identifierOrder,
                    "status" to identifierOrder,
                    "severity" to listOf(
                        scenario.hintViolation.message,
                        scenario.warningViolation.message,
                        scenario.resolvedViolation.message
                    ),
                    "rule" to listOf(
                        scenario.hintViolation.message,
                        scenario.warningViolation.message,
                        scenario.resolvedViolation.message
                    )
                )
                val expectedDescending = expectedAscending.mapValues { (field, messages) ->
                    if (field == "status") {
                        listOf(
                            scenario.warningViolation.message,
                            scenario.hintViolation.message,
                            scenario.resolvedViolation.message
                        )
                    } else {
                        messages.reversed()
                    }
                }
                val baseUrl = "/api/v1/runs/${scenario.ortRun.id}/rule-violations"

                expectedAscending.forEach { (field, expectedMessages) ->
                    val ascendingResponse = superuserClient.get("$baseUrl?sort=$field")
                    val descendingResponse = superuserClient.get("$baseUrl?sort=-$field")

                    ascendingResponse shouldHaveStatus HttpStatusCode.OK
                    ascendingResponse.body<PagedResponse<ApiRuleViolation>>().data.map { it.message } shouldBe
                        expectedMessages
                    descendingResponse shouldHaveStatus HttpStatusCode.OK
                    descendingResponse.body<PagedResponse<ApiRuleViolation>>().data.map { it.message } shouldBe
                        expectedDescending.getValue(field)
                }
            }
        }

        "apply sorting with filtering and pagination" {
            integrationTestApplication {
                val scenario = createRuleViolationRouteScenario()
                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/rule-violations" +
                            "?severity=hint,warning,error&sort=severity&limit=1&offset=1"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val body = response.body<PagedResponse<ApiRuleViolation>>()
                body.pagination.totalCount shouldBe 3
                body.data.shouldBeSingleton {
                    it.message shouldBe scenario.warningViolation.message
                }
            }
        }

        "reject an unsupported sort field" {
            integrationTestApplication {
                val scenario = createRuleViolationRouteScenario()
                superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/rule-violations?sort=message"
                ) shouldHaveStatus HttpStatusCode.BadRequest
            }
        }
    }

    "GET /runs/{runId}/rule-violations/rules" should {
        "return distinct sorted rules scoped to the run" {
            integrationTestApplication {
                val scenario = createRuleViolationRouteScenario(includeDuplicateRule = true)
                createRuleViolationRouteScenario()

                val response = superuserClient.get(
                    "/api/v1/runs/${scenario.ortRun.id}/rule-violations/rules"
                )

                response shouldHaveStatus HttpStatusCode.OK
                response.body<List<String>>() shouldBe listOf("Alpha-rule", "middle-rule", "zebra-rule")
            }
        }

        "return an empty list if the run has no violations" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/rule-violations/rules")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<List<String>>() should beEmpty()
            }
        }

        "handle a non-existing ORT run" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/12345/rule-violations/rules") shouldHaveStatus
                    HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = dbExtension.fixtures.createOrtRun(
                repositoryId = repositoryId,
                revision = "revision",
                jobConfigurations = JobConfigurations()
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/rule-violations/rules")
            }
        }
    }

    "GET /runs/{runId}/statistics" should {
        "return statistics counts for the run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val identifier = Identifier("NPM", "com.example", "example2", "1.0")
                val now = Clock.System.now()

                // Define issues, vulnerabilities, and rule violations to be used in the test
                val analyzerIssue1 = Issue(
                    timestamp = now.minus(1.hours).toDatabasePrecision(),
                    source = "Maven",
                    message = "Issue 1",
                    severity = Severity.ERROR,
                    affectedPath = "path",
                    identifier = Identifier("Maven", "com.example", "example", "1.0")
                )

                val advisorIssue1 = Issue(
                    timestamp = now.minus(1.hours).toDatabasePrecision(),
                    source = "Advisor",
                    message = "Issue 1",
                    severity = Severity.ERROR,
                    affectedPath = "path",
                    identifier = identifier
                )

                val advisorIssue2 = Issue(
                    timestamp = now.toDatabasePrecision(),
                    source = "Advisor",
                    message = "Issue 2",
                    severity = Severity.WARNING,
                    affectedPath = "path"
                )

                val advisorVulnerability = Vulnerability(
                    externalId = "CVE-2021-1234",
                    summary = "A vulnerability",
                    description = "A description",
                    references = listOf(
                        VulnerabilityReference(
                            url = "https://example.com",
                            scoringSystem = "CVSS",
                            severity = "MEDIUM",
                            score = 5.1f,
                            vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                        )
                    )
                )

                val evaluatorRuleViolation1 = RuleViolation(
                    "z-Rule-1",
                    Identifier("Maven", "com.example", "example", "1.0"),
                    "License-1",
                    setOf(LicenseSource.CONCLUDED),
                    Severity.WARNING,
                    "Message-1",
                    "How_to_fix-1"
                )

                val evaluatorRuleViolation2 = RuleViolation(
                    "b-Rule-2",
                    Identifier("Maven", "com.example", "example", "1.0"),
                    "License-2",
                    setOf(LicenseSource.DETECTED),
                    Severity.ERROR,
                    "Message-2",
                    "How_to_fix-2"
                )

                val evaluatorRuleViolation3 = RuleViolation(
                    "1-Rule-3",
                    Identifier("NPM", "com.example", "example2", "1.0"),
                    "License-3",
                    setOf(LicenseSource.CONCLUDED),
                    Severity.WARNING,
                    "Message-3",
                    "How_to_fix-3"
                )

                val evaluatorRuleViolation4 = RuleViolation(
                    "a-Rule-4",
                    null,
                    "License-4",
                    setOf(LicenseSource.CONCLUDED),
                    Severity.WARNING,
                    "Message-4",
                    "How_to_fix-4"
                )

                val analyzerJob = dbExtension.fixtures.createAnalyzerJob(
                    ortRunId = ortRun.id,
                    configuration = AnalyzerJobConfiguration()
                )

                dbExtension.fixtures.analyzerRunRepository.create(
                    analyzerJobId = analyzerJob.id,
                    startTime = now.toDatabasePrecision(),
                    endTime = now.toDatabasePrecision(),
                    environment = Environment(
                        ortVersion = "1.0",
                        javaVersion = "11.0.16",
                        os = "Linux",
                        processors = 8,
                        maxMemory = 8321499136,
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
                    packages = setOf(
                        Package(
                            identifier = Identifier("Maven", "com.example", "example", "1.0"),
                            purl = "pkg:maven/com.example/example@1.0",
                            cpe = null,
                            authors = emptySet(),
                            declaredLicenses = emptySet(),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = null,
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = emptySet()
                            ),
                            description = "An example package",
                            homepageUrl = "https://example.com",
                            binaryArtifact = RemoteArtifact(
                                "https://example.com/example-1.0.jar",
                                "0123456789abcdef0123456789abcdef01234567",
                                "SHA-1"
                            ),
                            sourceArtifact = RemoteArtifact(
                                "https://example.com/example-1.0-sources.jar",
                                "0123456789abcdef0123456789abcdef01234567",
                                "SHA-1"
                            ),
                            vcs = VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            vcsProcessed = VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            isMetadataOnly = false,
                            isModified = false
                        ),
                        Package(
                            identifier = Identifier("NPM", "com.example", "example2", "1.0"),
                            purl = "pkg:npm/com.example/example2@1.0",
                            cpe = null,
                            authors = emptySet(),
                            declaredLicenses = emptySet(),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = null,
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = emptySet()
                            ),
                            description = "Another example package",
                            homepageUrl = "https://example.com",
                            binaryArtifact = RemoteArtifact(
                                "https://example.com/example2-1.0.jar",
                                "0123456789abcdef0123456789abcdef01234567",
                                "SHA-1"
                            ),
                            sourceArtifact = RemoteArtifact(
                                "https://example.com/example2-1.0-sources.jar",
                                "0123456789abcdef0123456789abcdef01234567",
                                "SHA-1"
                            ),
                            vcs = VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            vcsProcessed = VcsInfo(
                                RepositoryType("GIT"),
                                "https://example.com/git",
                                "revision",
                                "path"
                            ),
                            isMetadataOnly = false,
                            isModified = false
                        )
                    ),
                    issues = listOf(
                        analyzerIssue1
                    ),
                    dependencyGraphs = emptyMap()
                )

                dbExtension.fixtures.analyzerJobRepository.update(
                    analyzerJob.id,
                    finishedAt = Clock.System.now().asPresent(),
                    status = JobStatus.FINISHED_WITH_ISSUES.asPresent()
                )

                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRun.id)

                dbExtension.fixtures.advisorRunRepository.create(
                    advisorJobId = advisorJob.id,
                    startTime = now.toDatabasePrecision(),
                    endTime = now.toDatabasePrecision(),
                    environment = Environment(
                        ortVersion = "1.0",
                        javaVersion = "11.0.16",
                        os = "Linux",
                        processors = 8,
                        maxMemory = 8321499136,
                        variables = emptyMap()
                    ),
                    config = AdvisorConfiguration(
                        config = mapOf(
                            "VulnerableCode" to PluginConfig(
                                options = mapOf("serverUrl" to "https://public.vulnerablecode.io"),
                                secrets = mapOf("apiKey" to "key")
                            )
                        )
                    ),
                    providerIssues = emptySet(),
                    results = mapOf(
                        identifier to listOf(
                            AdvisorResult(
                                advisorName = "Advisor",
                                startTime = now.toDatabasePrecision(),
                                endTime = now.toDatabasePrecision(),
                                issues = listOf(
                                    advisorIssue1,
                                    advisorIssue2
                                ),
                                vulnerabilities = listOf(
                                    advisorVulnerability
                                ),
                                healthMetrics = emptyList(),
                                healthSummary = null
                            )
                        )
                    )
                )

                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob.id,
                    finishedAt = Clock.System.now().asPresent(),
                    status = JobStatus.FINISHED_WITH_ISSUES.asPresent()
                )

                val evaluatorJob = dbExtension.fixtures.createEvaluatorJob(
                    ortRunId = ortRun.id,
                    configuration = EvaluatorJobConfiguration()
                )

                dbExtension.fixtures.evaluatorRunRepository.create(
                    evaluatorJobId = evaluatorJob.id,
                    startTime = now.toDatabasePrecision(),
                    endTime = now.toDatabasePrecision(),
                    environment = Environment.EMPTY,
                    violations = listOf(
                        // 4th record after sort by "rule"
                        evaluatorRuleViolation1,
                        // 3rd record after sort by "rule"
                        evaluatorRuleViolation2,
                        // 1st record after sort by "rule"
                        evaluatorRuleViolation3,
                        // 2nd record after sort by "rule", without package identifier
                        evaluatorRuleViolation4
                    )
                )

                dbExtension.fixtures.evaluatorJobRepository.update(
                    evaluatorJob.id,
                    finishedAt = Clock.System.now().asPresent(),
                    status = JobStatus.FINISHED_WITH_ISSUES.asPresent()
                )

                // Add resolutions to mark some items as resolved
                val issueResolution = IssueResolution(
                    message = "Issue 1",
                    reason = IssueResolutionReason.CANT_FIX_ISSUE,
                    comment = "Cannot fix this issue",
                    source = ResolutionSource.REPOSITORY_FILE
                )
                val vulnerabilityResolution = VulnerabilityResolution(
                    externalId = "CVE-2021-1234",
                    reason = VulnerabilityResolutionReason.INEFFECTIVE_VULNERABILITY,
                    comment = "Ineffective in our context",
                    source = ResolutionSource.REPOSITORY_FILE
                )
                val ruleViolationResolution = RuleViolationResolution(
                    message = "z-Rule-1",
                    reason = RuleViolationResolutionReason.CANT_FIX_EXCEPTION,
                    comment = "Exception applies",
                    source = ResolutionSource.REPOSITORY_FILE
                )

                // Mark specific items as resolved
                dbExtension.fixtures.resolvedConfigurationRepository.addResolutions(
                    ortRun.id,
                    ResolvedItemsResult(
                        issues = mapOf(
                            advisorIssue1 to listOf(issueResolution)
                        ),
                        vulnerabilities = mapOf(
                            advisorVulnerability to listOf(vulnerabilityResolution)
                        ),
                        ruleViolations = mapOf(
                            evaluatorRuleViolation1 to listOf(ruleViolationResolution)
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/statistics")

                response shouldHaveStatus HttpStatusCode.OK

                val statistics = response.body<OrtRunStatistics>()

                with(statistics) {
                    // 3 total issues: 2 from advisor (1 ERROR, 1 WARNING) + 1 from analyzer (1 ERROR)
                    // 1 resolved: advisorIssue1 (ERROR)
                    // 2 unresolved: advisorIssue2 (WARNING) + analyzerIssue1 (ERROR)
                    issuesCount shouldBe 2
                    issuesCountBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 0,
                            ApiSeverity.WARNING to 1,
                            ApiSeverity.ERROR to 1
                        )
                    )
                    issuesCountTotal shouldBe 3
                    issuesCountTotalBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 0,
                            ApiSeverity.WARNING to 1,
                            ApiSeverity.ERROR to 2
                        )
                    )
                    packagesCount shouldBe 2
                    ecosystems should containExactlyInAnyOrder(
                        EcosystemStats("NPM", 1),
                        EcosystemStats("Maven", 1)
                    )
                    // 1 total vulnerability (MEDIUM), but resolved
                    vulnerabilitiesCount shouldBe 0
                    vulnerabilitiesCountByRating?.shouldContainExactly(
                        mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 0,
                            VulnerabilityRating.MEDIUM to 0,
                            VulnerabilityRating.HIGH to 0,
                            VulnerabilityRating.CRITICAL to 0
                        )
                    )
                    vulnerabilitiesCountTotal shouldBe 1
                    vulnerabilitiesCountTotalByRating?.shouldContainExactly(
                        mapOf(
                            VulnerabilityRating.NONE to 0,
                            VulnerabilityRating.LOW to 0,
                            VulnerabilityRating.MEDIUM to 1,
                            VulnerabilityRating.HIGH to 0,
                            VulnerabilityRating.CRITICAL to 0
                        )
                    )
                    // 4 total rule violations: 3 WARNING + 1 ERROR
                    // 1 resolved: evaluatorRuleViolation1 (WARNING)
                    // 3 unresolved: 2 WARNING + 1 ERROR
                    ruleViolationsCount shouldBe 3
                    ruleViolationsCountBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 0,
                            ApiSeverity.WARNING to 2,
                            ApiSeverity.ERROR to 1
                        )
                    )
                    ruleViolationsCountTotal shouldBe 4
                    ruleViolationsCountTotalBySeverity?.shouldContainExactly(
                        mapOf(
                            ApiSeverity.HINT to 0,
                            ApiSeverity.WARNING to 3,
                            ApiSeverity.ERROR to 1
                        )
                    )
                }
            }
        }

        "return vulnerability counts with the ratings stored by the advisor" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val lowSeverity = Vulnerability(
                    externalId = "CVE-2021-1111",
                    summary = null,
                    description = null,
                    references = listOf(
                        VulnerabilityReference("https://example.com", "CVSS:3.1", "LOW", null, null)
                    )
                )
                val scoreOnly = Vulnerability(
                    externalId = "CVE-2021-2222",
                    summary = null,
                    description = null,
                    references = listOf(
                        VulnerabilityReference("https://example.com", "CVSS:3.1", null, 9.8f, null)
                    )
                )

                val advisorJob = dbExtension.fixtures.createAdvisorJob(ortRun.id)
                dbExtension.fixtures.createAdvisorRun(
                    advisorJob.id,
                    mapOf(
                        Identifier("Maven", "com.example", "example", "1.0") to listOf(
                            AdvisorResult(
                                advisorName = "Advisor",
                                startTime = Clock.System.now().toDatabasePrecision(),
                                endTime = Clock.System.now().toDatabasePrecision(),
                                issues = emptyList(),
                                vulnerabilities = listOf(lowSeverity, scoreOnly),
                                healthMetrics = emptyList(),
                                healthSummary = null,
                                vulnerabilityRatings = mapOf(
                                    lowSeverity to ModelVulnerabilityRating.HIGH,
                                    scoreOnly to ModelVulnerabilityRating.CRITICAL
                                )
                            )
                        )
                    )
                )
                dbExtension.fixtures.advisorJobRepository.update(
                    advisorJob.id,
                    finishedAt = Clock.System.now().asPresent(),
                    status = JobStatus.FINISHED.asPresent()
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/statistics")

                response shouldHaveStatus HttpStatusCode.OK

                val expectedCounts = mapOf(
                    VulnerabilityRating.NONE to 0L,
                    VulnerabilityRating.LOW to 0L,
                    VulnerabilityRating.MEDIUM to 0L,
                    VulnerabilityRating.HIGH to 1L,
                    VulnerabilityRating.CRITICAL to 1L
                )

                with(response.body<OrtRunStatistics>()) {
                    vulnerabilitiesCountByRating shouldBe expectedCounts
                    vulnerabilitiesCountTotalByRating shouldBe expectedCounts
                }
            }
        }

        "return null for the count if the corresponding job is skipped or has not finished yet" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                dbExtension.fixtures.createAnalyzerJob(ortRun.id)
                dbExtension.fixtures.createAdvisorJob(ortRun.id)

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/statistics")

                response shouldHaveStatus HttpStatusCode.OK

                val statistics = response.body<OrtRunStatistics>()

                with(statistics) {
                    issuesCount should beNull()
                    issuesCountBySeverity should beNull()
                    issuesCountTotal should beNull()
                    issuesCountTotalBySeverity should beNull()
                    packagesCount should beNull()
                    ecosystems should beNull()
                    vulnerabilitiesCount should beNull()
                    vulnerabilitiesCountByRating should beNull()
                    vulnerabilitiesCountTotal should beNull()
                    vulnerabilitiesCountTotalByRating should beNull()
                    ruleViolationsCount should beNull()
                    ruleViolationsCountBySeverity should beNull()
                    ruleViolationsCountTotal should beNull()
                    ruleViolationsCountTotalBySeverity should beNull()
                }
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = dbExtension.fixtures.createOrtRun(
                repositoryId = repositoryId,
                revision = "revision",
                jobConfigurations = JobConfigurations()
            )

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/statistics")
            }
        }
    }

    "GET /runs/{runId}/packages/licenses" should {
        "return the processed and unmapped declared licenses found in packages" {
            integrationTestApplication {
                val licenseUrl = "https://www.nuget.org/packages/CommandLineParser/2.9.1/license"
                val ortRunId = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                ).id

                val analyzerJobId = dbExtension.fixtures.createAnalyzerJob(ortRunId).id

                dbExtension.fixtures.createAnalyzerRun(
                    analyzerJobId,
                    packages = setOf(
                        dbExtension.fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "LGPL-2.1-or-later",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = setOf("custom-license", licenseUrl)
                            )
                        ),
                        dbExtension.fixtures.generatePackage(
                            Identifier("Maven", "com.example", "example2", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "Apache-2.0 OR LGPL-2.1-or-later",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = setOf(licenseUrl)
                            )
                        ),
                        dbExtension.fixtures.generatePackage(
                            Identifier("NPM", "", "example", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense(
                                spdxExpression = "MIT",
                                mappedLicenses = emptyMap(),
                                unmappedLicenses = setOf("unknown-license")
                            )
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/$ortRunId/packages/licenses")

                response shouldHaveStatus HttpStatusCode.OK

                val licenses = response.body<Licenses>()

                licenses.processedDeclaredLicenses shouldBe listOf(
                    "Apache-2.0 OR LGPL-2.1-or-later",
                    "LGPL-2.1-or-later",
                    "MIT"
                )
                licenses.unmappedDeclaredLicenses shouldBe listOf("custom-license", licenseUrl, "unknown-license")
            }
        }

        "respond with Accepted while the licenses are being prepared if async responses are preferred" {
            // Do not wait for the build, so that the request is answered before the build has finished.
            integrationTestApplication(mapOf("projections.asyncRequestWaitMillis" to "0")) {
                val ortRun = createRunWithPackages(
                    setOf(
                        dbExtension.fixtures.generatePackage(
                            Identifier("Maven", "com.example", "lib", "1.0"),
                            processedDeclaredLicense = ProcessedDeclaredLicense("MIT", emptyMap(), emptySet())
                        )
                    )
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages/licenses") {
                    header(HttpHeaders.Prefer, "respond-async")
                }

                response shouldHaveStatus HttpStatusCode.Accepted
                response.headers[HttpHeaders.RetryAfter] shouldBe "1"
                response.headers[HttpHeaders.PreferenceApplied] shouldBe "respond-async"

                val readyResponse = superuserClient.get("/api/v1/runs/${ortRun.id}/packages/licenses")

                readyResponse shouldHaveStatus HttpStatusCode.OK
                readyResponse.body<Licenses>() shouldBe Licenses(listOf("MIT"), emptyList())
            }
        }

        "respond with no licenses as long as the analyzer has not stored its run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(repositoryId = repositoryId)
                dbExtension.fixtures.createAnalyzerJob(ortRunId = ortRun.id)

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/packages/licenses")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<Licenses>() shouldBe Licenses(emptyList(), emptyList())
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRunId = dbExtension.fixtures.createOrtRun(
                repositoryId = repositoryId,
                revision = "revision",
                jobConfigurations = JobConfigurations()
            ).id

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/$ortRunId/packages/licenses")
            }
        }
    }

    "GET /runs/{runId}/vulnerabilities/advisors" should {
        "return the advisors used in a run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                dbExtension.fixtures.createAdvisorJob(
                    ortRunId = ortRun.id,
                    configuration = AdvisorJobConfiguration(advisors = listOf("OSV", "VulnerableCode"))
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities/advisors")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<List<String>>() should containExactly("OSV", "VulnerableCode")
            }
        }

        "return an empty list when no advisor job exists for the run" {
            integrationTestApplication {
                val ortRun = dbExtension.fixtures.createOrtRun(
                    repositoryId = repositoryId,
                    revision = "revision",
                    jobConfigurations = JobConfigurations()
                )

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/vulnerabilities/advisors")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<List<String>>() should beEmpty()
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRunId = dbExtension.fixtures.createOrtRun(
                repositoryId = repositoryId,
                revision = "revision",
                jobConfigurations = JobConfigurations()
            ).id

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/$ortRunId/vulnerabilities/advisors")
            }
        }
    }

    "GET /runs/{runId}/health-metrics" should {
        "return the health metrics of the packages, sorted by the worst overall score by default" {
            integrationTestApplication {
                val ortRun = createRunWithHealthMetrics()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/health-metrics")

                response shouldHaveStatus HttpStatusCode.OK
                val healthMetrics = response.body<PagedResponse<PackageHealthMetrics>>()

                healthMetrics.pagination.sortProperties shouldBe
                    listOf(SortProperty("overallScore", SortDirection.ASCENDING))
                healthMetrics.data.map { it.identifier.name } should containExactly("beta", "alpha")

                with(healthMetrics.data[1]) {
                    purl shouldBe "pkg:Maven/com.example/alpha-curated@1.0"
                    criticalityCounts shouldBe mapOf(ApiCriticality.CRITICAL to 1, ApiCriticality.MEDIUM to 1)
                    advisorResults.map { it.advisor.name } should containExactly("Crossd", "Scorecard")
                    advisorResults[1].summary?.overallScore?.value shouldBe 8.0
                    advisorResults[1].metrics.map { it.name } should containExactly("Code-Review")
                }
            }
        }

        "filter by advisor and sort by the given field" {
            integrationTestApplication {
                val ortRun = createRunWithHealthMetrics()

                val response = superuserClient.get(
                    "/api/v1/runs/${ortRun.id}/health-metrics?advisors=crossd&sort=identifier"
                )

                response shouldHaveStatus HttpStatusCode.OK
                val healthMetrics = response.body<PagedResponse<PackageHealthMetrics>>()

                healthMetrics.data.map { it.identifier.name } should containExactly("alpha", "beta")
                healthMetrics.data.flatMap { it.advisorResults }.map { it.advisor.name } should
                    containExactly("Crossd", "Crossd")
            }
        }

        "reject an unsupported sort field" {
            integrationTestApplication {
                val ortRun = createRunWithHealthMetrics()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/health-metrics?sort=unknown")

                response shouldHaveStatus HttpStatusCode.BadRequest
            }
        }

        "respond with NotFound if the ORT run does not exist" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/999/health-metrics") shouldHaveStatus HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = createRunWithHealthMetrics()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/health-metrics")
            }
        }
    }

    "GET /runs/{runId}/health-metrics/advisors" should {
        "return the advisors that reported health data" {
            integrationTestApplication {
                val ortRun = createRunWithHealthMetrics()

                val response = superuserClient.get("/api/v1/runs/${ortRun.id}/health-metrics/advisors")

                response shouldHaveStatus HttpStatusCode.OK
                response.body<List<String>>() should containExactly("Crossd", "Scorecard")
            }
        }

        "respond with NotFound if the ORT run does not exist" {
            integrationTestApplication {
                superuserClient.get("/api/v1/runs/999/health-metrics/advisors") shouldHaveStatus
                    HttpStatusCode.NotFound
            }
        }

        "require RepositoryPermission.READ_ORT_RUNS" {
            val ortRun = createRunWithHealthMetrics()

            requestShouldRequireRole(RepositoryRole.READER, hierarchyId) {
                get("/api/v1/runs/${ortRun.id}/health-metrics/advisors")
            }
        }
    }
})

/** Generate the content of a log file for the given [source]. */
private fun logFileContent(source: LogSource): String =
    "Content of log file for '${source.name}'."

/** Check whether the given [archiveFile] contains the correct logs for the given [sources]. */
private fun checkLogArchive(archiveFile: File, sources: Set<LogSource>) {
    archiveFile shouldBe aFile()
    val currentDir = archiveFile.parentFile

    try {
        archiveFile.unpack(targetDirectory = currentDir, forceArchiveType = ArchiveType.ZIP)

        val files = currentDir.walk().maxDepth(1).filter { it.isFile }.mapTo(mutableListOf()) { it.name }
        val expectedFileNames = sources.map { it.logFileName() } + archiveFile.name
        files shouldContainExactlyInAnyOrder expectedFileNames

        sources.forAll { source ->
            val logFile = currentDir.resolve(source.logFileName())
            logFile.readText() shouldBe logFileContent(source)
        }
    } catch (e: IOException) {
        val content = archiveFile.readText()
        AssertionErrorBuilder.fail("Could not unpack log archive: ${e.message}.\nFile content is:\n$content")
    }
}

/** Return the name of the log file for this [LogSource]. */
private fun LogSource.logFileName() = "${name.lowercase()}.log"

private fun generateAdvisorEnvironment() = Environment(
    ortVersion = "1.0",
    javaVersion = "11.0.16",
    os = "Linux",
    processors = 8,
    maxMemory = 8321499136,
    variables = emptyMap()
)

private fun generateAdvisorConfiguration() = AdvisorConfiguration(
    config = mapOf(
        "VulnerableCode" to PluginConfig(
            options = mapOf("serverUrl" to "https://public.vulnerablecode.io"),
            secrets = mapOf("apiKey" to "key")
        )
    )
)

private fun generateAdvisorResultWithFixAvailability() = generateAdvisorResult().mapValues { (_, advisorResults) ->
    advisorResults.map { advisorResult ->
        advisorResult.copy(
            vulnerabilities = advisorResult.vulnerabilities.map { vulnerability ->
                if (vulnerability.externalId == "CVE-2018-14721") {
                    vulnerability.copy(firstFixedVersions = emptySet())
                } else {
                    vulnerability
                }
            }
        )
    }
}

private fun generateAdvisorResult() = mapOf(
        Identifier("Maven", "org.apache.logging.log4j", "log4j-core", "2.14.0") to listOf(
            AdvisorResult(
                advisorName = "advisor",
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                issues = emptyList(),
                vulnerabilities = listOf(
                    Vulnerability(
                        externalId = "CVE-2021-1234",
                        summary = "A vulnerability",
                        description = "A description",
                        references = listOf(
                            VulnerabilityReference(
                                url = "https://example.com",
                                scoringSystem = "CVSS",
                                severity = "LOW",
                                score = 1.2f,
                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                            ),
                            VulnerabilityReference(
                                url = "https://example.com",
                                scoringSystem = "CVSS",
                                severity = "MEDIUM",
                                score = 4.2f,
                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                            )
                        ),
                        firstFixedVersions = setOf("2.22.0", "3.7.0")
                    )
                ),
                healthMetrics = emptyList(),
                healthSummary = null
            )
        ),
        Identifier("Maven", "com.fasterxml.jackson.core", "jackson-databind", "2.9.6") to listOf(
            AdvisorResult(
                advisorName = "advisor",
                startTime = Clock.System.now().toDatabasePrecision(),
                endTime = Clock.System.now().toDatabasePrecision(),
                issues = emptyList(),
                vulnerabilities = listOf(
                    Vulnerability(
                        externalId = "CVE-2018-14721",
                        summary = "A vulnerability",
                        description = "A description",
                        references = listOf(
                            VulnerabilityReference(
                                url = "https://example.com",
                                scoringSystem = "CVSS",
                                severity = "MEDIUM",
                                score = 4.2f,
                                vector = "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H"
                            )
                        ),
                        firstFixedVersions = setOf("2.14.5", "3.4.0")
                    )
                ),
                healthMetrics = emptyList(),
                healthSummary = null
            )
        )
    )
