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

import io.kotest.core.spec.style.WordSpec
import io.kotest.inspectors.forAll
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import kotlin.time.Instant
import kotlin.time.toJavaInstant

import org.eclipse.apoapsis.ortserver.model.AnalyzerJob
import org.eclipse.apoapsis.ortserver.model.AnalyzerJobConfiguration
import org.eclipse.apoapsis.ortserver.model.JobConfigurations
import org.eclipse.apoapsis.ortserver.model.JobStatus
import org.eclipse.apoapsis.ortserver.model.OrtRun
import org.eclipse.apoapsis.ortserver.model.OrtRunStatus
import org.eclipse.apoapsis.ortserver.model.PluginConfig
import org.eclipse.apoapsis.ortserver.model.Repository
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.SourceCodeOrigin
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.PackageCurationProviderConfig
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedConfiguration
import org.eclipse.apoapsis.ortserver.model.resolvedconfiguration.ResolvedPackageCurations
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.AnalyzerRun
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraph
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraphNode
import org.eclipse.apoapsis.ortserver.model.runs.DependencyGraphRoot
import org.eclipse.apoapsis.ortserver.model.runs.Environment
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.Issue
import org.eclipse.apoapsis.ortserver.model.runs.Package
import org.eclipse.apoapsis.ortserver.model.runs.PackageManagerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.ProcessedDeclaredLicense
import org.eclipse.apoapsis.ortserver.model.runs.Project
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorResult
import org.eclipse.apoapsis.ortserver.model.runs.advisor.AdvisorRun
import org.eclipse.apoapsis.ortserver.model.runs.advisor.Vulnerability
import org.eclipse.apoapsis.ortserver.model.runs.advisor.VulnerabilityReference
import org.eclipse.apoapsis.ortserver.model.runs.repository.Curations
import org.eclipse.apoapsis.ortserver.model.runs.repository.Excludes
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.IssueResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseChoices
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCurationReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageCurationData
import org.eclipse.apoapsis.ortserver.model.runs.repository.PackageLicenseChoice
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.model.runs.repository.ProvenanceSnippetChoices
import org.eclipse.apoapsis.ortserver.model.runs.repository.RepositoryAnalyzerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.repository.RepositoryConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.repository.ResolutionSource
import org.eclipse.apoapsis.ortserver.model.runs.repository.Resolutions
import org.eclipse.apoapsis.ortserver.model.runs.repository.RuleViolationResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.RuleViolationResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.ScopeExclude
import org.eclipse.apoapsis.ortserver.model.runs.repository.SpdxLicenseChoice
import org.eclipse.apoapsis.ortserver.model.runs.repository.VcsInfoCurationData
import org.eclipse.apoapsis.ortserver.model.runs.repository.VulnerabilityResolution
import org.eclipse.apoapsis.ortserver.model.runs.repository.VulnerabilityResolutionReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.snippet.Choice
import org.eclipse.apoapsis.ortserver.model.runs.repository.snippet.Given
import org.eclipse.apoapsis.ortserver.model.runs.repository.snippet.Provenance
import org.eclipse.apoapsis.ortserver.model.runs.repository.snippet.SnippetChoice
import org.eclipse.apoapsis.ortserver.model.runs.repository.snippet.SnippetChoiceReason
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ArtifactProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ProvenanceResolutionResult
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScanResult
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScanSummary
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerConfiguration
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerRun
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation
import org.eclipse.apoapsis.ortserver.shared.orttestdata.OrtTestData

import org.ossreviewtoolkit.model.CuratedPackage as OrtCuratedPackage
import org.ossreviewtoolkit.model.VcsType
import org.ossreviewtoolkit.utils.spdxexpression.toSpdx

private const val TIME_STAMP_SECONDS = 1678119934L

