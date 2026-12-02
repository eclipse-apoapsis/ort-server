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

package org.eclipse.apoapsis.ortserver.config.git

import com.typesafe.config.Config

import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.HashMap

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.measureTime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import org.eclipse.apoapsis.ortserver.config.ConfigException
import org.eclipse.apoapsis.ortserver.config.ConfigFileProvider
import org.eclipse.apoapsis.ortserver.config.Path
import org.eclipse.apoapsis.ortserver.config.RequestedConfigContext
import org.eclipse.apoapsis.ortserver.config.ResolvedConfigContext
import org.eclipse.apoapsis.ortserver.config.resolveSecurely
import org.eclipse.apoapsis.ortserver.shared.coroutines.Virtual
import org.eclipse.apoapsis.ortserver.shared.coroutines.withContextClosingOnCancel
import org.eclipse.apoapsis.ortserver.utils.config.getLongOrDefault
import org.eclipse.apoapsis.ortserver.utils.config.getServiceUrl
import org.eclipse.jgit.api.Git as JGit
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.revwalk.RevWalk

import org.ossreviewtoolkit.downloader.VersionControlSystem
import org.ossreviewtoolkit.model.VcsInfo
import org.ossreviewtoolkit.model.VcsType
import org.ossreviewtoolkit.plugins.versioncontrolsystems.git.GitFactory
import org.ossreviewtoolkit.utils.ort.createOrtTempDir

import org.slf4j.LoggerFactory

/**
 * An implementation of [ConfigFileProvider] that reads config files from Git and stores them to a local directory. The
 * directory is temporary and only exists for the lifetime of a job. The provider is thread-safe and all function calls
 * are processed sequentially to avoid race conditions when using different config contexts.
 */
