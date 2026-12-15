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
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.model.runs.AppliedLicenseChoice
import org.eclipse.apoapsis.ortserver.model.runs.LicenseChoiceSource
import org.eclipse.apoapsis.ortserver.model.runs.NotChosenLicense
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFinding
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.model.runs.repository.SpdxLicenseChoice

import org.ossreviewtoolkit.model.AnalyzerResult
import org.ossreviewtoolkit.model.AnalyzerRun
import org.ossreviewtoolkit.model.ArtifactProvenance
import org.ossreviewtoolkit.model.CopyrightFinding
import org.ossreviewtoolkit.model.Hash
import org.ossreviewtoolkit.model.Identifier
import org.ossreviewtoolkit.model.KnownProvenance
import org.ossreviewtoolkit.model.LicenseFinding
import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.Package
import org.ossreviewtoolkit.model.Project
import org.ossreviewtoolkit.model.ProvenanceResolutionResult
import org.ossreviewtoolkit.model.RemoteArtifact
import org.ossreviewtoolkit.model.Repository
import org.ossreviewtoolkit.model.RepositoryProvenance
import org.ossreviewtoolkit.model.ResolvedConfiguration
import org.ossreviewtoolkit.model.ScanResult
import org.ossreviewtoolkit.model.ScanSummary
import org.ossreviewtoolkit.model.ScannerDetails
import org.ossreviewtoolkit.model.ScannerRun
import org.ossreviewtoolkit.model.TextLocation
import org.ossreviewtoolkit.model.VcsInfo
import org.ossreviewtoolkit.model.VcsType
import org.ossreviewtoolkit.model.config.CopyrightGarbage
import org.ossreviewtoolkit.model.config.Curations
import org.ossreviewtoolkit.model.config.Excludes
import org.ossreviewtoolkit.model.config.LicenseFindingCuration
import org.ossreviewtoolkit.model.config.LicenseFindingCurationReason
import org.ossreviewtoolkit.model.config.PackageConfiguration
import org.ossreviewtoolkit.model.config.PathExclude
import org.ossreviewtoolkit.model.config.PathExcludeReason
import org.ossreviewtoolkit.model.config.RepositoryConfiguration
import org.ossreviewtoolkit.model.licenses.DefaultLicenseInfoProvider
import org.ossreviewtoolkit.model.licenses.LicenseInfoResolver
import org.ossreviewtoolkit.utils.spdxexpression.toSpdx

