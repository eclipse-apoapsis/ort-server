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

package org.eclipse.apoapsis.ortserver.model.runs

import org.eclipse.apoapsis.ortserver.model.runs.repository.SpdxLicenseChoice

/**
 * The license information of a package or project of an ORT run as resolved by ORT, with the package configurations
 * and license choices of the run applied. All license expressions are SPDX expressions that are simplified, so that
 * for example redundant licenses are removed, and sorted. A license is null if ORT has no information about it, for
 * example if no license was concluded or no license findings were detected. This is different from the license "NONE",
 * which states that the package or project has no license, and from "NOASSERTION", which states that no assertion
 * about the license is made. Both are kept as they are, if they are set for example as concluded license.
 */
data class ResolvedLicenses(
    /** The identifier of the package or project. */
    val identifier: Identifier,

    /** The concluded license, or null if there is none. Projects never have a concluded license. */
    val concludedLicense: String?,

    /** The declared license as processed by ORT, or null if there is none. */
    val declaredLicense: String?,

    /**
     * The detected license as the conjunction of all license findings, or null if there is none. License finding
     * curations are applied, and findings in excluded paths are removed.
     */
    val detectedLicense: String?,

    /**
     * The effective license with the [appliedLicenseChoices] applied. It is determined from the concluded license if
     * there is one, otherwise from the declared and detected licenses. It is null if the package or project has no
     * license at all, or if its license offers too many choices to apply the license choices in reasonable time, as
     * the number of choices to compute grows exponentially. In the latter case, the other licenses are still set.
     */
    val effectiveLicense: String?,

    /** The license choices that were applied to determine the [effectiveLicense], in the order they were applied. */
    val appliedLicenseChoices: List<AppliedLicenseChoice>
)

/** A license choice that was applied to the effective license of a package or project. */
data class AppliedLicenseChoice(
    /** The license choice. */
    val licenseChoice: SpdxLicenseChoice,

    /** Where the license choice was configured. */
    val source: LicenseChoiceSource
)

/** The source where a license choice is configured. */
enum class LicenseChoiceSource {
    /** A license choice in the repository configuration that applies only to a specific package or project. */
    PACKAGE,

    /** A license choice in the repository configuration that applies to all packages and projects. */
    REPOSITORY
}
