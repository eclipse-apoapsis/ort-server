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
 * A table to store the single licenses that the license expressions of the license findings of an ORT run consist of,
 * as decomposed by ORT. An expression that is a single license has itself as its only single license. The table has no
 * primary key, as license expressions can be longer than an index entry allows: The rows are kept unique by an index
 * on the hashes of the expression and the license instead.
 */
object ResolvedLicenseExpressionLicensesTable : Table("resolved_license_expression_licenses") {
    val ortRunId = reference("ort_run_id", OrtRunsTable, onDelete = ReferenceOption.CASCADE)
    val expression = text("expression")
    val license = text("license")
}