class ResolvedFindingMappingsTest : WordSpec({
    "resolveFindingConfigurations" should {
        "return nothing for findings the configuration does not apply to" {
            val scan = Scan(licenses = listOf(license("MIT", "LICENSE")))

            resolve(createOrtResult(scan), scan) should beEmpty()
        }

        "return the curation applied to a license finding" {
            val scan = Scan(licenses = listOf(license("MIT", "src/a.c"), license("MIT", "src/b.c")))
            val curation = curation("src/a.c", "Apache-2.0 OR MIT")

            resolve(createOrtResult(scan, curations = listOf(curation)), scan) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    licenseFindingCurations = mapOf(licenseFinding("src/a.c", 1) to curation.mapToModel())
                )
            )
        }

        "only return the first curation that matches a license finding" {
            val scan = Scan(licenses = listOf(license("MIT", "src/a.c")))
            val curation = curation("src/a.c", "Apache-2.0")
            val otherCuration = curation("src/**", "BSD-3-Clause")

            resolve(createOrtResult(scan, curations = listOf(curation, otherCuration)), scan) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    licenseFindingCurations = mapOf(licenseFinding("src/a.c", 1) to curation.mapToModel())
                )
            )
        }

        "return the curation of all license findings that are curated to the same finding" {
            val scan = Scan(
                licenses = listOf(license("MIT", "src/a.c"), license("BSD-3-Clause", "src/a.c")),
                copyrights = listOf(copyright("src/a.c"))
            )
            val curation = curation("src/a.c", "Apache-2.0")

            resolve(createOrtResult(scan, curations = listOf(curation)), scan) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    licenseFindingCurations = mapOf(
                        licenseFinding("src/a.c", 1) to curation.mapToModel(),
                        licenseFinding("src/a.c", 2) to curation.mapToModel()
                    ),
                    copyrightFindingMatches = mapOf(
                        copyrightFinding("src/a.c", 1) to
                            setOf(licenseFinding("src/a.c", 1), licenseFinding("src/a.c", 2))
                    )
                )
            )
        }

        "match a copyright finding to an unchanged license finding that equals a curated finding" {
            val scan = Scan(
                licenses = listOf(license("MIT", "src/a.c"), license("Apache-2.0", "src/a.c")),
                copyrights = listOf(copyright("src/a.c"))
            )
            val curation = curation("src/a.c", "Apache-2.0", detectedLicense = "MIT")

            resolve(createOrtResult(scan, curations = listOf(curation)), scan) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    licenseFindingCurations = mapOf(licenseFinding("src/a.c", 1) to curation.mapToModel()),
                    copyrightFindingMatches = mapOf(
                        copyrightFinding("src/a.c", 1) to
                            setOf(licenseFinding("src/a.c", 1), licenseFinding("src/a.c", 2))
                    )
                )
            )
        }

        "return the curation of a removed license finding and not match copyright findings to it" {
            val scan = Scan(licenses = listOf(license("MIT", "src/a.c")), copyrights = listOf(copyright("src/a.c")))
            val curation = curation("src/a.c", "NONE")

            resolve(createOrtResult(scan, curations = listOf(curation)), scan) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    licenseFindingCurations = mapOf(licenseFinding("src/a.c", 1) to curation.mapToModel())
                )
            )
        }

        "return the path excludes matching the files of the findings" {
            val scan = Scan(
                licenses = listOf(license("MIT", "src/a.c"), license("MIT", "test/a.c"), license("MIT", "test/b.c")),
                copyrights = listOf(copyright("test/c.c"))
            )
            val testExclude = PathExclude("test/**", PathExcludeReason.TEST_OF, "Tests.")
            val fileExclude = PathExclude("**/a.c", PathExcludeReason.OTHER)
            val curation = curation("test/b.c", "NONE")

            val ortResult = createOrtResult(
                scan,
                curations = listOf(curation),
                pathExcludes = listOf(testExclude, fileExclude)
            )

            resolve(ortResult, scan) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    licenseFindingCurations = mapOf(licenseFinding("test/b.c", 3) to curation.mapToModel()),
                    pathExcludes = mapOf(
                        "src/a.c" to setOf(fileExclude.mapToModel()),
                        "test/a.c" to setOf(testExclude.mapToModel(), fileExclude.mapToModel()),
                        "test/b.c" to setOf(testExclude.mapToModel()),
                        "test/c.c" to setOf(testExclude.mapToModel())
                    )
                )
            )
        }

        "return the license findings that copyright findings are matched to" {
            val scan = Scan(
                licenses = listOf(
                    license("MIT", "src/a.c", 1, 2),
                    license("BSD-3-Clause", "src/a.c", 50, 60),
                    license("Apache-2.0", "src/b.c", 50, 60)
                ),
                copyrights = listOf(
                    copyright("src/a.c", 3),
                    copyright("src/a.c", 30),
                    copyright("src/b.c", 1),
                    copyright("src/c.c", 1)
                )
            )

            resolve(createOrtResult(scan), scan) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    copyrightFindingMatches = mapOf(
                        copyrightFinding("src/a.c", 1) to setOf(licenseFinding("src/a.c", 1)),
                        copyrightFinding("src/b.c", 3) to setOf(licenseFinding("src/b.c", 3))
                    )
                )
            )
        }

        "match otherwise unmatched copyright findings to the license findings of a root license file" {
            val scan = Scan(
                licenses = listOf(license("MIT", "LICENSE"), license("Apache-2.0", "src/a.c")),
                copyrights = listOf(copyright("src/a.c"), copyright("src/b.c"))
            )

            resolve(createOrtResult(scan), scan) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    copyrightFindingMatches = mapOf(
                        copyrightFinding("src/a.c", 1) to setOf(licenseFinding("src/a.c", 2)),
                        copyrightFinding("src/b.c", 2) to setOf(licenseFinding("LICENSE", 1))
                    )
                )
            )
        }

        "return the copyright garbage and not match it to license findings" {
            val scan = Scan(
                licenses = listOf(license("MIT", "src/a.c")),
                copyrights = listOf(
                    copyright("src/a.c", statement = "Copyright (C) Example"),
                    copyright("src/a.c", statement = "Copyright notice"),
                    copyright("src/a.c", statement = "Copyright 123")
                )
            )
            val garbage = CopyrightGarbage(items = sortedSetOf("Copyright notice"), patterns = setOf("Copyright \\d+"))

            resolve(createOrtResult(scan), scan, copyrightGarbage = garbage) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    copyrightFindingMatches = mapOf(
                        copyrightFinding("src/a.c", 1) to setOf(licenseFinding("src/a.c", 1))
                    ),
                    garbageCopyrightFindings = setOf(copyrightFinding("src/a.c", 2), copyrightFinding("src/a.c", 3))
                )
            )
        }

        "treat equal findings of different scanners the same" {
            val scan = Scan(licenses = listOf(license("MIT", "src/a.c")), copyrights = listOf(copyright("src/a.c")))
            val curation = curation("src/a.c", "Apache-2.0")
            val ortResult = createOrtResult(scan, curations = listOf(curation), scanners = listOf("A", "B"))

            val file = ResolvedFileFindings(
                identifier = pkgId.mapToModel(),
                path = "src/a.c",
                licenseFindings = mapOf(
                    1L to scan.licenses.single().mapToModel(),
                    2L to scan.licenses.single().mapToModel()
                ),
                copyrightFindings = mapOf(
                    101L to scan.copyrights.single().mapToModel(),
                    102L to scan.copyrights.single().mapToModel()
                )
            )

            resolve(ortResult, listOf(file)) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = pkgId.mapToModel(),
                    licenseFindingCurations = mapOf(
                        licenseFinding("src/a.c", 1) to curation.mapToModel(),
                        licenseFinding("src/a.c", 2) to curation.mapToModel()
                    ),
                    copyrightFindingMatches = mapOf(
                        copyrightFinding("src/a.c", 1) to
                            setOf(licenseFinding("src/a.c", 1), licenseFinding("src/a.c", 2)),
                        copyrightFinding("src/a.c", 2) to
                            setOf(licenseFinding("src/a.c", 1), licenseFinding("src/a.c", 2))
                    )
                )
            )
        }

        "ignore findings that are not stored" {
            val scan = Scan(licenses = listOf(license("MIT", "src/a.c")), copyrights = listOf(copyright("src/a.c")))
            val curation = curation("src/a.c", "Apache-2.0")
            val storedScan = Scan(licenses = listOf(license("MIT", "src/b.c")))

            resolve(createOrtResult(scan, curations = listOf(curation)), storedScan) should beEmpty()
        }

        "apply the repository configuration to the findings of a project" {
            val scan = Scan(
                licenses = listOf(license("MIT", "src/a.c"), license("MIT", "test/a.c")),
                copyrights = listOf(copyright("test/a.c"))
            )
            val curation = curation("src/a.c", "Apache-2.0")
            val pathExclude = PathExclude("test/**", PathExcludeReason.TEST_OF)

            val ortResult = createProjectOrtResult(
                scan,
                RepositoryConfiguration(
                    excludes = Excludes(paths = listOf(pathExclude)),
                    curations = Curations(licenseFindings = listOf(curation))
                )
            )

            resolve(ortResult, scan, identifier = projectId) should containExactly(
                ResolvedFindingConfigurations(
                    identifier = projectId.mapToModel(),
                    licenseFindingCurations = mapOf(licenseFinding("src/a.c", 1) to curation.mapToModel()),
                    pathExcludes = mapOf("test/a.c" to setOf(pathExclude.mapToModel())),
                    copyrightFindingMatches = mapOf(
                        copyrightFinding("test/a.c", 1) to setOf(licenseFinding("test/a.c", 2))
                    )
                )
            )
        }

        "return the not chosen licenses of packages with and without resolved files" {
            val scan = Scan(licenses = listOf(license("GPL-2.0-only OR MIT", "LICENSE")))
            val choice = choice("GPL-2.0-only OR MIT", "MIT")
            val notChosenLicense = NotChosenLicense("GPL-2.0-only", "GPL-2.0-only OR MIT", "MIT")

            val resolvedLicenses = listOf(pkgId, projectId).map {
                resolvedLicenses(detected = "GPL-2.0-only OR MIT", effective = "MIT", choice).copy(
                    identifier = it.mapToModel()
                )
            }

            resolve(createOrtResult(scan), scan, resolvedLicenses = resolvedLicenses) should containExactlyInAnyOrder(
                ResolvedFindingConfigurations(pkgId.mapToModel(), notChosenLicenses = setOf(notChosenLicense)),
                ResolvedFindingConfigurations(projectId.mapToModel(), notChosenLicenses = setOf(notChosenLicense))
            )
        }

        "be consistent with the license information resolved by ORT" {
            val scan = Scan(
                licenses = listOf(
                    license("MIT", "LICENSE", 1, 20),
                    license("MIT", "src/a.c", 1, 2),
                    license("BSD-3-Clause", "src/a.c", 1, 2),
                    license("GPL-2.0-only", "src/a.c", 50, 60),
                    license("Apache-2.0", "src/b.c", 1, 2),
                    license("MIT", "src/removed.c", 1, 2),
                    license("MIT", "test/a.c", 1, 2),
                    license("MIT", "test/removed.c", 1, 2)
                ),
                copyrights = listOf(
                    copyright("LICENSE", 1),
                    copyright("src/a.c", 3),
                    copyright("src/a.c", 30),
                    copyright("src/a.c", 55),
                    copyright("src/b.c", 1, statement = "Copyright notice"),
                    copyright("src/c.c", 1),
                    copyright("src/removed.c", 1),
                    copyright("test/a.c", 1),
                    copyright("test/b.c", 1, statement = "Copyright notice")
                )
            )

            val ortResult = createOrtResult(
                scan,
                curations = listOf(
                    curation("src/a.c", "Apache-2.0", startLines = listOf(1)),
                    curation("src/b.c", "Apache-2.0 OR MIT"),
                    curation("**/removed.c", "NONE")
                ),
                pathExcludes = listOf(PathExclude("test/**", PathExcludeReason.TEST_OF))
            )
            val garbage = CopyrightGarbage(items = sortedSetOf("Copyright notice"))

            val configurations = resolve(ortResult, scan, copyrightGarbage = garbage).single()

            val licenseInfo = LicenseInfoResolver(
                provider = DefaultLicenseInfoProvider(ortResult),
                copyrightGarbage = garbage,
                addAuthorsToCopyrights = false,
                archiver = null
            ).resolveLicenseInfo(pkgId)

            val locations = licenseInfo.licenses.flatMap { it.locations }
            val unmatchedCopyrights = licenseInfo.unmatchedCopyrights.values.flatten()

            // The curation of a location is the curation of one of the findings at this location.
            locations.forEach { location ->
                val curations = scan.licenseFindingsAt(location.location).mapNotNull {
                    configurations.licenseFindingCurations[it]
                }

                (location.appliedCuration?.mapToModel() in curations) shouldBe (location.appliedCuration != null)
            }

            // The path excludes of all locations and copyright findings are those of their files.
            val pathExcludes = locations.map { it.location.path to it.matchingPathExcludes } +
                (locations.flatMap { it.copyrights } + unmatchedCopyrights).map {
                    it.location.path to it.matchingPathExcludes
                }

            pathExcludes.forEach { (path, matchingPathExcludes) ->
                configurations.pathExcludes[path].orEmpty() shouldBe
                    matchingPathExcludes.mapTo(mutableSetOf()) { it.mapToModel() }
            }

            // Each copyright finding is matched to the license findings at the locations it is assigned to by ORT.
            val matches = locations.flatMap { location ->
                location.copyrights.flatMap { copyright ->
                    scan.licenseFindingsAt(location.location).map { scan.copyrightFinding(copyright.location) to it }
                }
            }.groupBy({ it.first }) { it.second }.mapValues { (_, findings) ->
                findings.filterTo(mutableSetOf()) {
                    configurations.licenseFindingCurations[it]?.concludedLicense != "NONE"
                }
            }

            configurations.copyrightFindingMatches shouldBe matches

            val garbageFindings = licenseInfo.copyrightGarbage.values.flatten()

            configurations.garbageCopyrightFindings shouldBe
                garbageFindings.mapTo(mutableSetOf()) { scan.copyrightFinding(it.location) }

            val unmatchedFindings = scan.files(pkgId).flatMap { file ->
                file.copyrightFindings.keys.map { ResolvedFinding(file.path, it) }
            } - configurations.copyrightFindingMatches.keys - configurations.garbageCopyrightFindings

            unmatchedFindings should containExactlyInAnyOrder(
                unmatchedCopyrights.map { scan.copyrightFinding(it.location) }
            )
        }
    }

    "getNotChosenLicenses" should {
        "return the licenses removed by a license choice for a sub-expression" {
            val licenses = resolvedLicenses(
                detected = "(Apache-2.0 OR GPL-2.0-only OR MIT) AND BSD-3-Clause",
                effective = "BSD-3-Clause AND MIT",
                choice("Apache-2.0 OR GPL-2.0-only OR MIT", "MIT")
            )

            licenses.getNotChosenLicenses() should containExactlyInAnyOrder(
                NotChosenLicense("Apache-2.0", "Apache-2.0 OR GPL-2.0-only OR MIT", "MIT"),
                NotChosenLicense("GPL-2.0-only", "Apache-2.0 OR GPL-2.0-only OR MIT", "MIT")
            )
        }

        "return the licenses removed by a license choice for the complete expression" {
            val licenses = resolvedLicenses(
                detected = "Apache-2.0 OR GPL-2.0-only OR MIT",
                effective = "MIT",
                choice(null, "MIT")
            )

            licenses.getNotChosenLicenses() should containExactlyInAnyOrder(
                NotChosenLicense("Apache-2.0", null, "MIT"),
                NotChosenLicense("GPL-2.0-only", null, "MIT")
            )
        }

        "assign the licenses to the license choice that removed them" {
            val licenses = resolvedLicenses(
                detected = "(Apache-2.0 OR MIT) AND (BSD-3-Clause OR GPL-2.0-only)",
                effective = "BSD-3-Clause AND MIT",
                choice("Apache-2.0 OR MIT", "MIT"),
                choice("BSD-3-Clause OR GPL-2.0-only", "BSD-3-Clause")
            )

            licenses.getNotChosenLicenses() should containExactlyInAnyOrder(
                NotChosenLicense("Apache-2.0", "Apache-2.0 OR MIT", "MIT"),
                NotChosenLicense("GPL-2.0-only", "BSD-3-Clause OR GPL-2.0-only", "BSD-3-Clause")
            )
        }

        "not return a license that is still part of the effective license" {
            val licenses = resolvedLicenses(
                detected = "(GPL-2.0-only OR MIT) AND GPL-2.0-only",
                effective = "GPL-2.0-only AND MIT",
                choice("GPL-2.0-only OR MIT", "MIT")
            )

            licenses.getNotChosenLicenses() should beEmpty()
        }

        "keep a license with an exception as a single license" {
            val licenses = resolvedLicenses(
                detected = "GPL-2.0-only WITH Classpath-exception-2.0 OR MIT",
                effective = "MIT",
                choice("GPL-2.0-only WITH Classpath-exception-2.0 OR MIT", "MIT")
            )

            licenses.getNotChosenLicenses() should containExactly(
                NotChosenLicense(
                    "GPL-2.0-only WITH Classpath-exception-2.0",
                    "GPL-2.0-only WITH Classpath-exception-2.0 OR MIT",
                    "MIT"
                )
            )
        }

        "use the declared and detected licenses if there is no concluded license" {
            val licenses = resolvedLicenses(
                detected = "GPL-2.0-only OR MIT",
                effective = "Apache-2.0 AND MIT",
                choice(null, "Apache-2.0 AND MIT")
            ).copy(declaredLicense = "Apache-2.0 OR BSD-3-Clause")

            licenses.getNotChosenLicenses() should containExactlyInAnyOrder(
                NotChosenLicense("BSD-3-Clause", null, "Apache-2.0 AND MIT"),
                NotChosenLicense("GPL-2.0-only", null, "Apache-2.0 AND MIT")
            )
        }

        "only use the concluded license if there is one" {
            val licenses = resolvedLicenses(
                detected = "GPL-2.0-only OR MIT",
                effective = "MIT",
                choice(null, "MIT")
            ).copy(concludedLicense = "Apache-2.0 OR MIT")

            licenses.getNotChosenLicenses() should containExactly(NotChosenLicense("Apache-2.0", null, "MIT"))
        }

        "return nothing if no license choices were applied" {
            resolvedLicenses(detected = "GPL-2.0-only OR MIT", effective = "GPL-2.0-only OR MIT")
                .getNotChosenLicenses() should beEmpty()
        }

        "return nothing if the effective license was not determined" {
            resolvedLicenses(detected = "GPL-2.0-only OR MIT", effective = null, choice(null, "MIT"))
                .getNotChosenLicenses() should beEmpty()
        }
    }
})

