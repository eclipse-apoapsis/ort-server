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
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.LicenseFindingCurationDao
import org.eclipse.apoapsis.ortserver.dao.repositories.repositoryconfiguration.PathExcludeDao
import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifierDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.createScanResult
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCurationReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll

class ResolvedFindingConfigurationsTablesTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    val identifier = Identifier("Maven", "com.example", "package", "1.0")
    val curation = LicenseFindingCuration(
        path = "LICENSE",
        concludedLicense = "Apache-2.0",
        reason = LicenseFindingCurationReason.INCORRECT
    )

    /** Insert the [curation] for the license [finding] of the [file]. */
    fun insertCuration(file: Long, finding: Long) {
        ResolvedLicenseFindingCurationsTable.insert {
            it[resolvedFileId] = file
            it[licenseFindingId] = finding
            it[licenseFindingCurationId] = LicenseFindingCurationDao.getOrPut(curation).id
        }
    }

    /**
     * Create a resolved file with a license finding and a copyright finding, to which all kinds of configurations are
     * applied, and a not chosen license for the [identifier]. Return the IDs of the file and of the license finding.
     */
    fun createConfiguredFile(ortRunId: Long): Pair<Long, Long> {
        val scanSummary = ScanSummaryDao.new {
            startTime = Clock.System.now()
            endTime = Clock.System.now()
            hash = "hash-$ortRunId"
        }

        val licenseFinding = LicenseFindingDao.new {
            this.scanSummary = scanSummary
            license = "MIT"
            path = "LICENSE"
            startLine = 1
            endLine = 2
            score = 100f
        }

        val copyrightFinding = CopyrightFindingDao.new {
            this.scanSummary = scanSummary
            statement = "Copyright (C) Example"
            path = "LICENSE"
            startLine = 1
            endLine = 1
        }

        val identifierId = IdentifierDao.getOrPut(identifier).id

        val fileId = ResolvedFilesTable.insertAndGetId {
            it[this.ortRunId] = ortRunId
            it[this.identifierId] = identifierId
            it[subRepositoryPath] = ""
            it[path] = "LICENSE"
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
            it[garbage] = true
        }

        insertCuration(fileId.value, licenseFinding.id.value)

        ResolvedFilePathExcludesTable.insert {
            it[resolvedFileId] = fileId
            it[pathExcludeId] = PathExcludeDao.getOrPut(PathExclude("LICENSE", "OTHER")).id
        }

        ResolvedCopyrightFindingMatchesTable.insert {
            it[resolvedFileId] = fileId
            it[copyrightFindingId] = copyrightFinding.id
            it[licenseResolvedFileId] = fileId
            it[licenseFindingId] = licenseFinding.id
        }

        ResolvedNotChosenLicensesTable.insert {
            it[this.ortRunId] = ortRunId
            it[this.identifierId] = identifierId
            it[license] = "GPL-2.0-only"
            it[given] = "GPL-2.0-only OR MIT"
            it[choice] = "MIT"
        }

        return fileId.value to licenseFinding.id.value
    }

    "The configurations applied to resolved findings" should {
        "allow only one curation for a license finding of a file" {
            val ortRunId = dbExtension.fixtures.ortRun.id

            val (fileId, licenseFindingId) = dbExtension.db.transaction { createConfiguredFile(ortRunId) }

            shouldThrow<UniqueConstraintException> {
                dbExtension.db.transaction { insertCuration(fileId, licenseFindingId) }
            }
        }

        "be deleted when the ORT run is deleted" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id
            val otherOrtRunId = dbExtension.fixtures.createOrtRun().id

            dbExtension.db.transaction {
                createConfiguredFile(ortRunId)
                createConfiguredFile(otherOrtRunId)
            }

            dbExtension.fixtures.ortRunRepository.delete(ortRunId)

            dbExtension.db.transaction {
                ResolvedLicenseFindingCurationsTable.selectAll().count() shouldBe 1
                ResolvedFilePathExcludesTable.selectAll().count() shouldBe 1
                ResolvedCopyrightFindingMatchesTable.selectAll().count() shouldBe 1
                ResolvedNotChosenLicensesTable.selectAll().count() shouldBe 1
                LicenseFindingCurationDao.count() shouldBe 1
                PathExcludeDao.count() shouldBe 1
            }
        }
    }
})
