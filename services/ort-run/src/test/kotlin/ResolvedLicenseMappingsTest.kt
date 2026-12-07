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
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

import org.eclipse.apoapsis.ortserver.model.Severity
import org.eclipse.apoapsis.ortserver.model.runs.AppliedLicenseChoice
import org.eclipse.apoapsis.ortserver.model.runs.LicenseChoiceSource
import org.eclipse.apoapsis.ortserver.model.runs.repository.SpdxLicenseChoice as ModelSpdxLicenseChoice

import org.ossreviewtoolkit.model.AnalyzerResult
import org.ossreviewtoolkit.model.AnalyzerRun
import org.ossreviewtoolkit.model.ArtifactProvenance
import org.ossreviewtoolkit.model.Hash
import org.ossreviewtoolkit.model.Identifier
import org.ossreviewtoolkit.model.LicenseFinding
import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.Package
import org.ossreviewtoolkit.model.Project
import org.ossreviewtoolkit.model.ProvenanceResolutionResult
import org.ossreviewtoolkit.model.RemoteArtifact
import org.ossreviewtoolkit.model.ResolvedConfiguration
import org.ossreviewtoolkit.model.ScanResult
import org.ossreviewtoolkit.model.ScanSummary
import org.ossreviewtoolkit.model.ScannerDetails
import org.ossreviewtoolkit.model.ScannerRun
import org.ossreviewtoolkit.model.TextLocation
import org.ossreviewtoolkit.model.config.CopyrightGarbage
import org.ossreviewtoolkit.model.config.LicenseChoices
import org.ossreviewtoolkit.model.config.LicenseFindingCuration
import org.ossreviewtoolkit.model.config.LicenseFindingCurationReason
import org.ossreviewtoolkit.model.config.PackageConfiguration
import org.ossreviewtoolkit.model.config.PackageLicenseChoice
import org.ossreviewtoolkit.model.config.PathExclude
import org.ossreviewtoolkit.model.config.PathExcludeReason
import org.ossreviewtoolkit.model.licenses.DefaultLicenseInfoProvider
import org.ossreviewtoolkit.model.licenses.LicenseInfoResolver
import org.ossreviewtoolkit.utils.ort.DeclaredLicenseProcessor
import org.ossreviewtoolkit.utils.spdxexpression.SpdxLicenseChoice
import org.ossreviewtoolkit.utils.spdxexpression.toSpdx

