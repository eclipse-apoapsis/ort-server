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

package org.eclipse.apoapsis.ortserver.dao.repositories.ortrun

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.selectAll

class ResolvedFilesTest : WordSpec({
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

    /** Create the given number of license and copyright findings and return their IDs. */
    suspend fun createFindings(count: Int): Pair<List<Long>, List<Long>> =
        dbExtension.db.transaction {
            val scanSummary = ScanSummaryDao.new {
                startTime = Clock.System.now()
                endTime = Clock.System.now()
                hash = "hash"
            }

            val licenseFindingIds = (1..count).map { index ->
                LicenseFindingDao.new {
                    this.scanSummary = scanSummary
                    license = "MIT"
                    path = "file"
                    startLine = index
                    endLine = index
                    score = 100f
                }.id.value
            }

            val copyrightFindingIds = (1..count).map { index ->
                CopyrightFindingDao.new {
                    this.scanSummary = scanSummary
                    statement = "Copyright (C) Example"
                    path = "file"
                    startLine = index
                    endLine = index
                }.id.value
            }

            licenseFindingIds to copyrightFindingIds
        }

    suspend fun store(ortRunId: Long, vararg files: ResolvedFile) =
        dbExtension.db.transaction { storeResolvedFiles(ortRunId, files.asList()) }

    suspend fun get(ortRunId: Long) = dbExtension.db.transaction { getResolvedFiles(ortRunId) }

    "storeResolvedFiles" should {
        "store the files with their findings" {
            val ortRunId = createOrtRun()
            val (licenseFindingIds, copyrightFindingIds) = createFindings(3)

            val files = arrayOf(
                ResolvedFile(
                    identifier = idA,
                    subRepositoryPath = "",
                    path = "LICENSE",
                    sha1 = "1111111111111111111111111111111111111111",
                    sha1git = "2222222222222222222222222222222222222222",
                    licenseFindingIds = setOf(licenseFindingIds[0], licenseFindingIds[1]),
                    copyrightFindingIds = setOf(copyrightFindingIds[0])
                ),
                ResolvedFile(
                    identifier = idA,
                    subRepositoryPath = "vendor/lib",
                    path = "vendor/lib/lib.c",
                    sha1 = null,
                    sha1git = null,
                    licenseFindingIds = emptySet(),
                    copyrightFindingIds = setOf(copyrightFindingIds[1], copyrightFindingIds[2])
                ),
                ResolvedFile(
                    identifier = idB,
                    subRepositoryPath = "",
                    path = "LICENSE",
                    sha1 = "1111111111111111111111111111111111111111",
                    sha1git = null,
                    licenseFindingIds = setOf(licenseFindingIds[0]),
                    copyrightFindingIds = emptySet()
                )
            )

            store(ortRunId, *files)

            get(ortRunId).shouldNotBeNull() should containExactlyInAnyOrder(*files)
        }

        "mark the findings as resolved if there are no files" {
            val ortRunId = createOrtRun()

            store(ortRunId)

            get(ortRunId).shouldNotBeNull() should beEmpty()
        }

        "only store the files for the given ORT run" {
            val ortRunId = createOrtRun()
            val otherOrtRunId = createOrtRun()
            val (licenseFindingIds, _) = createFindings(1)

            store(ortRunId, ResolvedFile(idA, "", "LICENSE", null, null, licenseFindingIds.toSet(), emptySet()))
            store(otherOrtRunId)

            get(otherOrtRunId).shouldNotBeNull() should beEmpty()
        }

        "reuse existing identifiers and create missing ones" {
            val ortRunId = createOrtRun()
            val otherOrtRunId = createOrtRun()
            val (licenseFindingIds, _) = createFindings(1)
            val fileA = ResolvedFile(idA, "", "LICENSE", null, null, licenseFindingIds.toSet(), emptySet())
            val fileB = fileA.copy(identifier = idB)

            store(ortRunId, fileA)
            store(otherOrtRunId, fileA, fileB)

            get(otherOrtRunId).shouldNotBeNull() should containExactlyInAnyOrder(fileA, fileB)

            dbExtension.db.transaction {
                IdentifiersTable.selectAll().map { IdentifierDao.wrapRow(it).mapToModel() }
            } should containExactlyInAnyOrder(idA, idB)
        }
    }

    "getResolvedFiles" should {
        "return null if the findings of the ORT run were not resolved" {
            val ortRunId = createOrtRun()
            val otherOrtRunId = createOrtRun()

            store(otherOrtRunId)

            get(ortRunId) should beNull()
        }

        "return null if the ORT run has no scanner run" {
            get(dbExtension.fixtures.createOrtRun().id) should beNull()
        }
    }
})
