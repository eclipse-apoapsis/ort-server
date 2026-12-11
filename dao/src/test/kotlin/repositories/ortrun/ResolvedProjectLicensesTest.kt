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
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.AppliedLicenseChoice
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.LicenseChoiceSource
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.model.runs.repository.SpdxLicenseChoice
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.jdbc.selectAll

class ResolvedProjectLicensesTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    val idA = Identifier("Gradle", "com.example", "a", "1.0")
    val idB = Identifier("Gradle", "com.example", "b", "1.0")

    val licensesA = ResolvedLicenses(
        identifier = idA,
        concludedLicense = null,
        declaredLicense = "Apache-2.0 OR GPL-2.0-only",
        detectedLicense = "Apache-2.0 AND MIT",
        effectiveLicense = "Apache-2.0 AND MIT",
        appliedLicenseChoices = listOf(
            AppliedLicenseChoice(
                SpdxLicenseChoice("Apache-2.0 OR GPL-2.0-only", "Apache-2.0", "Project choice."),
                LicenseChoiceSource.PACKAGE
            ),
            AppliedLicenseChoice(
                SpdxLicenseChoice(given = null, choice = "Apache-2.0 AND MIT"),
                LicenseChoiceSource.REPOSITORY
            )
        )
    )

    /**
     * Create an ORT run with resolved projects for the given [identifiers], and resolved packages for the given
     * [packageIdentifiers].
     */
    suspend fun createOrtRun(vararg identifiers: Identifier, packageIdentifiers: Set<Identifier> = emptySet()): Long {
        val packages = packageIdentifiers.mapTo(mutableSetOf()) { dbExtension.fixtures.generatePackage(it) }

        return dbExtension.fixtures.createAnalyzerRunWithPackages(
            packages = packages,
            repositoryId = dbExtension.fixtures.repository.id,
            projects = identifiers.mapTo(mutableSetOf()) { dbExtension.fixtures.getProject(it) },
            curatedPackages = packages
        ).id
    }

    suspend fun store(ortRunId: Long, vararg licenses: ResolvedLicenses) =
        dbExtension.db.transaction { storeResolvedProjectLicenses(ortRunId, licenses.asList()) }

    suspend fun get(ortRunId: Long) = dbExtension.db.transaction { getResolvedProjectLicenses(ortRunId) }

    "storeResolvedProjectLicenses" should {
        "store the licenses and applied license choices of resolved projects" {
            val ortRunId = createOrtRun(idA, idB)

            store(ortRunId, licensesA)

            get(ortRunId) should containExactly(licensesA)
        }

        "not mark projects as resolved whose licenses are not given" {
            val ortRunId = createOrtRun(idA, idB)

            store(ortRunId, licensesA)

            dbExtension.db.transaction {
                ResolvedProjectsTable.selectAll().map { it[ResolvedProjectsTable.licensesResolved] }
            } should containExactlyInAnyOrder(true, false)
        }

        "mark projects without a license as resolved" {
            val ortRunId = createOrtRun(idA)
            val licenses = ResolvedLicenses(idA, null, null, null, null, emptyList())

            store(ortRunId, licenses)

            get(ortRunId) should containExactly(licenses)
        }

        "only store the licenses for the given ORT run" {
            val ortRunId = createOrtRun(idA)
            val otherOrtRunId = createOrtRun(idA)

            store(ortRunId, licensesA)

            get(otherOrtRunId) should beEmpty()
        }

        "not store the licenses with a resolved package with the same identifier" {
            val ortRunId = createOrtRun(idA, packageIdentifiers = setOf(idA))

            store(ortRunId, licensesA)

            dbExtension.db.transaction { getResolvedPackageLicenses(ortRunId) } should beEmpty()
            dbExtension.db.transaction { ResolvedPackageLicenseChoicesTable.selectAll().count() } shouldBe 0
        }

        "skip projects without a resolved project" {
            val ortRunId = createOrtRun(idA)

            store(ortRunId, licensesA, licensesA.copy(identifier = idB))

            get(ortRunId) should containExactly(licensesA)
        }
    }

    "getResolvedProjectLicenses" should {
        "return nothing for an ORT run without resolved licenses" {
            val ortRunId = createOrtRun(idA, idB)

            get(ortRunId) should beEmpty()
        }

        "return the licenses of all resolved projects" {
            val ortRunId = createOrtRun(idA, idB)
            val licensesB = ResolvedLicenses(
                identifier = idB,
                concludedLicense = null,
                declaredLicense = "Apache-2.0",
                detectedLicense = null,
                effectiveLicense = "Apache-2.0",
                appliedLicenseChoices = emptyList()
            )

            store(ortRunId, licensesA, licensesB)

            get(ortRunId) should containExactlyInAnyOrder(licensesA, licensesB)
        }
    }

    "Deleting an ORT run" should {
        "delete the resolved projects and the applied license choices" {
            val ortRunId = createOrtRun(idA)
            store(ortRunId, licensesA)

            dbExtension.fixtures.ortRunRepository.delete(ortRunId)

            dbExtension.db.transaction { ResolvedProjectsTable.selectAll().count() } shouldBe 0
            dbExtension.db.transaction { ResolvedProjectLicenseChoicesTable.selectAll().count() } shouldBe 0
        }
    }
})
