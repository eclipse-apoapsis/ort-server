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

package org.eclipse.apoapsis.ortserver.workers.scanner

import java.util.concurrent.ConcurrentHashMap

import kotlin.time.measureTimedValue
import kotlin.time.toKotlinInstant

import kotlinx.serialization.json.Json

import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsPackageProvenancesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.AdditionalScanResultData
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.PackageProvenancesTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultDao.Companion.matchesRemoteArtifact
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultDao.Companion.matchesVcsInfo
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultPackageProvenancesTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummariesIssuesDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummariesTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.tables.SnippetDao
import org.eclipse.apoapsis.ortserver.dao.tables.SnippetFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.filterNewest
import org.eclipse.apoapsis.ortserver.dao.tables.shared.RemoteArtifactsTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.VcsInfoTable
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.dao.utils.JsonHashFunction
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToModel
import org.eclipse.apoapsis.ortserver.services.ortrun.mapToOrt

import org.jetbrains.exposed.v1.core.Expression
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.stringLiteral
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SizedCollection
import org.jetbrains.exposed.v1.jdbc.select

import org.ossreviewtoolkit.model.ArtifactProvenance
import org.ossreviewtoolkit.model.Issue
import org.ossreviewtoolkit.model.KnownProvenance
import org.ossreviewtoolkit.model.Provenance
import org.ossreviewtoolkit.model.RepositoryProvenance
import org.ossreviewtoolkit.model.ScanResult
import org.ossreviewtoolkit.model.ScanSummary
import org.ossreviewtoolkit.model.ScannerDetails
import org.ossreviewtoolkit.scanner.ProvenanceBasedScanStorage
import org.ossreviewtoolkit.scanner.ScanStorageException
import org.ossreviewtoolkit.scanner.ScannerMatcher

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger(OrtServerScanResultStorage::class.java)

/**
 * A special [ProvenanceBasedScanStorage] implementation to integrate the ORT scanner with ORT Server.
 *
 * The [ScannerWorker] creates an instance of this class and passes it to the ORT scanner. Via this instance, the
 * scanner can then read already existing scan results from the ORT Server database and write new scan results to it.
 * Read and written scan results are associated to the scanner run with the provided [scannerRunId]; this establishes
 * the link to the current ORT run.
 *
 * [ScanResult]s are searched by details of a [KnownProvenance] which it is associated with. If the [KnownProvenance]
 * is an [ArtifactProvenance], the URL and the hash value must match. If the [KnownProvenance] is a
 * [RepositoryProvenance], the VCS type, URL and the resolved revision must match. Note that for read operations,
 * only the basic properties of scan results are relevant. Based on this information, the ORT scanner decides for
 * which packages already scan results are available. The actual findings do not need to be provided as they are
 * already stored in the database.
 *
 * Throws a [ScanStorageException] if an error occurs while accessing the storage.
 */