private val pkgId = Identifier("Maven:com.example:package:1.0")
private val sourceArtifact = RemoteArtifact("https://example.org/package-1.0-sources.jar", Hash.NONE)

private val projectId = Identifier("Gradle:com.example:project:1.0")
private const val PROJECT_REVISION = "0123456789abcdef0123456789abcdef01234567"
private val projectVcs = VcsInfo(VcsType.GIT, "https://example.org/project.git", PROJECT_REVISION)

/** The first ID of the stored copyright findings of a [Scan]. */
private const val COPYRIGHT_ID_OFFSET = 100L

/**
 * The findings of a scan of a package or project. The stored license findings have the IDs 1, 2, and so on in the
 * order of the [licenses], and the stored copyright findings the IDs 101, 102, and so on in the order of the
 * [copyrights].
 */
private class Scan(
    val licenses: List<LicenseFinding> = emptyList(),
    val copyrights: List<CopyrightFinding> = emptyList()
) {
    /** Return the resolved files with the stored findings for the package or project with the given [id]. */
    fun files(id: Identifier): List<ResolvedFileFindings> {
        val licenseFindings = licenses.withIndex().groupBy { it.value.location.path }
        val copyrightFindings = copyrights.withIndex().groupBy { it.value.location.path }

        return (licenseFindings.keys + copyrightFindings.keys).map { path ->
            ResolvedFileFindings(
                identifier = id.mapToModel(),
                path = path,
                licenseFindings = licenseFindings[path].orEmpty().associate { it.index + 1L to it.value.mapToModel() },
                copyrightFindings = copyrightFindings[path].orEmpty().associate {
                    it.index + 1L + COPYRIGHT_ID_OFFSET to it.value.mapToModel()
                }
            )
        }
    }

    /** Return the stored license findings at the given [location]. */
    fun licenseFindingsAt(location: TextLocation): List<ResolvedFinding> =
        licenses.withIndex().filter { it.value.location == location }
            .map { licenseFinding(location.path, it.index + 1) }

    /** Return the stored copyright finding at the given [location]. */
    fun copyrightFinding(location: TextLocation): ResolvedFinding =
        copyrightFinding(location.path, copyrights.indexOfFirst { it.location == location } + 1)
}

