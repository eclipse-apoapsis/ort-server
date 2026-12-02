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

/** The health data that one advisor reported for a package. */
@Serializable
data class AdvisorHealthMetrics(
    /** The advisor that reported the health data. */
    val advisor: AdvisorDetails,

    /** The summary of the health of the package, or null if the advisor did not report one. */
    val summary: HealthSummary? = null,

    /** The health metrics of the package, in the order the advisor reported them. */
    val metrics: List<HealthMetric>
)

/** The health metrics that the advisors of a run reported for a package. */
@Serializable
data class PackageHealthMetrics(
    /** The identifier of the package. */
    val identifier: Identifier,

    /** The PURL of the package, with curations applied, or null if the identifier belongs to a project. */
    val purl: String?,

    /** The number of metrics for each criticality. Criticalities without metrics and overall scores are left out. */
    val criticalityCounts: Map<Criticality, Int>,

    /** The results of the advisors that reported health data for the package, ordered by advisor name. */
    val advisorResults: List<AdvisorHealthMetrics>
)
