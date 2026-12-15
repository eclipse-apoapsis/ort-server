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
 * A table to store the [categories][ResolvedLicenseCategoriesTable] that the license classifications of an ORT run
 * assign to the single licenses of its license findings. A license without rows is not categorized.
 */
object ResolvedLicenseCategorizationsTable : Table("resolved_license_categorizations") {
    val ortRunId = reference("ort_run_id", OrtRunsTable, onDelete = ReferenceOption.CASCADE)
    val license = text("license")

    /** The name of the category. */
    val category = text("category")

    override val primaryKey: PrimaryKey
        get() = PrimaryKey(ortRunId, license, category, name = "${tableName}_pkey")
}
