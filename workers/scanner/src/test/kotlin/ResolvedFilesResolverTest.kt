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

package org.eclipse.apoapsis.ortserver.workers.scanner

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.dao.queries.scannerrun.ScanResultFindings
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFileFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.CopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.KnownProvenance as ModelKnownProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel

import org.ossreviewtoolkit.model.ArtifactProvenance
import org.ossreviewtoolkit.model.FileList
import org.ossreviewtoolkit.model.Hash
import org.ossreviewtoolkit.model.HashAlgorithm
import org.ossreviewtoolkit.model.Identifier
import org.ossreviewtoolkit.model.Issue
import org.ossreviewtoolkit.model.KnownProvenance
import org.ossreviewtoolkit.model.ProvenanceResolutionResult
import org.ossreviewtoolkit.model.RemoteArtifact
import org.ossreviewtoolkit.model.RepositoryProvenance
import org.ossreviewtoolkit.model.ScannerDetails
import org.ossreviewtoolkit.model.ScannerRun
import org.ossreviewtoolkit.model.VcsInfo
import org.ossreviewtoolkit.model.VcsType
import org.ossreviewtoolkit.model.config.ScannerConfiguration

class ResolvedFilesResolverTest : WordSpec({
    "resolveFiles" should {
        "assign the findings of the repository to a package" {
            val provenance = repositoryProvenance("package")
            val findings = findings(
                provenance,
                1L to license("MIT", "LICENSE"),
                2L to license("Apache-2.0", "src/main.c"),
                copyrightFindings = mapOf(3L to copyright("LICENSE"), 4L to copyright("LICENSE", line = 2))
            )
            val scannerRun = scannerRun(ProvenanceResolutionResult(id, provenance))

            resolveFiles(scannerRun, listOf(findings)) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L), copyrightFindingIds = setOf(3L, 4L)),
                file("src/main.c", licenseFindingIds = setOf(2L))
            )
        }

        "assign the findings to a package with a tag revision" {
            val revision = "1111111111111111111111111111111111111111"
            val packageProvenance = RepositoryProvenance(vcsInfo("package", "v1.0.0"), revision)
            val findings = findings(repositoryProvenance("package", revision), 1L to license("MIT", "LICENSE"))
            val scannerRun = scannerRun(ProvenanceResolutionResult(id, packageProvenance))

            resolveFiles(scannerRun, listOf(findings)) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L))
            )
        }

        "assign the findings in the VCS path and the root license files to a package with a VCS path" {
            val provenance = repositoryProvenance("modules")
            val findings = findings(
                provenance,
                1L to license("Apache-2.0", "LICENSE"),
                2L to license("MIT", "module-a/src/a.c"),
                3L to license("GPL-2.0-only", "module-b/src/b.c"),
                copyrightFindings = mapOf(4L to copyright("module-a/src/a.c"), 5L to copyright("module-b/src/b.c"))
            )
            val scannerRun = scannerRun(
                ProvenanceResolutionResult(id, provenance.withPath("module-a")),
                ProvenanceResolutionResult(otherId, provenance.withPath("module-b"))
            )

            resolveFiles(scannerRun, listOf(findings)) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L)),
                file("module-a/src/a.c", licenseFindingIds = setOf(2L), copyrightFindingIds = setOf(4L)),
                file("LICENSE", licenseFindingIds = setOf(1L), identifier = otherId),
                file(
                    "module-b/src/b.c",
                    licenseFindingIds = setOf(3L),
                    copyrightFindingIds = setOf(5L),
                    identifier = otherId
                )
            )
        }

        "assign the findings of sub-repositories with the path of the sub-repository" {
            val provenance = repositoryProvenance("package")
            val subRepositoryProvenance = repositoryProvenance("lib")
            val nestedSubRepositoryProvenance = repositoryProvenance("nested")
            val findings = findings(provenance, 1L to license("MIT", "LICENSE"))
            val subRepositoryFindings = findings(
                subRepositoryProvenance,
                2L to license("Zlib", "zlib.h"),
                copyrightFindings = mapOf(3L to copyright("zlib.h"))
            )
            val nestedSubRepositoryFindings = findings(nestedSubRepositoryProvenance, 4L to license("ISC", "LICENSE"))
            val allFindings = listOf(findings, subRepositoryFindings, nestedSubRepositoryFindings)
            val scannerRun = scannerRun(
                ProvenanceResolutionResult(
                    id = id,
                    packageProvenance = provenance,
                    subRepositories = mapOf(
                        "vendor/lib" to subRepositoryProvenance.vcsInfo,
                        "vendor/lib/nested" to nestedSubRepositoryProvenance.vcsInfo
                    )
                )
            )

            resolveFiles(scannerRun, allFindings) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L)),
                file(
                    "vendor/lib/zlib.h",
                    licenseFindingIds = setOf(2L),
                    copyrightFindingIds = setOf(3L),
                    subRepositoryPath = "vendor/lib"
                ),
                file(
                    "vendor/lib/nested/LICENSE",
                    licenseFindingIds = setOf(4L),
                    subRepositoryPath = "vendor/lib/nested"
                )
            )
        }

        "not assign findings in paths matching the ignore patterns" {
            val provenance = repositoryProvenance("package")
            val findings = findings(
                provenance,
                1L to license("MIT", "LICENSE"),
                2L to license("Apache-2.0", "META-INF/DEPENDENCIES"),
                copyrightFindings = mapOf(3L to copyright("META-INF/DEPENDENCIES"))
            )
            val scannerRun = scannerRun(
                ProvenanceResolutionResult(id, provenance),
                ignorePatterns = listOf("**/META-INF/DEPENDENCIES")
            )

            resolveFiles(scannerRun, listOf(findings)) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L))
            )
        }

        "only assign the findings of the scanners used for a package or project" {
            val provenance = repositoryProvenance("package")
            val otherProvenance = repositoryProvenance("project")
            val allFindings = listOf(
                findings(provenance, 1L to license("MIT", "LICENSE")),
                findings(provenance, 2L to license("MIT", "LICENSE"), scanner = otherScanner),
                findings(otherProvenance, 3L to license("MIT", "LICENSE")),
                findings(otherProvenance, 4L to license("MIT", "LICENSE"), scanner = otherScanner)
            )
            val scannerRun = scannerRun(
                ProvenanceResolutionResult(id, provenance),
                ProvenanceResolutionResult(otherId, otherProvenance),
                scanners = mapOf(id to setOf(scanner.name), otherId to setOf(scanner.name, otherScanner.name))
            )

            resolveFiles(scannerRun, allFindings) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L)),
                file("LICENSE", licenseFindingIds = setOf(3L, 4L), identifier = otherId)
            )
        }

        "assign the findings with the scan results they come from" {
            val provenance = repositoryProvenance("package")
            val allFindings = listOf(
                findings(provenance, 1L to license("MIT", "LICENSE"), scanResultId = 10L),
                findings(
                    provenance,
                    2L to license("MIT", "LICENSE"),
                    copyrightFindings = mapOf(3L to copyright("LICENSE")),
                    scanner = otherScanner,
                    scanResultId = 20L
                )
            )
            val scannerRun = scannerRun(
                ProvenanceResolutionResult(id, provenance),
                scanners = mapOf(id to setOf(scanner.name, otherScanner.name))
            )

            resolveFiles(scannerRun, allFindings) should containExactlyInAnyOrder(
                file("LICENSE").copy(
                    licenseFindings = setOf(ResolvedFileFinding(1L, 10L), ResolvedFileFinding(2L, 20L)),
                    copyrightFindings = setOf(ResolvedFileFinding(3L, 20L))
                )
            )
        }

        "assign a finding of scan results that share a scan summary only once" {
            val provenance = repositoryProvenance("package")
            val sharedFindings = arrayOf(1L to license("MIT", "LICENSE"))
            val sharedCopyrightFindings = mapOf(2L to copyright("LICENSE"))
            val allFindings = listOf(
                findings(
                    provenance,
                    *sharedFindings,
                    copyrightFindings = sharedCopyrightFindings,
                    scanner = otherScanner,
                    scanResultId = 20L
                ),
                findings(provenance, *sharedFindings, copyrightFindings = sharedCopyrightFindings, scanResultId = 10L)
            )
            val scannerRun = scannerRun(
                ProvenanceResolutionResult(id, provenance),
                scanners = mapOf(id to setOf(scanner.name, otherScanner.name))
            )

            resolveFiles(scannerRun, allFindings) should containExactlyInAnyOrder(
                file("LICENSE").copy(
                    licenseFindings = setOf(ResolvedFileFinding(1L, 20L)),
                    copyrightFindings = setOf(ResolvedFileFinding(2L, 20L))
                )
            )
        }

        "assign the findings of an artifact with an uppercase hash" {
            val hash = Hash("ABCDEF7890ABCDEF7890ABCDEF7890ABCDEF7890", HashAlgorithm.SHA1)
            val provenance = ArtifactProvenance(RemoteArtifact("https://example.com/package.tar.gz", hash))
            val findings = findings(provenance, 1L to license("MIT", "LICENSE"))
            val scannerRun = scannerRun(ProvenanceResolutionResult(id, provenance))

            resolveFiles(scannerRun, listOf(findings)) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L))
            )
        }

        "set the checksums from the file list of the provenance of a file" {
            val provenance = repositoryProvenance("package")
            val subRepositoryProvenance = repositoryProvenance("lib")
            val allFindings = listOf(
                findings(provenance, 1L to license("MIT", "LICENSE"), 2L to license("MIT", "unlisted.c")),
                findings(subRepositoryProvenance, 3L to license("Zlib", "LICENSE"))
            )
            val scannerRun = scannerRun(
                ProvenanceResolutionResult(id, provenance, mapOf("vendor/lib" to subRepositoryProvenance.vcsInfo))
            )
            val fileLists = listOf(
                FileList(provenance, setOf(FileList.Entry("LICENSE", SHA1_ROOT, SHA1GIT_ROOT))),
                FileList(
                    subRepositoryProvenance,
                    setOf(FileList.Entry("LICENSE", SHA1_SUB_REPOSITORY, SHA1GIT_SUB_REPOSITORY))
                )
            )

            resolveFiles(scannerRun, allFindings, fileLists) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L), sha1 = SHA1_ROOT, sha1git = SHA1GIT_ROOT),
                file("unlisted.c", licenseFindingIds = setOf(2L)),
                file(
                    "vendor/lib/LICENSE",
                    licenseFindingIds = setOf(3L),
                    subRepositoryPath = "vendor/lib",
                    sha1 = SHA1_SUB_REPOSITORY,
                    sha1git = SHA1GIT_SUB_REPOSITORY
                )
            )
        }

        "set the checksum of a root license file of a package with a VCS path" {
            val provenance = repositoryProvenance("package")
            val findings = findings(
                provenance,
                1L to license("MIT", "LICENSE"),
                2L to license("Apache-2.0", "module/Main.kt")
            )
            val scannerRun = scannerRun(ProvenanceResolutionResult(id, provenance.withPath("module")))
            val fileLists = listOf(
                FileList(
                    provenance,
                    setOf(
                        FileList.Entry("LICENSE", SHA1_ROOT, SHA1GIT_ROOT),
                        FileList.Entry("module/Main.kt", SHA1_SUB_REPOSITORY, SHA1GIT_SUB_REPOSITORY)
                    )
                )
            )

            resolveFiles(scannerRun, listOf(findings), fileLists) should containExactlyInAnyOrder(
                file("LICENSE", licenseFindingIds = setOf(1L), sha1 = SHA1_ROOT, sha1git = SHA1GIT_ROOT),
                file(
                    "module/Main.kt",
                    licenseFindingIds = setOf(2L),
                    sha1 = SHA1_SUB_REPOSITORY,
                    sha1git = SHA1GIT_SUB_REPOSITORY
                )
            )
        }

        "not resolve files for a package with a provenance resolution issue" {
            val findings = findings(repositoryProvenance("package"), 1L to license("MIT", "LICENSE"))
            val scannerRun = scannerRun(
                ProvenanceResolutionResult(
                    id = id,
                    packageProvenanceResolutionIssue = Issue(source = "scanner", message = "Resolution failed.")
                )
            )

            resolveFiles(scannerRun, listOf(findings)) should beEmpty()
        }
    }

    "getSingleLicenses" should {
        "return the single licenses of the expressions of the findings assigned to the files" {
            val provenance = repositoryProvenance("package")
            val findings = findings(
                provenance,
                1L to license("Apache-2.0 OR MIT", "LICENSE"),
                2L to license("MIT", "src/a.c"),
                3L to license("GPL-2.0-only", "ignored/a.c")
            )
            val files = listOf(file("LICENSE", setOf(1L)), file("src/a.c", setOf(2L)))

            getSingleLicenses(files, listOf(findings)) shouldBe mapOf(
                "Apache-2.0 OR MIT" to setOf("Apache-2.0", "MIT"),
                "MIT" to setOf("MIT")
            )
        }
    }
})

