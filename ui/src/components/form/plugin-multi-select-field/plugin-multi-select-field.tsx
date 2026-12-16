/*
 * Copyright (C) 2025 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import { useRef, type ReactNode } from 'react';
import {
  get,
  useFormState,
  useWatch,
  type ControllerRenderProps,
  type FieldPathByValue,
  type FieldValues,
  type Path,
  type RefCallBack,
  type UseFormReturn,
} from 'react-hook-form';

import { PreconfiguredPluginDescriptor, Secret } from '@/api';
import { useRevealFieldRequest } from '@/components/form/reveal-field';
import { Accordion } from '@/components/ui/accordion';
import { FormField } from '@/components/ui/form';
import {
  getInitiallyExpandedPluginIds,
  type PluginConfigValues,
} from '@/helpers/plugin-options';
import { usePluginExpansion } from '@/hooks/use-plugin-expansion';
import { usePluginSelection } from '@/hooks/use-plugin-selection';
import { ExpandAllButton } from './expand-all-button';
import { PluginFieldFrame } from './plugin-field-frame';
import { PluginList } from './plugin-list';
import { PluginListItem } from './plugin-list-item';
import { PluginOptionMarkers } from './plugin-option-markers';
import { PluginSettings } from './plugin-settings';
import { ResetToDefaultsButton } from './reset-to-defaults-button';
import { SelectAllCheckbox } from './select-all-checkbox';
import type { ScannerScope } from './types';
import { fieldPath, selectionDiffersFromDefaults } from './utils';

type PluginMultiSelectFieldProps<
  TFieldValues extends FieldValues,
  TName extends FieldPathByValue<TFieldValues, Array<string>>,
> = {
  form: UseFormReturn<TFieldValues, TName>;
  name: TName;
  configName: TName;
  /**
   * Optional field path for a `Record<string, ScannerScope>` value. When provided,
   * a scope toggle ("Both" / "Packages only" / "Projects only") is shown with the
   * settings of each plugin so the user can control whether the scanner runs on
   * packages, projects, or both.
   */
  scannerScopeName?: TName;
  /**
   * Optional field path for a `Record<string, string[]>` value. When provided, a
   * "Must run after" multi select is shown with the settings of each plugin, offering
   * the IDs of all other available plugins.
   */
  mustRunAfterName?: TName;
  label?: string;
  description?: ReactNode;
  plugins: readonly PreconfiguredPluginDescriptor[];
  secrets: readonly Secret[];
  /**
   * Enable drag-and-drop reordering for plugins. In this mode, all plugins are
   * displayed in a sortable list and selected plugins are stored in the same
   * order in which they appear in the list. Until the user reorders the list,
   * the selected plugins are shown first in their form value order, so that a
   * configured order, for example of default plugins or of a rerun, is visible.
   */
  enableReordering?: boolean;
  /**
   * The plugins that are selected by default. When provided, a button replaces the current
   * selection with these plugins, shown while the selection differs from them.
   */
  defaultPluginIds?: readonly string[];
  /** The default scanner scopes of the default plugins, if the plugins have scopes. */
  defaultScannerScopes?: Readonly<Record<string, ScannerScope>>;
  className?: string;
};

/**
 * A form field for enabling plugins and configuring their options. The options of each
 * plugin are shown in a collapsible section. Plugins start collapsed, except enabled plugins
 * with a required option that is not set or with options that differ from their defaults.
 * Optionally, each plugin also gets a scanner scope or a must-run-after list, and the
 * plugins can be reordered by drag and drop.
 */
export const PluginMultiSelectField = <
  TFieldValues extends FieldValues,
  TName extends FieldPathByValue<TFieldValues, Array<string>>,
>(
  props: PluginMultiSelectFieldProps<TFieldValues, TName>
) => (
  <FormField
    control={props.form.control}
    name={props.name}
    render={({ field }) => (
      <PluginMultiSelectFieldContent
        {...props}
        field={field}
        focusRef={field.ref}
      />
    )}
  />
);

/**
 * The content of the field. It is a component of its own, because the selection hook
 * needs the field, which is only available inside the `FormField`.
 */
const PluginMultiSelectFieldContent = <
  TFieldValues extends FieldValues,
  TName extends FieldPathByValue<TFieldValues, Array<string>>,
