/*
 * Copyright (C) 2022 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.model.runs.advisor

import kotlin.time.Instant

import org.eclipse.apoapsis.ortserver.model.VulnerabilityRating
import org.eclipse.apoapsis.ortserver.model.runs.Issue

/** The result of a single advisor for a single package. */
data class AdvisorResult(
    /** The name of the advisor that produced this result. */
    val advisorName: String,

    /** The time when the advisor started to process the package. */
    val startTime: Instant,

    /** The time when the advisor finished processing the package. */
    val endTime: Instant,

    /** The issues that occurred while the advisor processed the package. */
    val issues: List<Issue>,

    /** The vulnerabilities that the advisor found for the package. */
    val vulnerabilities: List<Vulnerability>,

    /** The project health metrics that the advisor reported for the package. */
    val healthMetrics: List<HealthMetric>,

    /** The summary of the health of the package as a whole, or null if the advisor did not report one. */
    val healthSummary: HealthSummary?,

    /**
     * The overall ratings of the [vulnerabilities], computed with ORT's logic when the advisor run was stored. A
     * vulnerability is missing from this map if the advisor run was stored before ratings were stored.
     */
    val vulnerabilityRatings: Map<Vulnerability, VulnerabilityRating> = emptyMap()
)
