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

import org.eclipse.apoapsis.ortserver.dao.queries.scannerrun.ScanResultFindings
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFileFinding
import org.eclipse.apoapsis.ortserver.services.ortrun.getSingleLicenses
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt

import org.ossreviewtoolkit.model.ArtifactProvenance
import org.ossreviewtoolkit.model.CopyrightFinding
import org.ossreviewtoolkit.model.FileList
import org.ossreviewtoolkit.model.KnownProvenance
import org.ossreviewtoolkit.model.LicenseFinding
import org.ossreviewtoolkit.model.ScanResult
import org.ossreviewtoolkit.model.ScanSummary
import org.ossreviewtoolkit.model.ScannerDetails
import org.ossreviewtoolkit.model.ScannerRun
import org.ossreviewtoolkit.model.utils.getKnownProvenancesWithoutVcsPath

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("ResolvedFilesResolver")

/**
 * Resolve the files of the packages and projects of the given [scannerRun] with the license and copyright findings
 * that ORT assigns to them.
 *
 * The scan results of the [scannerRun] are not used, because they do not contain the findings of scan results that
 * were read from the storage. Instead, the scan results are created from the given [findings], which are the
 * findings of the scan results of the run as stored in the database. Which of them belong to a package or project is
 * then decided by ORT, see [ScannerRun.getScanResults]. The findings ORT returns are finally mapped back to the IDs
 * of the stored findings.
 *
 * The checksums of the files are taken from the given [fileLists], which must be the complete file lists of the
 * provenances. The file lists of the [scannerRun] are not used, because ORT filters them by the VCS paths of the
 * packages, so that they do not contain the root license files that ORT assigns to a package with a VCS path.
 */
internal fun resolveFiles(
    scannerRun: ScannerRun,
    findings: Collection<ScanResultFindings>,
    fileLists: Collection<FileList> = emptyList()
): List<ResolvedFile> {
    val resolvedProvenances = scannerRun.provenances.flatMap { it.getKnownProvenancesWithoutVcsPath().values }
        .associateBy { it.normalize() }

    val storedFindings = findings.toStoredFindings(resolvedProvenances)

    val scannerRunWithFindings = scannerRun.copy(
        scanResults = storedFindings.mapTo(mutableSetOf()) { (key, stored) ->
            ScanResult(
                provenance = key.first,
                scanner = key.second,
                summary = ScanSummary.EMPTY.copy(
                    licenseFindings = stored.licenseFindingIds.keys,
                    copyrightFindings = stored.copyrightFindingIds.keys
                )
            )
        }
    )

    val fileEntries = fileLists.associate { fileList ->
        fileList.provenance to fileList.files.associateBy { it.path }
    }

    return scannerRun.provenances.flatMap { resolutionResult ->
        // Try the provenances with the longest path first, so that a file in a nested sub-repository is assigned to
        // the innermost sub-repository.
        val provenancesByPath = resolutionResult.getKnownProvenancesWithoutVcsPath().entries
            .sortedByDescending { it.key.length }

        val files = mutableMapOf<String, ResolvedFileBuilder>()

        /**
         * Find the stored finding for a finding with the given [path] as returned by ORT, and add its ID to the file
         * it belongs to. The stored finding is the one with the path relative to its provenance, so [getId] is
         * called with the stored findings of a provenance and this relative path.
         */
        fun addFinding(
            scanner: ScannerDetails,
            path: String,
            getId: (StoredFindings, String) -> Long?,
            add: (ResolvedFileBuilder, ResolvedFileFinding) -> Unit
        ) {
            provenancesByPath.forEach { (subRepositoryPath, provenance) ->
                val relativePath = when {
                    subRepositoryPath.isEmpty() -> path
                    path.startsWith("$subRepositoryPath/") -> path.removePrefix("$subRepositoryPath/")
                    else -> return@forEach
                }

                val stored = storedFindings[provenance to scanner] ?: return@forEach
                val id = getId(stored, relativePath) ?: return@forEach

                val file = files.getOrPut(path) {
                    ResolvedFileBuilder(subRepositoryPath, fileEntries[provenance]?.get(relativePath))
                }

                add(file, ResolvedFileFinding(findingId = id, scanResultId = stored.scanResultId))
                return
            }

            logger.warn(
                "Could not find the stored finding for a finding in '{}' of '{}'.",
                path,
                resolutionResult.id.toCoordinates()
            )
        }

        scannerRunWithFindings.getScanResults(resolutionResult.id).forEach { scanResult ->
            scanResult.summary.licenseFindings.forEach { finding ->
                addFinding(
                    scanResult.scanner,
                    finding.location.path,
                    { stored, path -> stored.licenseFindingIds[finding.withPath(path)] },
                    { file, resolvedFinding -> file.licenseFindings.add(resolvedFinding) }
                )
            }

            scanResult.summary.copyrightFindings.forEach { finding ->
                addFinding(
                    scanResult.scanner,
                    finding.location.path,
                    { stored, path -> stored.copyrightFindingIds[finding.withPath(path)] },
                    { file, resolvedFinding -> file.copyrightFindings.add(resolvedFinding) }
                )
            }
        }

        val identifier = resolutionResult.id.mapToModel()

        files.map { (path, file) ->
            ResolvedFile(
                identifier = identifier,
                subRepositoryPath = file.subRepositoryPath,
                path = path,
                sha1 = file.entry?.sha1,
                sha1git = file.entry?.sha1git,
                licenseFindings = file.licenseFindings.toResolvedFileFindings(),
                copyrightFindings = file.copyrightFindings.toResolvedFileFindings()
            )
        }
    }
}

