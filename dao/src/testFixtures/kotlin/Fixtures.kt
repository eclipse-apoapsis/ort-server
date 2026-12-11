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

package org.eclipse.apoapsis.ortserver.dao.test

import kotlin.time.Clock

import kotlinx.coroutines.runBlocking

import org.eclipse.apoapsis.ortserver.dao.repositories.advisorjob.DaoAdvisorJobRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun.DaoAdvisorRunRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerjob.DaoAnalyzerJobRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.DaoAnalyzerRunRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.evaluatorjob.DaoEvaluatorJobRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.evaluatorrun.DaoEvaluatorRunRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.notifierjob.DaoNotifierJobRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.notifierrun.DaoNotifierRunRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.organization.DaoOrganizationRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.DaoOrtRunRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.product.DaoProductRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.reporterjob.DaoReporterJobRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.reporterrun.DaoReporterRunRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.repository.DaoRepositoryRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.DaoRepositoryConfigurationRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.resolvedconfiguration.DaoResolvedConfigurationRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerjob.DaoScannerJobRepository
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.DaoScannerRunRepository
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.AdvisorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.AnalyzerJobConfiguration
import org.eclipse.apoapsis.ortserver.model.EvaluatorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.JobConfigurations
import org.eclipse.apoapsis.ortserver.model.Jobs
import org.eclipse.apoapsis.ortserver.model.NotifierJobConfiguration
import org.eclipse.apoapsis.ortserver.model.OrtRun
import org.eclipse.apoapsis.ortserver.model.PluginConfig
import org.eclipse.apoapsis.ortserver.model.ReporterJobConfiguration
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.ScannerJobConfiguration
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraph
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.LicenseSource
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.Project
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.RuleViolation
import org.eclipse.apoapsis.ortserver.model.runs.ShortestDependencyPath
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorResult

import org.jetbrains.exposed.v1.core.InternalApi
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.withTransactionContext

/**
 * A helper class to manage test fixtures. It provides default instances as well as helper functions to create custom
 * instances.
 */
class Fixtures(private val db: Database) {
    val advisorJobRepository = DaoAdvisorJobRepository(db)
    val advisorRunRepository = DaoAdvisorRunRepository(db)
    val analyzerJobRepository = DaoAnalyzerJobRepository(db)
    val analyzerRunRepository = DaoAnalyzerRunRepository(db)
    val evaluatorJobRepository = DaoEvaluatorJobRepository(db)
    val evaluatorRunRepository = DaoEvaluatorRunRepository(db)
    val organizationRepository = DaoOrganizationRepository(db)
    val ortRunRepository = DaoOrtRunRepository(db)
    val productRepository = DaoProductRepository(db)
    val repositoryConfigurationRepository = DaoRepositoryConfigurationRepository(db)
    val reporterJobRepository = DaoReporterJobRepository(db)
    val reporterRunRepository = DaoReporterRunRepository(db)
    val notifierJobRepository = DaoNotifierJobRepository(db)
    val notifierRunRepository = DaoNotifierRunRepository(db)
    val repositoryRepository = DaoRepositoryRepository(db)
    val resolvedConfigurationRepository = DaoResolvedConfigurationRepository(db)
    val scannerJobRepository = DaoScannerJobRepository(db)
    val scannerRunRepository = DaoScannerRunRepository(db)

    val organization by blockingLazy { createOrganization() }
    val product by blockingLazy { createProduct() }
    val repository by blockingLazy { createRepository() }
    val ortRun by blockingLazy { createOrtRun() }
    val analyzerJob by blockingLazy { createAnalyzerJob() }
    val advisorJob by blockingLazy { createAdvisorJob() }
    val scannerJob by blockingLazy { createScannerJob() }
    val evaluatorJob by blockingLazy { createEvaluatorJob() }
    val reporterJob by blockingLazy { createReporterJob() }
    val notifierJob by blockingLazy { createNotifierJob() }
    val identifier by blockingLazy { createIdentifier() }
    val ruleViolation by lazy { getViolation() }

    val jobConfigurations = JobConfigurations(
        analyzer = AnalyzerJobConfiguration(
            allowDynamicVersions = true
        ),
        advisor = AdvisorJobConfiguration(
            advisors = listOf("OSV")
        ),
        scanner = ScannerJobConfiguration(),
        evaluator = EvaluatorJobConfiguration(),
        reporter = ReporterJobConfiguration(
            formats = listOf("WebApp")
        ),
        notifier = NotifierJobConfiguration(
            recipientAddresses = listOf("test@example.com")
        )
    )

