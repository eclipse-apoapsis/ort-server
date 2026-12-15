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

package org.eclipse.apoapsis.ortserver.workers.reporter

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import org.eclipse.apoapsis.ortserver.components.adminconfig.AdminConfigService
import org.eclipse.apoapsis.ortserver.components.adminconfig.ReporterAsset
import org.eclipse.apoapsis.ortserver.components.adminconfig.ReporterConfig
import org.eclipse.apoapsis.ortserver.components.reportstorage.ReportStorageService
import org.eclipse.apoapsis.ortserver.config.Path
import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.model.EvaluatorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.PluginConfig
import org.eclipse.apoapsis.ortserver.model.ReporterJobConfiguration
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedItemsResult
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.ResolvedFindingLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt
import org.eclipse.apoapsis.ortserver.services.ortrun.resolveFindingConfigurations
import org.eclipse.apoapsis.ortserver.services.ortrun.resolveFindingLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.resolveLicenses
import org.eclipse.apoapsis.ortserver.shared.coroutines.Virtual
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContext
import org.eclipse.apoapsis.ortserver.workers.common.createLicenseInfoResolver
import org.eclipse.apoapsis.ortserver.workers.common.mapOptions
import org.eclipse.apoapsis.ortserver.workers.common.readConfigFileValueWithDefault
import org.eclipse.apoapsis.ortserver.workers.common.readConfigFileWithDefault
import org.eclipse.apoapsis.ortserver.workers.common.resolvedConfigurationContext

import org.ossreviewtoolkit.model.Issue as OrtIssue
import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.config.CopyrightGarbage
import org.ossreviewtoolkit.model.config.PackageConfiguration
import org.ossreviewtoolkit.model.config.Resolutions
import org.ossreviewtoolkit.model.licenses.DefaultLicenseInfoProvider
import org.ossreviewtoolkit.model.licenses.LicenseClassifications
import org.ossreviewtoolkit.model.licenses.LicenseInfoResolver
import org.ossreviewtoolkit.model.utils.DefaultResolutionProvider
import org.ossreviewtoolkit.model.utils.FileArchiver
import org.ossreviewtoolkit.plugins.api.orEmpty
import org.ossreviewtoolkit.plugins.licensefactproviders.api.CompositeLicenseFactProvider
import org.ossreviewtoolkit.plugins.licensefactproviders.scancode.ScanCodeLicenseFactProviderFactory
import org.ossreviewtoolkit.plugins.licensefactproviders.spdx.SpdxLicenseFactProviderFactory
import org.ossreviewtoolkit.plugins.packageconfigurationproviders.api.CompositePackageConfigurationProvider
import org.ossreviewtoolkit.plugins.packageconfigurationproviders.api.PackageConfigurationProviderFactory
import org.ossreviewtoolkit.plugins.packageconfigurationproviders.api.SimplePackageConfigurationProvider
import org.ossreviewtoolkit.reporter.HowToFixTextProvider
import org.ossreviewtoolkit.reporter.ReporterFactory
import org.ossreviewtoolkit.reporter.ReporterInput
import org.ossreviewtoolkit.utils.common.safeMkdirs
import org.ossreviewtoolkit.utils.config.setPackageConfigurations
import org.ossreviewtoolkit.utils.config.setResolutions
import org.ossreviewtoolkit.utils.ort.ORT_COPYRIGHT_GARBAGE_FILENAME
import org.ossreviewtoolkit.utils.ort.ORT_HOW_TO_FIX_TEXT_PROVIDER_FILENAME
import org.ossreviewtoolkit.utils.ort.ORT_LICENSE_CLASSIFICATIONS_FILENAME
import org.ossreviewtoolkit.utils.ort.ORT_RESOLUTIONS_FILENAME
import org.ossreviewtoolkit.utils.ort.showStackTrace

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger(ReporterRunner::class.java)