class ResolvedLicenseMappingsTest : WordSpec({
    "resolvePackageLicenses" should {
        "use the declared licenses of a package without scan results" {
            val result = resolve(createOrtResult(createPackage(declaredLicenses = setOf("Apache-2.0"))))

            with(result.single()) {
                identifier shouldBe pkgId.mapToModel()
                concludedLicense should beNull()
                declaredLicense shouldBe "Apache-2.0"
                detectedLicense should beNull()
                effectiveLicense shouldBe "Apache-2.0"
                appliedLicenseChoices should beEmpty()
            }
        }

        "combine the declared and detected licenses" {
            val ortResult = createOrtResult(
                pkg = createPackage(declaredLicenses = setOf("Apache-2.0")),
                licenseFindings = setOf(LicenseFinding("MIT".toSpdx(), TextLocation("LICENSE", 1)))
            )

            with(resolve(ortResult).single()) {
                declaredLicense shouldBe "Apache-2.0"
                detectedLicense shouldBe "MIT"
                effectiveLicense shouldBe "Apache-2.0 AND MIT"
            }
        }

        "use the concluded license if there is one" {
            val ortResult = createOrtResult(
                pkg = createPackage(declaredLicenses = setOf("Apache-2.0"), concludedLicense = "BSD-3-Clause"),
                licenseFindings = setOf(LicenseFinding("MIT".toSpdx(), TextLocation("LICENSE", 1)))
            )

            with(resolve(ortResult).single()) {
                concludedLicense shouldBe "BSD-3-Clause"
                declaredLicense shouldBe "Apache-2.0"
                detectedLicense shouldBe "MIT"
                effectiveLicense shouldBe "BSD-3-Clause"
            }
        }

        "keep the operators of the license expressions of each source" {
            val ortResult = createOrtResult(
                pkg = createPackage(declaredLicenses = setOf("Apache-2.0 OR MIT")),
                licenseFindings = setOf(
                    LicenseFinding("MIT".toSpdx(), TextLocation("LICENSE", 1)),
                    LicenseFinding("MIT OR BSD-3-Clause".toSpdx(), TextLocation("src/main.c", 1))
                )
            )

            with(resolve(ortResult).single()) {
                declaredLicense shouldBe "Apache-2.0 OR MIT"
                detectedLicense shouldBe "(BSD-3-Clause OR MIT) AND MIT"
                effectiveLicense shouldBe "(Apache-2.0 OR MIT) AND (BSD-3-Clause OR MIT) AND MIT"
            }
        }

        "remove redundant licenses from the license expressions" {
            val ortResult = createOrtResult(
                pkg = createPackage(declaredLicenses = setOf("MIT"), concludedLicense = "MIT AND MIT"),
                licenseFindings = setOf(
                    LicenseFinding("MIT".toSpdx(), TextLocation("LICENSE", 1)),
                    LicenseFinding("MIT".toSpdx(), TextLocation("src/main.c", 1)),
                    LicenseFinding("Apache-2.0 AND MIT".toSpdx(), TextLocation("src/util.c", 1))
                )
            )

            with(resolve(ortResult).single()) {
                concludedLicense shouldBe "MIT"
                declaredLicense shouldBe "MIT"
                detectedLicense shouldBe "Apache-2.0 AND MIT"
                effectiveLicense shouldBe "MIT"
            }
        }

        "remove licenses that are only detected in paths excluded by a package configuration" {
            val ortResult = createOrtResult(
                pkg = createPackage(declaredLicenses = setOf("Apache-2.0")),
                licenseFindings = setOf(LicenseFinding("GPL-2.0-only".toSpdx(), TextLocation("test/data.txt", 1))),
                packageConfiguration = packageConfiguration.copy(
                    pathExcludes = listOf(PathExclude("test/**", PathExcludeReason.TEST_OF))
                )
            )

            with(resolve(ortResult).single()) {
                detectedLicense should beNull()
                effectiveLicense shouldBe "Apache-2.0"
            }
        }

        "apply the license finding curations of a package configuration" {
            val ortResult = createOrtResult(
                pkg = createPackage(declaredLicenses = setOf("Apache-2.0")),
                licenseFindings = setOf(LicenseFinding("GPL-2.0-only".toSpdx(), TextLocation("LICENSE", 1))),
                packageConfiguration = packageConfiguration.copy(
                    licenseFindingCurations = listOf(
                        LicenseFindingCuration(
                            path = "LICENSE",
                            detectedLicense = "GPL-2.0-only".toSpdx(),
                            concludedLicense = "MIT".toSpdx(),
                            reason = LicenseFindingCurationReason.INCORRECT
                        )
                    )
                )
            )

            with(resolve(ortResult).single()) {
                detectedLicense shouldBe "MIT"
                effectiveLicense shouldBe "Apache-2.0 AND MIT"
            }
        }

        "apply the package license choices before the repository license choices" {
            val packageChoice = SpdxLicenseChoice("Apache-2.0 OR MIT".toSpdx(), "MIT".toSpdx(), "Package choice.")
            val repositoryChoice = SpdxLicenseChoice("BSD-2-Clause OR BSD-3-Clause".toSpdx(), "BSD-3-Clause".toSpdx())
            val ortResult = createOrtResult(
                pkg = createPackage(declaredLicenses = setOf("(Apache-2.0 OR MIT) AND (BSD-2-Clause OR BSD-3-Clause)")),
                licenseChoices = LicenseChoices(
                    repositoryLicenseChoices = listOf(repositoryChoice),
                    packageLicenseChoices = listOf(PackageLicenseChoice(pkgId, listOf(packageChoice)))
                )
            )

            with(resolve(ortResult).single()) {
                effectiveLicense shouldBe "BSD-3-Clause AND MIT"
                appliedLicenseChoices should containExactly(
                    AppliedLicenseChoice(
                        ModelSpdxLicenseChoice("Apache-2.0 OR MIT", "MIT", "Package choice."),
                        LicenseChoiceSource.PACKAGE
                    ),
                    AppliedLicenseChoice(
                        ModelSpdxLicenseChoice("BSD-2-Clause OR BSD-3-Clause", "BSD-3-Clause"),
                        LicenseChoiceSource.REPOSITORY
                    )
                )
            }
        }

        "only record the license choices that were applied" {
            val ortResult = createOrtResult(
                pkg = createPackage(declaredLicenses = setOf("Apache-2.0 OR MIT")),
                licenseChoices = LicenseChoices(
                    repositoryLicenseChoices = listOf(
                        SpdxLicenseChoice("Apache-2.0 OR MIT".toSpdx(), "Apache-2.0".toSpdx()),
                        SpdxLicenseChoice("BSD-2-Clause OR BSD-3-Clause".toSpdx(), "BSD-3-Clause".toSpdx())
                    )
                )
            )

            with(resolve(ortResult).single()) {
                effectiveLicense shouldBe "Apache-2.0"
                appliedLicenseChoices.shouldBeSingleton {
                    it.licenseChoice.choice shouldBe "Apache-2.0"
                }
            }
        }

        "not determine the effective license if there are too many choices to apply the license choices" {
            // The license choice does not apply to the package, but ORT computes all valid choices of the license
            // expression whenever license choices are configured.
            val ortResult = createOrtResult(
                pkg = createPackage(),
                licenseFindings = manyChoicesFindings,
                licenseChoices = LicenseChoices(
                    repositoryLicenseChoices = listOf(
                        SpdxLicenseChoice("BSD-2-Clause OR BSD-3-Clause".toSpdx(), "BSD-3-Clause".toSpdx())
                    )
                )
            )

            val result = resolveWithIssues(ortResult)

            with(result.packageLicenses.single()) {
                detectedLicense shouldBe sortedManyChoices
                effectiveLicense should beNull()
                appliedLicenseChoices should beEmpty()
            }

            result.issues.shouldBeSingleton {
                it.source shouldBe ISSUE_SOURCE
                it.severity shouldBe Severity.WARNING
                it.identifier shouldBe pkgId.mapToModel()
                it.message shouldContain "effective license was not determined"
            }
        }

        "determine the effective license with many choices if there are no license choices" {
            val ortResult = createOrtResult(pkg = createPackage(), licenseFindings = manyChoicesFindings)
            val result = resolveWithIssues(ortResult)

            result.issues should beEmpty()

            with(result.packageLicenses.single()) {
                detectedLicense shouldBe sortedManyChoices
                effectiveLicense shouldBe sortedManyChoices
            }
        }

        "return no licenses for a package without licenses" {
            with(resolve(createOrtResult(createPackage())).single()) {
                concludedLicense should beNull()
                declaredLicense should beNull()
                detectedLicense should beNull()
                effectiveLicense should beNull()
                appliedLicenseChoices should beEmpty()
            }
        }

        "not resolve the licenses of projects" {
            val project = Project.EMPTY.copy(id = Identifier("Maven:com.example:project:1.0"))
            val ortResult = createOrtResult(createPackage(declaredLicenses = setOf("MIT")), projects = setOf(project))

            resolve(ortResult).map { it.identifier } should containExactly(pkgId.mapToModel())
        }
    }

    "normalizeLicense" should {
        "simplify and sort the expression" {
            normalizeLicense("(MIT OR Apache-2.0) AND MIT AND MIT".toSpdx()) shouldBe "(Apache-2.0 OR MIT) AND MIT"
        }

        "only sort an expression with too many choices to simplify it" {
            normalizeLicense("MIT AND $manyChoices".toSpdx()) shouldBe "$sortedManyChoices AND MIT"
        }
    }
})

