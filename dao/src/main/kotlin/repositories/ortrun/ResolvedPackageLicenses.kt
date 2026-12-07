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
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedPackageLicenses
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

private val logger = LoggerFactory.getLogger("ResolvedPackageLicenses")

/**
 * Store the license information [packageLicenses] that ORT resolved for the packages of the ORT run with the given
 * [ortRunId] with their resolved packages, and mark their license information as resolved. Packages without a resolved
 * package in this run are skipped. This function must be called in a transaction.
 */
fun storeResolvedPackageLicenses(ortRunId: Long, packageLicenses: Collection<ResolvedPackageLicenses>) {
    if (packageLicenses.isEmpty()) return

    val resolvedPackageIds = getResolvedPackageIds(ortRunId)
    val licensesById = packageLicenses.mapNotNull { licenses ->
        resolvedPackageIds[licenses.identifier]?.let { it to licenses }
    }

    val skippedCount = packageLicenses.size - licensesById.size
    if (skippedCount > 0) {
        logger.warn(
            "Skipping the licenses of {} packages without a resolved package in ORT run {}.",
            skippedCount,
            ortRunId
        )
    }

    if (licensesById.isEmpty()) return

    val update = BatchUpdateStatement(ResolvedPackagesTable)
    licensesById.forEach { (id, licenses) ->
        update.addBatch(id)
        update[ResolvedPackagesTable.licensesResolved] = true
        update[ResolvedPackagesTable.concludedLicense] = licenses.concludedLicense
        update[ResolvedPackagesTable.declaredLicense] = licenses.declaredLicense
        update[ResolvedPackagesTable.detectedLicense] = licenses.detectedLicense
        update[ResolvedPackagesTable.effectiveLicense] = licenses.effectiveLicense
    }

    BatchUpdateBlockingExecutable(update).execute(TransactionManager.current())

    val choices = licensesById.flatMap { (id, licenses) ->
        licenses.appliedLicenseChoices.mapIndexed { position, choice -> Triple(id, position, choice) }
    }

    ResolvedPackageLicenseChoicesTable.batchInsert(choices, shouldReturnGeneratedValues = false) {
        val (id, position, appliedChoice) = it
        this[ResolvedPackageLicenseChoicesTable.resolvedPackageId] = id
        this[ResolvedPackageLicenseChoicesTable.position] = position
        this[ResolvedPackageLicenseChoicesTable.given] = appliedChoice.licenseChoice.given
        this[ResolvedPackageLicenseChoicesTable.choice] = appliedChoice.licenseChoice.choice
        this[ResolvedPackageLicenseChoicesTable.comment] = appliedChoice.licenseChoice.comment
        this[ResolvedPackageLicenseChoicesTable.choiceSource] = appliedChoice.source.name
    }
}

/**
 * Return the license information that ORT resolved for the packages of the ORT run with the given [ortRunId]. Packages
 * whose license information was not resolved are not contained. This function must be called in a transaction.
 */
fun getResolvedPackageLicenses(ortRunId: Long): List<ResolvedPackageLicenses> {
    val resolvedPackages = ResolvedPackagesTable.innerJoin(IdentifiersTable)
        .select(
            ResolvedPackagesTable.id,
            ResolvedPackagesTable.concludedLicense,
            ResolvedPackagesTable.declaredLicense,
            ResolvedPackagesTable.detectedLicense,
            ResolvedPackagesTable.effectiveLicense,
            IdentifiersTable.type,
            IdentifiersTable.namespace,
            IdentifiersTable.name,
            IdentifiersTable.version
        )
        .where { (ResolvedPackagesTable.ortRunId eq ortRunId) and (ResolvedPackagesTable.licensesResolved eq true) }
        .associate { row -> row[ResolvedPackagesTable.id] to row }

    if (resolvedPackages.isEmpty()) return emptyList()

    val ids = resolvedPackages.keys.map { it.value }

    val choices = ResolvedPackageLicenseChoicesTable.select(ResolvedPackageLicenseChoicesTable.columns)
        .where { ResolvedPackageLicenseChoicesTable.resolvedPackageId inList ids }
        .orderBy(ResolvedPackageLicenseChoicesTable.position to SortOrder.ASC)
        .groupBy(
            { it[ResolvedPackageLicenseChoicesTable.resolvedPackageId] },
            {
                AppliedLicenseChoice(
                    licenseChoice = SpdxLicenseChoice(
                        given = it[ResolvedPackageLicenseChoicesTable.given],
                        choice = it[ResolvedPackageLicenseChoicesTable.choice],
                        comment = it[ResolvedPackageLicenseChoicesTable.comment]
                    ),
                    source = LicenseChoiceSource.valueOf(it[ResolvedPackageLicenseChoicesTable.choiceSource])
                )
            }
        )

    return resolvedPackages.map { (id, row) ->
        ResolvedPackageLicenses(
            identifier = row.toIdentifier(),
            concludedLicense = row[ResolvedPackagesTable.concludedLicense],
            declaredLicense = row[ResolvedPackagesTable.declaredLicense],
            detectedLicense = row[ResolvedPackagesTable.detectedLicense],
            effectiveLicense = row[ResolvedPackagesTable.effectiveLicense],
            appliedLicenseChoices = choices[id].orEmpty()
        )
    }
}

/** Return the IDs of the resolved packages of the ORT run with the given [ortRunId] by their identifier. */
private fun getResolvedPackageIds(ortRunId: Long): Map<Identifier, EntityID<Long>> =
    ResolvedPackagesTable.innerJoin(IdentifiersTable)
        .select(
            ResolvedPackagesTable.id,
            IdentifiersTable.type,
            IdentifiersTable.namespace,
            IdentifiersTable.name,
            IdentifiersTable.version
        )
        .where { ResolvedPackagesTable.ortRunId eq ortRunId }
        .associate { row -> row.toIdentifier() to row[ResolvedPackagesTable.id] }

private fun ResultRow.toIdentifier() =
    Identifier(
        type = this[IdentifiersTable.type],
        namespace = this[IdentifiersTable.namespace],
        name = this[IdentifiersTable.name],
        version = this[IdentifiersTable.version]
    )