    suspend fun createOrganization(name: String = "name", description: String = "description") =
        organizationRepository.create(name, description)

    suspend fun createProduct(
        name: String = "name",
        description: String = "description",
        organizationId: Long = organization.id
    ) = productRepository.create(name, description, organizationId)

    suspend fun createRepository(
        type: RepositoryType = RepositoryType.GIT,
        url: String = "https://example.com/repo.git",
        productId: Long = product.id,
        name: String? = null,
        description: String? = "description"
    ) = repositoryRepository.create(type, url, productId, name = name, description = description)

    suspend fun createOrtRun(
        repositoryId: Long = repository.id,
        revision: String = "revision",
        jobConfigurations: JobConfigurations = this.jobConfigurations,
        jobConfigContext: String? = null,
        labels: Map<String, String> = mapOf("label key" to "label value"),
        resolvedJobConfigContext: String? = null
    ) = ortRunRepository.create(
        repositoryId,
        revision,
        null,
        jobConfigurations,
        jobConfigContext,
        labels,
        traceId = "trace-this-run0",
        environmentConfigPath = "path/to/env.yml",
        resolvedJobConfigContext = resolvedJobConfigContext
    )

    suspend fun createAnalyzerJob(
        ortRunId: Long = ortRun.id,
        configuration: AnalyzerJobConfiguration = jobConfigurations.analyzer
    ) = analyzerJobRepository.create(ortRunId, configuration)

    suspend fun createAdvisorJob(
        ortRunId: Long = ortRun.id,
        configuration: AdvisorJobConfiguration = checkNotNull(jobConfigurations.advisor)
    ) = advisorJobRepository.create(ortRunId, configuration)

    suspend fun createScannerJob(
        ortRunId: Long = ortRun.id,
        configuration: ScannerJobConfiguration = checkNotNull(jobConfigurations.scanner)
    ) = scannerJobRepository.create(ortRunId, configuration)

    suspend fun createEvaluatorJob(
        ortRunId: Long = ortRun.id,
        configuration: EvaluatorJobConfiguration = checkNotNull(jobConfigurations.evaluator)
    ) = evaluatorJobRepository.create(ortRunId, configuration)

    suspend fun createReporterJob(
        ortRunId: Long = ortRun.id,
        configuration: ReporterJobConfiguration = checkNotNull(jobConfigurations.reporter)
    ) = reporterJobRepository.create(ortRunId, configuration)

    suspend fun createNotifierJob(
        ortRunId: Long = ortRun.id,
        configuration: NotifierJobConfiguration = checkNotNull(jobConfigurations.notifier)
    ) = notifierJobRepository.create(ortRunId, configuration)

    suspend fun createJobs(ortRunId: Long): Jobs {
        val analyzerJob = createAnalyzerJob(ortRunId)
        val advisorJob = createAdvisorJob(ortRunId)
        val scannerJob = createScannerJob(ortRunId)
        val evaluatorJob = createEvaluatorJob(ortRunId)
        val reporterJob = createReporterJob(ortRunId)
        val notifierJob = createNotifierJob(ortRunId)
        return Jobs(analyzerJob, advisorJob, scannerJob, evaluatorJob, reporterJob, notifierJob)
    }

    suspend fun createAnalyzerRunWithPackages(
        packages: Set<Package>,
        repositoryId: Long,
        projects: Set<Project> = emptySet(),
        shortestPaths: Map<Identifier, List<ShortestDependencyPath>> = emptyMap(),
        curatedPackages: Set<Package> = emptySet()
    ): OrtRun {
        val ortRun = createOrtRun(
            repositoryId = repositoryId,
            revision = "revision",
            jobConfigurations = JobConfigurations()
        )

        val analyzerJob = createAnalyzerJob(
            ortRunId = ortRun.id,
            configuration = AnalyzerJobConfiguration()
        )

        createAnalyzerRun(
            analyzerJobId = analyzerJob.id,
            projects = projects,
            packages = packages,
            shortestDependencyPaths = shortestPaths,
            curatedPackages = curatedPackages
        )

        return ortRun
    }

    suspend fun createIdentifier(
        identifier: Identifier = Identifier(
            "identifier_type",
            "identifier_namespace",
            "identifier_package",
            "identifier_version"
        )
    ): Identifier = db.transaction {
        IdentifierDao.getOrPut(identifier).mapToModel()
    }

    fun getViolation() = RuleViolation(
        rule = "rule",
        id = identifier,
        license = "license",
        licenseSources = setOf(LicenseSource.DETECTED, LicenseSource.DECLARED),
        message = "message",
        severity = Severity.ERROR,
        howToFix = "how to fix"
    )