private const val REVISION = "0000000000000000000000000000000000000000"
private const val SHA1_ROOT = "1111111111111111111111111111111111111111"
private const val SHA1_SUB_REPOSITORY = "2222222222222222222222222222222222222222"
private const val SCAN_RESULT_ID = 100L
private const val SHA1GIT_ROOT = "3333333333333333333333333333333333333333"
private const val SHA1GIT_SUB_REPOSITORY = "4444444444444444444444444444444444444444"

private val id = Identifier("Maven:com.example:package:1.0")
private val otherId = Identifier("Maven:com.example:other:1.0")

private val scanner = ScannerDetails("ScanCode", "32.0.0", "config")
private val otherScanner = ScannerDetails("Licensee", "9.0.0", "config")

private fun vcsInfo(name: String, revision: String = REVISION) =
    VcsInfo(VcsType.GIT, "https://example.com/$name.git", revision)

private fun repositoryProvenance(name: String, revision: String = REVISION) =
    RepositoryProvenance(vcsInfo(name, revision), revision)

private fun RepositoryProvenance.withPath(path: String) = copy(vcsInfo = vcsInfo.copy(path = path))

private fun license(license: String, path: String) = LicenseFinding(license, TextLocation(path, 1, 2), 100f)

private fun copyright(path: String, line: Int = 1) =
    CopyrightFinding("Copyright (C) Example", TextLocation(path, line, line))

