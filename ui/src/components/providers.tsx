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

import { QueryClientProvider } from '@tanstack/react-query';
import { Log } from 'oidc-client-ts';
import { ReactNode } from 'react';
import { AuthProvider } from 'react-oidc-context';

import { ThemeProvider } from '@/components/theme-provider';
import { Toaster } from '@/components/ui/toaster';
import { TooltipProvider } from '@/components/ui/tooltip';
import { config } from '@/config';
import { TOKEN_FLOW_MARKER_KEY } from '@/helpers/token-flow';
import { queryClient } from '@/lib/query-client';
import { HomeDataProvider } from '@/providers/home-data';

const oidcConfig = config.oidcConfig;

const logLevel = config.oidcLogLevel;

export const Providers = ({ children }: { children: ReactNode }) => {
  Log.setLevel(logLevel);
  Log.setLogger(console);

  const isTokenCallbackRoute = window.location.pathname
    .replace(/\/+$/, '')
    .endsWith('/profile/token/callback');

  const hasTokenFlowMarker =
    window.sessionStorage.getItem(TOKEN_FLOW_MARKER_KEY) === '1';

  const skipSigninCallback = isTokenCallbackRoute && hasTokenFlowMarker;

  return (
    <AuthProvider {...oidcConfig} skipSigninCallback={skipSigninCallback}>
      <QueryClientProvider client={queryClient}>
        <ThemeProvider defaultMode='light' storageKeyMode='vite-ui-theme'>
          <HomeDataProvider>
            <TooltipProvider>{children}</TooltipProvider>
          </HomeDataProvider>
        </ThemeProvider>
      </QueryClientProvider>
      <Toaster
        // These options replace those of the wrapper, so the base colors are set here.
        style={
          {
            '--normal-bg': 'var(--popover)',
            '--normal-text': 'var(--popover-foreground)',
            '--normal-border': 'var(--border)',
          } as React.CSSProperties
        }
        toastOptions={{
          classNames: {
            title: 'font-semibold',
            description: 'text-muted-foreground!',
            error: 'bg-err-soft! text-err!',
            success: 'text-ok!',
            warning: 'text-warn!',
            info: 'text-foreground!',
          },
        }}
      />
    </AuthProvider>
  );
};
