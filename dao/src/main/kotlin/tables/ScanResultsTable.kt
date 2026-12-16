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

package org.eclipse.apoapsis.ortserver.dao.tables

import kotlin.time.Instant

import kotlinx.serialization.Serializable

import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunDao
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.utils.jsonb
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ArtifactProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.RepositoryProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScanResult
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail
import org.eclipse.apoapsis.ortserver.model.runs.scanner.UnknownProvenance

import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.dao.LongEntity
import org.jetbrains.exposed.v1.dao.LongEntityClass

/** A table to represent a scan result. */
object ScanResultsTable : LongIdTable("scan_results") {
    val artifactUrl = text("artifact_url").nullable()
    val artifactHash = text("artifact_hash").nullable()
    val artifactHashAlgorithm = text("artifact_hash_algorithm").nullable()
    val vcsType = text("vcs_type").nullable()
    val vcsUrl = text("vcs_url").nullable()
    val vcsRevision = text("vcs_revision").nullable()
    val scanSummaryId = reference("scan_summary_id", ScanSummariesTable)
    val scannerName = text("scanner_name")
    val scannerVersion = text("scanner_version")
    val scannerConfiguration = text("scanner_configuration")
    val additionalScanResultData = jsonb<AdditionalScanResultData>("additional_data").nullable()
}

class ScanResultDao(id: EntityID<Long>) : LongEntity(id) {
    companion object : LongEntityClass<ScanResultDao>(ScanResultsTable) {
        /** Return an expression that encapsulates the condition that the scan result matches the given [artifact]. */
        fun matchesRemoteArtifact(artifact: RemoteArtifact): Op<Boolean> =
            (ScanResultsTable.artifactUrl eq artifact.url) and
                    (ScanResultsTable.artifactHash eq artifact.hashValue) and
                    (ScanResultsTable.artifactHashAlgorithm eq artifact.hashAlgorithm)

        /** Return an expression that encapsulates the condition that the scan result matches the given [vcs]. */
        fun matchesVcsInfo(vcs: VcsInfo): Op<Boolean> =
            (ScanResultsTable.vcsType eq vcs.type.name) and
                    (ScanResultsTable.vcsUrl eq vcs.url) and
                    (ScanResultsTable.vcsRevision eq vcs.revision)
    }

    var artifactUrl by ScanResultsTable.artifactUrl
    var artifactHash by ScanResultsTable.artifactHash
    var artifactHashAlgorithm by ScanResultsTable.artifactHashAlgorithm
    var vcsType by ScanResultsTable.vcsType
    var vcsUrl by ScanResultsTable.vcsUrl
    var vcsRevision by ScanResultsTable.vcsRevision
    var scanSummary by ScanSummaryDao referencedOn ScanResultsTable.scanSummaryId
    var scannerName by ScanResultsTable.scannerName
    var scannerVersion by ScanResultsTable.scannerVersion
    var scannerConfiguration by ScanResultsTable.scannerConfiguration
    var additionalScanResultData by ScanResultsTable.additionalScanResultData

    var scannerRuns by ScannerRunDao via ScannerRunsScanResultsTable

    fun mapToModel(): ScanResult {
        val provenance = when {
            artifactUrl != null -> ArtifactProvenance(
                sourceArtifact = RemoteArtifact(
                    url = checkNotNull(artifactUrl),
                    hashValue = checkNotNull(artifactHash),
                    hashAlgorithm = checkNotNull(artifactHashAlgorithm)
                )
            )

            vcsUrl != null -> RepositoryProvenance(
                vcsInfo = VcsInfo(
                    type = RepositoryType.forName(checkNotNull(vcsType)),
                    url = checkNotNull(vcsUrl),
                    revision = checkNotNull(vcsRevision),
                    path = ""
                ),
                resolvedRevision = checkNotNull(vcsRevision)
            )

            else -> UnknownProvenance
        }

        return ScanResult(
            provenance = provenance,
            scanner = ScannerDetail(
                name = scannerName,
                version = scannerVersion,
                configuration = scannerConfiguration
            ),
            summary = scanSummary.mapToModel(),
            additionalData = additionalScanResultData?.data.orEmpty()
        )
    }
}

@Serializable
data class AdditionalScanResultData(
    var data: Map<String, String>
)

/**
 * The properties of a scan result that ORT allows only a single scan result for: its provenance and the scanner that
 * created it. Scan results that only differ in their additional data are stored separately, but have the same key.
 */
data class ScanResultKey(
    val artifactUrl: String?,
    val artifactHash: String?,
    val artifactHashAlgorithm: String?,
    val vcsType: String?,
    val vcsUrl: String?,
    val vcsRevision: String?,
    val scannerName: String,
    val scannerVersion: String,
    val scannerConfiguration: String
) {
    companion object {
        /** Create the key from the given properties. The hash of an artifact is compared ignoring the case. */
        fun create(
            artifactUrl: String?,
            artifactHash: String?,
            artifactHashAlgorithm: String?,
            vcsType: String?,
            vcsUrl: String?,
            vcsRevision: String?,
            scannerName: String,
            scannerVersion: String,
            scannerConfiguration: String
        ) = ScanResultKey(
            artifactUrl = artifactUrl,
            artifactHash = artifactHash?.lowercase(),
            artifactHashAlgorithm = artifactHashAlgorithm,
            vcsType = vcsType,
            vcsUrl = vcsUrl,
            vcsRevision = vcsRevision,
            scannerName = scannerName,
            scannerVersion = scannerVersion,
            scannerConfiguration = scannerConfiguration
        )
    }
}

/**
 * Return only the newest of the scan results that have the same [key], as ORT fails if there are multiple scan results
 * for the same provenance and scanner. The newest scan result is the one whose scan ended last according to
 * [endTime]. If this is the same for several results, the one with the highest [id] is used, which was stored last.
 */
fun <T> Iterable<T>.filterNewestScanResults(
    key: (T) -> ScanResultKey,
    endTime: (T) -> Instant,
    id: (T) -> Long
): List<T> = groupBy(key).values.map { results -> results.maxWith(compareBy(endTime).thenBy(id)) }

/**
 * Return only the newest of the scan results that have the same provenance and scanner, see
 * [filterNewestScanResults].
 */
fun Iterable<ScanResultDao>.filterNewest(): List<ScanResultDao> =
    filterNewestScanResults(
        key = {
            ScanResultKey.create(
                artifactUrl = it.artifactUrl,
                artifactHash = it.artifactHash,
                artifactHashAlgorithm = it.artifactHashAlgorithm,
                vcsType = it.vcsType,
                vcsUrl = it.vcsUrl,
                vcsRevision = it.vcsRevision,
                scannerName = it.scannerName,
                scannerVersion = it.scannerVersion,
                scannerConfiguration = it.scannerConfiguration
            )
        },
        endTime = { it.scanSummary.endTime },
        id = { it.id.value }
    )
