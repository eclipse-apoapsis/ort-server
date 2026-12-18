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

import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { FormProvider, useForm, type UseFormReturn } from 'react-hook-form';
import { describe, expect, it } from 'vitest';

import type { PreconfiguredPluginOption, Secret } from '@/api';
import { PluginOptionField } from '@/components/form/plugin-multi-select-field/plugin-option-field';

type FormValues = { value?: unknown };

const createOption = (
  overrides: Partial<PreconfiguredPluginOption> = {}
): PreconfiguredPluginOption => ({
  name: 'setting',
  type: 'STRING',
  description: 'The setting description.',
  isFixed: false,
  isNullable: false,
  isRequired: false,
  ...overrides,
});

/** Render one option field and return a function that reads its value. */
const renderOptionField = (
  option: PreconfiguredPluginOption,
  {
    value,
    secrets = [],
    enabled = true,
  }: { value?: unknown; secrets?: Secret[]; enabled?: boolean } = {}
) => {
  let form: UseFormReturn<FormValues> | undefined;

  const Harness = () => {
    form = useForm<FormValues>({ defaultValues: { value } });

    return (
      <FormProvider {...form}>
        <PluginOptionField
          control={form.control}
          name='value'
          option={option}
          secrets={secrets}
          enabled={enabled}
        />
      </FormProvider>
    );
  };

  render(<Harness />);

  return () => form!.getValues().value;
};

