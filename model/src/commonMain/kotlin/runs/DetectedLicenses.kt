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

/**
 * The filters for the detected licenses of an ORT run. They are applied to the license findings that ORT assigns to
 * the packages and projects of the run.
 */
data class DetectedLicenseFilters(
    /** The status of the findings. If empty, findings with any status match. */
    val statuses: Set<LicenseFindingStatus> = emptySet(),

    /** Whether findings of excluded packages and projects match. */
    val includeExcluded: Boolean = true,

    /**
     * The names of license categories. A finding matches if one of its licenses has one of these categories. The
     * categories are only known if the configuration was applied to the findings, otherwise this filter is ignored.
     */
    val categories: Set<String> = emptySet(),

    /** Whether a finding also matches the [categories] if one of its licenses has no category at all. */
    val uncategorized: Boolean = false,

    /**
     * Whether licenses that are not part of the effective license of the package or project because of a license
     * choice are ignored. Findings that only have such licenses do not match.
     */
    val hideNotChosen: Boolean = false,

    /** A single license that the expression of the findings must contain. */
    val license: String? = null,

    /** The license expression of the findings, after applying license finding curations. */
    val expression: String? = null,

    /** The identifier of the package or project of the findings. */
    val identifier: Identifier? = null,

    /**
     * Whether only findings of projects match, or only findings of packages. If null, findings of both match. If a
     * project is also a package of the run, it is a project.
     */
    val isProject: Boolean? = null,

    /** The name of the scanner that created the findings. If null, the findings of all scanners match. */
    val scanner: String? = null
)

/** The findings of an ORT run for a single license. */
data class DetectedLicense(
    val license: String,

    /** The names of the license categories of the license, which are empty if they are not known. */
    val categories: Set<String>,

    /** The number of findings whose expression contains the license. */
    val findingCount: Long,

    /** The number of packages and projects with these findings. */
    val packageCount: Long
)

/** The findings of an ORT run for a license expression. */
data class DetectedLicenseExpression(
    val expression: String,

    /** The single licenses the expression consists of. */
    val licenses: List<String>,

    /** The number of findings with the expression. */
    val findingCount: Long,

    /** The number of packages and projects with these findings. */
    val packageCount: Long
)

/** The findings of an ORT run for a package or project. */
data class DetectedLicensePackage(
    val identifier: Identifier,

    /** The package URL of the package, or null for a project. */
    val purl: String?,

    /** Whether this is a project. */
    val isProject: Boolean,

    /** Whether the package or project is excluded. */
    val excluded: Boolean,

    /** The number of findings of the package or project. */
    val findingCount: Long,

    /** The number of different license expressions of these findings. */
    val expressionCount: Long
)
