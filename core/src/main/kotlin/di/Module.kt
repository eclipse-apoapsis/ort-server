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

package org.eclipse.apoapsis.ortserver.core.di

import com.typesafe.config.ConfigFactory

import io.ktor.server.config.ApplicationConfig
import io.ktor.server.config.tryGetString

import kotlinx.serialization.json.Json

import org.eclipse.apoapsis.ortserver.clients.keycloak.DefaultKeycloakClient
import org.eclipse.apoapsis.ortserver.clients.keycloak.KeycloakClient
import org.eclipse.apoapsis.ortserver.clients.keycloak.KeycloakClientConfiguration
import org.eclipse.apoapsis.ortserver.components.adminconfig.AdminConfigService
import org.eclipse.apoapsis.ortserver.components.authorization.keycloak.migration.RolesToDbMigration
import org.eclipse.apoapsis.ortserver.components.authorization.service.AuthorizationService
import org.eclipse.apoapsis.ortserver.components.authorization.service.DbAuthorizationService
import org.eclipse.apoapsis.ortserver.components.authorization.service.KeycloakUserService
import org.eclipse.apoapsis.ortserver.components.authorization.service.UserRegistrationService
import org.eclipse.apoapsis.ortserver.components.authorization.service.UserService
import org.eclipse.apoapsis.ortserver.components.dependencygraph.backend.DependencyGraphService
import org.eclipse.apoapsis.ortserver.components.infrastructureservices.InfrastructureServiceService
import org.eclipse.apoapsis.ortserver.components.licensefindings.LicenseFindingService
import org.eclipse.apoapsis.ortserver.components.pluginmanager.DefaultPluginsEventStore
import org.eclipse.apoapsis.ortserver.components.pluginmanager.DefaultPluginsService
import org.eclipse.apoapsis.ortserver.components.pluginmanager.PluginEventStore
import org.eclipse.apoapsis.ortserver.components.pluginmanager.PluginService
import org.eclipse.apoapsis.ortserver.components.pluginmanager.PluginTemplateEventStore
import org.eclipse.apoapsis.ortserver.components.pluginmanager.PluginTemplateService
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionBuilder
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionConfig
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionRegistry
import org.eclipse.apoapsis.ortserver.components.projections.ProjectionService
import org.eclipse.apoapsis.ortserver.components.provenancefilestorage.OrtServerFileListStorage
import org.eclipse.apoapsis.ortserver.components.provenancefilestorage.fileListStorageQualifier
import org.eclipse.apoapsis.ortserver.components.provenancefilestorage.provenanceFileStorageModule
import org.eclipse.apoapsis.ortserver.components.reportstorage.reportStorageModule
import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionEventStore
import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionService
import org.eclipse.apoapsis.ortserver.components.resolutions.ruleviolations.RuleViolationResolutionEventStore
import org.eclipse.apoapsis.ortserver.components.resolutions.ruleviolations.RuleViolationResolutionService
import org.eclipse.apoapsis.ortserver.components.resolutions.vulnerabilities.VulnerabilityResolutionEventStore
import org.eclipse.apoapsis.ortserver.components.resolutions.vulnerabilities.VulnerabilityResolutionService
import org.eclipse.apoapsis.ortserver.components.search.backend.SearchService
import org.eclipse.apoapsis.ortserver.components.secrets.SecretService
import org.eclipse.apoapsis.ortserver.components.snippetfindings.SnippetFindingService
import org.eclipse.apoapsis.ortserver.config.ConfigManager
import org.eclipse.apoapsis.ortserver.core.plugins.customSerializersModule
import org.eclipse.apoapsis.ortserver.core.services.OrchestratorService
import org.eclipse.apoapsis.ortserver.dao.DataSourceConfig
import org.eclipse.apoapsis.ortserver.dao.connect
import org.eclipse.apoapsis.ortserver.dao.createDataSource
import org.eclipse.apoapsis.ortserver.dao.migrate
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
import org.eclipse.apoapsis.ortserver.dao.repositories.user.DaoUserRepository
import org.eclipse.apoapsis.ortserver.logaccess.LogFileService
import org.eclipse.apoapsis.ortserver.model.repositories.AdvisorJobRepository
import org.eclipse.apoapsis.ortserver.model.repositories.AdvisorRunRepository
import org.eclipse.apoapsis.ortserver.model.repositories.AnalyzerJobRepository
import org.eclipse.apoapsis.ortserver.model.repositories.AnalyzerRunRepository
import org.eclipse.apoapsis.ortserver.model.repositories.EvaluatorJobRepository
import org.eclipse.apoapsis.ortserver.model.repositories.EvaluatorRunRepository
import org.eclipse.apoapsis.ortserver.model.repositories.NotifierJobRepository
import org.eclipse.apoapsis.ortserver.model.repositories.NotifierRunRepository
import org.eclipse.apoapsis.ortserver.model.repositories.OrganizationRepository
import org.eclipse.apoapsis.ortserver.model.repositories.OrtRunRepository
import org.eclipse.apoapsis.ortserver.model.repositories.ProductRepository
import org.eclipse.apoapsis.ortserver.model.repositories.ReporterJobRepository
import org.eclipse.apoapsis.ortserver.model.repositories.ReporterRunRepository
import org.eclipse.apoapsis.ortserver.model.repositories.RepositoryConfigurationRepository
import org.eclipse.apoapsis.ortserver.model.repositories.RepositoryRepository
import org.eclipse.apoapsis.ortserver.model.repositories.ResolvedConfigurationRepository
import org.eclipse.apoapsis.ortserver.model.repositories.ScannerJobRepository
import org.eclipse.apoapsis.ortserver.model.repositories.ScannerRunRepository
import org.eclipse.apoapsis.ortserver.model.repositories.UserRepository
import org.eclipse.apoapsis.ortserver.secrets.SecretStorage
import org.eclipse.apoapsis.ortserver.services.OrganizationService
import org.eclipse.apoapsis.ortserver.services.ProductService
import org.eclipse.apoapsis.ortserver.services.RepositoryService
import org.eclipse.apoapsis.ortserver.services.ortrun.DetectedLicenseService
import org.eclipse.apoapsis.ortserver.services.ortrun.HealthMetricService
import org.eclipse.apoapsis.ortserver.services.ortrun.IssueService
import org.eclipse.apoapsis.ortserver.services.ortrun.OrtRunService
import org.eclipse.apoapsis.ortserver.services.ortrun.PackageService
import org.eclipse.apoapsis.ortserver.services.ortrun.ProjectService
import org.eclipse.apoapsis.ortserver.services.ortrun.RuleViolationService
import org.eclipse.apoapsis.ortserver.services.ortrun.RunDetectedLicensesProjectionBuilder
import org.eclipse.apoapsis.ortserver.services.ortrun.RunPackagesProjectionBuilder
import org.eclipse.apoapsis.ortserver.services.ortrun.RunProjectsProjectionBuilder
import org.eclipse.apoapsis.ortserver.services.ortrun.RunVulnerabilitiesProjectionBuilder
import org.eclipse.apoapsis.ortserver.services.ortrun.VulnerabilityService