class ReporterRunner(
    /** The object to store the generated report files. */
    private val reportStorageService: ReportStorageService,

    /** The file archiver used for resolving license files. */
    private val fileArchiver: FileArchiver,

    /**
     * The service to access the admin configuration. Some parts of the report configuration are obtained from there.
     */
    private val adminConfigService: AdminConfigService
) {
    suspend fun run(
        ortResult: OrtResult,
        config: ReporterJobConfiguration,
        evaluatorConfig: EvaluatorJobConfiguration?,
        context: WorkerContext,
        resolvedFiles: List<ResolvedFileFindings>? = null
    ): ReporterRunnerResult {
        val adminConfig = adminConfigService.loadAdminConfig(context.resolvedConfigurationContext)
        val ruleSet = adminConfig.getRuleSet(context.ortRun.resolvedJobConfigs?.ruleSet)
        val copyrightGarbage = context.configManager.readConfigFileValueWithDefault(
            path = ruleSet.copyrightGarbageFile,
            defaultPath = ORT_COPYRIGHT_GARBAGE_FILENAME,
            fallbackValue = CopyrightGarbage(),
            context = context.resolvedConfigurationContext
        )

        val licenseClassifications = context.configManager.readConfigFileValueWithDefault(
            path = ruleSet.licenseClassificationsFile,
            defaultPath = ORT_LICENSE_CLASSIFICATIONS_FILENAME,
            fallbackValue = LicenseClassifications(),
            context = context.resolvedConfigurationContext
        )

        var resolvedOrtResult = ortResult

        if (evaluatorConfig == null) {
            // Resolve package configurations if not already done by the evaluator.
            val packageConfigurationProvider = buildList {
                val repositoryPackageConfigurations = resolvedOrtResult.repository.config.packageConfigurations
                add(SimplePackageConfigurationProvider(configurations = repositoryPackageConfigurations))

                val packageConfigurationProviderConfigs = context
                    .resolveProviderPluginConfigSecrets(config.packageConfigurationProviders.orEmpty())
                    .map { it.mapToOrt() }

                addAll(
                    PackageConfigurationProviderFactory.create(packageConfigurationProviderConfigs)
                        .map { it.second }
                )
            }.let { CompositePackageConfigurationProvider(it) }

            resolvedOrtResult = resolvedOrtResult.setPackageConfigurations(packageConfigurationProvider)

            // Resolve resolutions if not already done by the evaluator.
            val resolutionsFromOrtResult = resolvedOrtResult.repository.config.resolutions

            val resolutionsFromFile = context.configManager.readConfigFileValueWithDefault(
                path = ruleSet.resolutionsFile,
                defaultPath = ORT_RESOLUTIONS_FILENAME,
                fallbackValue = Resolutions(),
                context = context.resolvedConfigurationContext
            )

            val resolutionProvider = DefaultResolutionProvider(resolutionsFromOrtResult.merge(resolutionsFromFile))

            resolvedOrtResult = resolvedOrtResult.setResolutions(resolutionProvider)
        }

        val howToFixTextProviderScript = context.configManager.readConfigFileWithDefault(
            path = adminConfig.reporterConfig.howToFixTextProviderFile,
            defaultPath = ORT_HOW_TO_FIX_TEXT_PROVIDER_FILENAME,
            fallbackValue = "",
            context = context.resolvedConfigurationContext
        )

        val howToFixTextProvider = if (howToFixTextProviderScript.isNotEmpty()) {
            HowToFixTextProvider.fromKotlinScript(howToFixTextProviderScript, resolvedOrtResult)
        } else {
            HowToFixTextProvider.NONE
        }

        val howToFixTexts = calculateHowToFixTexts(resolvedOrtResult, howToFixTextProvider)
        val cachingHowToFixTextProvider = HowToFixTextProvider { issue ->
            if (issue in howToFixTexts.texts) {
                howToFixTexts.texts[issue]
            } else {
                howToFixTextProvider.getHowToFixText(issue)
            }
        }

        val licenseInfoResolver = createLicenseInfoResolver(resolvedOrtResult, copyrightGarbage, fileArchiver)

        val (reportNames, reportIssues) = generateReports(
            context,
            config,
            adminConfig.reporterConfig,
            resolvedOrtResult,
            licenseInfoResolver,
            copyrightGarbage,
            licenseClassifications,
            cachingHowToFixTextProvider
        )

        // Only resolve the licenses if not already resolved by the evaluator. They are resolved after generating the
        // reports, so that the license information already resolved for the reports is reused.
        val resolvedLicenses = resolvedOrtResult.takeIf { evaluatorConfig == null }
            ?.resolveLicenses(licenseInfoResolver, issueSource = "Reporter")

        // Like the licenses, only resolve the configurations applied to the findings of the resolved files if not
        // already resolved by the evaluator. This must not fail the reporter job, as they are only used to display the
        // findings.
        val findingConfigurations = resolvedLicenses?.let { licenses ->
            resolvedFiles?.let { files ->
                runCatching {
                    resolveFindingConfigurations(
                        licenseInfoProvider = DefaultLicenseInfoProvider(resolvedOrtResult),
                        copyrightGarbage = copyrightGarbage,
                        files = files,
                        resolvedLicenses = licenses.packageLicenses + licenses.projectLicenses,
                        licenseFilePatterns = licenseInfoResolver.licenseFilePatterns
                    )
                }.onFailure {
                    logger.error("Could not resolve the configurations applied to the findings.", it)
                }.getOrNull()
            }
        }

        // Like the configurations applied to the findings, the licenses of the findings and their classifications are
        // only used to display the findings, so resolving them must not fail the reporter job.
        val findingLicenses = findingConfigurations?.let { configurations ->
            runCatching {
                resolveFindingLicenses(licenseClassifications, resolvedFiles.orEmpty(), configurations)
            }.onFailure {
                logger.error("Could not resolve the licenses of the findings and their classifications.", it)
            }.getOrNull()
        }

        val issues = buildList {
            howToFixTexts.failureIssue?.let(::add)
            addAll(reportIssues)
            resolvedLicenses?.issues?.let(::addAll)
        }

        val issuesWithHowToFix = howToFixTexts.texts.mapNotNull { (issue, howToFix) ->
            howToFix?.let { issue.mapToModel().copy(howToFix = it) }
        }

        // Only return the package configurations and the licenses resolved with them if not already resolved by the
        // evaluator. Resolved items are always null here; each worker resolves its own items.
        return ReporterRunnerResult(
            reportNames,
            resolvedOrtResult.resolvedConfiguration.packageConfigurations.takeIf { evaluatorConfig == null },
            null,
            resolvedPackageLicenses = resolvedLicenses?.packageLicenses,
            resolvedProjectLicenses = resolvedLicenses?.projectLicenses,
            issues = issues,
            issuesWithHowToFix = issuesWithHowToFix,
            findingConfigurations = findingConfigurations,
            findingLicenses = findingLicenses
        )
    }

    /** Calculate how-to-fix text once for every distinct issue in the given [ortResult]. */
    private fun calculateHowToFixTexts(
        ortResult: OrtResult,
        provider: HowToFixTextProvider
    ): HowToFixTexts {
        if (provider === HowToFixTextProvider.NONE) {
            return HowToFixTexts(emptyMap(), null)
        }

        val issues = buildSet {
            ortResult.getIssues().values.forEach(::addAll)
            addAll(ortResult.getAdvisorProviderIssues())
        }

        var firstFailure: Throwable? = null
        var failureCount = 0
        val texts = issues.associateWith { issue ->
            runCatching { provider.getHowToFixText(issue) }.getOrElse { exception ->
                logger.error(
                    "Could not calculate how-to-fix text for issue from '{}': '{}'.",
                    issue.source,
                    issue.message,
                    exception
                )
                failureCount++
                if (firstFailure == null) firstFailure = exception
                null
            }
        }

        val failureIssue = firstFailure?.let { exception ->
            Issue(
                timestamp = Clock.System.now(),
                source = "Reporter",
                message = "Could not calculate how-to-fix text for $failureCount issue(s): '${exception.message}'",
                severity = Severity.WARNING
            )
        }

        return HowToFixTexts(texts, failureIssue)
    }

    /**
     * Generate all reports for the current [context] as defined by the given [config] and [reporterConfig] using as
     * input the given [resolvedOrtResult], [licenseInfoResolver], [copyrightGarbage], [licenseClassifications], and
     * [howToFixTextProvider].
     * Return a pair with a map from report names to their file sizes in bytes for reports that were created
     * successfully and a list of issues that occurred during the report generation.
     */
    private suspend fun generateReports(
        context: WorkerContext,
        config: ReporterJobConfiguration,
        reporterConfig: ReporterConfig,
        resolvedOrtResult: OrtResult,
        licenseInfoResolver: LicenseInfoResolver,
        copyrightGarbage: CopyrightGarbage,
        licenseClassifications: LicenseClassifications,
        howToFixTextProvider: HowToFixTextProvider
    ): Pair<Map<String, Long>, List<Issue>> =
        withContext(Dispatchers.Virtual) {
            val outputDir = context.createTempDir()
            val issues = ConcurrentLinkedQueue<Issue>()

            val deferredTransformedOptions = async { processReporterOptions(context, config, reporterConfig) }

            val deferredReporterInput = async {
                // TODO: Some parameters of ReporterInput are still set to default values. Make sure that for all
                //       corresponding configuration options exist and are used here.
                ReporterInput(
                    ortResult = resolvedOrtResult,
                    licenseInfoResolver = licenseInfoResolver,
                    copyrightGarbage = copyrightGarbage,
                    licenseClassifications = licenseClassifications,
                    licenseFactProvider = createLicenseFactProvider(context, reporterConfig),
                    howToFixTextProvider = howToFixTextProvider
                )
            }

            val reporterInput = deferredReporterInput.await()
            val transformedOptions = deferredTransformedOptions.await()

            val activeReporters = ConcurrentHashMap.newKeySet<String>()
            val monitorJob = launch { logActiveReporters(activeReporters) }

            val success = config.formats.orEmpty().map { format ->
                async {
                    logger.info("Generating the '$format' report...")
                    activeReporters += format

                    val result = runCatching {
                        measureTimedValue {
                            val reporterFactory = reporterConfig.getReporterFactory(format)

                            val pluginConfig = reporterConfig.pluginOptionsForDefinition(format, transformedOptions)
                                ?: transformedOptions.entries.find { it.key.equals(format, ignoreCase = true) }?.value

                            val reporter = reporterFactory.create(pluginConfig?.mapToOrt().orEmpty())
                            val reportFileResults = reporter.generateReport(reporterInput, outputDir)

                            val reportFiles = reportFileResults.mapNotNull { result ->
                                result.getOrElse {
                                    issues += createAndLogReporterIssue(format, it)
                                    null
                                }
                            }

                            reportFiles.takeUnless { it.isEmpty() }?.let { reporter to reportFiles }
                        }.let {
                            logger.info("Successfully created '$format' report in ${it.duration}.")
                            it.value
                        }
                    }.onFailure {
                        issues += createAndLogReporterIssue(format, it)
                    }

                    result.getOrNull()?.let { (_, reportFiles) ->
                        val nameMapper = ReportNameMapper.create(
                            reporterConfig.getReportDefinition(format)?.nameMapping
                        )

                        val namedReportFiles = nameMapper.mapReportNames(reportFiles)
                        reportStorageService.storeReports(context.ortRun.id, namedReportFiles)

                        namedReportFiles.mapValues { (_, file) -> file.length() }
                    }.also {
                        activeReporters -= format
                    }
                }
            }.awaitAll().filterNotNull().fold(mutableMapOf<String, Long>()) { acc, map -> acc.apply { putAll(map) } }

            monitorJob.cancel()
            success to issues.toList()
        }

    /**
     * Periodically log the reporters that have not yet finished based on the given set of [activeReporters]. This is
     * useful to identify reporters taking unusually long to finish.
     */
    private suspend fun logActiveReporters(activeReporters: Set<String>) {
        while (true) {
            delay(30.seconds)
            logger.debug("Report generation in progress for the following reporters: {}.", activeReporters)
        }
    }

    /**
     * Prepare the generation of reports by processing the options passed to the single reporters in the given
     * [config], also taking the given [reporterConfig] into account. This includes downloading of all files that are
     * referenced by reporters, such as template files and other assets like fonts or images. Also, the secrets
     * required by reporters need to be resolved. Use the given [context] for the processing.
     */
    private suspend fun processReporterOptions(
        context: WorkerContext,
        config: ReporterJobConfiguration,
        reporterConfig: ReporterConfig
    ): Map<String, PluginConfig> = withContext(Dispatchers.Virtual) {
        val templateDir = context.createTempDir()
        val (assetFiles, assetDirectories) = reporterConfig.getReporterAssets(config)

        launch { context.downloadAssetFiles(assetFiles, templateDir) }
        launch { context.downloadAssetDirectories(assetDirectories, templateDir) }

        // Replace the placeholder for the working directory in the options with the actual path.
        val workDirOptions = config.config?.mapOptions { (_, value) ->
            if (ReporterComponent.WORK_DIR_PLACEHOLDER in value) {
                value.replace(ReporterComponent.WORK_DIR_PLACEHOLDER, templateDir.absolutePath)
            } else {
                value
            }
        }.orEmpty()

        // Get all template file references from the plugin options.
        val templateReferences = workDirOptions.flatMap { (_, pluginConfig) ->
            pluginConfig.options.values.filter { ReporterComponent.TEMPLATE_REFERENCE in it }
        }

        // Download the referenced template files.
        val templateFiles = if (templateReferences.isNotEmpty()) {
            context.downloadReporterTemplates(templateReferences, templateDir)
        } else {
            emptyMap()
        }

        // Replace the template references in the options with the paths of the downloaded files.
        val processedOptions = workDirOptions.mapOptions { (_, value) ->
            templateFiles[value] ?: value
        }

        context.resolvePluginConfigSecrets(processedOptions)
    }
}