describe('PluginOptionField', () => {
  describe('required marker', () => {
    it('marks a required option without a value until it is filled', async () => {
      const user = userEvent.setup();
      renderOptionField(createOption({ isRequired: true }));

      expect(screen.getByText('REQUIRED')).toHaveAttribute(
        'title',
        'The option is required, but has no value.'
      );

      await user.type(screen.getByRole('textbox'), 'value');

      expect(screen.queryByText('REQUIRED')).not.toBeInTheDocument();
    });

    it('does not mark a required option with a value', () => {
      renderOptionField(createOption({ isRequired: true }), {
        value: 'value',
      });

      expect(screen.queryByText('REQUIRED')).not.toBeInTheDocument();
    });

    it('does not mark a required option of a plugin that is not enabled', () => {
      renderOptionField(createOption({ isRequired: true }), {
        enabled: false,
      });

      expect(screen.queryByText('REQUIRED')).not.toBeInTheDocument();
    });

    it('does not mark an optional option', () => {
      renderOptionField(createOption({ isRequired: false }));

      expect(screen.queryByText('REQUIRED')).not.toBeInTheDocument();
    });
  });

  describe('modified marker', () => {
    it('marks a value that differs from the default until it is reset', async () => {
      const user = userEvent.setup();
      renderOptionField(createOption({ defaultValue: 'default' }), {
        value: 'default',
      });

      expect(screen.queryByText('MODIFIED')).not.toBeInTheDocument();

      await user.type(screen.getByRole('textbox'), '-changed');

      expect(screen.getByText('MODIFIED')).toBeInTheDocument();

      await user.clear(screen.getByRole('textbox'));
      await user.type(screen.getByRole('textbox'), 'default');

      expect(screen.queryByText('MODIFIED')).not.toBeInTheDocument();
    });

    it('resets a modified option to its default', async () => {
      const user = userEvent.setup();
      const getValue = renderOptionField(
        createOption({ defaultValue: 'default' }),
        { value: 'default' }
      );

      await user.type(screen.getByRole('textbox'), '-changed');
      await user.click(
        screen.getByRole('button', { name: 'Reset setting to its default' })
      );

      expect(getValue()).toBe('default');
      expect(screen.getByRole('textbox')).toHaveValue('default');
      expect(screen.getByRole('textbox')).toHaveFocus();
      expect(screen.queryByText('MODIFIED')).not.toBeInTheDocument();
      expect(
        screen.queryByRole('button', { name: /^Reset setting/ })
      ).not.toBeInTheDocument();
    });

    it('resets an optional enum option as its "Reset to default" entry does', async () => {
      const user = userEvent.setup();
      const getValue = renderOptionField(
        createOption({
          type: 'ENUM',
          enumEntries: ['Alpha', 'Beta'],
          defaultValue: 'Alpha',
        }),
        { value: 'Beta' }
      );

      await user.click(
        screen.getByRole('button', { name: 'Reset setting to its default' })
      );

      // Without a value the default applies, even if it changes when the plugins reload.
      expect(getValue()).toBe('');
      expect(screen.getByRole('combobox')).toHaveTextContent(
        'Reset to default'
      );
    });

    it('resets a required option without default to no value', async () => {
      const user = userEvent.setup();
      const getValue = renderOptionField(createOption({ isRequired: true }), {
        value: 'value',
      });

      await user.click(
        screen.getByRole('button', { name: 'Reset setting to its default' })
      );

      expect(getValue()).toBe('');
      expect(screen.getByRole('textbox')).toHaveValue('');
      expect(screen.getByText('REQUIRED')).toBeInTheDocument();
    });

    it.each([
      {
        type: 'ENUM' as const,
        entry: 'Beta',
        placeholder: 'Select a value',
      },
      {
        type: 'SECRET' as const,
        entry: 'token',
        placeholder: 'Select a secret',
      },
    ])(
      'clears a required $type option without default when it is reset',
      async ({ type, entry, placeholder }) => {
        const user = userEvent.setup();
        const getValue = renderOptionField(
          createOption({
            type,
            enumEntries: ['Alpha', 'Beta'],
            isRequired: true,
          }),
          { secrets: [{ name: 'token' }] }
        );

        await user.click(screen.getByRole('combobox'));
        await user.click(screen.getByRole('option', { name: entry }));
        await user.click(
          screen.getByRole('button', { name: 'Reset setting to its default' })
        );

        expect(getValue()).toBe('');
        expect(screen.getByRole('combobox')).toHaveTextContent(placeholder);
      }
    );

    it('moves the focus to the select of a reset enum option', async () => {
      const user = userEvent.setup();
      renderOptionField(
        createOption({
          type: 'ENUM',
          enumEntries: ['Alpha', 'Beta'],
          defaultValue: 'Alpha',
        }),
        { value: 'Beta' }
      );

      await user.click(
        screen.getByRole('button', { name: 'Reset setting to its default' })
      );

      expect(screen.getByRole('combobox')).toHaveFocus();
    });

    it('marks a set option without default', () => {
      renderOptionField(createOption(), { value: 'value' });

      expect(screen.getByText('MODIFIED')).toBeInTheDocument();
    });

    it('does not mark a fixed option', () => {
      renderOptionField(createOption({ defaultValue: 'a', isFixed: true }), {
        value: 'b',
      });

      expect(screen.queryByText('MODIFIED')).not.toBeInTheDocument();
    });

    it('does not mark an option of a plugin that is not enabled', () => {
      renderOptionField(createOption({ defaultValue: 'a' }), {
        value: 'b',
        enabled: false,
      });

      expect(screen.queryByText('MODIFIED')).not.toBeInTheDocument();
    });
  });

  it('renders the description as Markdown', () => {
    renderOptionField(
      createOption({
        description:
          'If true, ignore `.npmrc` files. See the [documentation](https://docs.npmjs.com).',
      })
    );

    expect(screen.getByText('.npmrc').tagName).toBe('CODE');
    expect(screen.getByRole('link', { name: 'documentation' })).toHaveAttribute(
      'href',
      'https://docs.npmjs.com'
    );
    expect(screen.getByRole('textbox')).toHaveAccessibleDescription(
      'If true, ignore .npmrc files. See the documentation.'
    );
  });

  it('renders a checkbox for a BOOLEAN option', async () => {
    const user = userEvent.setup();
    const getValue = renderOptionField(createOption({ type: 'BOOLEAN' }), {
      value: false,
    });

    await user.click(screen.getByRole('checkbox', { name: /setting/ }));

    expect(getValue()).toBe(true);
  });

  describe('text inputs', () => {
    it('renders a text input without placeholder for a required option', () => {
      renderOptionField(createOption({ isRequired: true }));

      const input = screen.getByRole('textbox', { name: /setting/ });
      expect(input).toHaveAttribute('type', 'text');
      expect(input).not.toHaveAttribute('placeholder');
    });

    it('renders a text input with an optional placeholder for an optional option', () => {
      renderOptionField(createOption());

      expect(screen.getByRole('textbox', { name: /setting/ })).toHaveAttribute(
        'placeholder',
        '(optional)'
      );
    });

    it.each(['INTEGER', 'LONG'] as const)(
      'renders a number input for a %s option',
      (type) => {
        renderOptionField(createOption({ type }));

        expect(
          screen.getByRole('spinbutton', { name: /setting/ })
        ).toBeInTheDocument();
      }
    );

    it('renders a text input for an ENUM option without entries', () => {
      renderOptionField(createOption({ type: 'ENUM', enumEntries: [] }));

      expect(
        screen.getByRole('textbox', { name: /setting/ })
      ).toBeInTheDocument();
    });

    it('disables the input of a fixed option and shows the notice', () => {
      renderOptionField(createOption({ isFixed: true }));

      expect(screen.getByRole('textbox', { name: /setting/ })).toBeDisabled();
      expect(
        screen.getByText(
          'This option is set by an administrator and cannot be changed.'
        )
      ).toBeInTheDocument();
    });
  });

  describe('ENUM option', () => {
    const enumOption = (overrides: Partial<PreconfiguredPluginOption> = {}) =>
      createOption({
        type: 'ENUM',
        enumEntries: ['Alpha', 'Beta'],
        ...overrides,
      });

    it('stores the selected entry', async () => {
      const user = userEvent.setup();
      const getValue = renderOptionField(enumOption({ isRequired: true }));

      await user.click(screen.getByRole('combobox'));
      await user.click(screen.getByRole('option', { name: 'Beta' }));

      expect(getValue()).toBe('Beta');
    });

    it('offers no empty entry for a required option', async () => {
      const user = userEvent.setup();
      renderOptionField(enumOption({ isRequired: true }));

      await user.click(screen.getByRole('combobox'));

      expect(
        screen.getAllByRole('option').map((option) => option.textContent)
      ).toEqual(['Alpha', 'Beta']);
    });

    it('offers "Not defined" for an optional option without default', async () => {
      const user = userEvent.setup();
      const getValue = renderOptionField(enumOption(), { value: 'Alpha' });

      await user.click(screen.getByRole('combobox'));
      await user.click(screen.getByRole('option', { name: 'Not defined' }));

      expect(getValue()).toBe('');
    });

    it('shows "Reset to default" after picking it instead of a value the form started with', async () => {
      const user = userEvent.setup();
      const getValue = renderOptionField(
        enumOption({ defaultValue: 'Alpha' }),
        {
          value: 'Beta',
        }
      );

      await user.click(screen.getByRole('combobox'));
      await user.click(
        screen.getByRole('option', { name: 'Reset to default' })
      );

      expect(getValue()).toBe('');
      expect(screen.getByRole('combobox')).toHaveTextContent(
        'Reset to default'
      );
      expect(screen.queryByText('MODIFIED')).not.toBeInTheDocument();
    });

    it('offers "Reset to default" for an optional option with default', async () => {
      const user = userEvent.setup();
      renderOptionField(enumOption({ defaultValue: 'Beta' }));

      await user.click(screen.getByRole('combobox'));

      expect(
        screen.getByRole('option', { name: 'Reset to default' })
      ).toBeInTheDocument();
    });
  });

  it('renders a multi-select with the selected values for an ENUM_LIST option', () => {
    renderOptionField(
      createOption({ type: 'ENUM_LIST', enumEntries: ['Alpha', 'Beta'] }),
      { value: 'Alpha, Beta' }
    );

    expect(screen.getByText('Alpha')).toBeInTheDocument();
    expect(screen.getByText('Beta')).toBeInTheDocument();
  });

  describe('SECRET option', () => {
    const secretOption = (overrides: Partial<PreconfiguredPluginOption> = {}) =>
      createOption({ type: 'SECRET', ...overrides });

    it('explains that no secrets exist when there are none and no default', () => {
      renderOptionField(secretOption());

      expect(
        screen.getByText(
          'No secrets available. Create a new secret to be able to use this option.'
        )
      ).toBeInTheDocument();
      expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    });

    it('offers the admin-provided secret when the option has a default', async () => {
      const user = userEvent.setup();
      const getValue = renderOptionField(
        secretOption({ defaultValue: 'admin-secret' }),
        { secrets: [{ name: 'token' }], value: 'token' }
      );

      await user.click(screen.getByRole('combobox'));
      await user.click(
        screen.getByRole('option', { name: 'Use admin-provided secret' })
      );

      expect(getValue()).toBe('__admin_secret__');
    });

    it('offers the available secrets and "Not defined" for an optional option', async () => {
      const user = userEvent.setup();
      const getValue = renderOptionField(secretOption(), {
        secrets: [{ name: 'token' }],
      });

      await user.click(screen.getByRole('combobox'));

      expect(
        screen.getAllByRole('option').map((option) => option.textContent)
      ).toEqual(['Not defined', 'token']);

      await user.click(screen.getByRole('option', { name: 'token' }));

      expect(getValue()).toBe('token');
    });

    it('shows the admin-provided secret for an optional option without a value', () => {
      // For example after "Not defined" was picked and a reload brought an admin-provided secret.
      renderOptionField(secretOption({ defaultValue: 'admin-secret' }), {
        value: '',
      });

      expect(screen.getByRole('combobox')).toHaveTextContent(
        'Use admin-provided secret'
      );
    });

    it('warns when the selected secret does not exist', () => {
      renderOptionField(secretOption(), {
        value: 'missing',
        secrets: [{ name: 'token' }],
      });

      expect(
        screen.getByText(/The selected secret 'missing' does not exist/)
      ).toBeInTheDocument();
    });
  });
});
