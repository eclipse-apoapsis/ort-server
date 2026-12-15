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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty as collectionBeEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.beEmpty
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify

import java.io.File

import org.eclipse.apoapsis.ortserver.components.adminconfig.AdminConfig
import org.eclipse.apoapsis.ortserver.components.adminconfig.AdminConfigService
import org.eclipse.apoapsis.ortserver.components.adminconfig.RuleSet
import org.eclipse.apoapsis.ortserver.components.resolutions.issues.IssueResolutionService
import org.eclipse.apoapsis.ortserver.components.resolutions.ruleviolations.RuleViolationResolutionService
import org.eclipse.apoapsis.ortserver.config.ConfigException
import org.eclipse.apoapsis.ortserver.config.ConfigManager
import org.eclipse.apoapsis.ortserver.config.Path
import org.eclipse.apoapsis.ortserver.config.ResolvedConfigContext
import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.model.EvaluatorJobConfiguration
import org.eclipse.apoapsis.ortserver.model.ProviderPluginConfiguration
import org.eclipse.apoapsis.ortserver.model.RepositoryId
import org.eclipse.apoapsis.ortserver.model.ResolvableProviderPluginConfig
import org.eclipse.apoapsis.ortserver.model.ResolvableSecret
import org.eclipse.apoapsis.ortserver.model.SecretSource
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFinding
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.model.runs.repository.ResolutionSource
import org.eclipse.apoapsis.ortserver.model.runs.repository.RuleViolationResolution as ServerRuleViolationResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.RuleViolationResolutionReason as ServerRuleViolationResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation
import org.eclipse.apoapsis.ortserver.services.ortrun.ResolvedFindingLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt
import org.eclipse.apoapsis.ortserver.shared.orttestdata.OrtTestData
import org.eclipse.apoapsis.ortserver.workers.common.context.WorkerContext

import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.RuleViolation
import org.ossreviewtoolkit.model.Severity
import org.ossreviewtoolkit.model.config.LicenseFindingCuration
import org.ossreviewtoolkit.model.config.LicenseFindingCurationReason
import org.ossreviewtoolkit.model.config.PackageConfiguration
import org.ossreviewtoolkit.plugins.packageconfigurationproviders.api.PackageConfigurationProviderFactory
import org.ossreviewtoolkit.utils.common.enumSetOf
import org.ossreviewtoolkit.utils.ort.ORT_COPYRIGHT_GARBAGE_FILENAME
import org.ossreviewtoolkit.utils.ort.ORT_EVALUATOR_RULES_FILENAME
import org.ossreviewtoolkit.utils.ort.ORT_LICENSE_CLASSIFICATIONS_FILENAME
import org.ossreviewtoolkit.utils.ort.ORT_RESOLUTIONS_FILENAME
import org.ossreviewtoolkit.utils.spdxexpression.toSpdx

const val SCRIPT_FILE = "/example.rules.kts"
private const val PACKAGE_CONFIGURATION_RULES = "package-configurations.rules.kts"
private const val VULNERABILITY_RULES = "vulnerability.rules.kts"
private const val LICENSE_CLASSIFICATIONS_FILE = "/license-classifications.yml"
private const val RESOLUTIONS_FILE = "/resolutions.yml"
private const val UNKNOWN_RULES_KTS = "unknown.rules.kts"
private const val RULE_SET = "testRuleSet"
private const val ORGANIZATION_ID = 20250617170411L

private val resolvedConfigContext = ResolvedConfigContext("resolvedContext")

private val testRuleSet = RuleSet(
    copyrightGarbageFile = ORT_COPYRIGHT_GARBAGE_FILENAME,
    licenseClassificationsFile = LICENSE_CLASSIFICATIONS_FILE,
    resolutionsFile = RESOLUTIONS_FILE,
    evaluatorRules = SCRIPT_FILE
)