data class ReporterRunnerResult(
    /** The names of the reports that were generated successfully, mapped to their sizes in bytes. */
    val reports: Map<String, Long>,

    /**
     * The package configurations that the reporter resolved for the packages of the ORT run, or null if they were
     * already resolved by the evaluator.
     */
    val resolvedPackageConfigurations: List<PackageConfiguration>?,

    /** The resolutions that match the items of the ORT run, or null if the reporter did not resolve any items. */
    val resolvedItems: ResolvedItemsResult?,

    /**
     * The license information of the packages as resolved by ORT with the package configurations applied, or null if
     * it was already resolved by the evaluator.
     */
    val resolvedPackageLicenses: List<ResolvedLicenses>?,

    /**
     * The license information of the projects as resolved by ORT with the license finding curations and path excludes
     * of the repository configuration applied, or null if it was already resolved by the evaluator.
     */
    val resolvedProjectLicenses: List<ResolvedLicenses>?,

    /**
     * The issues that occurred while generating the reports, calculating how-to-fix texts, or resolving the licenses of
     * the packages and projects.
     */
    val issues: List<Issue> = emptyList(),

    /** The issues of the ORT run for which a how-to-fix text was calculated, with the how-to-fix text set. */
    val issuesWithHowToFix: List<Issue> = emptyList(),

    /**
     * How ORT applies the configuration of the ORT run to the findings of its resolved files, or null if this was
     * already resolved by the evaluator, if the findings of the run are not resolved, or if this could not be resolved.
     */
    val findingConfigurations: List<ResolvedFindingConfigurations>? = null,

    /**
     * The licenses of the findings of the resolved files with their license classifications, or null if the
     * [findingConfigurations] are null, or if they could not be resolved.
     */
    val findingLicenses: ResolvedFindingLicenses? = null
)

