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

package org.eclipse.apoapsis.ortserver.storage.s3

import aws.sdk.kotlin.runtime.auth.credentials.StaticCredentialsProvider
import aws.sdk.kotlin.services.s3.S3Client
import aws.sdk.kotlin.services.s3.model.BucketLocationConstraint
import aws.sdk.kotlin.services.s3.model.CreateBucketConfiguration
import aws.sdk.kotlin.services.s3.model.CreateBucketRequest
import aws.sdk.kotlin.services.s3.model.DeleteBucketRequest
import aws.sdk.kotlin.services.s3.model.DeleteObjectRequest
import aws.sdk.kotlin.services.s3.model.GetObjectRequest
import aws.sdk.kotlin.services.s3.model.ListObjectsV2Request
import aws.sdk.kotlin.services.s3.putObject
import aws.smithy.kotlin.runtime.content.ByteStream
import aws.smithy.kotlin.runtime.content.decodeToString
import aws.smithy.kotlin.runtime.net.url.Url

import com.typesafe.config.ConfigFactory

import io.floci.testcontainers.FlociContainer

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.extensions.install
import io.kotest.core.spec.style.WordSpec
import io.kotest.extensions.testcontainers.TestContainerSpecExtension
import io.kotest.matchers.collections.beEmpty
import io.kotest.matchers.collections.containExactlyInAnyOrder
import io.kotest.matchers.collections.shouldBeSingleton
import io.kotest.matchers.nulls.beNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.should
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNot

import io.mockk.mockk

import kotlinx.coroutines.flow.toList

import org.eclipse.apoapsis.ortserver.config.ConfigManager
import org.eclipse.apoapsis.ortserver.storage.Key
import org.eclipse.apoapsis.ortserver.storage.Storage
import org.eclipse.apoapsis.ortserver.storage.Storage.Companion.dataString
import org.eclipse.apoapsis.ortserver.storage.StorageException
import org.eclipse.apoapsis.ortserver.utils.test.Images
import org.eclipse.apoapsis.ortserver.utils.test.Integration

import org.testcontainers.utility.DockerImageName

