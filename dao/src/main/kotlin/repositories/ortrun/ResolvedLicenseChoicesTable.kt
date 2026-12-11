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

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

/**
 * The base class for tables that store the license choices that ORT applied to the effective license of the items of
 * a [resolvedTable], in the order they were applied. The column that references the resolved item is named
 * [resolvedIdName].
 */
sealed class ResolvedLicenseChoicesTable(
    name: String,
    resolvedIdName: String,
    resolvedTable: ResolvedLicensesTable
) : Table(name) {
    /** The resolved item to whose effective license the license choice was applied. */
    val resolvedId = reference(resolvedIdName, resolvedTable, onDelete = ReferenceOption.CASCADE)

    /** The position of the license choice in the order the license choices were applied, starting at 0. */
    val position = integer("position")

    /**
     * The license expression, or the sub-expression of the license, that the choice was applied to, or null if it was
     * applied to the complete license expression.
     */
    val given = text("given").nullable()

    /** The license expression that was chosen. */
    val choice = text("choice")

    /** The comment that explains the license choice, which is empty if there is none. */
    val comment = text("comment")

    /** The name of the [LicenseChoiceSource][org.eclipse.apoapsis.ortserver.model.runs.LicenseChoiceSource]. */
    val choiceSource = text("source")

    override val primaryKey = PrimaryKey(resolvedId, position)
}
