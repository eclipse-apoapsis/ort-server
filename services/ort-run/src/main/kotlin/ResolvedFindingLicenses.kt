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

import org.eclipse.apoapsis.ortserver.dao.queries.ortrun.ResolvedFileFindings
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedFindingConfigurations
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseCategory
import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenseClassifications

import org.ossreviewtoolkit.model.licenses.LicenseClassifications
import org.ossreviewtoolkit.utils.spdxexpression.toSpdx

/**
 * The licenses of the license findings of an ORT run, before and after applying license finding curations, with their
 * license classifications.
 */
data class ResolvedFindingLicenses(
    /**
     * The single licenses that the license expressions of the license findings and of the license finding curations
     * applied to them consist of, by the expression they are part of.
     */
    val licensesByExpression: Map<String, Set<String>>,

    /** The license classifications for all single licenses in [licensesByExpression]. */
    val classifications: ResolvedLicenseClassifications
)

/**
 * Resolve the licenses of the license findings of the given resolved [files] of an ORT run, and of the license
 * finding curations of the given [configurations] that ORT applied to them, with their classifications from the
 * [licenseClassifications] of the run. All findings are used, including those in excluded paths, and independent of
 * license choices.
 */
fun resolveFindingLicenses(
    licenseClassifications: LicenseClassifications,
    files: Collection<ResolvedFileFindings>,
    configurations: Collection<ResolvedFindingConfigurations>
): ResolvedFindingLicenses {
    val detectedExpressions = files.flatMap { file -> file.licenseFindings.values.map { it.spdxLicense } }
    val curatedExpressions = configurations.flatMap { configuration ->
        configuration.licenseFindingCurations.values.map { it.concludedLicense }
    }

    val licensesByExpression = getSingleLicenses(detectedExpressions + curatedExpressions)

    return ResolvedFindingLicenses(
        licensesByExpression = licensesByExpression,
        classifications = resolveLicenseClassifications(licenseClassifications, licensesByExpression.values.flatten())
    )
}

/**
 * Return the part of the given [licenseClassifications] that applies to the given single [licenses]: the categories
 * assigned to these licenses, and of the categories only those that are assigned to at least one of them. A license
 * is looked up like by ORT, so a license with an exception is only categorized if there is a categorization for the
 * license with this exception.
 */
internal fun resolveLicenseClassifications(
    licenseClassifications: LicenseClassifications,
    licenses: Collection<String>
): ResolvedLicenseClassifications {
    val categorizations = licenses.toSet().mapNotNull { license ->
        licenseClassifications[license.toSpdx()]?.takeUnless { it.isEmpty() }?.let { license to it }
    }.toMap()

    val usedCategories = categorizations.values.flatMapTo(mutableSetOf()) { it }

    return ResolvedLicenseClassifications(
        categories = licenseClassifications.categories.filter { it.name in usedCategories }
            .mapTo(mutableSetOf()) { ResolvedLicenseCategory(it.name, it.description) },
        categorizations = categorizations
    )
}
