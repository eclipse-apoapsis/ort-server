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

package org.eclipse.apoapsis.ortserver.dao.queries.scannerrun

import org.eclipse.apoapsis.ortserver.dao.Query
import org.eclipse.apoapsis.ortserver.dao.repositories.scannerrun.ScannerRunsScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingsTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultKey
import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultsTable
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummariesTable
import org.eclipse.apoapsis.ortserver.dao.tables.filterNewestScanResults
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.runs.RemoteArtifact
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ArtifactProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.CopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.KnownProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.RepositoryProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll

/**
 * The license and copyright findings of a scan result, associated by their database IDs. In contrast to the findings
 * of a scan summary, this allows to reference the findings in the database.
 */
data class ScanResultFindings(
    /** The database ID of the scan result. */
    val scanResultId: Long,

    /** The provenance of the scan result. */
    val provenance: KnownProvenance,

    /** The scanner that created the scan result. */
    val scanner: ScannerDetail,

    /** The license findings of the scan result by their IDs. */
    val licenseFindings: Map<Long, LicenseFinding>,

    /** The copyright findings of the scan result by their IDs. */
    val copyrightFindings: Map<Long, CopyrightFinding>
)

/**
 * A query to get the license and copyright findings of all scan results of the scanner run with the given
 * [scannerRunId]. The findings are loaded with a fixed number of statements, independent of the number of scan
 * results. If the scanner run is associated with multiple scan results for the same provenance and scanner, only the
 * findings of the newest one are returned, like when the scanner run is loaded, see [filterNewestScanResults].
 */
class GetFindingsForScannerRunQuery(
    /** The ID of the scanner run to get the findings for. */
    val scannerRunId: Long
) : Query<List<ScanResultFindings>> {
    override fun execute(): List<ScanResultFindings> {
        val scanResults = ScannerRunsScanResultsTable.innerJoin(ScanResultsTable)
        val scanSummaryIds = scanResults.select(ScanResultsTable.scanSummaryId)
            .where { ScannerRunsScanResultsTable.scannerRunId eq scannerRunId }

        val licenseFindings = LicenseFindingsTable.selectAll()
            .where { LicenseFindingsTable.scanSummaryId inSubQuery scanSummaryIds }
            .groupBy({ it[LicenseFindingsTable.scanSummaryId].value }) {
                it[LicenseFindingsTable.id].value to LicenseFinding(
                    spdxLicense = it[LicenseFindingsTable.license],
                    location = TextLocation(
                        path = it[LicenseFindingsTable.path],
                        startLine = it[LicenseFindingsTable.startLine],
                        endLine = it[LicenseFindingsTable.endLine]
                    ),
                    score = it[LicenseFindingsTable.score]
                )
            }

        val copyrightFindings = CopyrightFindingsTable.selectAll()
            .where { CopyrightFindingsTable.scanSummaryId inSubQuery scanSummaryIds }
            .groupBy({ it[CopyrightFindingsTable.scanSummaryId].value }) {
                it[CopyrightFindingsTable.id].value to CopyrightFinding(
                    statement = it[CopyrightFindingsTable.statement],
                    location = TextLocation(
                        path = it[CopyrightFindingsTable.path],
                        startLine = it[CopyrightFindingsTable.startLine],
                        endLine = it[CopyrightFindingsTable.endLine]
                    )
                )
            }

        return scanResults.innerJoin(ScanSummariesTable)
            .select(ScanResultsTable.columns + ScanSummariesTable.endTime)
            .where { ScannerRunsScanResultsTable.scannerRunId eq scannerRunId }
            .filterNewestScanResults(
                key = { it.toScanResultKey() },
                endTime = { it[ScanSummariesTable.endTime] },
                id = { it[ScanResultsTable.id].value }
            )
            .mapNotNull { row ->
                val scanSummaryId = row[ScanResultsTable.scanSummaryId].value

                row.toScanResultProvenance()?.let { provenance ->
                    ScanResultFindings(
                        scanResultId = row[ScanResultsTable.id].value,
                        provenance = provenance,
                        scanner = ScannerDetail(
                            name = row[ScanResultsTable.scannerName],
                            version = row[ScanResultsTable.scannerVersion],
                            configuration = row[ScanResultsTable.scannerConfiguration]
                        ),
                        licenseFindings = licenseFindings[scanSummaryId].orEmpty().toMap(),
                        copyrightFindings = copyrightFindings[scanSummaryId].orEmpty().toMap()
                    )
                }
            }
    }
}

/** Return the key of the scan result in this [ResultRow]. */
private fun ResultRow.toScanResultKey() =
    ScanResultKey.create(
        artifactUrl = this[ScanResultsTable.artifactUrl],
        artifactHash = this[ScanResultsTable.artifactHash],
        artifactHashAlgorithm = this[ScanResultsTable.artifactHashAlgorithm],
        vcsType = this[ScanResultsTable.vcsType],
        vcsUrl = this[ScanResultsTable.vcsUrl],
        vcsRevision = this[ScanResultsTable.vcsRevision],
        scannerName = this[ScanResultsTable.scannerName],
        scannerVersion = this[ScanResultsTable.scannerVersion],
        scannerConfiguration = this[ScanResultsTable.scannerConfiguration]
    )

/**
 * Return the provenance of the scan result in this [ResultRow], which must contain the provenance columns of the
 * [ScanResultsTable], or null if the provenance is unknown.
 */
fun ResultRow.toScanResultProvenance(): KnownProvenance? {
    val artifactUrl = this[ScanResultsTable.artifactUrl]
    val vcsUrl = this[ScanResultsTable.vcsUrl]

    return when {
        artifactUrl != null -> ArtifactProvenance(
            sourceArtifact = RemoteArtifact(
                url = artifactUrl,
                hashValue = checkNotNull(this[ScanResultsTable.artifactHash]),
                hashAlgorithm = checkNotNull(this[ScanResultsTable.artifactHashAlgorithm])
            )
        )

        vcsUrl != null -> {
            val revision = checkNotNull(this[ScanResultsTable.vcsRevision])

            RepositoryProvenance(
                vcsInfo = VcsInfo(
                    type = RepositoryType.forName(checkNotNull(this[ScanResultsTable.vcsType])),
                    url = vcsUrl,
                    revision = revision,
                    path = ""
                ),
                resolvedRevision = revision
            )
        }

        else -> null
    }
}