class GitConfigFileProvider internal constructor(
    private val gitUrl: String,
    private val configDir: File,
    internal val revisionCacheTtl: Duration = DEFAULT_REVISION_CACHE_TTL_SECONDS,
    private val timeSource: TimeSource = TimeSource.Monotonic,
    private val git: VersionControlSystem = GitFactory.create(historyDepth = 1)
) : ConfigFileProvider {
    companion object {
        /** Configuration property for the Git URL. */
        const val GIT_URL = "gitUrl"

        /**
         * Configuration property for the time-to-live (in seconds) of the [revisionCache] that maps a requested context
         * (like a branch name) to its resolved revision.
         */
        const val GIT_REVISION_CACHE_TTL_SECONDS = "gitRevisionCacheTtlSeconds"

        /** The default time-to-live of the [revisionCache] if [GIT_REVISION_CACHE_TTL_SECONDS] is unset. */
        val DEFAULT_REVISION_CACHE_TTL_SECONDS = 60.seconds

        /** The maximum number of entries kept in the [revisionCache]. */
        internal const val MAX_REVISION_CACHE_SIZE = 100

        private val logger = LoggerFactory.getLogger(GitConfigFileProvider::class.java)

        /** Create a new instance of [GitConfigFileProvider] that is initialized based on the given [config]. */
        fun create(config: Config): GitConfigFileProvider {
            val gitUrl = config.getServiceUrl(GIT_URL)
            val revisionCacheTtl = config.getLongOrDefault(
                GIT_REVISION_CACHE_TTL_SECONDS,
                DEFAULT_REVISION_CACHE_TTL_SECONDS.inWholeSeconds
            ).seconds

            logger.info("Creating GitConfigFileProvider for repository '{}'.", gitUrl)

            return GitConfigFileProvider(gitUrl, createOrtTempDir(), revisionCacheTtl)
        }
    }

    /**
     * A lock guarding all access to the working tree in [configDir]. A single provider instance can be accessed
     * concurrently by multiple threads, and all of them share this instance's one working tree. Therefore, the sequence
     * of updating the tree to the requested revision and reading files from it must happen atomically. Otherwise, a
     * concurrent call requesting a different revision could re-checkout the tree between the update and the read,
     * causing files from the wrong revision, an inconsistent tree, or read failures to be observed.
     */
    private val lock = Any()

    /**
     * A dedicated temporary directory for storing snapshots of configuration files served via [getFile]. It exists for
     * the lifetime of this provider. Individual snapshot files in this directory are deleted when their stream is
     * closed.
     */
    internal val snapshotDir = createOrtTempDir()

    /**
     * A cache mapping a [RequestedConfigContext] name (like a branch name) to its most recently resolved revision
     * together with the point in time when it expires. This is a bounded LRU map: it holds at most
     * [MAX_REVISION_CACHE_SIZE] entries and evicts the least recently used one when that limit is exceeded, so that the
     * cache cannot grow without bound in long-running processes.
     */
    private val revisionCache = object : LinkedHashMap<String, CachedRevision>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, CachedRevision>) = size > MAX_REVISION_CACHE_SIZE
    }

    override suspend fun resolveContext(context: RequestedConfigContext): ResolvedConfigContext =
        withContext(Dispatchers.Virtual) {
            synchronized(lock) {
                val requestedRevision = context.name

                val cached = revisionCache[requestedRevision]

                val resolvedRevision = if (cached != null && cached.expiresAt.hasNotPassedNow()) {
                    logger.debug("Using cached revision '{}' for context '{}'.", cached.revision, requestedRevision)
                    cached.revision
                } else {
                    resolveRevision(requestedRevision).also {
                        logger.debug("Resolved revision '{}' for context '{}'.", it, requestedRevision)
                        revisionCache[requestedRevision] = CachedRevision(it, timeSource.markNow() + revisionCacheTtl)
                    }
                }

                ResolvedConfigContext(resolvedRevision)
            }
        }

    /** Resolve the given [requestedRevision] to a concrete revision by updating the working tree. */
    internal fun resolveRevision(requestedRevision: String): String =
        synchronized(lock) { updateWorkingTree(requestedRevision) }

    override suspend fun getFile(context: ResolvedConfigContext, path: Path): InputStream =
        withContextClosingOnCancel(Dispatchers.Virtual) {
            synchronized(lock) {
                runCatching {
                    updateWorkingTree(context.name, allowLocalCheckout = true)

                    // Copy the file to a temporary location while holding the lock, so that reading the returned stream
                    // is not affected by a concurrent update of the working tree.
                    val sourceFile = configDir.resolveSecurely(path)
                    val tempFile = File.createTempFile("config", null, snapshotDir)

                    runCatching {
                        sourceFile.inputStream().use { input ->
                            tempFile.outputStream().use { output -> input.copyTo(output) }
                        }

                        DeleteOnCloseInputStream(tempFile)
                    }.onFailure {
                        tempFile.delete()
                    }.getOrThrow()
                }.getOrElse {
                    throw ConfigException("Cannot read path '${path.path}'.", it)
                }
            }
        }

    override suspend fun contains(context: ResolvedConfigContext, path: Path): Boolean =
        withContext(Dispatchers.Virtual) {
            synchronized(lock) {
                updateWorkingTree(context.name, allowLocalCheckout = true)
                val p = configDir.resolveSecurely(path)
                val isDirectoryPath = path.path.endsWith("/")

                (!isDirectoryPath && p.isFile) || (isDirectoryPath && p.isDirectory)
            }
        }

    override suspend fun listFiles(context: ResolvedConfigContext, path: Path): Set<Path> =
        withContext(Dispatchers.Virtual) {
            synchronized(lock) {
                updateWorkingTree(context.name, allowLocalCheckout = true)

                val dir = configDir.resolveSecurely(path)

                if (!dir.isDirectory) {
                    throw ConfigException("The provided path '${path.path}' does not refer to a directory.")
                }

                dir.walk().maxDepth(1).filter { it.isFile }
                    .mapTo(mutableSetOf()) { Path(it.relativeTo(configDir).path) }
            }
        }

    /**
     * Update the working tree to the [requestedRevision]. If the [configDir] does not contain a ".git" subdirectory,
     * the working tree is initialized first. The resolved revision is returned.
     *
     * If [allowLocalCheckout] is true, the function will first try to check out the requested revision from the local
     * object database, which avoids accessing the remote repository.
     *
     * This function must not be called concurrently, all callers must make sure to synchronize against [lock].
     */
    private fun updateWorkingTree(requestedRevision: String, allowLocalCheckout: Boolean = false): String {
        var accessedRemote = false

        try {
            val revisionToCheckout = requestedRevision.ifBlank {
                accessedRemote = true
                git.getDefaultBranchName(gitUrl).getOrThrow()
            }
            val workingTree = git.getWorkingTree(configDir)

            if (!workingTree.isValid()) {
                accessedRemote = true
                val vcsInfo = VcsInfo(VcsType.GIT, gitUrl, revisionToCheckout)

                measureTime { git.initWorkingTree(configDir, vcsInfo) }.also {
                    logger.debug("Initialized Git working tree in $it.")
                }
            }

            // Check if the requested revision was already checked out.
            if (workingTree.getRevision() == revisionToCheckout) return revisionToCheckout

            measureTime {
                val checkedOutLocally = allowLocalCheckout && checkoutRevisionLocally(revisionToCheckout)

                if (!checkedOutLocally) {
                    accessedRemote = true
                    git.updateWorkingTree(workingTree, revisionToCheckout).onFailure { throw it }
                }
            }.also {
                logger.debug("Updated Git working tree to revision '$revisionToCheckout' in $it.")
            }

            return workingTree.getRevision()
        } finally {
            if (accessedRemote) clearHttpAuthCache()
        }
    }

    /**
     * Check out [revision] from the local object database and return `true` if the checkout was successful, otherwise
     * return `false`. Only full object IDs are accepted as [revision] to avoid resolving a stale local branch or tag.
     */
    internal fun checkoutRevisionLocally(revision: String): Boolean =
        ObjectId.isId(revision) && runCatching {
            JGit.open(configDir).use { jGit ->
                val objectId = ObjectId.fromString(revision)

                // Check if the object ID exists locally, otherwise parseCommit throws an exception.
                RevWalk(jGit.repository).use { it.parseCommit(objectId) }

                jGit.checkout().setName(objectId.name).setForced(true).call()

                checkNotNull(jGit.repository.resolve(Constants.HEAD)).name.also {
                    check(it.equals(revision, ignoreCase = true)) {
                        "Local checkout resulted in revision '$it' instead of '$revision'."
                    }
                }
            }
        }.onFailure {
            logger.debug("Could not check out revision '$revision' from the local Git repository.", it)
        }.isSuccess

    /**
     * Clear the HTTP basic authentication cache used by HttpURLConnection.
     *
     * JGit uses HttpURLConnection for HTTP(S) connections, which caches authentication credentials.
     * If the Git repository requires authentication and the credentials change between requests,
     * the cached credentials may lead to authentication failures.
     *
     * Clearing the HTTP authentication cache ensures that new credentials are used for subsequent requests.
     *
     * Requires JVM argument: --add-opens java.base/sun.net.www.protocol.http=ALL-UNNAMED
     */
    private fun clearHttpAuthCache() = runCatching {
        logger.debug("Clearing JGit HTTP authentication cache.")

        val authCacheImplClass = Class.forName("sun.net.www.protocol.http.AuthCacheImpl")
        val getDefaultMethod = authCacheImplClass.getDeclaredMethod("getDefault")
        val defaultCache = getDefaultMethod.invoke(null)

        val setMapMethod = authCacheImplClass.getDeclaredMethod("setMap", HashMap::class.java)
        // Replace the cache map with an empty one.
        setMapMethod.invoke(defaultCache, HashMap<Any, Any>())

        logger.debug("Successfully cleared JGit HTTP authentication cache.")
    }.onFailure { e ->
        logger.warn(
            "Failed to clear JGit HTTP authentication cache. This may lead to Git authentication issues. Consider " +
                    "adding '--add-opens=java.base/sun.net.www.protocol.http=ALL-UNNAMED' to the JDK_JAVA_OPTIONS " +
                    "environment variable.",
            e
        )
    }
}

/**
 * A cached revision resolution: the resolved [revision] and the [expiresAt] time mark after which
 * the entry is considered stale and must be resolved again.
 */
private data class CachedRevision(
    val revision: String,
    val expiresAt: TimeMark
)

/**
 * An [InputStream] that reads from the given [tempFile] and deletes it when the stream is closed. This is used to serve
 * the content of a configuration file from a temporary copy that is independent of the shared working tree.
 */
private class DeleteOnCloseInputStream(
    private val tempFile: File
) : FilterInputStream(tempFile.inputStream()) {
    override fun close() {
        try {
            super.close()
        } finally {
            tempFile.delete()
        }
    }
}