/**
 * Return the license expressions of the stored license [findings] that are assigned to the resolved [files], with the
 * single licenses they consist of.
 */
internal fun getSingleLicenses(
    files: Collection<ResolvedFile>,
    findings: Collection<ScanResultFindings>
): Map<String, Set<String>> {
    val licenseFindingIds = files.flatMapTo(mutableSetOf()) { file -> file.licenseFindings.map { it.findingId } }

    val expressions = findings.flatMapTo(mutableSetOf()) { result ->
        result.licenseFindings.filterKeys { it in licenseFindingIds }.values.map { it.spdxLicense }
    }

    return getSingleLicenses(expressions)
}

/** The ID of the scan result of a provenance and scanner, and the IDs of its stored findings. */
private class StoredFindings(
    val scanResultId: Long,
    val licenseFindingIds: Map<LicenseFinding, Long>,
    val copyrightFindingIds: Map<CopyrightFinding, Long>
)

/**
 * A builder to collect the findings of a file, as the IDs of their scan results by the IDs of the findings. A finding
 * is assigned to a file only once: Scan results can share a scan summary and with it the IDs of its findings, in
 * which case the finding is assigned with the newest scan result, which is the one with the highest ID.
 */
private class ResolvedFileBuilder(val subRepositoryPath: String, val entry: FileList.Entry?) {
    val licenseFindings = mutableMapOf<Long, Long>()
    val copyrightFindings = mutableMapOf<Long, Long>()
}

/** Add the [finding], unless it was already added with a newer scan result. */
private fun MutableMap<Long, Long>.add(finding: ResolvedFileFinding) {
    merge(finding.findingId, finding.scanResultId, ::maxOf)
}

private fun Map<Long, Long>.toResolvedFileFindings(): Set<ResolvedFileFinding> =
    mapTo(mutableSetOf()) { (findingId, scanResultId) -> ResolvedFileFinding(findingId, scanResultId) }

/**
 * Convert the findings to ORT findings and associate them by the provenance and scanner of their scan result. The
 * provenances are replaced with the equal ones from [resolvedProvenances], which are associated by their
 * [normalized][normalize] form, and scan results for other provenances are dropped, as ORT only accepts scan results
 * for resolved provenances. ORT allows only a single scan result for a provenance and scanner, so the findings must
 * not contain more than one, which is ensured when they are read from the database.
 */
private fun Collection<ScanResultFindings>.toStoredFindings(
    resolvedProvenances: Map<KnownProvenance, KnownProvenance>
): Map<Pair<KnownProvenance, ScannerDetails>, StoredFindings> =
    mapNotNull { result ->
        resolvedProvenances[result.provenance.mapToOrt().normalize()]?.let { provenance ->
            val storedFindings = StoredFindings(
                scanResultId = result.scanResultId,
                licenseFindingIds = buildMap {
                    result.licenseFindings.forEach { (id, finding) -> putIfAbsent(finding.mapToOrt(), id) }
                },
                copyrightFindingIds = buildMap {
                    result.copyrightFindings.forEach { (id, finding) -> putIfAbsent(finding.mapToOrt(), id) }
                }
            )

            (provenance to result.scanner.mapToOrt()) to storedFindings
        }
    }.toMap()

/**
 * Return this provenance in a form that is equal for a provenance from ORT and the same provenance read from the
 * database, where the hash of an artifact is converted to lowercase.
 */
private fun KnownProvenance.normalize(): KnownProvenance =
    when (this) {
        is ArtifactProvenance -> sourceArtifact.hash.let { hash ->
            copy(sourceArtifact = sourceArtifact.copy(hash = hash.copy(value = hash.value.lowercase())))
        }

        else -> this
    }

private fun LicenseFinding.withPath(path: String) = copy(location = location.copy(path = path))

private fun CopyrightFinding.withPath(path: String) = copy(location = location.copy(path = path))
