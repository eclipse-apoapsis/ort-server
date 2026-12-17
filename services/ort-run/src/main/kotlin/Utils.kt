/*
 * Copyright (C) 2023 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

package org.eclipse.apoapsis.ortserver.services.ortrun

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerjob.AnalyzerJobsTable
import org.eclipse.apoapsis.ortserver.dao.repositories.analyzerrun.AnalyzerRunsTable
import org.eclipse.apoapsis.ortserver.dao.transaction
import org.eclipse.apoapsis.ortserver.shared.coroutines.Virtual

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select

import org.ossreviewtoolkit.model.FileList
import org.ossreviewtoolkit.model.KnownProvenance
import org.ossreviewtoolkit.scanner.utils.FileListResolver

/**
 * Use the [fileListResolver] to get the [FileList]s for the provided [provenances]. If a [FileList] is not
 * available for a provenance, it is ignored and not included in the result.
 */
internal suspend fun getFileLists(fileListResolver: FileListResolver, provenances: Set<KnownProvenance>) =
    withContext(Dispatchers.Virtual.limitedParallelism(20)) {
        provenances.map { provenance ->
            async {
                fileListResolver.get(provenance)?.let { fileList ->
                    FileList(
                        provenance,
                        fileList.files.mapTo(mutableSetOf()) { FileList.Entry(it.path, it.sha1, it.sha1git) }
                    )
                }
            }
        }.awaitAll().filterNotNull()
    }

/**
 * Return whether the analyzer has stored its run for the ORT run with the given [ortRunId]. The analyzer stores its
 * run together with the resolved packages and the applied curations in a single transaction, so the data needed for
 * the projections built from it is complete once the run exists.
 */
internal suspend fun Database.hasAnalyzerRun(ortRunId: Long): Boolean = transaction {
    AnalyzerRunsTable.innerJoin(AnalyzerJobsTable)
        .select(AnalyzerRunsTable.id)
        .where { AnalyzerJobsTable.ortRunId eq ortRunId }
        .limit(1)
        .any()
}
