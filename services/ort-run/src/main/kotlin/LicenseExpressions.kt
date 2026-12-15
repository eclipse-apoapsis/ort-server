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
package org.eclipse.apoapsis.ortserver.services.ortrun

import org.ossreviewtoolkit.utils.spdx.SpdxConstants
import org.ossreviewtoolkit.utils.spdxexpression.toSpdx

/**
 * Return the single licenses that the given license [expressions] consist of, as decomposed by ORT, by the expression
 * they are part of. A license with an exception is a single license. The special values NONE and NOASSERTION are no
 * licenses, so an expression that only consists of them has no single licenses.
 */
fun getSingleLicenses(expressions: Collection<String>): Map<String, Set<String>> =
    expressions.toSet().associateWith { it.toSingleLicenses() }

/** Return the single licenses that this license expression consists of, see [getSingleLicenses]. */
internal fun String.toSingleLicenses(): Set<String> =
    toSpdx().decompose().mapTo(mutableSetOf()) { it.toString() } - NO_LICENSES

private val NO_LICENSES = setOf(SpdxConstants.NONE, SpdxConstants.NOASSERTION)
