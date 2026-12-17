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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.dao.UniqueConstraintException
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.createScanResult
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll

class ResolvedFilesTableTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    val identifier = Identifier("Maven", "com.example", "package", "1.0")

    /** Create a resolved file with a license finding and a copyright finding, and return the ID of the file. */
    fun createResolvedFile(ortRunId: Long, path: String): Long {
        val scanSummary = ScanSummaryDao.new {
            startTime = Clock.System.now()
            endTime = Clock.System.now()
            hash = "hash-$ortRunId-$path"
        }

        val licenseFinding = LicenseFindingDao.new {
            this.scanSummary = scanSummary
            license = "MIT"
            this.path = path
            startLine = 1
            endLine = 2
            score = 100f
        }

        val copyrightFinding = CopyrightFindingDao.new {
            this.scanSummary = scanSummary
            statement = "Copyright (C) Example"
            this.path = path
            startLine = 1
            endLine = 1
        }

        val fileId = ResolvedFilesTable.insertAndGetId {
            it[this.ortRunId] = ortRunId
            it[identifierId] = IdentifierDao.getOrPut(identifier).id
            it[subRepositoryPath] = ""
            it[this.path] = path
            it[sha1] = "0000000000000000000000000000000000000001"
            it[sha1git] = null
        }

        val scanResultId = createScanResult(scanSummary)

        ResolvedLicenseFindingsTable.insert {
            it[resolvedFileId] = fileId
            it[licenseFindingId] = licenseFinding.id
            it[this.scanResultId] = scanResultId
        }

        ResolvedCopyrightFindingsTable.insert {
            it[resolvedFileId] = fileId
            it[copyrightFindingId] = copyrightFinding.id
            it[this.scanResultId] = scanResultId
        }

        // Ignore an existing row, so that only the resolved file can violate a unique constraint.
        ResolvedLicenseExpressionLicensesTable.insertIgnore {
            it[this.ortRunId] = ortRunId
            it[expression] = "Apache-2.0 OR MIT"
            it[license] = "MIT"
        }

        return fileId.value
    }

    "The resolved files" should {
        "be unique for an ORT run, identifier, and path" {
            val ortRunId = dbExtension.fixtures.ortRun.id

            dbExtension.db.transaction { createResolvedFile(ortRunId, "LICENSE") }

            shouldThrow<UniqueConstraintException> {
                dbExtension.db.transaction {
                    createResolvedFile(ortRunId, "LICENSE")
                }
            }
        }

        "be unique for paths that are longer than an index entry allows" {
            val ortRunId = dbExtension.fixtures.ortRun.id
            val longPath = randomText(LONG_TEXT_LENGTH)

            dbExtension.db.transaction { createResolvedFile(ortRunId, longPath) }

            shouldThrow<UniqueConstraintException> {
                dbExtension.db.transaction {
                    createResolvedFile(ortRunId, longPath)
                }
            }
        }

        "be deleted with their findings when the ORT run is deleted" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id
            val otherOrtRunId = dbExtension.fixtures.createOrtRun().id

            dbExtension.db.transaction {
                createResolvedFile(ortRunId, "LICENSE")
                createResolvedFile(otherOrtRunId, "LICENSE")
            }

            dbExtension.fixtures.ortRunRepository.delete(ortRunId)

            dbExtension.db.transaction {
                ResolvedFilesTable.selectAll().count() shouldBe 1
                ResolvedLicenseFindingsTable.selectAll().count() shouldBe 1
                ResolvedCopyrightFindingsTable.selectAll().count() shouldBe 1
                ResolvedLicenseExpressionLicensesTable.selectAll().count() shouldBe 1
                LicenseFindingDao.count() shouldBe 2
                CopyrightFindingDao.count() shouldBe 2
            }
        }
    }
})

/** A length of text that exceeds the maximum size of an index entry, even if the text is compressed. */
private const val LONG_TEXT_LENGTH = 20_000

/** Return a random text of the given [length], which cannot be compressed to less than the size of an index entry. */
private fun randomText(length: Int): String {
    val characters = ('a'..'z') + ('A'..'Z') + ('0'..'9')
    return (1..length).map { characters.random() }.joinToString("")
}