class EvaluatorRunnerTest : WordSpec({
    afterEach { unmockkAll() }

    val adminConfigService = mockk<AdminConfigService>()
    val ruleViolationResolutionService = mockk<RuleViolationResolutionService> {
        coEvery { getResolutionsForRepository(any()) } returns com.github.michaelbull.result.Ok(emptyList())
    }
    val issueResolutionService = mockk<IssueResolutionService> {
        coEvery { getResolutionsForRepository(any()) } returns com.github.michaelbull.result.Ok(emptyList())
    }
    val runner = EvaluatorRunner(mockk(), adminConfigService, ruleViolationResolutionService, issueResolutionService)

    "run" should {
        "return an EvaluatorRun with one rule violation" {
            adminConfigService.initRuleSet(testRuleSet)

            val result = runner.run(
                OrtResult.EMPTY,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )
            val expectedRuleViolation = RuleViolation(
                rule = "TEST_RULE",
                pkg = null,
                license = null,
                licenseSources = enumSetOf(),
                severity = Severity.ERROR,
                message = "This is an example RuleViolation for test cases.",
                howToFix = ""
            )

            result.evaluatorRun.violations shouldBe listOf(expectedRuleViolation)
        }

        "try to read the default rule file when no rule set is provided" {
            coEvery { adminConfigService.loadAdminConfig(any(), any()) } returns AdminConfig.DEFAULT

            shouldThrow<ConfigException> {
                runner.run(OrtResult.EMPTY, EvaluatorJobConfiguration(), createWorkerContext(ruleSetName = null))
            }.message shouldContain ORT_EVALUATOR_RULES_FILENAME
        }

        "throw an exception if script file could not be found" {
            val errorRuleSet = testRuleSet.copy(evaluatorRules = UNKNOWN_RULES_KTS)
            adminConfigService.initRuleSet(errorRuleSet)

            shouldThrow<ConfigException> {
                runner.run(
                    OrtResult.EMPTY,
                    EvaluatorJobConfiguration(),
                    createWorkerContext()
                )
            }
        }

        "use the package configurations from the repository configuration" {
            val ruleSet = testRuleSet.copy(evaluatorRules = PACKAGE_CONFIGURATION_RULES)
            adminConfigService.initRuleSet(ruleSet)

            val result = runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )

            // The test data contains a package with a LicenseRef-detected1 and a LicenseRef-detected2 license finding
            // (amongst others) and a package configuration that removes the LicenseRef-detected1 finding. The used
            // rules create rule violations if detected licenses LicenseRef-detected1 or LicenseRef-detected2 are
            // found. If the package configuration is applied, the result will only contain a rule violation for the
            // LicenseRef-detected2 finding.
            result.evaluatorRun.violations shouldHaveSize 1
            result.evaluatorRun.violations.first().message shouldBe "Found forbidden license 'LicenseRef-detected2'."

            result.packageConfigurations should containExactly(
                PackageConfiguration(
                    id = OrtTestData.pkgIdentifier,
                    sourceArtifactUrl = OrtTestData.PKG_CURATED_SOURCE_ARTIFACT_URL,
                    pathExcludes = listOf(OrtTestData.pathExclude),
                    licenseFindingCurations = listOf(OrtTestData.licenseFindingCuration)
                )
            )
        }

        "resolve the licenses of the packages with the package configurations applied" {
            val ruleSet = testRuleSet.copy(evaluatorRules = PACKAGE_CONFIGURATION_RULES)
            adminConfigService.initRuleSet(ruleSet)

            val result = runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )

            // The package configuration of the test data excludes the path of LicenseRef-detected-excluded and curates
            // LicenseRef-detected1 to LicenseRef-detected1-concluded. The package curation sets a concluded license.
            with(result.resolvedPackageLicenses.single()) {
                identifier shouldBe OrtTestData.pkgIdentifier.mapToModel()
                concludedLicense shouldBe "LicenseRef-concluded"
                detectedLicense shouldBe
                    "LicenseRef-detected1-concluded AND LicenseRef-detected2 AND LicenseRef-detected3"
                effectiveLicense shouldBe "LicenseRef-concluded"
            }
        }

        "resolve the configurations applied to the findings of the resolved files" {
            val ruleSet = testRuleSet.copy(evaluatorRules = PACKAGE_CONFIGURATION_RULES)
            adminConfigService.initRuleSet(ruleSet)

            val resolvedFiles = OrtTestData.scanResult.summary.licenseFindings.mapIndexed { index, finding ->
                ResolvedFileFindings(
                    identifier = OrtTestData.pkgIdentifier.mapToModel(),
                    path = finding.location.path,
                    licenseFindings = mapOf(index + 1L to finding.mapToModel()),
                    copyrightFindings = emptyMap()
                )
            }

            val result = runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(),
                createWorkerContext(),
                resolvedFiles
            )

            // The package configuration of the test data excludes the path of LicenseRef-detected-excluded, which is
            // the first finding, and curates LicenseRef-detected1, which is the second finding.
            result.findingConfigurations.shouldNotBeNull() should containExactly(
                ResolvedFindingConfigurations(
                    identifier = OrtTestData.pkgIdentifier.mapToModel(),
                    licenseFindingCurations = mapOf(
                        ResolvedFinding("file1", 2) to OrtTestData.licenseFindingCuration.mapToModel()
                    ),
                    pathExcludes = mapOf("excluded/file" to setOf(OrtTestData.pathExclude.mapToModel()))
                )
            )
        }

        "resolve the licenses of the findings of the resolved files with their classifications" {
            val ruleSet = testRuleSet.copy(evaluatorRules = PACKAGE_CONFIGURATION_RULES)
            adminConfigService.initRuleSet(ruleSet)

            // The first finding has a license that is categorized by the license classifications, and the path of the
            // second finding is matched by the license finding curation of the package configuration of the test data.
            val resolvedFiles = listOf(
                "AGPL-1.0-only OR LicenseRef-detected3" to "file3",
                "LicenseRef-detected1" to "file1"
            ).mapIndexed { index, (license, path) ->
                ResolvedFileFindings(
                    identifier = OrtTestData.pkgIdentifier.mapToModel(),
                    path = path,
                    licenseFindings = mapOf(index + 1L to LicenseFinding(license, TextLocation(path, 1, 2), null)),
                    copyrightFindings = emptyMap()
                )
            }

            val result = runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(),
                createWorkerContext(),
                resolvedFiles
            )

            result.findingLicenses shouldBe ResolvedFindingLicenses(
                licensesByExpression = mapOf(
                    "AGPL-1.0-only OR LicenseRef-detected3" to setOf("AGPL-1.0-only", "LicenseRef-detected3"),
                    "LicenseRef-detected1" to setOf("LicenseRef-detected1"),
                    "LicenseRef-detected1-concluded" to setOf("LicenseRef-detected1-concluded")
                ),
                classifications = ResolvedLicenseClassifications(
                    categories = setOf(
                        ResolvedLicenseCategory(
                            "include-in-notice-file",
                            "This category is checked by templates used by the ORT report generator. The licenses " +
                                "associated with this category are included into NOTICE files."
                        ),
                        ResolvedLicenseCategory(
                            "include-source-code-offer-in-notice-file",
                            "A marker category that indicates that the licenses assigned to it require that the " +
                                "source code of the packages needs to be provided."
                        )
                    ),
                    categorizations = mapOf(
                        "AGPL-1.0-only" to
                            setOf("include-in-notice-file", "include-source-code-offer-in-notice-file")
                    )
                )
            )
        }

        "not resolve the configurations applied to the findings if there are no resolved files" {
            adminConfigService.initRuleSet(testRuleSet)

            val result = runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )

            result.findingConfigurations should beNull()
            result.findingLicenses should beNull()
        }

        "resolve the licenses of the projects" {
            adminConfigService.initRuleSet(testRuleSet)

            val result = runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )

            with(result.resolvedProjectLicenses.single()) {
                identifier shouldBe OrtTestData.project.id.mapToModel()
                concludedLicense should beNull()
                declaredLicense shouldBe "LicenseRef-declared OR LicenseRef-mapped1 OR LicenseRef-mapped2"
                detectedLicense should beNull()
                effectiveLicense shouldBe "LicenseRef-declared OR LicenseRef-mapped1 OR LicenseRef-mapped2"
            }
        }

        "use the package configurations from the configured providers" {
            val ruleSet = testRuleSet.copy(evaluatorRules = PACKAGE_CONFIGURATION_RULES)
            adminConfigService.initRuleSet(ruleSet)

            // Remove the package configurations from the ORT result as there can only be one package configuration for
            // each package.
            val ortResult = OrtTestData.result.copy(
                repository = OrtTestData.repository.copy(
                    config = OrtTestData.repository.config.copy(packageConfigurations = emptyList())
                )
            )

            val packageConfigurationProviderConfigs = listOf(
                ResolvableProviderPluginConfig(
                    type = "Dir",
                    options = mapOf(
                        "path" to "src/test/resources/package-configurations",
                        "mustExist" to "true"
                    )
                )
            )

            val resolvedPackageConfigurationProviderConfigs = listOf(
                ProviderPluginConfiguration(
                    type = "Dir",
                    options = mapOf(
                        "path" to "src/test/resources/package-configurations",
                        "mustExist" to "true"
                    )
                )
            )

            val result = runner.run(
                ortResult,
                EvaluatorJobConfiguration(
                    packageConfigurationProviders = packageConfigurationProviderConfigs
                ),
                createWorkerContext(packageConfigurationProviderConfigs, resolvedPackageConfigurationProviderConfigs)
            )

            // The test data contains a package with a LicenseRef-detected1 and a LicenseRef-detected2 license finding
            // (amongst others). The configured provider contains a package configuration that removes the
            // LicenseRef-detected2 finding. The used rules create rule violations if detected licenses
            // LicenseRef-detected1 or LicenseRef-detected2 are found. If the package configuration is applied, the
            // result will only contain a rule violation for the LicenseRef-detected1 finding.
            result.evaluatorRun.violations shouldHaveSize 1
            result.evaluatorRun.violations.first().message shouldBe "Found forbidden license 'LicenseRef-detected1'."

            result.packageConfigurations should containExactly(
                PackageConfiguration(
                    id = OrtTestData.pkgIdentifier,
                    sourceArtifactUrl = OrtTestData.PKG_CURATED_SOURCE_ARTIFACT_URL,
                    pathExcludes = emptyList(),
                    licenseFindingCurations = listOf(
                        LicenseFindingCuration(
                            path = "file2",
                            startLines = listOf(1),
                            lineCount = 2,
                            detectedLicense = "LicenseRef-detected2".toSpdx(),
                            concludedLicense = "LicenseRef-detected2-concluded".toSpdx(),
                            reason = LicenseFindingCurationReason.INCORRECT,
                            comment = "Test license finding curation."
                        )
                    )
                )
            )
        }

        "resolve secrets in the package configuration provider configurations" {
            mockkObject(PackageConfigurationProviderFactory)
            every { PackageConfigurationProviderFactory.create(any()) } returns mockk(relaxed = true)

            val packageConfigurationProviderConfigs = listOf(
                ResolvableProviderPluginConfig(
                    type = "Dir",
                    options = mapOf("path" to "path1"),
                    secrets = mapOf("secret1" to ResolvableSecret("ref1", SecretSource.ADMIN))
                ),
                ResolvableProviderPluginConfig(
                    type = "Dir",
                    options = mapOf("path" to "path2"),
                    secrets = mapOf("secret2" to ResolvableSecret("ref2", SecretSource.ADMIN))
                )
            )

            val resolvedPackageConfigurationProviderConfigs = listOf(
                ProviderPluginConfiguration(
                    type = "Dir",
                    options = mapOf("path" to "path1"),
                    secrets = mapOf("secret1" to "value1")
                ),
                ProviderPluginConfiguration(
                    type = "Dir",
                    options = mapOf("path" to "path2"),
                    secrets = mapOf("secret2" to "value2")
                )
            )

            adminConfigService.initRuleSet(testRuleSet)

            runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(
                    packageConfigurationProviders = packageConfigurationProviderConfigs
                ),
                createWorkerContext(packageConfigurationProviderConfigs, resolvedPackageConfigurationProviderConfigs)
            )

            verify(exactly = 1) {
                PackageConfigurationProviderFactory.create(
                    resolvedPackageConfigurationProviderConfigs.map { it.mapToOrt() }
                )
            }
        }

        "only resolve rule violations, not issues or vulnerabilities" {
            adminConfigService.initRuleSet(testRuleSet)

            val result = runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )

            result.resolvedItems shouldNotBeNull {
                issues should beEmpty()
                vulnerabilities should beEmpty()
            }
        }

        "not create a violation for a vulnerability that is resolved in the repository configuration" {
            val ruleSet = testRuleSet.copy(evaluatorRules = VULNERABILITY_RULES)
            adminConfigService.initRuleSet(ruleSet)

            val result = runner.run(
                OrtTestData.result,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )

            result.evaluatorRun.violations should collectionBeEmpty()
        }

        "not create a violation for a vulnerability that is only resolved in the resolved configuration" {
            val ruleSet = testRuleSet.copy(evaluatorRules = VULNERABILITY_RULES)
            adminConfigService.initRuleSet(ruleSet)

            // Remove the resolution from the repository configuration so that the only remaining matching
            // resolution is the one already present in OrtTestData.resolvedConfiguration.resolutions.vulnerabilities.
            val ortResultWithResolutionInResolvedConfiguration = OrtTestData.result.copy(
                repository = OrtTestData.repository.copy(
                    config = OrtTestData.repository.config.copy(
                        resolutions = OrtTestData.repository.config.resolutions.copy(vulnerabilities = emptyList())
                    )
                )
            )

            val result = runner.run(
                ortResultWithResolutionInResolvedConfiguration,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )

            result.evaluatorRun.violations should collectionBeEmpty()
        }

        "load managed rule violation resolutions from the server" {
            adminConfigService.initRuleSet(testRuleSet)

            val message = "This is an example RuleViolation for test cases."
            coEvery { ruleViolationResolutionService.getResolutionsForRepository(RepositoryId(1)) } returns
                    com.github.michaelbull.result.Ok(
                        listOf(
                            ServerRuleViolationResolution(
                                message = message,
                                messageHash = org.eclipse.apoapsis.ortserver.dao.utils
                                    .calculateResolutionMessageHash(message),
                                reason = ServerRuleViolationResolutionReason.CANT_FIX_EXCEPTION,
                                comment = "managed resolution",
                                source = ResolutionSource.SERVER
                            )
                        )
                    )

            val result = runner.run(
                OrtResult.EMPTY,
                EvaluatorJobConfiguration(),
                createWorkerContext()
            )

            result.resolvedItems.ruleViolations.values.flatten() should containExactly(
                ServerRuleViolationResolution(
                    message = message,
                    messageHash = org.eclipse.apoapsis.ortserver.dao.utils.calculateResolutionMessageHash(message),
                    reason = ServerRuleViolationResolutionReason.CANT_FIX_EXCEPTION,
                    comment = "managed resolution",
                    source = ResolutionSource.SERVER
                )
            )
        }
    }
})