class OrtServerMappingsTest : WordSpec({
    "OrtServerMappings" should {
        "map ORT server objects to ORT objects" {
            // Initialization of ORT server objects.
            val repository = Repository(
                id = 1L,
                organizationId = 1L,
                productId = 1L,
                type = RepositoryType.GIT,
                url = OrtTestData.PROJECT_PROCESSED_REPOSITORY_URL
            )

            val environment = Environment(
                os = "Linux",
                ortVersion = "def456",
                javaVersion = "17",
                processors = 8,
                maxMemory = 12884901888L,
                variables = mapOf("JAVA_HOME" to "/opt/java/openjdk")
            )

            val runIssue = Issue(
                timestamp = Instant.parse("2023-08-02T07:59:38Z"),
                source = "test-tool",
                message = "Some problem with this run",
                severity = Severity.WARNING
            )

            val ortRun = OrtRun(
                id = 1L,
                index = 1L,
                organizationId = 1L,
                productId = 1L,
                repositoryId = repository.id,
                revision = OrtTestData.PROJECT_REVISION,
                createdAt = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                finishedAt = null,
                jobConfigs = JobConfigurations(),
                resolvedJobConfigs = JobConfigurations(),
                status = OrtRunStatus.CREATED,
                labels = mapOf("label key" to "label value"),
                vcsId = null,
                vcsProcessedId = null,
                nestedRepositoryIds = emptyMap(),
                repositoryConfigId = null,
                issues = listOf(runIssue),
                jobConfigContext = "default",
                resolvedJobConfigContext = "c80ef3bcd2bec428da923a188dd0870b1153995c",
                traceId = "trace-4321"
            )

            val analyzerJob = AnalyzerJob(
                id = 1L,
                ortRunId = ortRun.id,
                createdAt = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                startedAt = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                finishedAt = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                configuration = AnalyzerJobConfiguration(),
                status = JobStatus.FINISHED,
                errorMessage = null
            )

            val analyzerConfiguration = AnalyzerConfiguration(
                allowDynamicVersions = false,
                enabledPackageManagers = listOf("Maven", "Gradle"),
                disabledPackageManagers = listOf("NPM"),
                packageManagers = mapOf(
                    "DotNet" to PackageManagerConfiguration(options = mapOf("directDependenciesOnly" to "true")),
                    "NPM" to PackageManagerConfiguration(options = mapOf("legacyPeerDeps" to "true")),
                    "NuGet" to PackageManagerConfiguration(options = mapOf("directDependenciesOnly" to "true"))
                ),
                skipExcluded = false
            )

            val project = Project(
                identifier = Identifier(
                    type = "Maven",
                    namespace = "com.example",
                    name = "project",
                    version = "1.0"
                ),
                cpe = "cpe:example",
                definitionFilePath = "pom.xml",
                authors = setOf("Author One", "Author Two"),
                declaredLicenses = setOf(
                    "LicenseRef-declared",
                    "LicenseRef-toBeMapped1",
                    "LicenseRef-toBeMapped2",
                    "LicenseRef-unmapped1",
                    "LicenseRef-unmapped2"
                ),
                processedDeclaredLicense = ProcessedDeclaredLicense(
                    spdxExpression = "LicenseRef-declared OR LicenseRef-mapped1 OR LicenseRef-mapped2",
                    mappedLicenses = mapOf(
                        "LicenseRef-toBeMapped1" to "LicenseRef-mapped1",
                        "LicenseRef-toBeMapped2" to "LicenseRef-mapped2"
                    ),
                    unmappedLicenses = setOf("LicenseRef-unmapped1", "LicenseRef-unmapped2")
                ),
                vcs = VcsInfo(
                    type = RepositoryType.GIT,
                    url = OrtTestData.PROJECT_REPOSITORY_URL,
                    revision = "",
                    path = ""
                ),
                vcsProcessed = VcsInfo(
                    type = RepositoryType.GIT,
                    url = OrtTestData.PROJECT_PROCESSED_REPOSITORY_URL,
                    revision = OrtTestData.PROJECT_REVISION,
                    path = ""
                ),
                description = "description",
                homepageUrl = "https://example.org/project",
                scopeNames = setOf("compile")
            )

            val pkgIdentifier = Identifier(
                type = "Maven",
                namespace = "com.example",
                name = "package",
                version = "1.0"
            )

            val pkg = Package(
                identifier = pkgIdentifier,
                purl = "Maven:com.example:package:1.0",
                cpe = "cpe:example",
                authors = setOf("Author One", "Author Two"),
                declaredLicenses = setOf(
                    "LicenseRef-declared",
                    "LicenseRef-package-declared",
                    "LicenseRef-toBeMapped1",
                    "LicenseRef-toBeMapped2",
                    "LicenseRef-unmapped1",
                    "LicenseRef-unmapped2"
                ),
                processedDeclaredLicense = ProcessedDeclaredLicense(
                    spdxExpression = "LicenseRef-declared OR LicenseRef-package-declared OR LicenseRef-mapped1 OR " +
                            "LicenseRef-mapped2",
                    mappedLicenses = mapOf(
                        "LicenseRef-toBeMapped1" to "LicenseRef-mapped1",
                        "LicenseRef-toBeMapped2" to "LicenseRef-mapped2"
                    ),
                    unmappedLicenses = setOf("LicenseRef-unmapped1", "LicenseRef-unmapped2")
                ),
                description = "Example description",
                homepageUrl = "https://example.org/package",
                binaryArtifact = RemoteArtifact(
                    url = OrtTestData.PKG_BINARY_ARTIFACT_URL,
                    hashValue = "123456",
                    hashAlgorithm = "UNKNOWN"
                ),
                sourceArtifact = RemoteArtifact(
                    url = OrtTestData.PKG_SOURCE_ARTIFACT_URL,
                    hashValue = "654321",
                    hashAlgorithm = "UNKNOWN"
                ),
                vcs = VcsInfo(
                    type = RepositoryType.GIT,
                    url = OrtTestData.PKG_REPOSITORY_URL,
                    revision = OrtTestData.PKG_REVISION,
                    path = ""
                ),
                vcsProcessed = VcsInfo(
                    type = RepositoryType.GIT,
                    url = OrtTestData.PKG_PROCESSED_REPOSITORY_URL,
                    revision = OrtTestData.PKG_REVISION,
                    path = ""
                ),
                isMetadataOnly = true,
                isModified = true,
                sourceCodeOrigins = listOf(SourceCodeOrigin.VCS),
                labels = mapOf("key1" to "val1", "key2" to "val2")
            )

            val issue = Issue(
                timestamp = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                source = "tool-x",
                message = "An issue occurred.",
                severity = Severity.ERROR,
                identifier = pkgIdentifier
            )

            val dependencyGraph = DependencyGraph(
                packages = listOf(pkgIdentifier),
                nodes = listOf(DependencyGraphNode(0, 0, "DYNAMIC", emptyList())),
                edges = emptySet(),
                scopes = mapOf(
                    "com.example:project:1.0:compile" to listOf(DependencyGraphRoot(0, 0))
                )
            )

            val analyzerRun = AnalyzerRun(
                id = 1L,
                analyzerJobId = analyzerJob.id,
                startTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                endTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                environment = environment,
                config = analyzerConfiguration,
                projects = setOf(project),
                packages = setOf(pkg),
                issues = listOf(issue),
                dependencyGraphs = mapOf("Maven" to dependencyGraph)
            )

            val advisorConfiguration = AdvisorConfiguration(
                config = mapOf(
                    "NexusIQ" to PluginConfig(
                        options = mapOf(
                            "serverUrl" to "https://example.org/nexus",
                            "browseUrl" to "https://example.org/nexus/browse"
                        ),
                        secrets = mapOf(
                            "username" to "user",
                            "password" to "pass"
                        )
                    ),
                    "OSV" to PluginConfig(
                        options = mapOf("serverUrl" to "https://google.com/osv"),
                        secrets = emptyMap()
                    ),
                    "VulnerableCode" to PluginConfig(
                        options = mapOf("serverUrl" to "https://public.vulnerablecode.io"),
                        secrets = mapOf("apiKey" to "key")
                    )
                )
            )

            val vulnerability = Vulnerability(
                externalId = "CVE-2023-0001",
                summary = "Example summary.",
                description = "Example description.",
                references = listOf(
                    VulnerabilityReference(
                        url = "http://cve.example.org",
                        scoringSystem = "CVSS3",
                        severity = "MEDIUM",
                        score = 5.5f,
                        vector = "CVSS:3.0/AV:N/AC:L/PR:N/UI:R/S:U/C:N/I:N/A:H"
                    )
                )
            )

            val advisorResult = AdvisorResult(
                advisorName = "VulnerableCode",
                startTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                endTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                issues = listOf(issue),
                vulnerabilities = listOf(vulnerability),
                healthMetrics = emptyList(),
                healthSummary = null

            )

            val providerIssue = Issue(
                timestamp = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                source = "Advisor",
                message = "Failed to create provider 'OSS Index'",
                severity = Severity.ERROR
            )

            val advisorRun = AdvisorRun(
                id = 1L,
                advisorJobId = 1L,
                startTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                endTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                environment = environment,
                config = advisorConfiguration,
                providerIssues = setOf(providerIssue),
                results = mapOf(pkgIdentifier to listOf(advisorResult))
            )

            val scannerConfiguration = ScannerConfiguration(
                skipConcluded = true,
                skipExcluded = true,
                detectedLicenseMappings = mapOf("license-1" to "spdx-license-1", "license-2" to "spdx-license-2"),
                config = mapOf(
                    "scanner-1" to PluginConfig(
                        options = mapOf("option-key-1" to "option-value-1"),
                        secrets = mapOf("secret-key-1" to "secret-value-1")
                    ),
                    "scanner-2" to PluginConfig(
                        options = mapOf("option-key-1" to "option-value-1", "option-key-2" to "option-value-2"),
                        secrets = mapOf("secret-key-1" to "secret-value-1", "secret-key-2" to "secret-value-2")
                    )
                ),
                ignorePatterns = listOf("pattern-1", "pattern-2")
            )

            val packageCuration = PackageCuration(
                id = pkgIdentifier,
                data = PackageCurationData(
                    comment = "comment",
                    purl = "purl",
                    cpe = "cpe",
                    authors = setOf("author 1", "author 2"),
                    concludedLicense = "LicenseRef-concluded",
                    description = "description",
                    homepageUrl = "https://example.org/package-curated",
                    binaryArtifact = RemoteArtifact(
                        url = OrtTestData.PKG_CURATED_BINARY_ARTIFACT_URL,
                        hashValue = "0123456789abcdef0123456789abcdef01234567",
                        hashAlgorithm = "SHA-1"
                    ),
                    sourceArtifact = RemoteArtifact(
                        url = OrtTestData.PKG_CURATED_SOURCE_ARTIFACT_URL,
                        hashValue = "0123456789abcdef0123456789abcdef01234567",
                        hashAlgorithm = "SHA-1"
                    ),
                    publishedAt = Instant.parse("2024-05-06T00:00:00Z"),
                    vcs = VcsInfoCurationData(
                        type = RepositoryType.GIT,
                        url = OrtTestData.PKG_CURATED_REPOSITORY_URL,
                        revision = OrtTestData.PKG_CURATED_REVISION,
                        path = OrtTestData.PKG_CURATED_PATH
                    ),
                    isMetadataOnly = false,
                    isModified = false,
                    declaredLicenseMapping = mapOf(
                        "LicenseRef-toBeMapped1" to "LicenseRef-mapped1",
                        "LicenseRef-toBeMapped2" to "LicenseRef-mapped2"
                    ),
                    sourceCodeOrigins = listOf(SourceCodeOrigin.VCS),
                    labels = mapOf("key1" to "val1")
                )
            )

            val artifactProvenance = ArtifactProvenance(packageCuration.data.sourceArtifact!!)

            val provenanceResolutionResult = ProvenanceResolutionResult(
                id = pkgIdentifier,
                packageProvenance = artifactProvenance
            )

            val scanResult = ScanResult(
                provenance = artifactProvenance,
                scanner = ScannerDetail(
                    name = "ScanCode",
                    version = "version",
                    configuration = "configuration"
                ),
                summary = ScanSummary(
                    startTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                    endTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                    hash = "someHash",
                    licenseFindings = setOf(
                        LicenseFinding(
                            spdxLicense = "LicenseRef-detected-excluded",
                            location = TextLocation(path = "excluded/file", startLine = 1, endLine = 2)
                        ),
                        LicenseFinding(
                            spdxLicense = "LicenseRef-detected1",
                            location = TextLocation(path = "file1", startLine = 1, endLine = 2)
                        ),
                        LicenseFinding(
                            spdxLicense = "LicenseRef-detected2",
                            location = TextLocation(path = "file2", startLine = 1, endLine = 2)
                        ),
                        LicenseFinding(
                            spdxLicense = "LicenseRef-detected3",
                            location = TextLocation(path = "file3", startLine = 1, endLine = 2)
                        )
                    ),
                    copyrightFindings = emptySet(),
                    snippetFindings = emptySet(),
                    issues = listOf(issue)
                ),
                additionalData = mapOf("data-1" to "value-1")
            )

            val scannerRun = ScannerRun(
                id = 1L,
                scannerJobId = 1L,
                startTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                endTime = Instant.fromEpochSeconds(TIME_STAMP_SECONDS),
                environment = environment,
                config = scannerConfiguration,
                provenances = setOf(provenanceResolutionResult),
                scanResults = setOf(scanResult),
                issues = emptyMap(),
                scanners = mapOf(pkgIdentifier to setOf(scanResult.scanner.name, "TestScanner"))
            )

            val pathExclude = PathExclude(
                pattern = "excluded/**",
                reason = "EXAMPLE_OF",
                comment = "Test path exclude."
            )

            val licenseFindingCuration = LicenseFindingCuration(
                path = "file1",
                startLines = listOf(1),
                lineCount = 2,
                detectedLicense = "LicenseRef-detected1",
                concludedLicense = "LicenseRef-detected1-concluded",
                reason = LicenseFindingCurationReason.INCORRECT,
                comment = "Test license finding curation."
            )

            val spdxLicenseChoice = SpdxLicenseChoice(
                given = "LicenseRef-a OR LicenseRef-b",
                choice = "LicenseRef-b",
                comment = "Test license choice."
            )

            val repositoryConfig = RepositoryConfiguration(
                id = 1L,
                ortRunId = ortRun.id,
                analyzerConfig = RepositoryAnalyzerConfiguration(
                    allowDynamicVersions = true,
                    enabledPackageManagers = listOf("Gradle", "Maven"),
                    disabledPackageManagers = listOf("NPM"),
                    packageManagers = mapOf("Gradle" to PackageManagerConfiguration(listOf("Maven"))),
                    skipExcluded = true
                ),
                excludes = Excludes(
                    paths = listOf(pathExclude),
                    scopes = listOf(ScopeExclude("test", "TEST_DEPENDENCY_OF", "Test scope exclude."))
                ),
                resolutions = Resolutions(
                    issues = listOf(
                        IssueResolution(
                            message = issue.message,
                            reason = IssueResolutionReason.SCANNER_ISSUE,
                            comment = "Test issue resolution.",
                            source = ResolutionSource.REPOSITORY_FILE
                        ),
                        IssueResolution(
                            message = providerIssue.message,
                            reason = IssueResolutionReason.SCANNER_ISSUE,
                            comment = "Test provider issue resolution.",
                            source = ResolutionSource.REPOSITORY_FILE
                        )
                    ),
                    ruleViolations = listOf(
                        RuleViolationResolution(
                            message = ".*",
                            reason = RuleViolationResolutionReason.EXAMPLE_OF_EXCEPTION,
                            comment = "Test rule violation resolution.",
                            source = ResolutionSource.REPOSITORY_FILE
                        )
                    ),
                    vulnerabilities = listOf(
                        VulnerabilityResolution(
                            externalId = vulnerability.externalId,
                            reason = VulnerabilityResolutionReason.INEFFECTIVE_VULNERABILITY,
                            comment = "Test vulnerability resolution.",
                            source = ResolutionSource.REPOSITORY_FILE
                        )
                    )
                ),
                curations = Curations(
                    packages = listOf(packageCuration),
                    licenseFindings = listOf(licenseFindingCuration)
                ),
                packageConfigurations = listOf(
                    PackageConfiguration(
                        id = pkgIdentifier,
                        sourceArtifactUrl = OrtTestData.PKG_CURATED_SOURCE_ARTIFACT_URL,
                        pathExcludes = listOf(pathExclude),
                        licenseFindingCurations = listOf(licenseFindingCuration)
                    )
                ),
                licenseChoices = LicenseChoices(
                    repositoryLicenseChoices = listOf(spdxLicenseChoice),
                    packageLicenseChoices = listOf(
                        PackageLicenseChoice(
                            identifier = pkgIdentifier,
                            licenseChoices = listOf(spdxLicenseChoice)
                        )
                    )
                ),
                provenanceSnippetChoices = listOf(
                    ProvenanceSnippetChoices(
                        provenance = Provenance("https://example.org/provenance-url"),
                        choices = listOf(
                            SnippetChoice(
                                Given(TextLocation("source.txt", 1, 10)),
                                Choice(
                                    "pkg:github/package-url/purl-spec@244fd47e07d1004",
                                    SnippetChoiceReason.ORIGINAL_FINDING,
                                    "A comment"
                                )
                            )
                        )
                    )
                )
            )

            val resolvedConfiguration = ResolvedConfiguration(
                packageConfigurations = listOf(
                    PackageConfiguration(
                        id = pkgIdentifier,
                        sourceArtifactUrl = OrtTestData.PKG_CURATED_SOURCE_ARTIFACT_URL,
                        pathExcludes = listOf(pathExclude),
                        licenseFindingCurations = listOf(licenseFindingCuration)
                    )
                ),
                packageCurations = listOf(
                    ResolvedPackageCurations(
                        provider = PackageCurationProviderConfig(name = "RepositoryConfiguration"),
                        curations = listOf(packageCuration)
                    )
                ),
                resolutions = Resolutions(
                    issues = listOf(
                        IssueResolution(
                            message = issue.message,
                            reason = IssueResolutionReason.CANT_FIX_ISSUE,
                            comment = "Test issue resolution.",
                            source = ResolutionSource.REPOSITORY_FILE
                        ),
                        IssueResolution(
                            message = providerIssue.message,
                            reason = IssueResolutionReason.CANT_FIX_ISSUE,
                            comment = "Test provider issue resolution.",
                            source = ResolutionSource.REPOSITORY_FILE
                        )
                    ),
                    ruleViolations = listOf(
                        RuleViolationResolution(
                            message = ".*",
                            reason = RuleViolationResolutionReason.CANT_FIX_EXCEPTION,
                            comment = "Test rule violation resolution.",
                            source = ResolutionSource.REPOSITORY_FILE
                        )
                    ),
                    vulnerabilities = listOf(
                        VulnerabilityResolution(
                            externalId = vulnerability.externalId,
                            reason = VulnerabilityResolutionReason.CANT_FIX_VULNERABILITY,
                            comment = "Test vulnerability resolution.",
                            source = ResolutionSource.REPOSITORY_FILE
                        )
                    )
                )
            )

            val mappedOrtResult = ortRun.mapToOrt(
                repository = repository.mapToOrt(
                    revision = ortRun.revision,
                    repositoryConfig = repositoryConfig.mapToOrt()
                ),
                analyzerRun = analyzerRun.mapToOrt(),
                advisorRun = advisorRun.mapToOrt(),
                scannerRun = scannerRun.mapToOrt(),
                resolvedConfiguration = resolvedConfiguration.mapToOrt()
            )

            mappedOrtResult shouldBe OrtTestData.result
        }

        "map an undefined VcsInfo to ORT's VcsInfo.EMPTY" {
            val vcsInfo = VcsInfo(RepositoryType.UNKNOWN, "", "", "")

            val ortVcsInfo = vcsInfo.mapToOrt()

            ortVcsInfo shouldBe org.ossreviewtoolkit.model.VcsInfo.EMPTY
        }

        "map the concluded license of packages in both directions" {
            val concludedLicense = "Apache-2.0 OR MIT"

            val ortPackage = createPackage(publishedAt = null).copy(concludedLicense = concludedLicense).mapToOrt()

            ortPackage.concludedLicense shouldBe concludedLicense.toSpdx()
            ortPackage.mapToModel().concludedLicense shouldBe concludedLicense
        }

        "map the labels of packages in both directions" {
            val labels = mapOf("key1" to "value1", "key2" to "value2")

            val ortPackage = createPackage(publishedAt = null).copy(labels = labels).mapToOrt()

            ortPackage.labels shouldBe labels
            ortPackage.mapToModel().labels shouldBe labels
        }

        "map the publication date of packages in both directions" {
            val publishedAt = Instant.parse("2024-05-06T07:08:09.123456Z")

            val ortPackage = createPackage(publishedAt).mapToOrt()

            ortPackage.publishedAt shouldBe publishedAt.toJavaInstant()
            ortPackage.mapToModel().publishedAt shouldBe publishedAt
        }

        "map an unknown publication date of packages in both directions" {
            val ortPackage = createPackage(publishedAt = null).mapToOrt()

            ortPackage.publishedAt should beNull()
            ortPackage.mapToModel().publishedAt should beNull()
        }

        "keep the publication date of packages when applying an unrelated curation" {
            val publishedAt = Instant.parse("2024-05-06T07:08:09.123456Z")
            val pkg = createPackage(publishedAt)
            val curation = PackageCuration(
                id = pkg.identifier,
                data = PackageCurationData(description = "Curated description")
            )

            val curatedPackage = curation.mapToOrt().apply(OrtCuratedPackage(pkg.mapToOrt())).metadata.mapToModel()

            curatedPackage.description shouldBe "Curated description"
            curatedPackage.publishedAt shouldBe publishedAt
        }
    }

    "VcsType" should {
        "be mapped to a known RepositoryType" {
            val vcsTypes = listOf(VcsType.GIT, VcsType.GIT_REPO, VcsType.MERCURIAL, VcsType.SUBVERSION, VcsType.UNKNOWN)
            val repositoryTypes = listOf(
                RepositoryType.GIT,
                RepositoryType.GIT_REPO,
                RepositoryType.MERCURIAL,
                RepositoryType.SUBVERSION,
                RepositoryType.UNKNOWN
            )

            vcsTypes.zip(repositoryTypes).forAll { (vcsType, repositoryType) ->
                vcsType.mapToModel() shouldBe repositoryType
            }
        }

        "be mapped to a custom RepositoryType" {
            val name = "http"
            val vcsType = VcsType.forName(name)

            val repositoryType = vcsType.mapToModel()

            repositoryType.name shouldBe name
        }
    }
})

private fun createPackage(publishedAt: Instant?) = Package(
    identifier = Identifier("Maven", "com.example", "package", "1.0"),
    purl = "pkg:maven/com.example/package@1.0",
    authors = emptySet(),
    declaredLicenses = emptySet(),
    processedDeclaredLicense = ProcessedDeclaredLicense(null, emptyMap(), emptySet()),
    description = "Example description",
    homepageUrl = "https://example.org/package",
    binaryArtifact = RemoteArtifact("", "", ""),
    sourceArtifact = RemoteArtifact("", "", ""),
    publishedAt = publishedAt,
    vcs = VcsInfo(RepositoryType.UNKNOWN, "", "", ""),
    vcsProcessed = VcsInfo(RepositoryType.UNKNOWN, "", "", "")
)