>({
  form,
  field,
  configName,
  scannerScopeName,
  mustRunAfterName,
  label,
  description,
  plugins,
  secrets,
  enableReordering = false,
  defaultPluginIds,
  defaultScannerScopes,
  className,
  focusRef,
}: PluginMultiSelectFieldProps<TFieldValues, TName> & {
  field: ControllerRenderProps<TFieldValues, TName>;
  /** Takes the element that focusing the field focuses. */
  focusRef: RefCallBack;
}) => {
  const selection = usePluginSelection({
    form,
    field,
    plugins,
    scannerScopeName,
    enableReordering,
  });
  // A plugin has settings to show if it has options, or if the field has a scanner scope or
  // must-run-after list for it.
  const hasScopeOrMustRunAfter = Boolean(scannerScopeName || mustRunAfterName);
  const hasSettings = (plugin: PreconfiguredPluginDescriptor) =>
    plugin.options.length > 0 || hasScopeOrMustRunAfter;
  const expandableIds = plugins
    .filter((plugin) => hasSettings(plugin))
    .map((plugin) => plugin.id);

  const { submitCount, errors } = useFormState({
    control: form.control,
    name: configName,
  });
  // The settings of a plugin are keyed by its id.
  const reveal = useRevealFieldRequest([
    configName,
    scannerScopeName,
    mustRunAfterName,
  ]);
  const revealedPluginId = reveal?.subpath.split('.')[0];
  const expansion = usePluginExpansion({
    expandableIds,
    initiallyExpandedIds: getInitiallyExpandedPluginIds(
      plugins,
      (field.value ?? []) as string[],
      form.getValues(configName) as unknown as Record<
        string,
        PluginConfigValues | undefined
      >
    ),
    submitCount,
    // The errors of the configuration are keyed by plugin id.
    idsWithErrors: Object.keys(
      get<typeof errors, Record<string, unknown> | undefined>(
        errors,
        configName
      ) ?? {}
    ),
    revealRequest:
      reveal && revealedPluginId
        ? { pluginId: revealedPluginId, id: reveal.id }
        : undefined,
  });
  const pluginIds = plugins.map((plugin) => plugin.id);
  const selectAllRef = useRef<HTMLButtonElement>(null);

  // The scanner scopes, to tell whether resetting the selection would change them.
  const scannerScopes = useWatch({
    control: form.control,
    name: (scannerScopeName ?? field.name) as Path<TFieldValues>,
    disabled: !scannerScopeName,
  }) as Record<string, ScannerScope | undefined> | undefined;
  // Offer the reset only while it would change something.
  const canResetToDefaults =
    defaultPluginIds !== undefined &&
    selectionDiffersFromDefaults({
      selectedIds: (field.value ?? []) as string[],
      defaultIds: defaultPluginIds,
      ordered: enableReordering,
      scopes: scannerScopeName ? scannerScopes : undefined,
      defaultScopes: defaultScannerScopes,
    });

  // Expand a plugin with settings when it is enabled, and collapse it when it is disabled.
  const setSelected = (
    plugin: PreconfiguredPluginDescriptor,
    selected: boolean
  ) => {
    selection.setSelected(plugin.id, selected);

    if (!selected || hasSettings(plugin)) {
      expansion.setExpanded(plugin.id, selected);
    }
  };

  // Enabling all plugins expands none of them, but disabling all collapses all.
  const setAllSelected = (selected: boolean) => {
    selection.setAllSelected(selected);
    if (!selected) expansion.setAllExpanded(false);
  };

  // Collapse the plugins that are disabled by resetting the selection.
  const resetToDefaults = (defaultIds: readonly string[]) => {
    const defaultIdSet = new Set(defaultIds);
    selection.resetToDefaults(defaultIds, defaultScannerScopes);
    expansion.setExpandedIds(
      expansion.expandedIds.filter((pluginId) => defaultIdSet.has(pluginId))
    );
  };

  // Render one plugin, with its settings if it has any. They are only rendered while the
  // plugin is expanded.
  const renderItem = (
    plugin: PreconfiguredPluginDescriptor,
    dragHandle?: ReactNode
  ) => {
    const selected = selection.isSelected(plugin.id);

    return (
      <PluginListItem
        plugin={plugin}
        selected={selected}
        onSelectedChange={(checked) => setSelected(plugin, checked)}
        dragHandle={dragHandle}
        markers={
          <PluginOptionMarkers
            control={form.control}
            name={fieldPath<TFieldValues>(configName, plugin.id)}
            plugin={plugin}
            enabled={selected}
            additionalSettingCount={
              Number(Boolean(scannerScopeName)) +
              Number(Boolean(mustRunAfterName))
            }
          />
        }
        settings={
          hasSettings(plugin) && (
            <PluginSettings
              control={form.control}
              plugin={plugin}
              pluginIds={pluginIds}
              secrets={secrets}
              configName={configName}
              scannerScopeName={scannerScopeName}
              mustRunAfterName={mustRunAfterName}
              enabled={selected}
            />
          )
        }
      />
    );
  };

  return (
    <PluginFieldFrame
      label={label}
      description={description}
      className={className}
      headerActions={
        <div className='flex flex-wrap items-center justify-between gap-2'>
          <SelectAllCheckbox
            // The checkbox takes the focus for an error of the selection, such as plugins
            // that cannot be enabled together.
            checkboxRef={(element) => {
              selectAllRef.current = element;
              focusRef(element);
            }}
            state={selection.allState}
            onChange={setAllSelected}
          />
          <div className='flex flex-wrap items-center gap-2'>
            {defaultPluginIds && canResetToDefaults && (
              <ResetToDefaultsButton
                onClick={() => {
                  resetToDefaults(defaultPluginIds);
                  // The button goes away after the reset, so move the focus to a control
                  // that stays.
                  selectAllRef.current?.focus();
                }}
              />
            )}
            {expandableIds.length > 0 && (
              <ExpandAllButton
                allExpanded={expansion.allExpanded}
                onChange={expansion.setAllExpanded}
              />
            )}
          </div>
        </div>
      }
    >
      <Accordion
        type='multiple'
        value={expansion.expandedIds}
        onValueChange={expansion.setExpandedIds}
        className='flex flex-col gap-2'
      >
        <PluginList
          plugins={selection.pluginsInDisplayOrder}
          enableReordering={enableReordering}
          renderItem={renderItem}
          onReorder={selection.reorder}
        />
      </Accordion>
    </PluginFieldFrame>
  );
};
