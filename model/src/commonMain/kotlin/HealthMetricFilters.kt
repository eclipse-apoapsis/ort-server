/*
 * Copyright (C) 2024 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.model

import org.eclipse.apoapsis.ortserver.model.util.FilterOperatorAndValue

/** Filters to apply when querying for the health metrics of a run. */
data class HealthMetricFilters(
    /** Substring filter for the identifier. */
    val identifier: FilterOperatorAndValue<String>? = null,

    /** Substring filter for the PURL, or for the identifier of a project, which has no PURL. */
    val purl: FilterOperatorAndValue<String>? = null,

    /** Filter by advisor name. It also leaves out the results of the other advisors. */
    val advisors: FilterOperatorAndValue<Set<String>>? = null
)
