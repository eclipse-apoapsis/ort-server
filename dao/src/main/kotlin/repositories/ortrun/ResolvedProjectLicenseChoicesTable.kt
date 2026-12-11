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

/**
 * A table to store the license choices that ORT applied to the effective license of the
 * [resolved projects][ResolvedProjectsTable] of an ORT run, in the order they were applied.
 */
object ResolvedProjectLicenseChoicesTable : ResolvedLicenseChoicesTable(
    name = "resolved_project_license_choices",
    resolvedIdName = "resolved_project_id",
    resolvedTable = ResolvedProjectsTable
)