class OrtServerScanResultStorage(
    private val db: Database,
    private val scannerRunId: Long
) : ProvenanceBasedScanStorage {
    /**
     * A [Map] to store the issues encountered for the scanned provenances. This is used to track issues that need to
     * be associated with the current ORT run.
     */
    private val issuesMap = ConcurrentHashMap<Provenance, Set<Issue>>()

    override suspend fun read(provenance: KnownProvenance, scannerMatcher: ScannerMatcher?): List<ScanResult> =
        db.transaction {
            withLoggedTime("reading scan results for provenance '$provenance'.") {
                val scanResultDaos = when (provenance) {
                    is ArtifactProvenance -> {
                        ScanResultDao.find { matchesRemoteArtifact(provenance.sourceArtifact.mapToModel()) }
                    }

                    is RepositoryProvenance -> {
                        ScanResultDao.find {
                            matchesVcsInfo(provenance.vcsInfo.copy(revision = provenance.resolvedRevision).mapToModel())
                        }
                    }
                }

                // There can be multiple scan results for the same scanner that only differ in their additional data.
                // As ORT accepts only one of them and keeps the first one, only the newest one is used, so that the
                // scan results associated with the scanner run are those that ORT uses.
                val matchingScanResults = scanResultDaos.filterNewest().associateWith {
                    ScanResult(
                        provenance = provenance,
                        scanner = ScannerDetails(
                            name = it.scannerName,
                            version = it.scannerVersion,
                            configuration = it.scannerConfiguration
                        ),
                        summary = it.scanSummary.mapToModel(withFindings = false).mapToOrt(),
                        additionalData = it.additionalScanResultData?.data.orEmpty()
                    )
                }.filterValues { scannerMatcher?.matches(it.scanner) != false }

                matchingScanResults.forEach { (dao, result) ->
                    associateScanResultWithScannerRun(dao)
                    storeIssues(provenance, result.summary)
                }

                dropScanSummaryIssues(matchingScanResults.values)
            }
        }

    override suspend fun write(scanResult: ScanResult): Boolean {
        val provenance = scanResult.provenance
        storeIssues(provenance, scanResult.summary)

        if (provenance !is KnownProvenance) {
            throw ScanStorageException("Scan result must have a known provenance, but it is $provenance.")
        }

        if (provenance is RepositoryProvenance && provenance.vcsInfo.path.isNotEmpty()) {
            throw ScanStorageException("Repository provenances with a non-empty VCS path are not supported.")
        }

        return withLoggedTime("writing scan result for provenance: '$provenance'.") {
            db.transaction {
                val resultDao = findExistingScanResult(scanResult)
                if (resultDao != null) {
                    associateScanResultWithScannerRun(resultDao)
                    false
                } else {
                    associateScanResultWithScannerRun(createNewScanResult(scanResult, provenance))
                    true
                }
            }
        }
    }

    /**
     * Deleting scan results is not supported, because they are shared between ORT runs and are referenced by the
     * scanner runs that used them.
     */
    override suspend fun delete(provenance: KnownProvenance, scannerMatcher: ScannerMatcher?): Boolean =
        throw ScanStorageException("Deleting scan results is not supported by the ORT Server scan result storage.")

    /**
     * Return a [Map] with all issues that are related to all scan results encountered for the current run. This
     * includes issues from scan results read from the storage and issues from results written to the storage.
     * Such issues need to be associated with the run.
     */
    fun getAllIssues(): Map<Provenance, Set<Issue>> = issuesMap

    /** Create a new database entry for the given [scanResult] for the given [provenance]. */
    private fun createNewScanResult(scanResult: ScanResult, provenance: KnownProvenance): ScanResultDao {
        val summaryDao = getOrCreateScanSummaryDao(scanResult.summary)

        return ScanResultDao.new {
            when (provenance) {
                is ArtifactProvenance -> {
                    this.artifactUrl = provenance.sourceArtifact.url
                    this.artifactHash = provenance.sourceArtifact.hash.value
                    this.artifactHashAlgorithm = provenance.sourceArtifact.hash.algorithm.toString()
                }

                is RepositoryProvenance -> {
                    this.vcsType = provenance.vcsInfo.type.mapToModel().name
                    this.vcsUrl = provenance.vcsInfo.url
                    this.vcsRevision = provenance.resolvedRevision
                }
            }

            this.scannerName = scanResult.scanner.name
            this.scannerVersion = scanResult.scanner.version
            this.scannerConfiguration = scanResult.scanner.configuration
            this.additionalScanResultData = AdditionalScanResultData(scanResult.additionalData)
            this.scanSummary = summaryDao
        }
    }

    /**
     * Obtain the [ScanSummaryDao] for the given [summary]. Check whether there is already an entity in the database
     * that matches the given [summary]. Create a new instance if necessary.
     */
    private fun getOrCreateScanSummaryDao(summary: ScanSummary): ScanSummaryDao {
        val summaryHash = calculateScanSummaryHash(summary)
        return ScanSummaryDao.find { (ScanSummariesTable.hash eq summaryHash) }.firstOrNull()
            ?: createScanSummaryDao(summary, summaryHash)
    }

    /** Create a new [ScanSummaryDao] for the given [summary] with the given [hash]. */
    private fun createScanSummaryDao(summary: ScanSummary, hash: String): ScanSummaryDao {
        val summaryDao = ScanSummaryDao.new {
            this.startTime = summary.startTime.toKotlinInstant()
            this.endTime = summary.endTime.toKotlinInstant()
            this.hash = hash
        }

        summary.issues.forEach {
            ScanSummariesIssuesDao.createByIssue(summaryDao.id.value, it.mapToModel())
        }
        summary.licenseFindings.forEach {
            LicenseFindingDao.new {
                this.scanSummary = summaryDao
                this.license = it.license.toString()
                this.path = it.location.path
                this.startLine = it.location.startLine
                this.endLine = it.location.endLine
                this.score = it.score
            }
        }
        summary.copyrightFindings.forEach {
            CopyrightFindingDao.new {
                this.scanSummary = summaryDao
                this.statement = it.statement
                this.path = it.location.path
                this.startLine = it.location.startLine
                this.endLine = it.location.endLine
            }
        }
        summary.snippetFindings.forEach { snippetFinding ->
            SnippetFindingDao.new {
                this.scanSummary = summaryDao
                this.path = snippetFinding.sourceLocation.path
                this.startLine = snippetFinding.sourceLocation.startLine
                this.endLine = snippetFinding.sourceLocation.endLine
                this.snippets = SizedCollection(
                    snippetFinding.snippets.map { snippet ->
                        SnippetDao.put(snippet.mapToModel())
                    }
                )
            }
        }

        return summaryDao
    }

    /**
     * Record the issues for the given [provenance] and [summary], so that they can be retrieved later via
     * [getAllIssues].
     */
    private fun storeIssues(provenance: Provenance, summary: ScanSummary) {
        // Use merge here, since this function may be called multiple times for the same provenance.
        issuesMap.merge(provenance, summary.issues.toSet()) { existingIssues, newIssues ->
            existingIssues + newIssues
        }
    }

    private fun associateScanResultWithScannerRun(scanResultDao: ScanResultDao) {
        ScannerRunsScanResultsTable.insertIfNotExists(
            scannerRunId = scannerRunId,
            scanResultId = scanResultDao.id.value
        )
        linkScanResultToPackageProvenances(scanResultDao)
    }

    /**
     * For the given [scanResultDao], find all package provenances in this scanner run whose artifact or VCS matches
     * the scan result's provenance and record direct links in [ScanResultPackageProvenancesTable].
     *
     * The lookup is scoped to [scannerRunId] via [ScannerRunsPackageProvenancesTable], so it only touches the
     * package provenances of this run — not the global table.
     */
    private fun linkScanResultToPackageProvenances(scanResultDao: ScanResultDao) {
        val provenanceMatchCondition: Op<Boolean> =
            if (scanResultDao.artifactUrl != null) {
                val url = checkNotNull(scanResultDao.artifactUrl)
                val hash = checkNotNull(scanResultDao.artifactHash)
                val hashAlgorithm = checkNotNull(scanResultDao.artifactHashAlgorithm)
                val artifactId = RemoteArtifactsTable
                    .select(RemoteArtifactsTable.id)
                    .where {
                        (RemoteArtifactsTable.url eq url) and
                                (RemoteArtifactsTable.hashValue eq hash) and
                                (RemoteArtifactsTable.hashAlgorithm eq hashAlgorithm)
                    }
                    .singleOrNull()
                    ?.get(RemoteArtifactsTable.id)
                    ?: return

                PackageProvenancesTable.artifactId eq artifactId
            } else {
                val type = checkNotNull(scanResultDao.vcsType)
                val url = checkNotNull(scanResultDao.vcsUrl)
                val revision = checkNotNull(scanResultDao.vcsRevision)
                val vcsId = VcsInfoTable
                    .select(VcsInfoTable.id)
                    .where {
                        (VcsInfoTable.type eq type) and
                                (VcsInfoTable.url eq url) and
                                (VcsInfoTable.revision eq revision) and
                                (VcsInfoTable.path eq "")
                    }
                    .singleOrNull()
                    ?.get(VcsInfoTable.id)
                    ?: return

                PackageProvenancesTable.vcsId eq vcsId
            }

        val matchingProvenanceIds =
            (PackageProvenancesTable innerJoin ScannerRunsPackageProvenancesTable)
                .select(PackageProvenancesTable.id)
                .where {
                    (ScannerRunsPackageProvenancesTable.scannerRunId eq scannerRunId) and
                            provenanceMatchCondition
                }
                .map { it[PackageProvenancesTable.id].value }

        matchingProvenanceIds.forEach { ppId ->
            ScanResultPackageProvenancesTable.insertIfNotExists(
                scanResultId = scanResultDao.id.value,
                packageProvenanceId = ppId
            )
        }
    }
}

