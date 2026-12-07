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

import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.PackagesTable
import org.eclipse.apoapsis.ortserver.dao.tables.shared.IdentifiersTable

import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

/**
 * A table to store the packages of an ORT run as resolved by ORT. Each row links the package as analyzed to the
 * package with the curations applied by ORT. If no curation changed the package, both reference the same package.
 *
 * Later workers store the data they resolve for a package in further columns, or in tables that reference this table
 * for data with multiple values.
 */
object ResolvedPackagesTable : LongIdTable("resolved_packages") {
    /** The ORT run the package belongs to. */
    val ortRunId = reference("ort_run_id", OrtRunsTable)

    /**
     * The identifier of the package. As curations cannot change the identifier, it is the same for the package as
     * analyzed and the curated package. It ensures that there is only a single resolved package per identifier and ORT
     * run, and allows to look up resolved packages by identifier.
     */
    val identifierId = reference("identifier_id", IdentifiersTable)

    /** The package as found by the analyzer. */
    val packageId = reference("package_id", PackagesTable)

    /** The package with the curations applied by ORT. It is the same as [packageId] if no curation changed it. */
    val curatedPackageId = reference("curated_package_id", PackagesTable)

    /**
     * Whether the license information of the package was resolved by ORT. Only if this is true, the license columns
     * and the [applied license choices][ResolvedPackageLicenseChoicesTable] are meaningful.
     */
    val licensesResolved = bool("licenses_resolved").default(false)

    /** The concluded license of the package, or null if it has none or the licenses were not resolved. */
    val concludedLicense = text("concluded_license").nullable()

    /** The declared license of the package, or null if it has none or the licenses were not resolved. */
    val declaredLicense = text("declared_license").nullable()

    /** The detected license of the package, or null if it has none or the licenses were not resolved. */
    val detectedLicense = text("detected_license").nullable()

    /**
     * The effective license of the package as resolved by ORT, or null if it has none, was not resolved, or could not
     * be determined as it offers too many choices to apply the license choices.
     */
    val effectiveLicense = text("effective_license").nullable()
}
