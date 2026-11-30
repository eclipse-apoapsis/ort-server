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

import kotlin.reflect.KClass

import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.ColumnType
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.TextColumnType

/**
 * A column type for storing lists of enums of type [T] by their names in a text column. The names are separated by
 * commas, and the order of the list is kept. An empty list is stored as an empty string, so that it can be
 * distinguished from `NULL` in nullable columns.
 */
class EnumerationListNameColumnType<T : Enum<T>>(val klass: KClass<T>) : ColumnType<List<T>>() {
    private val textColumnType = TextColumnType()

    override fun sqlType(): String = textColumnType.sqlType()

    override fun valueFromDB(value: Any): List<T> =
        when (value) {
            is String -> value.split(SEPARATOR).filterNot { it.isEmpty() }.map(::toEnum)
            is List<*> -> value.map { klass.java.cast(it) }
            else -> error("Unexpected value of type ${value::class.qualifiedName} for a list of ${klass.simpleName}.")
        }

    override fun notNullValueToDB(value: List<T>): Any = value.joinToString(SEPARATOR) { it.name }

    override fun nonNullValueToString(value: List<T>): String =
        textColumnType.nonNullValueToString(value.joinToString(SEPARATOR) { it.name })

    override fun equals(other: Any?): Boolean =
        other is EnumerationListNameColumnType<*> && other.klass == klass && other.nullable == nullable

    override fun hashCode(): Int = 31 * klass.hashCode() + nullable.hashCode()

    private fun toEnum(name: String): T = java.lang.Enum.valueOf(klass.java, name)

    private companion object {
        const val SEPARATOR = ","
    }
}

/**
 * Create a column with the specified [name] for storing lists of enums of type [T] by their names, see
 * [EnumerationListNameColumnType].
 */
inline fun <reified T : Enum<T>> Table.enumerationListByName(name: String): Column<List<T>> =
    registerColumn(name, EnumerationListNameColumnType(T::class))
