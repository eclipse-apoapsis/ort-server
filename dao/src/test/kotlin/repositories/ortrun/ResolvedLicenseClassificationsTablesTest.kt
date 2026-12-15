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

import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll

class ResolvedLicenseClassificationsTablesTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    fun insertCategory(ortRunId: Long, name: String) {
        ResolvedLicenseCategoriesTable.insert {
            it[this.ortRunId] = ortRunId
            it[this.name] = name
            it[description] = "A description."
        }
    }

    fun insertCategorization(ortRunId: Long, license: String, category: String) {
        ResolvedLicenseCategorizationsTable.insert {
            it[this.ortRunId] = ortRunId
            it[this.license] = license
            it[this.category] = category
        }
    }

    "The license categorizations" should {
        "only reference categories of the same ORT run" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id
            val otherOrtRunId = dbExtension.fixtures.createOrtRun().id

            dbExtension.db.transaction { insertCategory(ortRunId, "permissive") }

            shouldThrow<ExposedSQLException> {
                dbExtension.db.transaction {
                    insertCategorization(otherOrtRunId, "MIT", "permissive")
                }
            }
        }

        "be deleted with the categories when the ORT run is deleted" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id
            val otherOrtRunId = dbExtension.fixtures.createOrtRun().id

            dbExtension.db.transaction {
                listOf(ortRunId, otherOrtRunId).forEach {
                    insertCategory(it, "permissive")
                    insertCategorization(it, "MIT", "permissive")
                }
            }

            dbExtension.fixtures.ortRunRepository.delete(ortRunId)

            dbExtension.db.transaction {
                ResolvedLicenseCategoriesTable.selectAll().count() shouldBe 1
                ResolvedLicenseCategorizationsTable.selectAll().count() shouldBe 1
            }
        }
    }
})
