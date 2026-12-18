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

import { RotateCcwIcon } from 'lucide-react';
import type {
  Control,
  ControllerRenderProps,
  FieldValues,
  Path,
} from 'react-hook-form';

import type { PreconfiguredPluginOption, Secret } from '@/api';
import { PluginOptionDescription } from '@/components/plugin-option-description';
import { Badge } from '@/components/ui/badge.tsx';
import { Button } from '@/components/ui/button';
import {
  FormDescription,
  FormField,
  FormItem,
  FormLabel,
} from '@/components/ui/form';
import { useFormField } from '@/components/ui/form-context';
import {
  isOptionValueMissing,
  optionDefaultFormValue,
  optionDiffersFromDefault,
} from '@/helpers/plugin-options';
import { cn } from '@/lib/utils';
import { BooleanOptionInput } from './option-inputs/boolean-option-input';
import { EnumListOptionInput } from './option-inputs/enum-list-option-input';
import { EnumOptionInput } from './option-inputs/enum-option-input';
import { SecretOptionInput } from './option-inputs/secret-option-input';
import { TextOptionInput } from './option-inputs/text-option-input';

type PluginOptionFieldProps<TFieldValues extends FieldValues> = {
  control: Control<TFieldValues>;
  /** The path of the option's value, see `optionFieldPath`. */
  name: Path<TFieldValues>;
  option: PreconfiguredPluginOption;
  secrets: readonly Secret[];
  /**
   * Whether the plugin is enabled. A missing required value and a value that differs from the
   * default are only marked for enabled plugins.
   */
  enabled: boolean;
};

/** Choose the input for an option based on its type. */
const renderOptionInput = (
  field: ControllerRenderProps,
  option: PreconfiguredPluginOption,
  secrets: readonly Secret[]
) => {
  if (option.type === 'BOOLEAN') {
    return <BooleanOptionInput field={field} option={option} />;
  }

  if (option.type === 'SECRET') {
    return (
      <SecretOptionInput
        field={field}
        focusRef={field.ref}
        option={option}
        secrets={secrets}
      />
    );
  }

  if (
    option.type === 'ENUM' &&
    option.enumEntries &&
    option.enumEntries.length > 0
  ) {
    return (
      <EnumOptionInput
        field={field}
        focusRef={field.ref}
        option={option}
        enumEntries={option.enumEntries}
      />
    );
  }

  if (option.type === 'ENUM_LIST') {
    return (
      <EnumListOptionInput field={field} focusRef={field.ref} option={option} />
    );
  }

  return <TextOptionInput field={field} option={option} />;
};

/**
 * The value that resets an option to its default. An option without a default goes back to the
 * empty value of its input, which counts as not set and is not sent. It cannot be `undefined`,
 * because the form shows the value a field started with instead of `undefined`. A boolean has
 * no empty value, so an option without a default is not reset then.
 */
const optionResetValue = (option: PreconfiguredPluginOption) => {
  // An optional enum is reset as its "Reset to default" entry does it: without a value, so that
  // the default applies even if it changes when the plugins are loaded again.
  if (option.type === 'ENUM' && !option.isRequired) return '';
  if (option.defaultValue != null) return optionDefaultFormValue(option);
  if (option.type === 'BOOLEAN') return undefined;
  return option.type === 'ENUM_LIST' || option.type === 'STRING_LIST' ? [] : '';
};

/** Check whether an option has a value to reset to, see `optionResetValue`. */
const canResetOption = (option: PreconfiguredPluginOption) =>
  option.type !== 'BOOLEAN' || option.defaultValue != null;

/** A button that resets a modified option to its default and moves the focus to its input. */
const ResetOptionButton = ({
  option,
  onReset,
}: {
  option: PreconfiguredPluginOption;
  onReset: () => void;
}) => {
  const { formItemId } = useFormField();

  return (
    <Button
      type='button'
      variant='ghost'
      size='xs'
      aria-label={`Reset ${option.name} to its default`}
      title='Reset to default'
      onClick={(event) => {
        const item = event.currentTarget.closest('[data-slot="form-item"]');
        onReset();
        // The button goes away with the change, so the focus would otherwise be lost. A select
        // does not carry the id of the form item, so its trigger is looked up in the item.
        const input =
          document.getElementById(formItemId) ??
          item?.querySelector<HTMLElement>(
            'input:not([type="hidden"]), [role="combobox"]'
          );
        input?.focus();
        // A secret option without any secrets to pick shows a message instead of an input, so
        // the focus moves to the plugin's header then.
        if (!input || document.activeElement !== input) {
          item
            ?.closest('[data-slot="accordion-item"]')
            ?.querySelector<HTMLElement>('[data-slot="accordion-trigger"]')
            ?.focus();
        }
      }}
    >
      <RotateCcwIcon />
    </Button>
  );
};

/**
 * A form field for one plugin option: its name and type, an input matching the type, its
 * description, and a notice if an administrator has fixed the value.
 */
export const PluginOptionField = <TFieldValues extends FieldValues>({
  control,
  name,
  option,
  secrets,
  enabled,
}: PluginOptionFieldProps<TFieldValues>) => (
  <FormField
    control={control}
    name={name}
    render={({ field }) => {
      const isModified =
        enabled && optionDiffersFromDefault(option, field.value);
      const label = (
        // On a narrow screen a long option name breaks, and the marks wrap below it.
        <FormLabel className='min-w-0 flex-wrap wrap-anywhere'>
          {option.name}
          <Badge
            variant='small'
            className='bg-neutral-soft text-muted-foreground'
          >
            {option.type}
          </Badge>
          {enabled &&
            option.isRequired &&
            isOptionValueMissing(field.value) && (
              <Badge
                variant='small'
                className='bg-err-soft text-err'
                title='The option is required, but has no value.'
              >
                REQUIRED
              </Badge>
            )}
          {isModified && (
            <Badge
              variant='small'
              className='bg-warn-soft text-warn'
              title='The value differs from the default.'
            >
              MODIFIED
            </Badge>
          )}
        </FormLabel>
      );
      // The button sits beside the label, as a label must not contain another control.
      const resetButton = isModified && canResetOption(option) && (
        <ResetOptionButton
          option={option}
          onReset={() => field.onChange(optionResetValue(option))}
        />
      );
      // The inputs do not depend on the form's value types, so drop them here.
      const input = renderOptionInput(
        field as ControllerRenderProps,
        option,
        secrets
      );
      // A checkbox sits before its label, and the texts below are indented to line up with
      // the label.
      const isBoolean = option.type === 'BOOLEAN';

      return (
        <FormItem className='ml-4 flex flex-col pb-4'>
          {isBoolean ? (
            <div className='flex items-center gap-2'>
              {input}
              {label}
              {resetButton}
            </div>
          ) : (
            <>
              <div className='flex items-center gap-1'>
                {label}
                {resetButton}
              </div>
              {input}
            </>
          )}
          <FormDescription className={cn(isBoolean && 'pl-6')}>
            <PluginOptionDescription description={option.description} />
          </FormDescription>
          {option.isFixed && (
            <FormDescription
              className={cn('text-warn font-semibold', isBoolean && 'pl-6')}
            >
              This option is set by an administrator and cannot be changed.
            </FormDescription>
          )}
        </FormItem>
      );
    }}
  />
);
