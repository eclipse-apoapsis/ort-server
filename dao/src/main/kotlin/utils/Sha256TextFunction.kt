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

import org.jetbrains.exposed.v1.core.BasicBinaryColumnType
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.CustomFunction
import org.jetbrains.exposed.v1.core.Expression
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.QueryBuilder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.stringLiteral

/**
 * A call of the database function `sha256_text`, which returns the SHA-256 hash of a text, or null for null. It is
 * used for looking up text values that can exceed the maximum length of an index entry, through an index on the same
 * function. Unlike [DigestFunction], it does not need the pgcrypto extension.
 */
class Sha256TextFunction(
    private val expression: Expression<out String?>
) : CustomFunction<ByteArray>("sha256_text", BasicBinaryColumnType()) {
    override fun toQueryBuilder(queryBuilder: QueryBuilder) = queryBuilder {
        append("sha256_text(")
        expression.toQueryBuilder(this)
        append(")")
    }
}

/**
 * Return a condition that this column equals the given [value], comparing the SHA-256 hashes of the texts, so that the
 * condition can use an index on `sha256_text` of the column. A null [value] matches a null in the column.
 */
fun Column<String?>.sha256Eq(value: String?): Op<Boolean> =
    if (value == null) {
        isNull()
    } else {
        Sha256TextFunction(this) eq Sha256TextFunction(stringLiteral(value))
    }
