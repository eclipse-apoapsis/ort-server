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

package org.eclipse.apoapsis.ortserver.dao.test

import org.eclipse.apoapsis.ortserver.dao.tables.ScanResultDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.model.RepositoryType
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFileFinding
import org.eclipse.apoapsis.ortserver.model.runs.VcsInfo
import org.eclipse.apoapsis.ortserver.model.runs.scanner.RepositoryProvenance
import org.eclipse.apoapsis.ortserver.model.runs.scanner.ScannerDetail

/** The provenance of the scan results that [createScanResult] creates. */
val testScanResultProvenance = "0000000000000000000000000000000000000000".let { revision ->
    RepositoryProvenance(
        vcsInfo = VcsInfo(RepositoryType.GIT, "https://example.com/repository.git", revision, ""),
        resolvedRevision = revision
    )
}

/** Return the details of the scanner with the given [name] as [createScanResult] stores them. */
fun testScanner(name: String = "ScanCode") = ScannerDetail(name, "32.0.0", "--license --copyright")

/**
 * Create a scan result with the given [scanSummary] that the scanner with the given [scannerName] created for the
 * [testScanResultProvenance], and return its ID. This function must be called in a transaction.
 */
fun createScanResult(scanSummary: ScanSummaryDao, scannerName: String = "ScanCode"): Long {
    val scanner = testScanner(scannerName)

    return ScanResultDao.new {
        vcsType = testScanResultProvenance.vcsInfo.type.name
        vcsUrl = testScanResultProvenance.vcsInfo.url
        vcsRevision = testScanResultProvenance.resolvedRevision
        this.scanSummary = scanSummary
        this.scannerName = scanner.name
        scannerVersion = scanner.version
        scannerConfiguration = scanner.configuration
    }.id.value
}

/** Return the findings with these IDs as findings of the scan result with the given [scanResultId]. */
fun Iterable<Long>.toResolvedFileFindings(scanResultId: Long): Set<ResolvedFileFinding> =
    mapTo(mutableSetOf()) { ResolvedFileFinding(findingId = it, scanResultId = scanResultId) }
