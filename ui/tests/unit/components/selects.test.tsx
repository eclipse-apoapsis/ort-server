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

import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { useForm } from 'react-hook-form';
import {
  afterEach,
  beforeEach,
  describe,
  expect,
  it,
  vi,
  type Mock,
} from 'vitest';

import {
  getOrganizationInfrastructureServices,
  getOrganizationSecrets,
} from '@/api/sdk.gen';
import { InfrastructureServiceSelect } from '@/components/infrastructure-service-select';
import { SecretSelect } from '@/components/secret-select';
import { Form, FormField, FormItem } from '@/components/ui/form';
import MultipleSelector from '@/components/ui/multiple-selector';
import { UseSecretsParams } from '@/hooks/use-secrets';
import { OrganizationPermissions } from '@/lib/permissions';

const permissions = vi.hoisted(() => ({
  organization: undefined as unknown,
  product: undefined,
  repository: undefined,
}));

const followLink = vi.hoisted(() => vi.fn());

vi.mock('@tanstack/react-router', () => ({
  useParams: () => ({ orgId: '1' }),
  useRouter: () => ({ options: { context: { permissions } } }),
  Link: ({
    children,
    className,
  }: {
    children: ReactNode;
    className: string;
  }) => (
    <a
      href='/page'
      className={className}
      onClick={(event) => {
        event.preventDefault();
        followLink();
      }}
    >
      {children}
    </a>
  ),
}));

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  getOrganizationSecrets: vi.fn(),
  getOrganizationInfrastructureServices: vi.fn(),
}));

describe('MultipleSelector', () => {
  it('passes a selected option to the latest change handler', async () => {
    const user = userEvent.setup();
    const first = vi.fn();
    const second = vi.fn();
    const selector = (onChange: typeof first) => (
      <MultipleSelector
        inputProps={{ 'aria-label': 'Search options' }}
        defaultOptions={[{ value: 'apple', label: 'Apple' }]}
        onChange={onChange}
      />
    );
    const { rerender } = render(selector(first));

    rerender(selector(second));
    await user.click(screen.getByRole('combobox'));
    await user.click(await screen.findByRole('option', { name: 'Apple' }));

    expect(first).not.toHaveBeenCalled();
    expect(second).toHaveBeenCalledWith([{ value: 'apple', label: 'Apple' }]);
  });
});

type SelectRenderer = (field: { value: string }) => ReactNode;

// Defined at module level: when React Compiler compiles a component defined
// inside another function, it moves the `render` callback out to module level,
// where the callback can no longer see that function's parameters.
const SelectFormHarness = ({ select }: { select: SelectRenderer }) => {
  const form = useForm<{ name: string }>({ defaultValues: { name: '' } });

  return (
    <Form {...form}>
      <FormField
        control={form.control}
        name='name'
        render={({ field }) => <FormItem>{select(field)}</FormItem>}
      />
    </Form>
  );
};

/** Renders a select inside the form field it expects, with a query client. */
const renderInForm = (select: SelectRenderer) => {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  render(
    <QueryClientProvider client={queryClient}>
      <SelectFormHarness select={select} />
    </QueryClientProvider>
  );

  return queryClient;
};

const pageOf = (...names: string[]) => ({
  data: {
    data: names.map((name) => ({ name })),
    pagination: { limit: 10, offset: 0, totalCount: names.length },
  },
});

describe.each([
  {
    name: 'SecretSelect',
    request: getOrganizationSecrets,
    page: 'secrets page of the organization',
    empty: 'No secrets found.',
    select: ({ value }: { value: string }) => (
      <SecretSelect
        value={value}
        onChange={() => {}}
        placeholder='Select a secret'
        orgId='1'
        permissions={permissions as UseSecretsParams['permissions']}
      />
    ),
  },
  {
    name: 'InfrastructureServiceSelect',
    request: getOrganizationInfrastructureServices,
    page: 'infrastructure services page of the organization',
    empty: 'No infrastructure services found.',
    select: ({ value }: { value: string }) => (
      <InfrastructureServiceSelect
        value={value}
        onChange={() => {}}
        placeholder='Select a service'
      />
    ),
  },
])('$name', ({ request, select, page, empty }) => {
  beforeEach(() => {
    permissions.organization = new OrganizationPermissions(1, true, []);
    vi.stubGlobal(
      'IntersectionObserver',
      class {
        observe() {}
        disconnect() {}
      }
    );
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('offers an item that was added when the list is read again', async () => {
    const user = userEvent.setup();
    const respondWith = (...names: string[]) =>
      (vi.mocked(request) as Mock).mockResolvedValue(pageOf(...names));
    respondWith('first');
    const queryClient = renderInForm(select);

    await user.click(screen.getByRole('combobox'));

    expect(
      await screen.findByRole('option', { name: 'first (Organization)' })
    ).toBeInTheDocument();

    respondWith('first', 'second');
    await queryClient.invalidateQueries();

    expect(
      await screen.findByRole('option', { name: 'second (Organization)' })
    ).toBeInTheDocument();
  });

  it('follows the link to the page where one is added with the keyboard', async () => {
    const user = userEvent.setup();
    (vi.mocked(request) as Mock).mockResolvedValue(pageOf());
    renderInForm(select);

    await user.click(screen.getByRole('combobox'));
    const link = await screen.findByRole('link', { name: page });
    await user.tab();
    expect(link).toHaveFocus();
    await user.keyboard('{Enter}');

    expect(followLink).toHaveBeenCalledOnce();
  });

  it('offers no link to a user who may not add one', async () => {
    permissions.organization = new OrganizationPermissions(1, false, ['READ']);
    const user = userEvent.setup();
    (vi.mocked(request) as Mock).mockResolvedValue(pageOf());
    renderInForm(select);

    await user.click(screen.getByRole('combobox'));

    expect(await screen.findByText(empty)).toBeVisible();
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });
});