private fun license(license: String, path: String, startLine: Int = 1, endLine: Int = 2) =
    LicenseFinding(license, TextLocation(path, startLine, endLine), 100f)

private fun copyright(path: String, line: Int = 1, statement: String = "Copyright (C) Example") =
    CopyrightFinding(statement, TextLocation(path, line, line))

private fun curation(
    path: String,
    concludedLicense: String,
    detectedLicense: String? = null,
    startLines: List<Int> = emptyList()
) = LicenseFindingCuration(
    path = path,
    startLines = startLines,
    detectedLicense = detectedLicense?.toSpdx(),
    concludedLicense = concludedLicense.toSpdx(),
    reason = LicenseFindingCurationReason.INCORRECT,
    comment = "A comment."
)

/** Return the stored license finding with the given [id] in the file with the given [path]. */
private fun licenseFinding(path: String, id: Int) = ResolvedFinding(path, id.toLong())

/** Return the stored copyright finding with the given [index], starting at 1, in the file with the given [path]. */
private fun copyrightFinding(path: String, index: Int) = ResolvedFinding(path, index + COPYRIGHT_ID_OFFSET)

private fun choice(given: String?, choice: String) =
    AppliedLicenseChoice(SpdxLicenseChoice(given, choice), LicenseChoiceSource.REPOSITORY)

