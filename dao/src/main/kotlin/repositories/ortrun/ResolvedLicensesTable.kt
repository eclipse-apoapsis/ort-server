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

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

/**
 * The base class for tables that store the items of an ORT run as resolved by ORT, together with the license
 * information that ORT resolved for them. The rows are created by the analyzer, and the license information is stored
 * by a later worker.
 */
sealed class ResolvedLicensesTable(name: String) : LongIdTable(name) {
    /** The ORT run the item belongs to. */
    val ortRunId = reference("ort_run_id", OrtRunsTable)

    /**
     * The identifier of the item. It ensures that there is only a single resolved item per identifier and ORT run, and
     * allows to look up resolved items by identifier.
     */
    val identifierId = reference("identifier_id", IdentifiersTable)

    /**
     * Whether the license information of the item was resolved by ORT. Only if this is true, the license columns and
     * the [applied license choices][ResolvedLicenseChoicesTable] are meaningful.
     */
    val licensesResolved = bool("licenses_resolved").default(false)

    /** The concluded license of the item, or null if it has none or the licenses were not resolved. */
    val concludedLicense = text("concluded_license").nullable()

    /** The declared license of the item, or null if it has none or the licenses were not resolved. */
    val declaredLicense = text("declared_license").nullable()

    /** The detected license of the item, or null if it has none or the licenses were not resolved. */
    val detectedLicense = text("detected_license").nullable()

    /**
     * The effective license of the item as resolved by ORT, or null if it has none, was not resolved, or could not be
     * determined as it offers too many choices to apply the license choices.
     */
    val effectiveLicense = text("effective_license").nullable()
}
