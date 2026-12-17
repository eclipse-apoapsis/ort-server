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
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFileFinding

/**
 * Create a scan result with the given [scanSummary] that the scanner with the given [scannerName] created for a Git
 * repository, and return its ID. This function must be called in a transaction.
 */
fun createScanResult(scanSummary: ScanSummaryDao, scannerName: String = "ScanCode"): Long =
    ScanResultDao.new {
        vcsType = "GIT"
        vcsUrl = "https://example.com/repository.git"
        vcsRevision = "0000000000000000000000000000000000000000"
        this.scanSummary = scanSummary
        this.scannerName = scannerName
        scannerVersion = "32.0.0"
        scannerConfiguration = "--license --copyright"
    }.id.value

/** Return the findings with these IDs as findings of the scan result with the given [scanResultId]. */
fun Iterable<Long>.toResolvedFileFindings(scanResultId: Long): Set<ResolvedFileFinding> =
    mapTo(mutableSetOf()) { ResolvedFileFinding(findingId = it, scanResultId = scanResultId) }
