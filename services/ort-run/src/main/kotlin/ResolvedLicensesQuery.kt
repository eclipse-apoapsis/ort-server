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
package org.eclipse.apoapsis.ortserver.services.ortrun

import org.eclipse.apoapsis.ortserver.api.v1.model.AppliedLicenseChoice as ApiAppliedLicenseChoice
import org.eclipse.apoapsis.ortserver.api.v1.model.LicenseChoiceSource as ApiLicenseChoiceSource
import org.eclipse.apoapsis.ortserver.api.v1.model.ResolvedLicenses as ApiResolvedLicenses
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicenseChoicesTable
import org.eclipse.apoapsis.ortserver.dao.repositories.ortrun.ResolvedLicensesTable
import org.eclipse.apoapsis.ortserver.model.util.OrderDirection

import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.ColumnSet
import org.jetbrains.exposed.v1.core.Join
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.select

/**
 * Join the items of a projection with their resolved items in [resolvedTable], which have the same key of the
 * [ORT run][ortRunId] and the [identifier][identifierId]. Only resolved items whose license information was resolved
 * are joined, so that the columns of the [resolvedTable] are null for all other items. As the licenses are read from
 * the [resolvedTable] with every query, they do not become stale when they are stored after the projection was built.
 */
internal fun ColumnSet.leftJoinResolvedLicenses(
    resolvedTable: ResolvedLicensesTable,
    ortRunId: Column<Long>,
    identifierId: Column<Long>
): Join =
    join(resolvedTable, JoinType.LEFT) {
        (resolvedTable.ortRunId eq ortRunId) and
            (resolvedTable.identifierId eq identifierId) and
            (resolvedTable.licensesResolved eq true)
    }

/**
 * Return the resolved licenses of these rows of a query that [joins][leftJoinResolvedLicenses] the [resolvedTable],
 * in the order of the rows, or null for rows whose license information was not resolved. The applied license choices
 * are loaded from the [choicesTable] for these rows only, so this function should be called with the rows of a page.
 */
internal fun List<ResultRow>.toApiResolvedLicenses(
    resolvedTable: ResolvedLicensesTable,
    choicesTable: ResolvedLicenseChoicesTable
): List<ApiResolvedLicenses?> {
    val resolvedIds = mapNotNull { it.getOrNull(resolvedTable.id) }
    val choicesByResolvedId = if (resolvedIds.isEmpty()) {
        emptyMap()
    } else {
        choicesTable.select(choicesTable.columns)
            .where { choicesTable.resolvedId inList resolvedIds }
            .orderBy(choicesTable.position to SortOrder.ASC)
            .groupBy(
                { it[choicesTable.resolvedId] },
                {
                    ApiAppliedLicenseChoice(
                        given = it[choicesTable.given],
                        choice = it[choicesTable.choice],
                        comment = it[choicesTable.comment],
                        source = ApiLicenseChoiceSource.valueOf(it[choicesTable.choiceSource])
                    )
                }
            )
    }

    return map { row ->
        row.getOrNull(resolvedTable.id)?.let { resolvedId ->
            ApiResolvedLicenses(
                concludedLicense = row[resolvedTable.concludedLicense],
                declaredLicense = row[resolvedTable.declaredLicense],
                detectedLicense = row[resolvedTable.detectedLicense],
                effectiveLicense = row[resolvedTable.effectiveLicense],
                appliedLicenseChoices = choicesByResolvedId[resolvedId].orEmpty()
            )
        }
    }
}

/** Return the [SortOrder] for this direction that sorts null values last. */
internal fun OrderDirection.toNullsLastSortOrder(): SortOrder =
    when (this) {
        OrderDirection.ASCENDING -> SortOrder.ASC_NULLS_LAST
        OrderDirection.DESCENDING -> SortOrder.DESC_NULLS_LAST
    }
