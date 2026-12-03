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

package org.eclipse.apoapsis.ortserver.components.projections

/** The result of getting data that is read from a projection, which may have to be prepared first. */
sealed interface PreparedResult<out T> {
    /** The [data] is available. */
    data class Available<out T>(val data: T) : PreparedResult<T>

    /** The data is being prepared. The caller should try again later. */
    data object Preparing : PreparedResult<Nothing>

    /** Preparing the data failed with the given [error]. It is prepared again on a later request. */
    data class Failed(val error: String) : PreparedResult<Nothing>
}

/** Return a [PreparedResult] with the available data mapped by the given [transform] function. */
inline fun <T, R> PreparedResult<T>.map(transform: (T) -> R): PreparedResult<R> =
    when (this) {
        is PreparedResult.Available -> PreparedResult.Available(transform(data))
        PreparedResult.Preparing -> PreparedResult.Preparing
        is PreparedResult.Failed -> this
    }

/**
 * [Request][ProjectionService.request] the projection with the given [key], waiting for a shorter time if the caller
 * can handle an asynchronous response, as indicated by [respondAsync]. If the projection is ready, return the data
 * returned by [read], otherwise whether it is still being prepared or failed.
 */
suspend fun <T> ProjectionService.requestPrepared(
    key: ProjectionKey,
    respondAsync: Boolean,
    read: suspend () -> T
): PreparedResult<T> =
    when (val result = request(key, respondAsync)) {
        ProjectionResult.Ready -> PreparedResult.Available(read())
        ProjectionResult.Building -> PreparedResult.Preparing
        is ProjectionResult.Failed -> PreparedResult.Failed(result.error)
    }
