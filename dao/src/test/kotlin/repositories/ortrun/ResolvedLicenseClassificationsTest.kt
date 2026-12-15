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
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class ResolvedLicenseClassificationsTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    suspend fun store(ortRunId: Long, classifications: ResolvedLicenseClassifications) =
        dbExtension.db.transaction { storeResolvedLicenseClassifications(ortRunId, classifications) }

    suspend fun get(ortRunId: Long) = dbExtension.db.transaction { getResolvedLicenseClassifications(ortRunId) }

    "storeResolvedLicenseClassifications" should {
        "store the license classifications of an ORT run" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id
            val otherOrtRunId = dbExtension.fixtures.createOrtRun().id

            val classifications = ResolvedLicenseClassifications(
                categories = setOf(
                    ResolvedLicenseCategory("permissive", "Licenses with permissive terms."),
                    ResolvedLicenseCategory("include-in-notice-file")
                ),
                categorizations = mapOf(
                    "MIT" to setOf("permissive", "include-in-notice-file"),
                    "GPL-2.0-only WITH Classpath-exception-2.0" to setOf("include-in-notice-file")
                )
            )
            val otherClassifications = ResolvedLicenseClassifications(
                categories = setOf(ResolvedLicenseCategory("permissive", "Another description.")),
                categorizations = mapOf("Apache-2.0" to setOf("permissive"))
            )

            store(ortRunId, classifications)
            store(otherOrtRunId, otherClassifications)

            get(ortRunId) shouldBe classifications
            get(otherOrtRunId) shouldBe otherClassifications
        }
    }

    "getResolvedLicenseClassifications" should {
        "return empty license classifications if none were stored" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id

            get(ortRunId) shouldBe ResolvedLicenseClassifications()
        }
    }
})