class S3StorageTest : WordSpec({
    tags(Integration)

    val floci = install(TestContainerSpecExtension(FlociContainer(DockerImageName.parse(Images.FLOCI))))

    val s3Client: S3Client by lazy {
        S3Client {
            credentialsProvider = StaticCredentialsProvider {
                accessKeyId = floci.accessKey
                secretAccessKey = floci.secretKey
            }
            endpointUrl = Url.parse(floci.endpoint.toString())
            forcePathStyle = true
            region = S3_REGION
        }
    }

    beforeEach {
        s3Client.createBucket(
            CreateBucketRequest {
                bucket = TEST_BUCKET_NAME
                createBucketConfiguration = CreateBucketConfiguration {
                    locationConstraint = BucketLocationConstraint.fromValue(S3_REGION)
                }
            }
        )
    }

    afterEach {
        s3Client.listObjectsV2(ListObjectsV2Request { bucket = TEST_BUCKET_NAME }).contents.orEmpty().forEach { obj ->
            s3Client.deleteObject(
                DeleteObjectRequest {
                    bucket = TEST_BUCKET_NAME
                    key = obj.key
                }
            )
        }

        s3Client.deleteBucket(DeleteBucketRequest { bucket = TEST_BUCKET_NAME })
    }

    "write" should {
        "add an object into the S3 storage" {
            val key = Key("newObject")
            val data = "This is a test object for the S3 storage."
            val contentType = "application/octet-stream"

            val storage = floci.createStorage()

            storage.write(key, data, contentType)

            s3Client.getObject(
                GetObjectRequest {
                    bucket = TEST_BUCKET_NAME
                    this.key = key.key
                }
            ) { response ->
                response.body.shouldNotBeNull().decodeToString() shouldBe data
                response.contentType shouldBe contentType
            }
        }

        "override an object in the S3 storage" {
            val key = Key("object-key")
            val data = "The updated data of an S3 object."
            val contentType = "application/pdf"

            val storage = floci.createStorage()

            storage.write(key, "Old data of an object.", "text/plain")

            storage.write(key, data, contentType)

            s3Client.getObject(
                GetObjectRequest {
                    bucket = TEST_BUCKET_NAME
                    this.key = key.key
                }
            ) { response ->
                response.body.shouldNotBeNull().decodeToString() shouldBe data
                response.contentType shouldBe contentType
            }
        }

        "add the key prefix if configured" {
            val key = Key("object-key")
            val data = "This is a test object for the S3 storage."
            val contentType = "application/octet-stream"

            val storage = floci.createStorage(keyPrefix = "prefix")

            storage.write(key, data, contentType)

            s3Client.getObject(
                GetObjectRequest {
                    bucket = TEST_BUCKET_NAME
                    this.key = "prefix|${key.key}"
                }
            ) { response ->
                response.body.shouldNotBeNull().decodeToString() shouldBe data
                response.contentType shouldBe contentType
            }
        }
    }

    "read" should {
        "read an existing object from the s3 storage" {
            val key = Key("existingEntry")
            val data = "The data from the storage."
            val contentType = "application/octet-stream"

            s3Client.putObject {
                body = ByteStream.fromString(data)
                bucket = TEST_BUCKET_NAME
                this.contentType = contentType
                this.key = key.key
            }

            val storage = floci.createStorage()

            storage.read(key).use {
                it.contentType shouldBe contentType
                it.dataString shouldBe data
            }
        }

        "throw an exception if the key does not exist" {
            val storage = floci.createStorage()

            shouldThrow<StorageException> {
                storage.read(Key("object-not-existing"))
            }
        }

        "add the key prefix if configured" {
            val key = Key("existingEntry")
            val data = "The data from the storage."
            val contentType = "application/octet-stream"

            s3Client.putObject {
                body = ByteStream.fromString(data)
                bucket = TEST_BUCKET_NAME
                this.contentType = contentType
                this.key = "prefix|${key.key}"
            }

            val storage = floci.createStorage(keyPrefix = "prefix")

            storage.read(key).use {
                it.contentType shouldBe contentType
                it.dataString shouldBe data
            }
        }
    }

    "contains" should {
        "return false for a non existing object" {
            val storage = floci.createStorage()

            storage.contains(Key("object-not-existing")) shouldBe false
        }

        "return true for an existing object" {
            val key = Key("test-object")

            val storage = floci.createStorage()

            storage.write(key, "test-data")

            storage.contains(key) shouldBe true
        }

        "add the key prefix if configured" {
            val key = Key("existingEntry")
            val data = "The data from the storage."
            val contentType = "application/octet-stream"

            s3Client.putObject {
                body = ByteStream.fromString(data)
                bucket = TEST_BUCKET_NAME
                this.contentType = contentType
                this.key = "prefix|${key.key}"
            }

            val storage = floci.createStorage(keyPrefix = "prefix")

            storage.contains(key) shouldBe true
        }

        "throw a StorageException if the request fails" {
            val storage = floci.createStorage(endpointUrl = UNREACHABLE_ENDPOINT_URL)

            shouldThrow<StorageException> {
                storage.contains(Key("test-object"))
            }
        }
    }

    "delete" should {
        "delete an object from the bucket" {
            val key = Key("test-object")

            val storage = floci.createStorage()

            storage.write(key, "test-data")

            storage.delete(key) shouldBe true
            storage.contains(key) shouldBe false
        }

        "return false for a non existing object" {
            val storage = floci.createStorage()

            storage.delete(Key("object-not-existing")) shouldBe false
        }

        "add the key prefix if configured" {
            val key = Key("existingEntry")
            val data = "The data from the storage."
            val contentType = "application/octet-stream"

            s3Client.putObject {
                body = ByteStream.fromString(data)
                bucket = TEST_BUCKET_NAME
                this.contentType = contentType
                this.key = "prefix|${key.key}"
            }

            val storage = floci.createStorage(keyPrefix = "prefix")

            storage.delete(key) shouldBe true
            storage.contains(key) shouldBe false
        }

        "throw a StorageException if the request fails" {
            val storage = floci.createStorage(endpointUrl = UNREACHABLE_ENDPOINT_URL)

            shouldThrow<StorageException> {
                storage.delete(Key("test-object"))
            }
        }
    }

    "list" should {
        "return information about the objects with the given prefix" {
            val storage = floci.createStorage()
            storage.write(Key("dir|entry1"), "data1", "text/plain")
            storage.write(Key("dir|entry2"), "more data")
            storage.write(Key("other|entry3"), "other data")

            val entries = storage.list("dir|").toList()

            entries.map { it.key to it.length } should containExactlyInAnyOrder(
                Key("dir|entry1") to 5L,
                Key("dir|entry2") to 9L
            )
            entries.forEach { it.lastModified shouldNot beNull() }
        }

        "return all objects if no prefix is provided" {
            val storage = floci.createStorage()
            storage.write(Key("entry1"), "data1")
            storage.write(Key("entry2"), "data2")

            storage.list().toList().map { it.key } should containExactlyInAnyOrder(Key("entry1"), Key("entry2"))
        }

        "return an empty flow if there are no matching objects" {
            val storage = floci.createStorage()
            storage.write(Key("entry"), "data")

            storage.list("nonExisting").toList() should beEmpty()
        }

        "remove the key prefix and ignore objects without it" {
            s3Client.putObject {
                body = ByteStream.fromString("unrelated")
                bucket = TEST_BUCKET_NAME
                key = "unrelatedObject"
            }

            val storage = floci.createStorage(keyPrefix = "prefix")
            storage.write(Key("dir|entry"), "data")

            storage.list().toList().shouldBeSingleton { it.key shouldBe Key("dir|entry") }
            storage.list("dir").toList().shouldBeSingleton { it.key shouldBe Key("dir|entry") }
            storage.list("unrelated").toList() should beEmpty()
        }
    }
})

internal const val S3_REGION = "eu-central-1"
internal const val TEST_BUCKET_NAME = "test-bucket"

/** The URL of an endpoint that cannot be reached, to provoke failing requests. */
private const val UNREACHABLE_ENDPOINT_URL = "http://localhost:1"

/** Create a [Storage] that is configured to use the [S3StorageProvider] implementation. */
private fun FlociContainer.createStorage(
    region: String = S3_REGION,
    bucket: String = TEST_BUCKET_NAME,
    keyPrefix: String? = null,
    endpointUrl: String = endpoint.toString()
): Storage {
    val config = ConfigFactory.parseMap(
        mapOf(
            bucket to mapOf(
                "name" to "s3",
                S3StorageProviderFactory.ENDPOINT_URL_PROPERTY to endpointUrl,
                S3StorageProviderFactory.ACCESS_KEY_PROPERTY to accessKey,
                S3StorageProviderFactory.SECRET_KEY_PROPERTY to secretKey,
                S3StorageProviderFactory.REGION_PROPERTY to region,
                S3StorageProviderFactory.BUCKET_NAME_PROPERTY to bucket,
                S3StorageProviderFactory.FORCE_PATH_STYLE_PROPERTY to "true"
            ).let {
                when {
                    keyPrefix != null -> it + (S3StorageProviderFactory.KEY_PREFIX_PROPERTY to keyPrefix)
                    else -> it
                }
            }
        )
    )

    return Storage.create(bucket, ConfigManager.create(config), mockk())
}
