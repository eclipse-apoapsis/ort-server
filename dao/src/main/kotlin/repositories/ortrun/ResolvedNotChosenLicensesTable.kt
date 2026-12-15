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

import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

/**
 * A table to store the single licenses of the packages and projects of an ORT run that are not part of the effective
 * license because of a license choice, with the license choice that removed them.
 */
object ResolvedNotChosenLicensesTable : Table("resolved_not_chosen_licenses") {
    val ortRunId = reference("ort_run_id", OrtRunsTable, onDelete = ReferenceOption.CASCADE)
    val identifierId = reference("identifier_id", IdentifiersTable)
    val license = text("license")

    /**
     * The license expression that the license choice was applied to, or null if it was applied to the complete license
     * expression.
     */
    val given = text("given").nullable()

    /** The license expression that was chosen instead. */
    val choice = text("choice")

    override val primaryKey: PrimaryKey
        get() = PrimaryKey(ortRunId, identifierId, license, name = "${tableName}_pkey")
}
