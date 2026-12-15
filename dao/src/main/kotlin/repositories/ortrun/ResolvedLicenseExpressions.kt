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

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.select

/**
 * Store the single licenses that license expressions of the license findings of the ORT run with the given [ortRunId]
 * consist of. The [licensesByExpression] are the single licenses by the expression they are part of. Entries that are
 * already stored for the run are ignored, so that the function can be called again when further expressions become
 * known, for example by license finding curations. This function must be called in a transaction.
 */
fun storeResolvedLicenseExpressions(ortRunId: Long, licensesByExpression: Map<String, Set<String>>) {
    val rows = licensesByExpression.flatMap { (expression, licenses) -> licenses.map { expression to it } }

    ResolvedLicenseExpressionLicensesTable.batchInsert(rows, ignore = true, shouldReturnGeneratedValues = false) {
        val (expression, license) = it
        this[ResolvedLicenseExpressionLicensesTable.ortRunId] = ortRunId
        this[ResolvedLicenseExpressionLicensesTable.expression] = expression
        this[ResolvedLicenseExpressionLicensesTable.license] = license
    }
}

/**
 * Return the single licenses that the license expressions of the license findings of the ORT run with the given
 * [ortRunId] consist of, by the expression they are part of. This function must be called in a transaction.
 */
fun getResolvedLicenseExpressions(ortRunId: Long): Map<String, Set<String>> =
    ResolvedLicenseExpressionLicensesTable
        .select(ResolvedLicenseExpressionLicensesTable.expression, ResolvedLicenseExpressionLicensesTable.license)
        .where { ResolvedLicenseExpressionLicensesTable.ortRunId eq ortRunId }
        .groupBy({ it[ResolvedLicenseExpressionLicensesTable.expression] }) {
            it[ResolvedLicenseExpressionLicensesTable.license]
        }
        .mapValues { it.value.toSet() }
