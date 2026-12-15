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
import io.kotest.matchers.maps.beEmpty
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class ResolvedLicenseExpressionsTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    suspend fun store(ortRunId: Long, vararg licensesByExpression: Pair<String, Set<String>>) =
        dbExtension.db.transaction { storeResolvedLicenseExpressions(ortRunId, licensesByExpression.toMap()) }

    suspend fun get(ortRunId: Long) = dbExtension.db.transaction { getResolvedLicenseExpressions(ortRunId) }

    "storeResolvedLicenseExpressions" should {
        "store the single licenses of the expressions of an ORT run" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id
            val otherOrtRunId = dbExtension.fixtures.createOrtRun().id

            store(ortRunId, "MIT" to setOf("MIT"), "Apache-2.0 OR MIT" to setOf("Apache-2.0", "MIT"))
            store(otherOrtRunId, "BSD-3-Clause" to setOf("BSD-3-Clause"))

            get(ortRunId) shouldBe mapOf("MIT" to setOf("MIT"), "Apache-2.0 OR MIT" to setOf("Apache-2.0", "MIT"))
        }

        "ignore single licenses that are already stored" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id

            store(ortRunId, "MIT" to setOf("MIT"))
            store(ortRunId, "MIT" to setOf("MIT"), "Apache-2.0" to setOf("Apache-2.0"))

            get(ortRunId) shouldBe mapOf("MIT" to setOf("MIT"), "Apache-2.0" to setOf("Apache-2.0"))
        }

        "store expressions that are longer than an index entry allows" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id
            val characters = ('a'..'z') + ('A'..'Z') + ('0'..'9')

            // Use random licenses, so that the expression cannot be compressed to less than the size of an index entry.
            val licenses = (1..500).mapTo(mutableSetOf()) { _ ->
                "LicenseRef-" + (1..40).map { characters.random() }.joinToString("")
            }
            val expression = licenses.joinToString(" OR ")

            store(ortRunId, expression to licenses)
            store(ortRunId, expression to licenses)

            get(ortRunId) shouldBe mapOf(expression to licenses)
        }

        "store nothing for an expression without single licenses" {
            val ortRunId = dbExtension.fixtures.createOrtRun().id

            store(ortRunId, "NONE" to emptySet())

            get(ortRunId) should beEmpty()
        }
    }
})
