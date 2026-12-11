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

import org.eclipse.apoapsis.ortserver.model.runs.ResolvedLicenses

/**
 * Store the license information [packageLicenses] that ORT resolved for the packages of the ORT run with the given
 * [ortRunId] with their resolved packages, and mark their license information as resolved. Packages without a resolved
 * package in this run are skipped. This function must be called in a transaction.
 */
fun storeResolvedPackageLicenses(ortRunId: Long, packageLicenses: Collection<ResolvedLicenses>) =
    storeResolvedLicenses(
        table = ResolvedPackagesTable,
        choicesTable = ResolvedPackageLicenseChoicesTable,
        itemName = "package",
        ortRunId = ortRunId,
        licenses = packageLicenses
    )

/**
 * Return the license information that ORT resolved for the packages of the ORT run with the given [ortRunId]. Packages
 * whose license information was not resolved are not contained. This function must be called in a transaction.
 */
fun getResolvedPackageLicenses(ortRunId: Long): List<ResolvedLicenses> =
    getResolvedLicenses(ResolvedPackagesTable, ResolvedPackageLicenseChoicesTable, ortRunId)
