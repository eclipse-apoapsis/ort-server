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

import { useMutation, useSuspenseQuery } from '@tanstack/react-query';
import { createFileRoute, Link } from '@tanstack/react-router';
import { useState } from 'react';

import { PluginAvailability, PluginDescriptor } from '@/api';
import {
  disablePluginMutation,
  enablePluginMutation,
  getInstalledPluginsOptions,
  getInstalledPluginsQueryKey,
  restrictPluginMutation,
} from '@/api/@tanstack/react-query.gen';
import { ConfirmDialog } from '@/components/confirm-dialog';
import { LoadingIndicator } from '@/components/loading-indicator';
import { MarkdownRenderer } from '@/components/markdown-renderer';
import { PageHeader } from '@/components/page-header';
import { PluginAvailabilityToggle } from '@/components/plugin-availability-toggle';
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from '@/components/ui/accordion';
import { Button } from '@/components/ui/button';
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from '@/components/ui/card.tsx';
import { ApiError } from '@/lib/api-error';
import { queryClient, routePrefetchStaleTime } from '@/lib/query-client.ts';
import { toast, toastError } from '@/lib/toast';

const availabilityLabels: Record<PluginAvailability, string> = {
  ENABLED: 'Enabled',
  RESTRICTED: 'Restricted',
  DISABLED: 'Disabled',
};

const availabilityConsequences: Record<PluginAvailability, string> = {
  ENABLED: 'All organizations can use the plugin in their runs.',
  RESTRICTED:
    'Only organizations that have a template of the plugin assigned can use it in their runs. A global template of the plugin counts as assigned to every organization.',
  DISABLED: 'No organization can use the plugin in new runs.',
};

type AvailabilityChange = {
  plugin: PluginDescriptor;
  availability: PluginAvailability;
};

type PluginListProps = {
  value: string;
  title: string;
  description: string;
  plugins: PluginDescriptor[];
};

const PluginList = ({
  value,
  title,
  description,
  plugins,
}: PluginListProps) => {
  const { mutateAsync: enablePlugin, isPending: isEnabling } = useMutation({
    ...enablePluginMutation(),
  });
  const { mutateAsync: disablePlugin, isPending: isDisabling } = useMutation({
    ...disablePluginMutation(),
  });
  const { mutateAsync: restrictPlugin, isPending: isRestricting } = useMutation(
    {
      ...restrictPluginMutation(),
    }
  );

  const isMutating = isEnabling || isDisabling || isRestricting;
  const [requestedChange, setRequestedChange] =
    useState<AvailabilityChange | null>(null);

  const handleAvailabilityChange = (
    plugin: PluginDescriptor,
    availability: PluginAvailability
  ) => {
    const path = { pluginType: plugin.type, pluginId: plugin.id };

    const onSuccess = (label: string) => {
      toast.info(`Plugin ${label}`, {
        description: `Plugin "${plugin.displayName}" is now ${label.toLowerCase()}.`,
      });
      queryClient.invalidateQueries({
        queryKey: getInstalledPluginsQueryKey(),
      });
    };

    const onError = (error: unknown) => {
      const apiError = error as ApiError;
      toastError(apiError.message, apiError);
    };

    // The returned promise lets the confirmation wait for the change.
    if (availability === 'ENABLED') {
      return enablePlugin(
        { path },
        { onSuccess: () => onSuccess('Enabled'), onError }
      );
    } else if (availability === 'RESTRICTED') {
      return restrictPlugin(
        { path },
        { onSuccess: () => onSuccess('Restricted'), onError }
      );
    } else {
      return disablePlugin(
        { path },
        { onSuccess: () => onSuccess('Disabled'), onError }
      );
    }
  };

  return (
    <AccordionItem value={value}>
      <AccordionTrigger className='px-6'>
        <div>
          <div className='text-base font-semibold'>{title}</div>
          <div className='text-muted-foreground text-sm font-normal'>
            {description}
          </div>
        </div>
      </AccordionTrigger>
      <AccordionContent className='px-12'>
        {plugins.map((plugin) => (
          <Card key={plugin.id} className='mb-2'>
            <CardHeader className='flex items-start justify-between'>
              <div>
                <CardTitle>{plugin.displayName}</CardTitle>
                <MarkdownRenderer
                  markdown={plugin.summary}
                  className='mt-1.5 max-w-none'
                />
              </div>
              <PluginAvailabilityToggle
                availability={plugin.availability}
                onAvailabilityChange={(availability) =>
                  setRequestedChange({ plugin, availability })
                }
                disabled={isMutating}
              />
            </CardHeader>
            <CardContent>
              <Button variant='link' asChild className='h-auto p-0'>
                <Link
                  to={'/admin/plugins/$pluginType/$pluginId'}
                  params={{
                    pluginType: plugin.type,
                    pluginId: plugin.id,
                  }}
                >
                  Manage Templates
                </Link>
              </Button>
            </CardContent>
          </Card>
        ))}
        <ConfirmDialog
          open={requestedChange !== null}
          onOpenChange={(open) => {
            if (!open) setRequestedChange(null);
          }}
          title={
            requestedChange &&
            `Change ${requestedChange.plugin.displayName} from ${availabilityLabels[requestedChange.plugin.availability]} to ${availabilityLabels[requestedChange.availability]}?`
          }
          description={
            requestedChange &&
            availabilityConsequences[requestedChange.availability]
          }
          confirmLabel={
            requestedChange
              ? `Set to ${availabilityLabels[requestedChange.availability]}`
              : 'Change'
          }
          destructive={requestedChange?.availability === 'DISABLED'}
          onConfirm={async () => {
            if (requestedChange) {
              await handleAvailabilityChange(
                requestedChange.plugin,
                requestedChange.availability
              );
            }
          }}
        />
      </AccordionContent>
    </AccordionItem>
  );
};