    fun getProject(identifier: Identifier = Identifier("Gradle", "", "project", "1.0")) =
        Project(
            identifier = identifier,
            definitionFilePath = "build.gradle.kts",
            authors = emptySet(),
            declaredLicenses = emptySet(),
            processedDeclaredLicense = ProcessedDeclaredLicense(
                null,
                emptyMap(),
                emptySet()
            ),
            vcs = VcsInfo(RepositoryType.GIT, "https://example.com/git", "revision", ""),
            vcsProcessed = VcsInfo(RepositoryType.GIT, "https://example.com/git", "revision", ""),
            description = "",
            homepageUrl = "https://example.com",
            scopeNames = setOf("compileClasspath", "runtimeClasspath")
        )

    suspend fun createAnalyzerRun(
        analyzerJobId: Long = analyzerJob.id,
        projects: Set<Project> = emptySet(),
        packages: Set<Package> = emptySet(),
        issues: List<Issue> = emptyList(),
        dependencyGraphs: Map<String, DependencyGraph> = emptyMap(),
        shortestDependencyPaths: Map<Identifier, List<ShortestDependencyPath>> = emptyMap(),
        excludedPackageIds: Set<Identifier> = emptySet(),
        excludedProjectIds: Set<Identifier> = emptySet(),
        curatedPackages: Set<Package> = emptySet()
    ) = analyzerRunRepository.create(
        analyzerJobId = analyzerJobId,
        startTime = Clock.System.now(),
        endTime = Clock.System.now(),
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
        projects = projects,
        packages = packages,
        issues = issues,
        dependencyGraphs = dependencyGraphs,
        shortestDependencyPaths = shortestDependencyPaths,
        excludedPackageIds = excludedPackageIds,
        excludedProjectIds = excludedProjectIds,
        curatedPackages = curatedPackages
    )

    suspend fun createAdvisorRun(
        advisorJobId: Long = advisorJob.id,
        results: Map<Identifier, List<AdvisorResult>>
    ) = advisorRunRepository.create(
        advisorJobId = advisorJobId,
        startTime = Clock.System.now(),
        endTime = Clock.System.now(),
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
        results = results
    )

    fun generatePackage(
        identifier: Identifier,
        authors: Set<String> = emptySet(),
        declaredLicenses: Set<String> = emptySet(),
        processedDeclaredLicense: ProcessedDeclaredLicense = ProcessedDeclaredLicense(
            spdxExpression = null,
            mappedLicenses = emptyMap(),
            unmappedLicenses = emptySet()
        ),
        description: String = "Example package",
        homepageUrl: String = "https://example.com",
        binaryArtifact: RemoteArtifact = RemoteArtifact(
            "https://example.com/example-1.0.jar",
            "0123456789abcdef0123456789abcdef01234567",
            "SHA-1"
        ),
        sourceArtifact: RemoteArtifact = RemoteArtifact(
            "https://example.com/example-1.0-sources.jar",
            "0123456789abcdef0123456789abcdef01234567",
            "SHA-1"
        ),
        vcs: VcsInfo = VcsInfo(
            RepositoryType("GIT"),
            "https://example.com/git",
            "revision",
            "path"
        ),
        vcsProcessed: VcsInfo = VcsInfo(
            RepositoryType("GIT"),
            "https://example.com/git",
            "revision",
            "path"
        )
    ) = Package(
        identifier = identifier,
        purl = "pkg:${identifier.type}/${identifier.namespace}/${identifier.name}@${identifier.version}",
        cpe = null,
        authors = authors,
        declaredLicenses = declaredLicenses,
        processedDeclaredLicense = processedDeclaredLicense,
        description = description,
        homepageUrl = homepageUrl,
        binaryArtifact = binaryArtifact,
        sourceArtifact = sourceArtifact,
        vcs = vcs,
        vcsProcessed = vcsProcessed,
        isMetadataOnly = false,
        isModified = false
    )
}

/**
 * Create a [Lazy] delegate whose value is computed by the suspending [initializer] while preserving the transaction
 * context of the current thread. This allows to access the lazily initialized properties of `Fixtures` from within a
 * transaction in test code.
 */
@OptIn(InternalApi::class)
private fun <T> blockingLazy(initializer: suspend () -> T): Lazy<T> = lazy {
    val outerTransaction = TransactionManager.currentOrNull()

    runBlocking {
        if (outerTransaction != null) {
            withTransactionContext(outerTransaction) { initializer() }
        } else {
            initializer()
        }
    }
}
