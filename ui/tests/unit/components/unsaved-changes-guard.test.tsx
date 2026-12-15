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

import { Link, useNavigate } from '@tanstack/react-router';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useForm } from 'react-hook-form';
import { describe, expect, it } from 'vitest';

import { UnsavedChangesGuard } from '@/components/unsaved-changes-guard';
import { hasUnsavedChanges } from '@/hooks/use-unsaved-changes-guard';
import {
  createTestRouter,
  RouterTestProvider,
} from '../fixtures/router-harness';

type FormValues = { name: string };

// A form that leaves the page after a successful save.
const FormPage = () => {
  const navigate = useNavigate();
  const form = useForm<FormValues>({
    defaultValues: { name: '' },
  });

  const save = async () => {
    await new Promise((resolve) => setTimeout(resolve, 10));
    await navigate({ to: '/settings' });
  };

  return (
    <form onSubmit={form.handleSubmit(save)}>
      <UnsavedChangesGuard control={form.control} />
      <input aria-label='Name' {...form.register('name')} />
      <button type='submit'>Save</button>
      <Link to='/about'>Other page</Link>
      <Link to='.' search={{ search: 'details' }}>
        Details
      </Link>
    </form>
  );
};

const renderFormPage = () => {
  const router = createTestRouter({
    path: '/admin',
    routes: [
      { path: '/admin', component: FormPage },
      { path: '/about', component: () => <h1>Other page</h1> },
      { path: '/settings', component: () => <h1>Saved</h1> },
    ],
  });
  const user = userEvent.setup();
  render(<RouterTestProvider router={router} />);

  return { router, user };
};

describe('UnsavedChangesGuard', () => {
  it('asks before leaving a changed form, and stays on "Stay"', async () => {
    const { router, user } = renderFormPage();

    await user.type(await screen.findByLabelText('Name'), 'Changed');
    await user.click(screen.getByRole('link', { name: 'Other page' }));

    expect(
      await screen.findByRole('alertdialog', {
        name: 'Discard unsaved changes?',
      })
    ).toBeVisible();

    await user.click(screen.getByRole('button', { name: 'Stay' }));

    await waitFor(() =>
      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    );
    expect(router.state.location.pathname).toBe('/admin');
    expect(screen.getByLabelText('Name')).toHaveValue('Changed');
  });

  it('leaves a changed form on "Discard"', async () => {
    const { router, user } = renderFormPage();

    await user.type(await screen.findByLabelText('Name'), 'Changed');
    await user.click(screen.getByRole('link', { name: 'Other page' }));
    await user.click(await screen.findByRole('button', { name: 'Discard' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/about'));
  });

  it('leaves an unchanged form without asking', async () => {
    const { router, user } = renderFormPage();

    await screen.findByLabelText('Name');
    await user.click(screen.getByRole('link', { name: 'Other page' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/about'));
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
  });

  it('does not ask when only the search parameters change', async () => {
    const { router, user } = renderFormPage();

    await user.type(await screen.findByLabelText('Name'), 'Changed');
    await user.click(screen.getByRole('link', { name: 'Details' }));

    await waitFor(() =>
      expect(router.state.location.search).toEqual({ search: 'details' })
    );
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
  });

  it('does not ask when a successful save leaves the page', async () => {
    const { router, user } = renderFormPage();

    await user.type(await screen.findByLabelText('Name'), 'Changed');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(router.state.location.pathname).toBe('/settings')
    );
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument();
  });
});

describe('hasUnsavedChanges', () => {
  it('finds a changed field nested in the form', () => {
    expect(
      hasUnsavedChanges({
        isDirty: true,
        isSubmitting: false,
        dirtyFields: {
          jobConfigs: { analyzer: { repositoryConfigPath: true } },
        },
      })
    ).toBe(true);
  });

  it('ignores values the form filled in itself, without a changed field', () => {
    expect(
      hasUnsavedChanges({
        isDirty: true,
        isSubmitting: false,
        dirtyFields: { jobConfigs: { analyzer: {} }, plugins: [false] },
      })
    ).toBe(false);
  });

  it('ignores changes while the form is being saved', () => {
    expect(
      hasUnsavedChanges({
        isDirty: true,
        isSubmitting: true,
        dirtyFields: { name: true },
      })
    ).toBe(false);
  });
});
