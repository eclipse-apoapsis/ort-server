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
package org.eclipse.apoapsis.ortserver.dao.repositories.ortrun

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

/**
 * A table to store the license choices that ORT applied to the effective license of the
 * [resolved packages][ResolvedPackagesTable] of an ORT run, in the order they were applied.
 */
object ResolvedPackageLicenseChoicesTable : Table("resolved_package_license_choices") {
    /** The resolved package to whose effective license the license choice was applied. */
    val resolvedPackageId = reference("resolved_package_id", ResolvedPackagesTable, onDelete = ReferenceOption.CASCADE)

    /** The position of the license choice in the order the license choices were applied, starting at 0. */
    val position = integer("position")

    /**
     * The license expression, or the sub-expression of the license, that the choice was applied to, or null if it was
     * applied to the complete license expression.
     */
    val given = text("given").nullable()

    /** The license expression that was chosen. */
    val choice = text("choice")

    /** The comment that explains the license choice, which is empty if there is none. */
    val comment = text("comment")

    /** The name of the [LicenseChoiceSource][org.eclipse.apoapsis.ortserver.model.runs.LicenseChoiceSource]. */
    val choiceSource = text("source")

    override val primaryKey = PrimaryKey(resolvedPackageId, position)
}