/** A license expression with 2^20 choices, too many to compute them in reasonable time. */
private val manyChoices = (1..20).joinToString(" AND ") { "(LicenseRef-b$it OR LicenseRef-a$it)" }

/**
 * License findings in different files that combined offer the choices of [manyChoices]. They are used instead of a
 * declared license, as ORT's LicenseInfoResolver already computes all valid choices of a declared license.
 */
private val manyChoicesFindings = (1..20).mapTo(mutableSetOf()) {
    LicenseFinding("LicenseRef-b$it OR LicenseRef-a$it".toSpdx(), TextLocation("src/file$it.c", 1))
}

/** The sorted [manyChoices]. */
private val sortedManyChoices = (1..20).sortedBy { it.toString() }
    .joinToString(" AND ") { "(LicenseRef-a$it OR LicenseRef-b$it)" }

private val pkgId = Identifier("Maven:com.example:package:1.0")
private val sourceArtifact = RemoteArtifact("https://example.org/package-1.0-sources.jar", Hash.NONE)
private val packageConfiguration = PackageConfiguration(id = pkgId, sourceArtifactUrl = sourceArtifact.url)

private fun createPackage(declaredLicenses: Set<String> = emptySet(), concludedLicense: String? = null) =
    Package.EMPTY.copy(
        id = pkgId,
        sourceArtifact = sourceArtifact,
        declaredLicenses = declaredLicenses,
        declaredLicensesProcessed = DeclaredLicenseProcessor.process(declaredLicenses),
        concludedLicense = concludedLicense?.toSpdx()
    )