private data class HowToFixTexts(
    val texts: Map<OrtIssue, String?>,
    val failureIssue: Issue?
)

/** Regular expression to split multiple template paths. */
private val regExSplitPaths = Regex("""\s*,\s*""")

/**
 * Download the reporter template files specified by the given [templates] collection to the given [directory]. Return
 * a [Map] pointing to the paths of the temporary files that have been downloaded. Each item in the given collection
 * can point to multiple template files using a comma as separator.
 */
private suspend fun WorkerContext.downloadReporterTemplates(
    templates: Collection<String>,
    directory: File
): Map<String, String> {
    val splitPaths = templates.associateWith { pathValue ->
        pathValue.split(regExSplitPaths)
    }

    val allPaths = splitPaths.values.flatten()
        .filter { it.startsWith(ReporterComponent.TEMPLATE_REFERENCE) }
        .mapTo(mutableSetOf()) { it.toTemplatePath() }
    logger.info("Downloading the following template files: {}.", allPaths)

    val downloadedPaths = downloadConfigurationFiles(allPaths, directory)

    return splitPaths.mapValues { entry ->
        entry.value.joinToString(separator = ",") {
            downloadedPaths[it.toTemplatePath()]?.absolutePath ?: it
        }
    }
}

/**
 * Download all the [ReporterAsset] files from the given [assets] collection to the specified [directory].
 * Relative paths are handled correctly.
 */
