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

// @vitest-environment jsdom

import {
  createMemoryHistory,
  createRootRoute,
  createRoute,
  createRouter,
  Outlet,
  RouterProvider,
  useRouter,
} from '@tanstack/react-router';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosResponse } from 'axios';
import { describe, expect, it, vi } from 'vitest';

import {
  ErrorComponent,
  NotFoundComponent,
} from '@/components/error-component';
import { Route as ForbiddenRoute } from '@/routes/403';

const serverError = () =>
  new AxiosError(
    'Request failed with status code 500',
    '500',
    undefined,
    undefined,
    {
      status: 500,
      data: { message: 'Database unavailable.', cause: 'Connection refused.' },
    } as AxiosResponse
  );

// The app's own routes are typed, so the test page opens the report through the history.
const OpenReport = () => {
  const router = useRouter();

  return (
    <button type='button' onClick={() => router.history.push('/report')}>
      Open the report
    </button>
  );
};

// A router set up with the error and not found pages as the application sets it up, with a page
// whose loader fails until it is told otherwise.
const renderRouter = (path: string, loadReport = vi.fn()) => {
  const rootRoute = createRootRoute({
    component: Outlet,
    notFoundComponent: NotFoundComponent,
  });
  const routes = [
    createRoute({
      getParentRoute: () => rootRoute,
      path: '/',
      component: OpenReport,
    }),
    createRoute({
      getParentRoute: () => rootRoute,
      path: '/report',
      loader: loadReport,
      component: () => 'The report',
    }),
    createRoute({
      getParentRoute: () => rootRoute,
      path: '/403',
      component: ForbiddenRoute.options.component,
    }),
  ];
  const router = createRouter({
    history: createMemoryHistory({ initialEntries: [path] }),
    routeTree: rootRoute.addChildren(routes),
    defaultErrorComponent: ErrorComponent,
    defaultNotFoundComponent: NotFoundComponent,
    scrollRestoration: false,
  });
  render(<RouterProvider router={router} />);

  return { router, user: userEvent.setup() };
};

describe('error page', () => {
  it('shows the message of the server and loads the page again on "Try again"', async () => {
    const loadReport = vi
      .fn()
      .mockRejectedValueOnce(serverError())
      .mockResolvedValue(undefined);
    const { user } = renderRouter('/report', loadReport);

    expect(
      await screen.findByRole('heading', { name: 'Something went wrong' })
    ).toBeVisible();
    expect(screen.getByRole('alert')).toHaveTextContent(
      'Database unavailable.'
    );

    await user.click(screen.getByRole('button', { name: 'Try again' }));

    expect(await screen.findByText('The report')).toBeVisible();
  });

  it('copies the title, message and cause of the error', async () => {
    // Rendering sets up the user events, which install the clipboard that is spied on.
    const { user } = renderRouter(
      '/report',
      vi.fn().mockRejectedValue(serverError())
    );
    const writeText = vi
      .spyOn(navigator.clipboard, 'writeText')
      .mockResolvedValue(undefined);

    await user.click(
      await screen.findByRole('button', { name: 'Copy the error' })
    );

    expect(writeText).toHaveBeenCalledExactlyOnceWith(
      'Title:\nSomething went wrong\n\nMessage:\nDatabase unavailable.\n\nCause:\nConnection refused.'
    );
  });

  it('offers to go back only when there is a page to go back to', async () => {
    const { router, user } = renderRouter(
      '/',
      vi.fn().mockRejectedValue(serverError())
    );

    await user.click(
      await screen.findByRole('button', { name: 'Open the report' })
    );
    await user.click(await screen.findByRole('button', { name: 'Go back' }));

    expect(
      await screen.findByRole('button', { name: 'Open the report' })
    ).toBeVisible();
    expect(router.state.location.pathname).toBe('/');
  });

  it('offers no way back on the first page, but always the home page', async () => {
    renderRouter('/report', vi.fn().mockRejectedValue(serverError()));

    expect(await screen.findByRole('link', { name: 'Home' })).toHaveAttribute(
      'href',
      '/'
    );
    expect(screen.queryByRole('button', { name: 'Go back' })).toBeNull();
  });
});

describe('not found and forbidden pages', () => {
  it('says that there is no page at an unknown address', async () => {
    renderRouter('/no-such-page');

    expect(
      await screen.findByRole('heading', { name: 'Page not found' })
    ).toBeVisible();
    expect(screen.getByRole('link', { name: 'Home' })).toBeVisible();
  });

  it('says that the user has no access', async () => {
    renderRouter('/403');

    expect(
      await screen.findByRole('heading', { name: 'No access' })
    ).toBeVisible();
    expect(screen.getByRole('link', { name: 'Home' })).toBeVisible();
  });
});
