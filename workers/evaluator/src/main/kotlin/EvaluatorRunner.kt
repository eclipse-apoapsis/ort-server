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

package org.eclipse.apoapsis.ortserver.workers.evaluator

import org.eclipse.apoapsis.ortserver.components.adminconfig.AdminConfigService
import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionService
import org.eclipse.apoapsis.ortserver.components.resolutions.ruleviolations.RuleViolationResolutionService
import org.eclipse.apoapsis.ortserver.config.Path
import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.model.EvaluatorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.RepositoryId
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedItemsResult
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.ResolvedFindingLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt
import org.eclipse.apoapsis.ortserver.services.ortrun.resolveFindingConfigurations
import org.eclipse.apoapsis.ortserver.services.ortrun.resolveFindingLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.resolveLicenses
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContext
import org.eclipse.apoapsis.ortserver.workers.common.createLicenseInfoResolver
import org.eclipse.apoapsis.ortserver.workers.common.readConfigFileValueWithDefault
import org.eclipse.apoapsis.ortserver.workers.common.resolutions.OrtServerResolutionProvider
import org.eclipse.apoapsis.ortserver.workers.common.resolvedConfigurationContext

import org.ossreviewtoolkit.evaluator.Evaluator
import org.ossreviewtoolkit.model.EvaluatorRun
import org.ossreviewtoolkit.model.Identifier
import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.config.CopyrightGarbage
import org.ossreviewtoolkit.model.config.PackageConfiguration
import org.ossreviewtoolkit.model.licenses.DefaultLicenseInfoProvider
import org.ossreviewtoolkit.model.licenses.LicenseClassifications
import org.ossreviewtoolkit.model.utils.FileArchiver
import org.ossreviewtoolkit.plugins.packageconfigurationproviders.api.CompositePackageConfigurationProvider
import org.ossreviewtoolkit.plugins.packageconfigurationproviders.api.PackageConfigurationProviderFactory
import org.ossreviewtoolkit.plugins.packageconfigurationproviders.api.SimplePackageConfigurationProvider
import org.ossreviewtoolkit.utils.config.setPackageConfigurations
import org.ossreviewtoolkit.utils.ort.ORT_COPYRIGHT_GARBAGE_FILENAME
import org.ossreviewtoolkit.utils.ort.ORT_LICENSE_CLASSIFICATIONS_FILENAME

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger(EvaluatorRunner::class.java)