private suspend fun WorkerContext.downloadAssetFiles(assets: Collection<ReporterAsset>, directory: File) {
    assets.forEach { asset ->
        val targetDir = createAssetDirectory(asset, directory)

        logger.info("Downloading asset file '{}' to '{}'.", asset.sourcePath, targetDir)

        downloadConfigurationFile(Path(asset.sourcePath), targetDir, asset.targetName)
    }
}

/**
 * Download all the [ReporterAsset] directories from the given [assets] collection to the specified [directory].
 * For each directory, obtain the contained files and download them.
 */
private suspend fun WorkerContext.downloadAssetDirectories(assets: Collection<ReporterAsset>, directory: File) {
    assets.forEach { asset ->
        val targetDir = createAssetDirectory(asset, directory)
        downloadConfigurationDirectory(Path(asset.sourcePath), targetDir)
    }
}

/**
 * Create the directory in which to download an asset if necessary. Evaluate the target folder of the given [asset] for
 * this purpose. Use the provided [directory] as parent.
 */
private fun createAssetDirectory(asset: ReporterAsset, directory: File): File =
    asset.targetFolder?.let(directory::resolve)?.also { it.safeMkdirs() } ?: directory

/**
 * Transform this string to a [Path] for downloading a reporter template file. This requires removing the prefix
 * which marks this string as a template file. As the remaining value is user-controlled, reject absolute paths and
 * paths containing ".." segments to prevent path traversal outside the config directory.
 */
