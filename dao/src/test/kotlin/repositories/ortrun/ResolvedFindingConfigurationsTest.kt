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
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should

import kotlin.time.Clock

import org.eclipse.apoapsis.ortserver.dao.tables.CopyrightFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.LicenseFindingDao
import org.eclipse.apoapsis.ortserver.dao.tables.ScanSummaryDao
import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.test.createScanResult
import org.eclipse.apoapsis.ortserver.dao.test.toResolvedFileFindings
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.NotChosenLicense
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFile
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFinding
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCuration
import org.eclipse.apoapsis.ortserver.model.runs.repository.LicenseFindingCurationReason
import org.eclipse.apoapsis.ortserver.model.runs.repository.PathExclude
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class ResolvedFindingConfigurationsTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    val idA = Identifier("Maven", "com.example", "a", "1.0")
    val idB = Identifier("Maven", "com.example", "b", "1.0")

    val curation = LicenseFindingCuration(
        path = "src/**",
        startLines = listOf(1, 2),
        lineCount = 1,
        detectedLicense = "MIT",
        concludedLicense = "Apache-2.0",
        reason = LicenseFindingCurationReason.INCORRECT,
        comment = "The file is licensed under Apache-2.0."
    )
    val removal = LicenseFindingCuration(
        path = "src/**",
        concludedLicense = "NONE",
        reason = LicenseFindingCurationReason.DOCUMENTATION_OF
    )
    val testExclude = PathExclude("src/test/**", "TEST_OF", "Tests.")
    val otherExclude = PathExclude("**/*.c", "OTHER")

    /** The IDs of the license and copyright findings. */
    lateinit var licenseFindingIds: List<Long>
    lateinit var copyrightFindingIds: List<Long>

    /**
     * Create an ORT run with a scanner run, and the resolved files "LICENSE" and "src/test/test.c" for [idA] and
     * "LICENSE" for [idB], which all have the first two license findings and the first two copyright findings. Return
     * the ID of the ORT run.
     */
    suspend fun createOrtRun(): Long {
        val ortRun = dbExtension.fixtures.createOrtRun()
        val scannerJob = dbExtension.fixtures.createScannerJob(ortRun.id)
        dbExtension.fixtures.scannerRunRepository.create(scannerJob.id)

        dbExtension.db.transaction {
            val scanSummary = ScanSummaryDao.new {
                startTime = Clock.System.now()
                endTime = Clock.System.now()
                hash = "hash-${ortRun.id}"
            }

            val scanResultId = createScanResult(scanSummary)

            licenseFindingIds = (1..2).map { index ->
                LicenseFindingDao.new {
                    this.scanSummary = scanSummary
                    license = "MIT"
                    path = "file"
                    startLine = index
                    endLine = index
                    score = 100f
                }.id.value
            }

            copyrightFindingIds = (1..2).map { index ->
                CopyrightFindingDao.new {
                    this.scanSummary = scanSummary
                    statement = "Copyright (C) Example"
                    path = "file"
                    startLine = index
                    endLine = index
                }.id.value
            }

            storeResolvedFiles(
                ortRun.id,
                listOf(idA to "LICENSE", idA to "src/test/test.c", idB to "LICENSE").map { (identifier, path) ->
                    ResolvedFile(
                        identifier = identifier,
                        subRepositoryPath = "",
                        path = path,
                        sha1 = null,
                        sha1git = null,
                        licenseFindings = licenseFindingIds.toResolvedFileFindings(scanResultId),
                        copyrightFindings = copyrightFindingIds.toResolvedFileFindings(scanResultId)
                    )
                }
            )
        }

        return ortRun.id
    }

    suspend fun store(ortRunId: Long, vararg configurations: ResolvedFindingConfigurations) =
        dbExtension.db.transaction { storeResolvedFindingConfigurations(ortRunId, configurations.asList()) }

    suspend fun get(ortRunId: Long) = dbExtension.db.transaction { getResolvedFindingConfigurations(ortRunId) }

    "storeResolvedFindingConfigurations" should {
        "store the configurations applied to the findings" {
            val ortRunId = createOrtRun()

            val configurations = arrayOf(
                ResolvedFindingConfigurations(
                    identifier = idA,
                    licenseFindingCurations = mapOf(
                        ResolvedFinding("src/test/test.c", licenseFindingIds[0]) to curation,
                        ResolvedFinding("src/test/test.c", licenseFindingIds[1]) to removal
                    ),
                    pathExcludes = mapOf("src/test/test.c" to setOf(testExclude, otherExclude)),
                    copyrightFindingMatches = mapOf(
                        ResolvedFinding("LICENSE", copyrightFindingIds[0]) to setOf(
                            ResolvedFinding("LICENSE", licenseFindingIds[0]),
                            ResolvedFinding("LICENSE", licenseFindingIds[1])
                        ),
                        ResolvedFinding("src/test/test.c", copyrightFindingIds[0]) to setOf(
                            ResolvedFinding("LICENSE", licenseFindingIds[0])
                        )
                    ),
                    garbageCopyrightFindings = setOf(
                        ResolvedFinding("LICENSE", copyrightFindingIds[1]),
                        ResolvedFinding("src/test/test.c", copyrightFindingIds[1])
                    ),
                    notChosenLicenses = setOf(
                        NotChosenLicense("GPL-2.0-only", given = "GPL-2.0-only OR MIT", choice = "MIT"),
                        NotChosenLicense("LGPL-2.1-only", given = null, choice = "MIT")
                    )
                ),
                ResolvedFindingConfigurations(
                    identifier = idB,
                    licenseFindingCurations = mapOf(ResolvedFinding("LICENSE", licenseFindingIds[0]) to curation)
                )
            )

            store(ortRunId, *configurations)

            get(ortRunId).shouldNotBeNull() should containExactlyInAnyOrder(*configurations)
        }

        "store the configurations of a package without resolved files" {
            val ortRunId = createOrtRun()
            val configuration = ResolvedFindingConfigurations(
                identifier = Identifier("Maven", "com.example", "c", "1.0"),
                notChosenLicenses = setOf(NotChosenLicense("GPL-2.0-only", given = null, choice = "MIT"))
            )

            store(ortRunId, configuration)

            get(ortRunId).shouldNotBeNull() should containExactly(configuration)
        }

        "skip the configurations applied to files that are not resolved" {
            val ortRunId = createOrtRun()

            store(
                ortRunId,
                ResolvedFindingConfigurations(
                    identifier = idB,
                    licenseFindingCurations = mapOf(ResolvedFinding("unknown", licenseFindingIds[0]) to curation),
                    pathExcludes = mapOf("unknown" to setOf(testExclude), "LICENSE" to setOf(otherExclude)),
                    copyrightFindingMatches = mapOf(
                        ResolvedFinding("LICENSE", copyrightFindingIds[0]) to setOf(
                            ResolvedFinding("unknown", licenseFindingIds[0])
                        )
                    ),
                    garbageCopyrightFindings = setOf(ResolvedFinding("unknown", copyrightFindingIds[0]))
                )
            )

            get(ortRunId).shouldNotBeNull() should containExactly(
                ResolvedFindingConfigurations(
                    identifier = idB,
                    pathExcludes = mapOf("LICENSE" to setOf(otherExclude))
                )
            )
        }

        "mark the findings as configured if there are no configurations" {
            val ortRunId = createOrtRun()

            store(ortRunId)

            get(ortRunId).shouldNotBeNull() should beEmpty()
        }

        "not affect other ORT runs" {
            val ortRunId = createOrtRun()
            val otherOrtRunId = createOrtRun()

            store(
                ortRunId,
                ResolvedFindingConfigurations(
                    identifier = idA,
                    pathExcludes = mapOf("LICENSE" to setOf(otherExclude))
                )
            )

            get(otherOrtRunId) should beNull()
        }
    }

    "getResolvedFindingConfigurations" should {
        "return null if the configurations were not stored" {
            val ortRunId = createOrtRun()

            get(ortRunId) should beNull()
        }
    }
})