/** Create the findings as stored in the database for a scan result with the given [provenance] and [scanner]. */
private fun findings(
    provenance: KnownProvenance,
    vararg licenseFindings: Pair<Long, LicenseFinding>,
    copyrightFindings: Map<Long, CopyrightFinding> = emptyMap(),
    scanner: ScannerDetails = org.eclipse.apoapsis.ortserver.workers.scanner.scanner,
    scanResultId: Long = SCAN_RESULT_ID
) = ScanResultFindings(
    scanResultId = scanResultId,
    provenance = provenance.mapToModel() as ModelKnownProvenance,
    scanner = scanner.mapToModel(),
    licenseFindings = licenseFindings.toMap(),
    copyrightFindings = copyrightFindings
)

/**
 * Create a scanner run as returned by the ORT scanner with the given [provenances]. It has no scan results, as these
 * are not used to resolve the files.
 */
private fun scannerRun(
    vararg provenances: ProvenanceResolutionResult,
    ignorePatterns: List<String> = emptyList(),
    scanners: Map<Identifier, Set<String>> = provenances.associate { it.id to setOf(scanner.name) }
) = ScannerRun.EMPTY.copy(
    config = ScannerConfiguration(ignorePatterns = ignorePatterns),
    provenances = provenances.toSet(),
    scanners = scanners
)

private fun file(
    path: String,
    licenseFindingIds: Set<Long> = emptySet(),
    copyrightFindingIds: Set<Long> = emptySet(),
    identifier: Identifier = id,
    subRepositoryPath: String = "",
    sha1: String? = null,
    sha1git: String? = null,
    scanResultId: Long = SCAN_RESULT_ID
) = ResolvedFile(
    identifier = identifier.mapToModel(),
    subRepositoryPath = subRepositoryPath,
    path = path,
    sha1 = sha1,
    sha1git = sha1git,
    licenseFindings = licenseFindingIds.mapTo(mutableSetOf()) { ResolvedFileFinding(it, scanResultId) },
    copyrightFindings = copyrightFindingIds.mapTo(mutableSetOf()) { ResolvedFileFinding(it, scanResultId) }
)
