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

import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.select

/**
 * Store the license [classifications] for the licenses of the license findings of the ORT run with the given
 * [ortRunId]. This function must be called in a transaction.
 */
fun storeResolvedLicenseClassifications(ortRunId: Long, classifications: ResolvedLicenseClassifications) {
    ResolvedLicenseCategoriesTable.batchInsert(classifications.categories, shouldReturnGeneratedValues = false) {
        this[ResolvedLicenseCategoriesTable.ortRunId] = ortRunId
        this[ResolvedLicenseCategoriesTable.name] = it.name
        this[ResolvedLicenseCategoriesTable.description] = it.description
    }

    val categorizations = classifications.categorizations.flatMap { (license, categories) ->
        categories.map { license to it }
    }

    ResolvedLicenseCategorizationsTable.batchInsert(categorizations, shouldReturnGeneratedValues = false) {
        val (license, category) = it
        this[ResolvedLicenseCategorizationsTable.ortRunId] = ortRunId
        this[ResolvedLicenseCategorizationsTable.license] = license
        this[ResolvedLicenseCategorizationsTable.category] = category
    }
}

/**
 * Return the license classifications for the licenses of the license findings of the ORT run with the given
 * [ortRunId], which are empty if none were stored. This function must be called in a transaction.
 */
fun getResolvedLicenseClassifications(ortRunId: Long): ResolvedLicenseClassifications =
    ResolvedLicenseClassifications(
        categories = ResolvedLicenseCategoriesTable
            .select(ResolvedLicenseCategoriesTable.name, ResolvedLicenseCategoriesTable.description)
            .where { ResolvedLicenseCategoriesTable.ortRunId eq ortRunId }
            .mapTo(mutableSetOf()) {
                ResolvedLicenseCategory(
                    name = it[ResolvedLicenseCategoriesTable.name],
                    description = it[ResolvedLicenseCategoriesTable.description]
                )
            },
        categorizations = ResolvedLicenseCategorizationsTable
            .select(ResolvedLicenseCategorizationsTable.license, ResolvedLicenseCategorizationsTable.category)
            .where { ResolvedLicenseCategorizationsTable.ortRunId eq ortRunId }
            .groupBy({ it[ResolvedLicenseCategorizationsTable.license] }) {
                it[ResolvedLicenseCategorizationsTable.category]
            }
            .mapValues { it.value.toSet() }
    )