/**
 * Check whether there is already an entry in the database matching the given [scanResult]. If so, return it. This is
 * used to prevent duplicate scan result entries. Note that results with additional data are not deduplicated;
 * therefore, this function always returns *null* in this case.
 */
private fun findExistingScanResult(scanResult: ScanResult): ScanResultDao? =
    (scanResult.provenance as? KnownProvenance?)?.let { knownProvenance ->
        ScanResultDao.find {
            when (knownProvenance) {
                is ArtifactProvenance ->
                    matchesRemoteArtifact(knownProvenance.sourceArtifact.mapToModel())

                is RepositoryProvenance ->
                    matchesVcsInfo(
                        knownProvenance.vcsInfo.copy(revision = knownProvenance.resolvedRevision).mapToModel()
                    )
            } and matchesBasicScanResultProperties(scanResult)
        }.firstOrNull()
    }

/**
 * Generate an [Expression] to match the properties of the given [scanResult] in the database that do not depend on
 * the provenance.
 */
private fun matchesBasicScanResultProperties(scanResult: ScanResult): Expression<Boolean> =
    (ScanResultsTable.scannerName eq scanResult.scanner.name) and
            (ScanResultsTable.scannerVersion eq scanResult.scanner.version) and
            (ScanResultsTable.scannerConfiguration eq scanResult.scanner.configuration) and
            (
                    JsonHashFunction(ScanResultsTable.additionalScanResultData) eq
                    JsonHashFunction(
                        stringLiteral(
                            Json.encodeToString(AdditionalScanResultData(scanResult.additionalData))
                        )
                    )
            )

/**
 * Helper function to log the time taken for a given [action]. Execute the given [block], return its result, and log
 * information about the execution time.
 */
private inline fun <T> withLoggedTime(action: String, block: () -> T): T {
    logger.info("Start {}.", action)

    val timedValue = measureTimedValue { block() }

    logger.info("Finished {} in {}.", action, timedValue.duration)

    return timedValue.value
}

/**
 * Process the given collection of [scanResults] by removing all issues from their scan summaries. The issues are
 * collected separately by [OrtServerScanResultStorage]; therefore, they must not be in [ScanResult] objects.
 */
private fun dropScanSummaryIssues(scanResults: Collection<ScanResult>): List<ScanResult> =
    scanResults.map { scanResult ->
        scanResult.copy(summary = scanResult.summary.copy(issues = emptyList()))
    }