private fun resolvedLicenses(detected: String, effective: String?, vararg choices: AppliedLicenseChoice) =
    ResolvedLicenses(
        identifier = pkgId.mapToModel(),
        concludedLicense = null,
        declaredLicense = null,
        detectedLicense = detected,
        effectiveLicense = effective,
        appliedLicenseChoices = choices.asList()
    )

private fun createScannerRun(id: Identifier, provenance: KnownProvenance, scan: Scan, scanners: List<String>) =
    ScannerRun.EMPTY.copy(
        provenances = setOf(ProvenanceResolutionResult(id, packageProvenance = provenance)),
        scanResults = scanners.mapTo(mutableSetOf()) { scanner ->
            ScanResult(
                provenance = provenance,
                scanner = ScannerDetails(scanner, "1.0", ""),
                summary = ScanSummary.EMPTY.copy(
                    licenseFindings = scan.licenses.toSet(),
                    copyrightFindings = scan.copyrights.toSet()
                )
            )
        },
        scanners = mapOf(id to scanners.toSet())
    )

/**
 * Create an [OrtResult] with a package that has scan results of the given [scanners] with the findings of the [scan]
 * for its source artifact, and a package configuration with the given [curations] and [pathExcludes].
 */
private fun createOrtResult(
    scan: Scan,
    curations: List<LicenseFindingCuration> = emptyList(),
    pathExcludes: List<PathExclude> = emptyList(),
    scanners: List<String> = listOf("scanner")
) = OrtResult.EMPTY.copy(
    repository = Repository.EMPTY.copy(vcs = projectVcs, vcsProcessed = projectVcs),
    analyzer = AnalyzerRun.EMPTY.copy(
        result = AnalyzerResult.EMPTY.copy(
            packages = setOf(Package.EMPTY.copy(id = pkgId, sourceArtifact = sourceArtifact))
        )
    ),
    scanner = createScannerRun(pkgId, ArtifactProvenance(sourceArtifact), scan, scanners),
    resolvedConfiguration = ResolvedConfiguration(
        packageConfigurations = listOf(
            PackageConfiguration(
                id = pkgId,
                sourceArtifactUrl = sourceArtifact.url,
                pathExcludes = pathExcludes,
                licenseFindingCurations = curations
            )
        )
    )
)