private fun createConfigManager(): ConfigManager {
    val configManager = mockk<ConfigManager> {
        coEvery { getFileAsString(resolvedConfigContext, Path(SCRIPT_FILE)) } returns
                File("src/test/resources/example.rules.kts").readText()

        coEvery { getFileAsString(resolvedConfigContext, Path(PACKAGE_CONFIGURATION_RULES)) } returns
                File("src/test/resources/$PACKAGE_CONFIGURATION_RULES").readText()

        coEvery { getFileAsString(resolvedConfigContext, Path(VULNERABILITY_RULES)) } returns
                File("src/test/resources/$VULNERABILITY_RULES").readText()

        coEvery { getFile(resolvedConfigContext, Path(LICENSE_CLASSIFICATIONS_FILE)) } answers
                { File("src/test/resources/license-classifications.yml").inputStream() }

        coEvery { getFile(resolvedConfigContext, Path(ORT_COPYRIGHT_GARBAGE_FILENAME)) } throws ConfigException("")

        coEvery { getFileAsString(resolvedConfigContext, Path(ORT_EVALUATOR_RULES_FILENAME)) } throws
                ConfigException("Could not read '$ORT_EVALUATOR_RULES_FILENAME'.")

        coEvery { getFile(resolvedConfigContext, Path(ORT_LICENSE_CLASSIFICATIONS_FILENAME)) } answers
                { File("src/test/resources/license-classifications.yml").inputStream() }

        coEvery { getFile(resolvedConfigContext, Path(ORT_RESOLUTIONS_FILENAME)) } throws ConfigException("")

        coEvery { getFile(resolvedConfigContext, Path(RESOLUTIONS_FILE)) } answers
                { File("src/test/resources/resolutions.yml").inputStream() }

        coEvery { getFileAsString(resolvedConfigContext, Path(UNKNOWN_RULES_KTS)) } answers { callOriginal() }

        coEvery { getFile(resolvedConfigContext, Path(UNKNOWN_RULES_KTS)) } answers { callOriginal() }
    }

    return configManager
}

private fun createWorkerContext(
    providerPluginConfigs: List<ResolvableProviderPluginConfig> = emptyList(),
    resolvedProviderPluginConfigs: List<ProviderPluginConfiguration> = emptyList(),
    ruleSetName: String? = RULE_SET
): WorkerContext {
    val configManagerMock = createConfigManager()

    return mockk {
        every { configManager } returns configManagerMock
        every { ortRun.resolvedJobConfigContext } returns resolvedConfigContext.name
        every { ortRun.organizationId } returns ORGANIZATION_ID
        every { ortRun.repositoryId } returns 1L
        every { ortRun.resolvedJobConfigs?.ruleSet } returns ruleSetName
        coEvery { resolveProviderPluginConfigSecrets(providerPluginConfigs) } returns resolvedProviderPluginConfigs
    }
}

/** Prepare this mock [AdminConfigService] to return a dummy configuration containing the given [ruleSet]. */
private fun AdminConfigService.initRuleSet(ruleSet: RuleSet) {
    val adminConfig = mockk<AdminConfig> {
        every { getRuleSet(RULE_SET) } returns ruleSet
    }

    coEvery { loadAdminConfig(resolvedConfigContext) } returns adminConfig
}
