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

package org.eclipse.apoapsis.ortserver.model.runs.advisor

/** The health data that one advisor reported for a package. */
data class AdvisorHealthMetrics(
    /** The advisor that reported the health data. */
    val advisor: AdvisorDetails,

    /** The summary of the health of the package, or null if the advisor did not report one. */
    val summary: HealthSummary?,

    /** The health metrics of the package, in the order the advisor reported them. */
    val metrics: List<HealthMetric>
)