class EvaluatorRunner(
    /** The file archiver is used to resolve license files which is optional input for the rules. */
    private val fileArchiver: FileArchiver,

    /** The service for obtaining the admin configuration. */
    private val adminConfigService: AdminConfigService,

    /** The service for obtaining rule violation resolutions managed by the server. */
    private val ruleViolationResolutionService: RuleViolationResolutionService,

    /** The service for obtaining issue resolutions managed by the server. */
    private val issueResolutionService: IssueResolutionService
) {
    /**
     * Invoke the [Evaluator] for the current ORT run.
     * The rule set script and the license classifications file are downloaded from the configuration using the
     * respective paths specified in [config]. In case the path to the license classifications file is not provided,
     * an empty [LicenseClassifications] is passed to the Evaluator.
     *
     * If the [resolvedFiles] of the ORT run with their findings are provided, it is also resolved how ORT applies the
     * configuration of the run to these findings.
     */
    suspend fun run(
        ortResult: OrtResult,
        config: EvaluatorJobConfiguration,
        workerContext: WorkerContext,
        resolvedFiles: List<ResolvedFileFindings>? = null
    ): EvaluatorRunnerResult {
        val ruleSetName = workerContext.ortRun.resolvedJobConfigs?.ruleSet
        if (ruleSetName == null) {
            logger.info("Using default rule set for evaluation.")
        } else {
            logger.info("Using rule set '{}' for evaluation.", ruleSetName)
        }

        logger.info("")
        val ruleSet = adminConfigService.loadAdminConfig(workerContext.resolvedConfigurationContext)
            .getRuleSet(ruleSetName)

        val script = workerContext.configManager.getFileAsString(
            workerContext.resolvedConfigurationContext,
            Path(ruleSet.evaluatorRules)
        )

        val copyrightGarbage = workerContext.configManager.readConfigFileValueWithDefault(
            path = ruleSet.copyrightGarbageFile,
            defaultPath = ORT_COPYRIGHT_GARBAGE_FILENAME,
            fallbackValue = CopyrightGarbage(),
            workerContext.resolvedConfigurationContext
        )

        val licenseClassifications = workerContext.configManager.readConfigFileValueWithDefault(
            path = ruleSet.licenseClassificationsFile,
            defaultPath = ORT_LICENSE_CLASSIFICATIONS_FILENAME,
            fallbackValue = LicenseClassifications(),
            workerContext.resolvedConfigurationContext
        )

        val packageConfigurationProvider = buildList {
            val repositoryPackageConfigurations = ortResult.repository.config.packageConfigurations
            add(SimplePackageConfigurationProvider(configurations = repositoryPackageConfigurations))

            val packageConfigurationProviderConfigs = workerContext
                .resolveProviderPluginConfigSecrets(config.packageConfigurationProviders.orEmpty())
                .map { it.mapToOrt() }

            addAll(PackageConfigurationProviderFactory.create(packageConfigurationProviderConfigs).map { it.second })
        }.let { CompositePackageConfigurationProvider(it) }

        val resolvedOrtResult = ortResult.setPackageConfigurations(packageConfigurationProvider)

        val resolutionProvider = OrtServerResolutionProvider.create(
            workerContext,
            adminConfigService,
            repositoryConfigurationResolutions = ortResult.repository.config.resolutions,
            repositoryId = RepositoryId(workerContext.ortRun.repositoryId),
            issueResolutionService = issueResolutionService,
            ruleViolationResolutionService = ruleViolationResolutionService
        )

        val licenseInfoResolver = createLicenseInfoResolver(resolvedOrtResult, copyrightGarbage, fileArchiver)

        val evaluator = Evaluator(
            ortResult = resolvedOrtResult,
            licenseClassifications = licenseClassifications,
            licenseInfoResolver = licenseInfoResolver,
            resolutionProvider = resolvedOrtResult
        )

        val evaluatorRun = evaluator.runScript(script)
        val resolvedLicenses = resolvedOrtResult.resolveLicenses(licenseInfoResolver, issueSource = "Evaluator")

        // Resolving the configurations applied to the findings must not fail the evaluator job, as they are only used
        // to display the findings.
        val findingConfigurations = resolvedFiles?.let { files ->
            runCatching {
                resolveFindingConfigurations(
                    licenseInfoProvider = DefaultLicenseInfoProvider(resolvedOrtResult),
                    copyrightGarbage = copyrightGarbage,
                    files = files,
                    resolvedLicenses = resolvedLicenses.packageLicenses + resolvedLicenses.projectLicenses,
                    licenseFilePatterns = licenseInfoResolver.licenseFilePatterns
                )
            }.onFailure {
                logger.error("Could not resolve the configurations applied to the findings.", it)
            }.getOrNull()
        }

        // Like the configurations applied to the findings, the licenses of the findings and their classifications are
        // only used to display the findings, so resolving them must not fail the evaluator job.
        val findingLicenses = findingConfigurations?.let { configurations ->
            runCatching {
                resolveFindingLicenses(licenseClassifications, resolvedFiles, configurations)
            }.onFailure {
                logger.error("Could not resolve the licenses of the findings and their classifications.", it)
            }.getOrNull()
        }

        val resolvedItems = resolutionProvider.matchResolutions(
            issuesByIdentifier = resolvedLicenses.issues.groupBy(
                { it.identifier?.mapToOrt() ?: Identifier.EMPTY },
                { it.mapToOrt() }
            ),
            ruleViolations = evaluatorRun.violations,
            vulnerabilities = emptyList()
        )

        return EvaluatorRunnerResult(
            evaluatorRun,
            resolvedOrtResult.resolvedConfiguration.packageConfigurations.orEmpty(),
            resolvedItems,
            resolvedLicenses.packageLicenses,
            resolvedLicenses.projectLicenses,
            resolvedLicenses.issues,
            findingConfigurations,
            findingLicenses
        )
    }
}

data class EvaluatorRunnerResult(
    /** The evaluator run with the rule violations found by the rules. */
    val evaluatorRun: EvaluatorRun,

    /**
     * The package configurations from the repository configuration and the configured providers that apply to the
     * packages of the ORT run, and which were used for the evaluation.
     */
    val packageConfigurations: List<PackageConfiguration>,

    /** The resolutions that match the rule violations and the [issues]. */
    val resolvedItems: ResolvedItemsResult,

    /** The license information of the packages as resolved by ORT with the package configurations applied. */
    val resolvedPackageLicenses: List<ResolvedLicenses>,

    /**
     * The license information of the projects as resolved by ORT with the license finding curations and path excludes
     * of the repository configuration applied.
     */
    val resolvedProjectLicenses: List<ResolvedLicenses>,

    /**
     * The issues that occurred during the evaluation, in addition to the rule violations found by the rules. Rules
     * cannot create issues, so these are created by the evaluator worker itself.
     */
    val issues: List<Issue> = emptyList(),

    /**
     * How ORT applies the configuration of the ORT run to the findings of its resolved files, or null if the findings
     * of the run are not resolved, or if this could not be resolved.
     */
    val findingConfigurations: List<ResolvedFindingConfigurations>? = null,

    /**
     * The licenses of the findings of the resolved files with their license classifications, or null if the
     * [findingConfigurations] are null, or if they could not be resolved.
     */
    val findingLicenses: ResolvedFindingLicenses? = null
)