/**
 * Create an [OrtResult] with the given [pkg] and [projects]. If there are [licenseFindings], the package gets a scan
 * result with them for its source artifact.
 */
private fun createOrtResult(
    pkg: Package,
    projects: Set<Project> = emptySet(),
    licenseFindings: Set<LicenseFinding> = emptySet(),
    packageConfiguration: PackageConfiguration? = null,
    licenseChoices: LicenseChoices = LicenseChoices()
): OrtResult {
    val provenance = ArtifactProvenance(sourceArtifact)

    val scannerRun = ScannerRun.EMPTY.copy(
        provenances = setOf(ProvenanceResolutionResult(pkg.id, packageProvenance = provenance)),
        scanResults = setOf(
            ScanResult(
                provenance = provenance,
                scanner = ScannerDetails("scanner", "1.0", ""),
                summary = ScanSummary.EMPTY.copy(licenseFindings = licenseFindings)
            )
        ),
        scanners = mapOf(pkg.id to setOf("scanner"))
    ).takeIf { licenseFindings.isNotEmpty() }

    return OrtResult.EMPTY.copy(
        analyzer = AnalyzerRun.EMPTY.copy(
            result = AnalyzerResult.EMPTY.copy(projects = projects, packages = setOf(pkg))
        ),
        scanner = scannerRun,
        resolvedConfiguration = ResolvedConfiguration(
            licenseChoices = licenseChoices,
            packageConfigurations = listOfNotNull(packageConfiguration)
        )
    )
}

private const val ISSUE_SOURCE = "Test"

private fun resolve(ortResult: OrtResult) = resolveWithIssues(ortResult).packageLicenses

private fun resolveWithIssues(ortResult: OrtResult) =
    ortResult.resolvePackageLicenses(
        LicenseInfoResolver(
            provider = DefaultLicenseInfoProvider(ortResult),
            copyrightGarbage = CopyrightGarbage(),
            addAuthorsToCopyrights = true,
            archiver = null
        ),
        ISSUE_SOURCE
    )
