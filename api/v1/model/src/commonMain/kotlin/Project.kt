/*
 * Copyright (C) 2025 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import org.eclipse.apoapsis.ortserver.shared.apimodel.Identifier

@Serializable
data class Project(
    val identifier: Identifier,
    val cpe: String? = null,
    val definitionFilePath: String,
    val authors: Set<String>,
    val declaredLicenses: Set<String>,
    val processedDeclaredLicense: ProcessedDeclaredLicense,
    val vcs: VcsInfo,
    val vcsProcessed: VcsInfo,
    val description: String,
    val homepageUrl: String,
    val scopeNames: Set<String>,

    /** Whether the project is excluded by the excludes of the ORT run. */
    val excluded: Boolean = false,

    /**
     * The license information that ORT resolved for the project, or null if it was not resolved for the ORT run, for
     * example because neither an evaluator nor a reporter job has run yet.
     */
    val resolvedLicenses: ResolvedLicenses? = null
)

/** Object containing values to filter a project listing with. */
@Serializable
data class ProjectFilters(
    /** Substring filter for the full project identifier. Null if not set. */
    val identifier: FilterOperatorAndValue<String>? = null,

    /** Set of displayed declared license values to filter with. Null if not set. */
    val declaredLicense: FilterOperatorAndValue<Set<String>>? = null,

    /** Substring filter for the definition file path. Null if not set. */
    val definitionFilePath: FilterOperatorAndValue<String>? = null,

    /** Filter by excluded status. True = excluded, false = not excluded, null = all. */
    val excluded: Boolean? = null
)
