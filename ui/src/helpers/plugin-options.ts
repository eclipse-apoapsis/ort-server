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

import type {
  PluginOptionType,
  PreconfiguredPluginDescriptor,
  PreconfiguredPluginOption,
} from '@/api';
// Import from the module rather than the index, which would make the plugin field and this
// module import each other once the field uses these checks.
import { ADMIN_SECRET_VALUE } from '@/components/form/plugin-multi-select-field/utils';

/** The form values of one plugin's configuration. */
export type PluginConfigValues = {
  options?: Record<string, unknown>;
  secrets?: Record<string, unknown>;
};

/** Convert a serialized plugin option value from the API to its form representation. */
export function pluginOptionValueToFormValue(
  value: unknown,
  type: PluginOptionType
): string | boolean | string[] {
  switch (type) {
    case 'BOOLEAN':
      return typeof value === 'boolean' ? value : value === 'true';
    case 'ENUM_LIST':
    case 'STRING_LIST':
      if (Array.isArray(value)) return value as string[];

      return typeof value === 'string'
        ? value
            .split(',')
            .map((entry) => entry.trim())
            .filter(Boolean)
        : [];
    default:
      return String(value);
  }
}

/**
 * Get the value an option starts with in a form, or `undefined` if it starts without one. A
 * secret option never carries a real default value: a non-null default means that an
 * administrator provided a value via a plugin template, which the form shows as a placeholder.
 */
export function optionDefaultFormValue(
  option: Pick<PreconfiguredPluginOption, 'defaultValue' | 'type'>
): string | boolean | string[] | undefined {
  if (option.defaultValue === undefined) return undefined;

  if (option.type === 'SECRET') {
    return option.defaultValue === null ? undefined : ADMIN_SECRET_VALUE;
  }

  return pluginOptionValueToFormValue(option.defaultValue, option.type);
}

/** Check whether a form value counts as not set: `undefined`, `null`, `''` or an empty list. */
export function isOptionValueMissing(value: unknown): boolean {
  return (
    value === undefined ||
    value === null ||
    value === '' ||
    (Array.isArray(value) && value.length === 0)
  );
}

/**
 * Check whether a value differs from the option's default value. Both are compared in their
 * form representation. Returns `false` if the option has no default value.
 */
export function optionValueDiffersFromDefault(
  option: Pick<PreconfiguredPluginOption, 'defaultValue' | 'type'>,
  value: unknown
): boolean {
  if (option.defaultValue == null) return false;

  const formValue = pluginOptionValueToFormValue(value, option.type);
  const defaultValue = pluginOptionValueToFormValue(
    option.defaultValue,
    option.type
  );

  return Array.isArray(formValue) && Array.isArray(defaultValue)
    ? formValue.length !== defaultValue.length ||
        formValue.some((entry, index) => entry !== defaultValue[index])
    : formValue !== defaultValue;
}

/** Get the value of an option from a plugin's configuration. */
function getOptionValue(
  option: Pick<PreconfiguredPluginOption, 'name' | 'type'>,
  pluginConfig: PluginConfigValues | undefined
): unknown {
  const section = option.type === 'SECRET' ? 'secrets' : 'options';

  return pluginConfig?.[section]?.[option.name];
}

/** Get the required options of a plugin which have no value in the given configuration. */
export function getMissingRequiredOptions(
  plugin: PreconfiguredPluginDescriptor,
  pluginConfig: PluginConfigValues | undefined
): PreconfiguredPluginOption[] {
  return plugin.options.filter(
    (option) =>
      option.isRequired &&
      isOptionValueMissing(getOptionValue(option, pluginConfig))
  );
}

/**
 * Check whether an option which is not fixed has a value other than its default. An option
 * without a value, see `isOptionValueMissing`, counts as unchanged, because it is not sent and
 * the default applies. An option without a default differs if it has any value. A secret option
 * differs if it names a secret, and not the placeholder for a secret provided by an
 * administrator.
 */
export function optionDiffersFromDefault(
  option: PreconfiguredPluginOption,
  value: unknown
): boolean {
  if (option.isFixed) return false;

  if (option.type === 'SECRET') {
    return (
      typeof value === 'string' &&
      value.trim() !== '' &&
      value !== ADMIN_SECRET_VALUE
    );
  }

  if (isOptionValueMissing(value)) return false;

  return (
    option.defaultValue == null || optionValueDiffersFromDefault(option, value)
  );
}

/** Get the options of a plugin whose values differ from their defaults. */
export function getOptionsDifferingFromDefaults(
  plugin: PreconfiguredPluginDescriptor,
  pluginConfig: PluginConfigValues | undefined
): PreconfiguredPluginOption[] {
  return plugin.options.filter((option) =>
    optionDiffersFromDefault(option, getOptionValue(option, pluginConfig))
  );
}

/** Check whether any option of the plugin has a value other than its default. */
export function differsFromDefaults(
  plugin: PreconfiguredPluginDescriptor,
  pluginConfig: PluginConfigValues | undefined
): boolean {
  return getOptionsDifferingFromDefaults(plugin, pluginConfig).length > 0;
}

/**
 * Get the ids of the plugins whose options should be expanded when the plugin field is first
 * shown: enabled plugins with options that have required options without a value, or options
 * which differ from their defaults, for example on a rerun.
 */
export function getInitiallyExpandedPluginIds(
  plugins: readonly PreconfiguredPluginDescriptor[],
  selectedIds: readonly string[],
  config: Record<string, PluginConfigValues | undefined> | undefined
): string[] {
  return plugins
    .filter(
      (plugin) =>
        plugin.options.length > 0 &&
        selectedIds.includes(plugin.id) &&
        (getMissingRequiredOptions(plugin, config?.[plugin.id]).length > 0 ||
          differsFromDefaults(plugin, config?.[plugin.id]))
    )
    .map((plugin) => plugin.id);
}