/**
 * Create an [OrtResult] with a project that has a scan result with the findings of the [scan] for its repository,
 * which has the given [repositoryConfig].
 */
private fun createProjectOrtResult(scan: Scan, repositoryConfig: RepositoryConfiguration) =
    OrtResult.EMPTY.copy(
        repository = Repository.EMPTY.copy(vcs = projectVcs, vcsProcessed = projectVcs, config = repositoryConfig),
        analyzer = AnalyzerRun.EMPTY.copy(
            result = AnalyzerResult.EMPTY.copy(
                projects = setOf(Project.EMPTY.copy(id = projectId, vcsProcessed = projectVcs))
            )
        ),
        scanner = createScannerRun(
            projectId,
            RepositoryProvenance(projectVcs, PROJECT_REVISION),
            scan,
            listOf("scanner")
        )
    )

private fun resolve(
    ortResult: OrtResult,
    scan: Scan,
    identifier: Identifier = pkgId,
    copyrightGarbage: CopyrightGarbage = CopyrightGarbage(),
    resolvedLicenses: List<ResolvedLicenses> = emptyList()
) = resolve(ortResult, scan.files(identifier), copyrightGarbage, resolvedLicenses)

private fun resolve(
    ortResult: OrtResult,
    files: List<ResolvedFileFindings>,
    copyrightGarbage: CopyrightGarbage = CopyrightGarbage(),
    resolvedLicenses: List<ResolvedLicenses> = emptyList()
) = resolveFindingConfigurations(DefaultLicenseInfoProvider(ortResult), copyrightGarbage, files, resolvedLicenses)