const PluginsComponent = () => {
  const { data: plugins } = useSuspenseQuery({
    ...getInstalledPluginsOptions(),
    staleTime: routePrefetchStaleTime,
  });

  const advisors = plugins.filter((plugin) => plugin.type === 'ADVISOR');
  const packageConfigurationProviders = plugins.filter(
    (plugin) => plugin.type === 'PACKAGE_CONFIGURATION_PROVIDER'
  );
  const packageCurationProviders = plugins.filter(
    (plugin) => plugin.type === 'PACKAGE_CURATION_PROVIDER'
  );
  const packageManagers = plugins.filter(
    (plugin) => plugin.type === 'PACKAGE_MANAGER'
  );
  const reporters = plugins.filter((plugin) => plugin.type === 'REPORTER');
  const scanners = plugins.filter((plugin) => plugin.type === 'SCANNER');

  return (
    <div className='flex flex-col gap-6'>
      <PageHeader title='Installed Plugins' />
      <Accordion type='single' collapsible className='rounded-lg border'>
        <PluginList
          value='advisors'
          title='Advisors'
          description='Advisors integrate external vulnerability databases to get information about vulnerabilities in packages.'
          plugins={advisors}
        />
        <PluginList
          value='package-configuration-providers'
          title='Package Configuration Providers'
          description='Providers for package configurations which are used to set path excludes and license finding curations for packages.'
          plugins={packageConfigurationProviders}
        />
        <PluginList
          value='package-curation-providers'
          title='Package Curation Providers'
          description='Providers for package curations which are used to correct metadata of packages.'
          plugins={packageCurationProviders}
        />
        <PluginList
          value='package-managers'
          title='Package Managers'
          description='Package managers are used to detect packages and their dependencies.'
          plugins={packageManagers}
        />
        <PluginList
          value='reporters'
          title='Reporters'
          description='Reporters generate reports like SBOMs from the data collected in a run.'
          plugins={reporters}
        />
        <PluginList
          value='scanners'
          title='Scanners'
          description='Scanners scan packages for license and copyright information.'
          plugins={scanners}
        />
      </Accordion>
    </div>
  );
};

export const Route = createFileRoute('/admin/plugins/')({
  loader: async ({ context: { queryClient } }) => {
    await queryClient.ensureQueryData({
      ...getInstalledPluginsOptions(),
      staleTime: routePrefetchStaleTime,
    });
  },
  component: PluginsComponent,
  pendingComponent: LoadingIndicator,
});
