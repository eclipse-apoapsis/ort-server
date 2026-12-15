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

import { Link } from '@tanstack/react-router';

import type {
  OrganizationPermissions,
  ProductPermissions,
  RepositoryPermissions,
} from '@/lib/permissions';

type AddOnLevelPageProps = {
  /** The page of each level where an item is added. */
  page: 'secrets' | 'infrastructure-services';
  /** How the sentence names the page, such as "secrets page". */
  pageName: string;
  orgId?: string;
  productId?: string;
  repoId?: string;
  /** What the user is allowed to do on each level. */
  permissions: {
    organization: OrganizationPermissions | undefined;
    product: ProductPermissions | undefined;
    repository: RepositoryPermissions | undefined;
  };
  /** The permission the page of a level asks for to add an item. */
  permission: 'WRITE' | 'WRITE_SECRETS';
};

/**
 * Points to the page where an item of a hierarchy is added, at the narrowest known level on which
 * the user may add one, for a list that has nothing to choose from. Shows nothing when the user may
 * add one on no level.
 */
export const AddOnLevelPage = ({
  page,
  pageName,
  orgId,
  productId,
  repoId,
  permissions,
  permission,
}: AddOnLevelPageProps) => {
  if (
    orgId &&
    productId &&
    repoId &&
    permissions.repository?.includes(permission)
  ) {
    return (
      <>
        Add one on the{' '}
        <Link
          className='inline-link'
          to={`/organizations/$orgId/products/$productId/repositories/$repoId/${page}`}
          params={{ orgId, productId, repoId }}
        >
          {pageName} of the repository
        </Link>
        .
      </>
    );
  }

  if (orgId && productId && permissions.product?.includes(permission)) {
    return (
      <>
        Add one on the{' '}
        <Link
          className='inline-link'
          to={`/organizations/$orgId/products/$productId/${page}`}
          params={{ orgId, productId }}
        >
          {pageName} of the product
        </Link>
        .
      </>
    );
  }

  if (orgId && permissions.organization?.includes(permission)) {
    return (
      <>
        Add one on the{' '}
        <Link
          className='inline-link'
          to={`/organizations/$orgId/${page}`}
          params={{ orgId }}
        >
          {pageName} of the organization
        </Link>
        .
      </>
    );
  }

  return null;
};
