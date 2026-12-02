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

package org.eclipse.apoapsis.ortserver.dao.repositories.advisorrun

import org.eclipse.apoapsis.ortserver.dao.utils.enumerationByName
import org.eclipse.apoapsis.ortserver.model.VulnerabilityRating

import org.jetbrains.exposed.v1.core.Table

/** An intermediate table to store references from [AdvisorResultsTable] and [VulnerabilitiesTable]. */
object AdvisorResultsVulnerabilitiesTable : Table("advisor_results_vulnerabilities") {
    val advisorResultId = reference("advisor_result_id", AdvisorResultsTable)
    val vulnerabilityId = reference("vulnerability_id", VulnerabilitiesTable)

    /**
     * The overall rating of the vulnerability as computed with ORT's logic when the advisor run was stored, or null if
     * the advisor run was stored before ratings were stored.
     */
    val rating = enumerationByName<VulnerabilityRating>("rating").nullable()

    override val primaryKey: PrimaryKey
        get() = PrimaryKey(advisorResultId, vulnerabilityId, name = "${tableName}_pkey")
}
