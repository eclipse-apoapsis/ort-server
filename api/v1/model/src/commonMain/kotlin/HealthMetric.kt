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

import kotlin.time.Instant

import kotlinx.serialization.Serializable

/** How critical the value of a [HealthMetric] is. */
@Serializable
enum class Criticality {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}

/** A project health metric that an advisor reported for a package, together with its definition. */
@Serializable
data class HealthMetric(
    /** The unique, human-readable name of the metric. */
    val name: String,

    /** A summary of the documentation about the metric. */
    val documentation: String? = null,

    /** A link to the documentation about the metric. */
    val documentationLink: String? = null,

    /** The lowest value the metric can take, or null if it is unbounded or unknown. */
    val minValue: Double? = null,

    /** The highest value the metric can take, or null if it is unbounded or unknown. */
    val maxValue: Double? = null,

    /** Whether a higher value is better, or null if unknown. */
    val higherIsBetter: Boolean? = null,

    /** The value as reported by the advisor, or null if the advisor could not compute it. [reason] then says why. */
    val value: Double?,

    /** The value that [criticality] was rated against, or null if the rating does not use one. */
    val referenceValue: Double? = null,

    /** How critical the [value] is, or null if there is no [value]. */
    val criticality: Criticality? = null,

    /** The reason for the value, or why there is no value. */
    val reason: String? = null,

    /** Details about the findings behind the value. */
    val details: List<String> = emptyList()
)

/** A summary of the health of a package as a whole, as reported by a single advisor. */
@Serializable
data class HealthSummary(
    /** The overall score of the package, described like any other [HealthMetric]. */
    val overallScore: HealthMetric? = null,

    /** The time when the advisor analyzed the repository of the package. */
    val analyzedAt: Instant? = null,

    /** The revision of the repository of the package that the advisor analyzed. */
    val analyzedRevision: String? = null,

    /** The version of the tool that the advisor used for the analysis. */
    val toolVersion: String? = null
)
