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
package org.eclipse.apoapsis.ortserver.dao.queries.ortrun

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.storeResolvedFiles
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.createScanResult
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFileFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.CopyrightFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.LicenseFinding
import org.eclipse.apoapsis.ortserver.model.runs.scanner.TextLocation
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class GetResolvedFindingsForOrtRunQueryTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    val idA = Identifier("Maven", "com.example", "a", "1.0")
    val idB = Identifier("Maven", "com.example", "b", "1.0")

    /** Create an ORT run with a scanner run and return the ID of the ORT run. */
    suspend fun createOrtRun(): Long {
        val ortRun = dbExtension.fixtures.createOrtRun()
        val scannerJob = dbExtension.fixtures.createScannerJob(ortRun.id)
        dbExtension.fixtures.scannerRunRepository.create(scannerJob.id)

        return ortRun.id
    }

    /** The IDs of the scan results of the created findings. All findings of a test have different IDs. */
    val scanResultIds = mutableMapOf<Long, Long>()

    /**
     * Create a scan result with a license finding with and without a score and a copyright finding, which all have
     * the given [path], and return the IDs of the findings.
     */
    fun createFindings(path: String): Triple<Long, Long, Long> {
        val scanSummary = ScanSummaryDao.new {
            startTime = Clock.System.now()
            endTime = Clock.System.now()
            hash = "hash-$path-${Clock.System.now()}"
        }

        val licenseFinding = LicenseFindingDao.new {
            this.scanSummary = scanSummary
            license = "MIT"
            this.path = path
            startLine = 1
            endLine = 20
            score = 100f
        }

        val licenseFindingWithoutScore = LicenseFindingDao.new {
            this.scanSummary = scanSummary
            license = "Apache-2.0"
            this.path = path
            startLine = 2
            endLine = 3
            score = null
        }

        val copyrightFinding = CopyrightFindingDao.new {
            this.scanSummary = scanSummary
            statement = "Copyright (C) Example"
            this.path = path
            startLine = 1
            endLine = 1
        }

        val scanResultId = createScanResult(scanSummary)

        return Triple(licenseFinding.id.value, licenseFindingWithoutScore.id.value, copyrightFinding.id.value)
            .also { ids -> ids.toList().forEach { scanResultIds[it] = scanResultId } }
    }

    fun Set<Long>.toResolvedFileFindings() =
        mapTo(mutableSetOf()) { ResolvedFileFinding(it, scanResultIds.getValue(it)) }

    fun file(
        identifier: Identifier,
        path: String,
        licenseFindingIds: Set<Long>,
        copyrightFindingIds: Set<Long> = emptySet(),
        subRepositoryPath: String = ""
    ) = ResolvedFile(
        identifier = identifier,
        subRepositoryPath = subRepositoryPath,
        path = path,
        sha1 = null,
        sha1git = null,
        licenseFindings = licenseFindingIds.toResolvedFileFindings(),
        copyrightFindings = copyrightFindingIds.toResolvedFileFindings()
    )

    suspend fun execute(ortRunId: Long) =
        dbExtension.db.transaction { GetResolvedFindingsForOrtRunQuery(ortRunId).execute() }

    "execute" should {
        "return the resolved files of the ORT run with their findings" {
            val ortRunId = createOrtRun()
            val otherOrtRunId = createOrtRun()

            val (mitId, apacheId, copyrightId) = dbExtension.db.transaction {
                val ids = createFindings("LICENSE")

                storeResolvedFiles(
                    ortRunId,
                    listOf(
                        file(idA, "LICENSE", setOf(ids.first, ids.second), setOf(ids.third)),
                        file(idB, "LICENSE", setOf(ids.first))
                    )
                )
                storeResolvedFiles(otherOrtRunId, listOf(file(idA, "LICENSE", setOf(ids.second))))

                ids
            }

            execute(ortRunId).shouldNotBeNull() should containExactlyInAnyOrder(
                ResolvedFileFindings(
                    identifier = idA,
                    path = "LICENSE",
                    licenseFindings = mapOf(
                        mitId to LicenseFinding("MIT", TextLocation("LICENSE", 1, 20), 100f),
                        apacheId to LicenseFinding("Apache-2.0", TextLocation("LICENSE", 2, 3), null)
                    ),
                    copyrightFindings = mapOf(
                        copyrightId to CopyrightFinding("Copyright (C) Example", TextLocation("LICENSE", 1, 1))
                    )
                ),
                ResolvedFileFindings(
                    identifier = idB,
                    path = "LICENSE",
                    licenseFindings = mapOf(mitId to LicenseFinding("MIT", TextLocation("LICENSE", 1, 20), 100f)),
                    copyrightFindings = emptyMap()
                )
            )
        }

        "return the findings of a file of a sub-repository with the path of the file" {
            val ortRunId = createOrtRun()

            val (mitId, _, copyrightId) = dbExtension.db.transaction {
                val ids = createFindings("lib.c")

                storeResolvedFiles(
                    ortRunId,
                    listOf(file(idA, "vendor/lib/lib.c", setOf(ids.first), setOf(ids.third), "vendor/lib"))
                )

                ids
            }

            execute(ortRunId).shouldNotBeNull() should containExactlyInAnyOrder(
                ResolvedFileFindings(
                    identifier = idA,
                    path = "vendor/lib/lib.c",
                    licenseFindings = mapOf(
                        mitId to LicenseFinding("MIT", TextLocation("vendor/lib/lib.c", 1, 20), 100f)
                    ),
                    copyrightFindings = mapOf(
                        copyrightId to
                            CopyrightFinding("Copyright (C) Example", TextLocation("vendor/lib/lib.c", 1, 1))
                    )
                )
            )
        }

        "return an empty list if the ORT run has no resolved files" {
            val ortRunId = createOrtRun()

            dbExtension.db.transaction { storeResolvedFiles(ortRunId, emptyList()) }

            execute(ortRunId).shouldNotBeNull() should beEmpty()
        }

        "return null if the findings of the ORT run were not resolved" {
            val ortRunId = createOrtRun()

            execute(ortRunId) should beNull()
        }
    }
})
