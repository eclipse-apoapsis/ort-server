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

package org.eclipse.apoapsis.ortserver.dao.utils

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactly
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe

import org.eclipse.apoapsis.ortserver.dao.test.DatabaseTestExtension
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.utils.test.Integration

class EnumerationListNameColumnTypeTest : WordSpec({
    tags(Integration)

    val dbExtension = extension(DatabaseTestExtension())

    val columnType = EnumerationListNameColumnType(Color::class)

    "notNullValueToDB()" should {
        "join the names of the enums in their order" {
            columnType.notNullValueToDB(listOf(Color.GREEN, Color.RED)) shouldBe "GREEN,RED"
        }

        "map an empty list to an empty string" {
            columnType.notNullValueToDB(emptyList()) shouldBe ""
        }
    }

    "valueFromDB()" should {
        "split the names of the enums and keep their order" {
            columnType.valueFromDB("GREEN,RED") should containExactly(Color.GREEN, Color.RED)
        }

        "map an empty string to an empty list" {
            columnType.valueFromDB("") should beEmpty()
        }

        "return a list of enums as is" {
            columnType.valueFromDB(listOf(Color.BLUE, Color.GREEN)) should containExactly(Color.BLUE, Color.GREEN)
        }

        "fail for an unknown name" {
            shouldThrow<IllegalArgumentException> {
                columnType.valueFromDB("GREEN,PURPLE")
            }
        }
    }

    "nonNullValueToString()" should {
        "return the names of the enums as a string literal" {
            // Escaping the string literal depends on the database dialect, which requires a transaction.
            dbExtension.db.transaction {
                columnType.nonNullValueToString(listOf(Color.RED, Color.BLUE)) shouldBe "'RED,BLUE'"
            }
        }
    }
})

private enum class Color { RED, GREEN, BLUE }