internal fun String.toTemplatePath(): Path {
    val raw = removePrefix(ReporterComponent.TEMPLATE_REFERENCE)

    require(!File(raw).isAbsolute && raw.split('/', '\\').none { it == ".." }) {
        "The template path '$raw' must be relative and must not contain '..' segments."
    }

    return Path(raw)
}

/**
 * Return the provider for license facts based on the given [config]. If a path to custom license texts is configured,
 * create a [CustomLicenseFactProvider] that downloads license texts from this directory on demand. Also add the default
 * license fact providers from ORT.
 */
internal fun createLicenseFactProvider(
    context: WorkerContext,
    config: ReporterConfig
): CompositeLicenseFactProvider =
    CompositeLicenseFactProvider(
        listOfNotNull(
            config.customLicenseTextDir?.let { dir ->
                CustomLicenseFactProvider(context.configManager, context.resolvedConfigurationContext, Path(dir))
            },
            SpdxLicenseFactProviderFactory.create(),
            ScanCodeLicenseFactProviderFactory.create()
        )
    )

/**
 * Create an issue for the given report [format] with information derived from the given [throwable][e] and also log it.
 */
private fun createAndLogReporterIssue(format: String, e: Throwable): Issue {
    e.showStackTrace()

    logger.error("Could not create report for '$format' due to '${e.javaClass.name}'.")

    return Issue(
        timestamp = Clock.System.now(),
        source = "Reporter",
        message = "Could not create report for '$format': '${e.message}'",
        severity = Severity.ERROR
    )
}

/**
 * Obtain all [ReporterAsset]s that must be downloaded based on the given [config]. Return a pair with the asset files
 * and asset directories referenced by the configuration.
 */
private fun ReporterConfig.getReporterAssets(
    config: ReporterJobConfiguration
): Pair<Collection<ReporterAsset>, Collection<ReporterAsset>> {
    val assetFiles = getGlobalAssets(config.assetFilesGroups)
    val assetDirectories = getGlobalAssets(config.assetDirectoriesGroups)

    config.formats.orEmpty().forEach { format ->
        getReportDefinition(format)?.also { definition ->
            assetFiles += definition.assetFiles
            assetDirectories += definition.assetDirectories
        }
    }

    return assetFiles to assetDirectories
}

/**
 * Return a [MutableSet] that contains all the [ReporterAsset]s contained in one of the global asset groups
 * referenced by the given [groupNames]. Unresolvable groups names are ignored; a validation should have taken
 * place already in an earlier step.
 */
private fun ReporterConfig.getGlobalAssets(groupNames: Collection<String>): MutableSet<ReporterAsset> =
    groupNames.flatMapTo(mutableSetOf()) { groupName ->
        globalAssets[groupName].orEmpty()
    }

/**
 * Get the [ReporterFactory] for the given [format]. If this [ReporterConfig] contains a report definition with that
 * name, the plugin ID of that definition is used, otherwise the format name itself is used as plugin ID. If no reporter
 * factory can be found for the plugin ID, an exception is thrown.
 */
private fun ReporterConfig.getReporterFactory(format: String): ReporterFactory {
    val pluginId = getReportDefinition(format)?.pluginId ?: format

    return requireNotNull(ReporterFactory.ALL[pluginId]) {
        "No reporter plugin found with the ID '$pluginId'."
    }
}
