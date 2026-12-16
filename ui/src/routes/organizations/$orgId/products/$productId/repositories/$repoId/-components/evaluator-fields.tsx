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

import { UseFormReturn, useWatch } from 'react-hook-form';

import { PreconfiguredPluginDescriptor, Secret } from '@/api';
import { PluginMultiSelectField } from '@/components/form/plugin-multi-select-field';
import { jobConfigFields } from '@/lib/job-config-fields';
import {
  CreateRunFormValues,
  DefaultPluginSelections,
} from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components';
import {
  JobSection,
  SwitchField,
} from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/form-section';
import { summarizePlugins } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/section-summaries';

type EvaluatorFieldsProps = {
  form: UseFormReturn<CreateRunFormValues>;
  isSuperuser: boolean;
  packageConfigurationProviderPlugins: PreconfiguredPluginDescriptor[];
  secrets: Secret[];
  /** The plugins that are selected by default, to which the plugin lists can be reset, if known. */
  defaultPluginSelections?: DefaultPluginSelections;
};

export const EvaluatorFields = ({
  form,
  isSuperuser,
  packageConfigurationProviderPlugins,
  secrets,
  defaultPluginSelections,
}: EvaluatorFieldsProps) => {
  const providers = useWatch({
    control: form.control,
    name: 'jobConfigs.evaluator.packageConfigurationProviders',
  });

  return (
    <JobSection
      control={form.control}
      job='evaluator'
      summary={summarizePlugins(
        providers,
        packageConfigurationProviderPlugins,
        'No package configuration providers'
      )}
    >
      <PluginMultiSelectField
        form={form}
        name='jobConfigs.evaluator.packageConfigurationProviders'
        defaultPluginIds={
          defaultPluginSelections?.packageConfigurationProviders
        }
        configName='jobConfigs.evaluator.packageConfigurationProviderConfig'
        label={jobConfigFields['evaluator.packageConfigurationProviders'].label}
        description={
          jobConfigFields['evaluator.packageConfigurationProviders'].description
        }
        plugins={packageConfigurationProviderPlugins}
        secrets={secrets}
        enableReordering
      />
      {isSuperuser && (
        <SwitchField
          control={form.control}
          name='jobConfigs.evaluator.keepAliveWorker'
          label={jobConfigFields['evaluator.keepAliveWorker'].label}
          description={jobConfigFields['evaluator.keepAliveWorker'].description}
        />
      )}
    </JobSection>
  );
};
