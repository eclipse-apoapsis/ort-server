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
 * The license classifications of an ORT run for the single licenses that the license expressions of its license
 * findings consist of, before and after applying license finding curations.
 */
data class ResolvedLicenseClassifications(
    /** The license categories that are assigned to at least one license in [categorizations]. */
    val categories: Set<ResolvedLicenseCategory> = emptySet(),

    /**
     * The names of the [categories] assigned to single licenses, by the license. Licenses that are not contained are
     * not categorized.
     */
    val categorizations: Map<String, Set<String>> = emptyMap()
)

/** A license category of the license classifications of an ORT run. */
data class ResolvedLicenseCategory(
    /** The unique name of the category. */
    val name: String,

    /** The description of the category, which is empty if there is none. */
    val description: String = ""
)
