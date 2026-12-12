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
import org.eclipse.apoapsis.ortserver.model.runs.AppliedLicenseChoice
import org.eclipse.apoapsis.ortserver.model.runs.Identifier
import org.eclipse.apoapsis.ortserver.model.runs.LicenseChoiceSource
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses
import org.eclipse.apoapsis.ortserver.model.runs.repository.SpdxLicenseChoice

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.statements.BatchUpdateStatement
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.statements.BatchUpdateBlockingExecutable
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("ResolvedLicenses")

/**
 * Store the license information [licenses] that ORT resolved for items of the ORT run with the given [ortRunId] with
 * their resolved items in [table], and mark their license information as resolved. The applied license choices are
 * stored in [choicesTable]. Items without a resolved item in this run are skipped, which is logged using the
 * [itemName], for example "package". This function must be called in a transaction.
 */
internal fun storeResolvedLicenses(
    table: ResolvedLicensesTable,
    choicesTable: ResolvedLicenseChoicesTable,
    itemName: String,
    ortRunId: Long,
    licenses: Collection<ResolvedLicenses>
) {
    if (licenses.isEmpty()) return

    val resolvedIds = getResolvedIds(table, ortRunId)
    val licensesById = licenses.mapNotNull { itemLicenses ->
        resolvedIds[itemLicenses.identifier]?.let { it to itemLicenses }
    }

    val skippedCount = licenses.size - licensesById.size
    if (skippedCount > 0) {
        logger.warn(
            "Skipping the licenses of {} {}s without a resolved {} in ORT run {}.",
            skippedCount,
            itemName,
            itemName,
            ortRunId
        )
    }

    if (licensesById.isEmpty()) return

    val update = BatchUpdateStatement(table)
    licensesById.forEach { (id, itemLicenses) ->
        update.addBatch(id)
        update[table.licensesResolved] = true
        update[table.concludedLicense] = itemLicenses.concludedLicense
        update[table.declaredLicense] = itemLicenses.declaredLicense
        update[table.detectedLicense] = itemLicenses.detectedLicense
        update[table.effectiveLicense] = itemLicenses.effectiveLicense
    }

    BatchUpdateBlockingExecutable(update).execute(TransactionManager.current())

    val choices = licensesById.flatMap { (id, itemLicenses) ->
        itemLicenses.appliedLicenseChoices.mapIndexed { position, choice -> Triple(id, position, choice) }
    }

    choicesTable.batchInsert(choices, shouldReturnGeneratedValues = false) {
        val (id, position, appliedChoice) = it
        this[choicesTable.resolvedId] = id
        this[choicesTable.position] = position
        this[choicesTable.given] = appliedChoice.licenseChoice.given
        this[choicesTable.choice] = appliedChoice.licenseChoice.choice
        this[choicesTable.comment] = appliedChoice.licenseChoice.comment
        this[choicesTable.choiceSource] = appliedChoice.source.name
    }
}

/**
 * Return the license information that ORT resolved for the items in [table] of the ORT run with the given [ortRunId],
 * with the applied license choices from [choicesTable]. Items whose license information was not resolved are not
 * contained. This function must be called in a transaction.
 */
internal fun getResolvedLicenses(
    table: ResolvedLicensesTable,
    choicesTable: ResolvedLicenseChoicesTable,
    ortRunId: Long
): List<ResolvedLicenses> {
    val resolvedItems = table.innerJoin(IdentifiersTable)
        .select(
            table.id,
            table.concludedLicense,
            table.declaredLicense,
            table.detectedLicense,
            table.effectiveLicense,
            IdentifiersTable.type,
            IdentifiersTable.namespace,
            IdentifiersTable.name,
            IdentifiersTable.version
        )
        .where { (table.ortRunId eq ortRunId) and (table.licensesResolved eq true) }
        .associate { row -> row[table.id] to row }

    if (resolvedItems.isEmpty()) return emptyList()

    val ids = resolvedItems.keys.map { it.value }

    val choices = choicesTable.select(choicesTable.columns)
        .where { choicesTable.resolvedId inList ids }
        .orderBy(choicesTable.position to SortOrder.ASC)
        .groupBy(
            { it[choicesTable.resolvedId] },
            {
                AppliedLicenseChoice(
                    licenseChoice = SpdxLicenseChoice(
                        given = it[choicesTable.given],
                        choice = it[choicesTable.choice],
                        comment = it[choicesTable.comment]
                    ),
                    source = LicenseChoiceSource.valueOf(it[choicesTable.choiceSource])
                )
            }
        )

    return resolvedItems.map { (id, row) ->
        ResolvedLicenses(
            identifier = row.toIdentifier(),
            concludedLicense = row[table.concludedLicense],
            declaredLicense = row[table.declaredLicense],
            detectedLicense = row[table.detectedLicense],
            effectiveLicense = row[table.effectiveLicense],
            appliedLicenseChoices = choices[id].orEmpty()
        )
    }
}

/** Return the IDs of the resolved items in [table] of the ORT run with the given [ortRunId] by their identifier. */
private fun getResolvedIds(table: ResolvedLicensesTable, ortRunId: Long): Map<Identifier, EntityID<Long>> =
    table.innerJoin(IdentifiersTable)
        .select(
            table.id,
            IdentifiersTable.type,
            IdentifiersTable.namespace,
            IdentifiersTable.name,
            IdentifiersTable.version
        )
        .where { table.ortRunId eq ortRunId }
        .associate { row -> row.toIdentifier() to row[table.id] }

private fun ResultRow.toIdentifier() =
    Identifier(
        type = this[IdentifiersTable.type],
        namespace = this[IdentifiersTable.namespace],
        name = this[IdentifiersTable.name],
        version = this[IdentifiersTable.version]
    )
