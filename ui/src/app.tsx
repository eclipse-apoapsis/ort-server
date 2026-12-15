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

import { createRouter, RouterProvider } from '@tanstack/react-router';
import { useEffect, useState } from 'react';
import { hasAuthParams } from 'react-oidc-context';

import { client } from '@/api/client.gen';
import { CopyToClipboard } from '@/components/copy-to-clipboard.tsx';
import {
  ErrorComponent,
  NotFoundComponent,
} from '@/components/error-component';
import { LoadingIndicator } from '@/components/loading-indicator';
import { Button } from '@/components/ui/button.tsx';
import { Textarea } from '@/components/ui/textarea.tsx';
import { config } from '@/config';
import { authRef, useUser } from '@/hooks/use-user.ts';
import {
  OrganizationPermissions,
  ProductPermissions,
  RepositoryPermissions,
} from '@/lib/permissions.ts';
import { queryClient } from '@/lib/query-client.ts';
import { routeTree } from '@/routeTree.gen';

// Add the access token to the requests of the API client. The client takes its API URL from
// `createClientConfig()` when it is created.
client.setConfig({
  auth: () => authRef.current?.user?.access_token,
});

export interface RouterContext {
  queryClient: typeof queryClient;
  breadcrumbs: {
    organization: string | undefined;
    product: string | undefined;
    repo: string | undefined;
    run: string | undefined;
  };
  permissions: {
    organization: OrganizationPermissions | undefined;
    product: ProductPermissions | undefined;
    repository: RepositoryPermissions | undefined;
  };
  auth: ReturnType<typeof useUser>;
}

// Create a new router instance
const router = createRouter({
  routeTree,
  basepath: config.BASEPATH,
  context: {
    queryClient,
    breadcrumbs: {
      organization: undefined,
      product: undefined,
      repo: undefined,
      run: undefined,
    },
    permissions: {
      organization: undefined,
      product: undefined,
      repository: undefined,
    },
    auth: undefined!,
  },
  defaultPreload: 'intent',
  defaultPreloadStaleTime: 0,
  defaultErrorComponent: ErrorComponent,
  defaultNotFoundComponent: NotFoundComponent,
});

// Register the router instance for type safety
declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router;
  }
}

export const App = () => {
  const auth = useUser();
  const [hasTriedSignin, setHasTriedSignin] = useState(false);
  const [tokenIsSet, setTokenIsSet] = useState(false);

  // Automatically sign-in
  useEffect(() => {
    if (
      !hasAuthParams() &&
      !auth.isAuthenticated &&
      !auth.activeNavigator &&
      !auth.isLoading &&
      !hasTriedSignin
    ) {
      auth.signinRedirect({
        redirect_uri: window.location.href,
      });
      // Avoid direct setState in effect: schedule with setTimeout
      setTimeout(() => setHasTriedSignin(true), 0);
    }
  }, [auth, hasTriedSignin]);

  useEffect(() => {
    // Avoid direct setState in effect: schedule with setTimeout
    setTimeout(() => {
      setTokenIsSet(!!auth.user?.access_token);
    }, 0);
  }, [auth.user]);

  // Handle errors for the silent renew process
  useEffect(() => {
    const nonRetryableErrors = [
      'token is not active',
      'session not active',
      'no matching state',
      'login required',
      'session expired',
      'session not found',
    ];

    const handleSilentRenewError = async (error: Error) => {
      if (
        !nonRetryableErrors.some((msg) =>
          error.message.toLowerCase().includes(msg)
        )
      ) {
        // Retry silent signin after 5 seconds to mitigate transient issues
        setTimeout(() => {
          auth.refreshUser();
        }, 5000);
      } else {
        auth.signinRedirect({ redirect_uri: window.location.href });
      }
    };

    // Register the silent renew error handler
    auth.events.addSilentRenewError(handleSilentRenewError);

    return () => {
      // Unregister the silent renew error handler on component unmount
      auth.events.removeSilentRenewError(handleSilentRenewError);
    };
  }, [auth]);

  if (auth.isLoading) {
    return <LoadingIndicator />;
  }

  if (!auth.isAuthenticated) {
    const errorMessage = auth.error
      ? `${auth.error.source} error:\n${auth.error.message}\nStack trace:\n${auth.error.stack}`
      : undefined;
    return (
      <div className='flex flex-col items-start gap-4 p-5'>
        <div>Unable to log in</div>
        {errorMessage && (
          <div className='flex gap-1'>
            <Textarea
              readOnly
              className='h-40 w-96'
              value={errorMessage}
            ></Textarea>
            <CopyToClipboard copyText={errorMessage} />
          </div>
        )}
        <Button
          onClick={() => {
            auth.signinRedirect();
          }}
          variant='outline'
        >
          Retry sign in
        </Button>
      </div>
    );
  }

  if (!tokenIsSet) {
    return <div>Token is not set</div>;
  }

  return <RouterProvider router={router} context={{ auth }} />;
};

export default App;