import org.jetbrains.exposed.v1.jdbc.Database

import org.koin.core.module.dsl.singleOf
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

import org.ossreviewtoolkit.downloader.DefaultWorkingTreeCache
import org.ossreviewtoolkit.model.config.DownloaderConfiguration
import org.ossreviewtoolkit.scanner.provenance.DefaultProvenanceDownloader
import org.ossreviewtoolkit.scanner.utils.FileListResolver

/**
 * Creates the Koin module for the ORT server. The [config] is used to configure the application and the database. For
 * integration tests, the [database][db] from the testcontainer and an [authorizationService] can be provided directly.
 */
fun ortServerModule(config: ApplicationConfig, db: Database?, authorizationService: AuthorizationService?) = module {
    includes(provenanceFileStorageModule)
    includes(reportStorageModule)

    single { config }
    single { ConfigFactory.parseMap(config.toMap()) }
    singleOf(ConfigManager::create)

    single {
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
            serializersModule = customSerializersModule
        }
    }

    single<KeycloakClient> {
        DefaultKeycloakClient.create(KeycloakClientConfiguration.create(get()), get())
    }

    if (db != null) {
        single<Database> { db }
    } else {
        single<Database>(createdAtStart = true) {
            val configManager = get<ConfigManager>()
            val dataSourceConfig = DataSourceConfig.create(configManager)
            val dataSource = createDataSource(dataSourceConfig)
            dataSource.connect().also {
                // This is the only place where migrations for the database are done. While other services can connect
                // to the database, they must not handle migrations.
                dataSource.migrate()
            }
        }
    }

    single<AdvisorJobRepository> { DaoAdvisorJobRepository(get()) }
    single<AdvisorRunRepository> { DaoAdvisorRunRepository(get()) }
    single<AnalyzerJobRepository> { DaoAnalyzerJobRepository(get()) }
    single<AnalyzerRunRepository> { DaoAnalyzerRunRepository(get()) }
    single<EvaluatorJobRepository> { DaoEvaluatorJobRepository(get()) }
    single<EvaluatorRunRepository> { DaoEvaluatorRunRepository(get()) }
    single<NotifierJobRepository> { DaoNotifierJobRepository(get()) }
    single<NotifierRunRepository> { DaoNotifierRunRepository(get()) }
    single<OrganizationRepository> { DaoOrganizationRepository(get()) }
    single<OrtRunRepository> { DaoOrtRunRepository(get()) }
    single<ProductRepository> { DaoProductRepository(get()) }
    single<ReporterJobRepository> { DaoReporterJobRepository(get()) }
    single<ReporterRunRepository> { DaoReporterRunRepository(get()) }
    single<RepositoryConfigurationRepository> { DaoRepositoryConfigurationRepository(get()) }
    single<RepositoryRepository> { DaoRepositoryRepository(get()) }
    single<ResolvedConfigurationRepository> { DaoResolvedConfigurationRepository(get()) }
    single<ScannerJobRepository> { DaoScannerJobRepository(get()) }
    single<ScannerRunRepository> { DaoScannerRunRepository(get()) }
    single<UserRepository> { DaoUserRepository(get()) }

    singleOf(SecretStorage::createStorage)

    single {
        FileListResolver(
            OrtServerFileListStorage(get(fileListStorageQualifier)),
            DefaultProvenanceDownloader(DownloaderConfiguration(), DefaultWorkingTreeCache())
        )
    }

    singleOf(::AdminConfigService)
    singleOf(::DependencyGraphService)
    singleOf(::DetectedLicenseService)
    singleOf(::HealthMetricService)
    singleOf(::InfrastructureServiceService)
    singleOf(::IssueService)
    singleOf(::LicenseFindingService)
    single { LogFileService.create(get()) }
    singleOf(::OrchestratorService)
    singleOf(::OrganizationService)
    singleOf(::OrtRunService)
    singleOf(::PackageService)
    singleOf(::ProductService)
    singleOf(::ProjectService)
    singleOf(::RepositoryService)
    singleOf(::RuleViolationService)
    singleOf(::SearchService)
    singleOf(::SecretService)
    singleOf(::SnippetFindingService)
    singleOf(::IssueResolutionEventStore)
    singleOf(::IssueResolutionService)
    singleOf(::RuleViolationResolutionEventStore)
    singleOf(::RuleViolationResolutionService)
    singleOf(::VulnerabilityService)
    singleOf(::VulnerabilityResolutionEventStore)
    singleOf(::VulnerabilityResolutionService)

    if (authorizationService != null) {
        single<AuthorizationService> { authorizationService }
    } else {
        single<AuthorizationService> { DbAuthorizationService(get()) }
    }

    single<UserService> {
        KeycloakUserService(get(), get(), get())
    }

    single { UserRegistrationService(get()) }

    singleOf(::DefaultPluginsEventStore)
    singleOf(::DefaultPluginsService)
    singleOf(::PluginEventStore)
    singleOf(::PluginService)
    singleOf(::PluginTemplateEventStore)
    singleOf(::PluginTemplateService)

    singleOf(::ProjectionRegistry)
    single(named(RunDetectedLicensesProjectionBuilder.RESOLVED_TYPE)) {
        RunDetectedLicensesProjectionBuilder(configured = false)
    } bind ProjectionBuilder::class
    single(named(RunDetectedLicensesProjectionBuilder.CONFIGURED_TYPE)) {
        RunDetectedLicensesProjectionBuilder(configured = true)
    } bind ProjectionBuilder::class
    single { RunPackagesProjectionBuilder() } bind ProjectionBuilder::class
    single { RunProjectsProjectionBuilder() } bind ProjectionBuilder::class
    single { RunVulnerabilitiesProjectionBuilder() } bind ProjectionBuilder::class
    single { ProjectionService(get(), get(), getAll(), ProjectionConfig.create(get<ConfigManager>())) }

    single { RolesToDbMigration(get(), get(), getKeycloakGroupPrefix(config), get()) }
}

/**
 * Retrieve the prefix for Keycloak groups representing roles for hierarchy elements from the given [config]. This is
 * needed for the migration of roles managed by Keycloak to roles stored in the database. The prefix is obtained from
 * the configuration of the authorization component based on Keycloak. It is, however, possible to override it via a
 * special property for the migration. This is useful for instance, to test the migration on different ORT Server
 * deployments, e.g. a test environment.
 */
private fun getKeycloakGroupPrefix(config: ApplicationConfig): String =
    config.tryGetString("keycloak.migrationGroupPrefix")
        ?: config.tryGetString("keycloak.groupPrefix").orEmpty()
