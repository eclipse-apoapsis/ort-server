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
package org.eclipse.apoapsis.ortserver.api.v1.model

import kotlinx.serialization.Serializable

/**
 * The license information of a package or project of an ORT run as resolved by ORT, with the package configurations
 * and license choices of the run applied. All license expressions are simplified and sorted SPDX expressions. A
 * license is null if ORT has no information about it, for example if no license was concluded or no license findings
 * were detected.
 */
@Serializable
data class ResolvedLicenses(
    /** The concluded license, or null if there is none. Projects never have a concluded license. */
    val concludedLicense: String? = null,

    /** The declared license as processed by ORT, or null if there is none. */
    val declaredLicense: String? = null,

    /**
     * The detected license as the conjunction of all license findings, or null if there is none. License finding
     * curations are applied, and findings in excluded paths are removed.
     */
    val detectedLicense: String? = null,

    /**
     * The effective license with the [appliedLicenseChoices] applied. It is determined from the concluded license if
     * there is one, otherwise from the declared and detected licenses. It is null if there is no license at all, or
     * if the license offers too many choices to apply the license choices in reasonable time.
     */
    val effectiveLicense: String? = null,

    /** The license choices that were applied to determine the [effectiveLicense], in the order they were applied. */
    val appliedLicenseChoices: List<AppliedLicenseChoice> = emptyList()
)

/** A license choice that was applied to the effective license of a package or project. */
@Serializable
data class AppliedLicenseChoice(
    /**
     * The license expression, or the sub-expression of the license, that the choice was applied to, or null if it was
     * applied to the complete license expression.
     */
    val given: String? = null,

    /** The license expression that was chosen. */
    val choice: String,

    /** The comment that explains the license choice, which is empty if there is none. */
    val comment: String = "",

    /** Where the license choice was configured. */
    val source: LicenseChoiceSource
)

/** The source where a license choice is configured. */
@Serializable
enum class LicenseChoiceSource {
    /** A license choice in the repository configuration that applies only to a specific package or project. */
    PACKAGE,

    /** A license choice in the repository configuration that applies to all packages and projects. */
    REPOSITORY
}
