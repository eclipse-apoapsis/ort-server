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
package org.eclipse.apoapsis.ortserver.workers.common

import org.ossreviewtoolkit.model.OrtResult
import org.ossreviewtoolkit.model.config.CopyrightGarbage
import org.ossreviewtoolkit.model.config.LicenseFilePatterns
import org.ossreviewtoolkit.model.licenses.DefaultLicenseInfoProvider
import org.ossreviewtoolkit.model.licenses.LicenseInfoResolver
import org.ossreviewtoolkit.model.utils.FileArchiver

/**
 * Create the [LicenseInfoResolver] for the given [ortResult], which should have the package configurations of the ORT
 * run set, using the given [copyrightGarbage] and [archiver]. All workers that resolve license information use this
 * function, so that they resolve it in the same way.
 */
fun createLicenseInfoResolver(
    ortResult: OrtResult,
    copyrightGarbage: CopyrightGarbage,
    archiver: FileArchiver
): LicenseInfoResolver =
    // TODO: Make the hardcoded values below configurable.
    LicenseInfoResolver(
        provider = DefaultLicenseInfoProvider(ortResult),
        copyrightGarbage = copyrightGarbage,
        addAuthorsToCopyrights = true,
        archiver = archiver,
        licenseFilePatterns = LicenseFilePatterns.DEFAULT
    )
