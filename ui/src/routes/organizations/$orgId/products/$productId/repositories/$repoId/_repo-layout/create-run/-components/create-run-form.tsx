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

import { zodResolver } from '@hookform/resolvers/zod';
import { Link, useParams } from '@tanstack/react-router';
import {
  Braces,
  ChevronUp,
  History,
  Loader2,
  PlusIcon,
  TrashIcon,
  TriangleAlert,
} from 'lucide-react';
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { flushSync } from 'react-dom';
import {
  useFieldArray,
  useForm,
  useFormState,
  useWatch,
  type Control,
  type FieldPath,
  type UseFormReturn,
} from 'react-hook-form';
import { z } from 'zod';

import type {
  DefaultPlugins,
  OrtRun,
  PostRepositoryRun,
  PreconfiguredPluginDescriptor,
  Secret,
} from '@/api';
import {
  RevealFieldContext,
  type RevealFieldRequest,
} from '@/components/form/reveal-field';
import { HelpButton } from '@/components/help/help-button';
import { PageHeader } from '@/components/page-header';
import { PayloadView } from '@/components/payload-view';
import { Button } from '@/components/ui/button';
import {
  Form,
  FormControl,
  FormDescription,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from '@/components/ui/popover';
import { UnsavedChangesGuard } from '@/components/unsaved-changes-guard';
import type { HelpTopic } from '@/help/topics';
import { useDebounce } from '@/hooks/use-debounce';
import { jobConfigFields, runConfigFields } from '@/lib/job-config-fields';
import type {
  OrganizationPermissions,
  ProductPermissions,
  RepositoryPermissions,
} from '@/lib/permissions';
import { cn } from '@/lib/utils';
import {
  AdvisorFields,
  AnalyzerFields,
  EvaluatorFields,
  NotifierFields,
  ReporterFields,
  ScannerFields,
} from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/-components';
import {
  defaultValues,
  getDefaultPluginSelections,
  type PluginGroups,
} from './default-values';
import { FormSection } from './form-section';
import {
  describeFieldPath,
  isJobSection,
  JOB_COLORS,
  JOB_SECTION_IDS,
  listFormErrors,
  SECTION_IDS,
  SECTION_LABELS,
  sectionDomId,
  sectionForPath,
  sectionHasErrors,
  sectionHeadingId,
  type SectionId,
} from './form-sections';
import { IncludesExcludesSection } from './includes-excludes-section';
import { formValuesToPayload } from './payload';
import { UNMANAGED_PACKAGE_MANAGER_ID } from './plugin-utils';
import type { ProjectSuggestions } from './project-suggestions';
import { createRunFormSchema, type CreateRunFormValues } from './run-schema';
import {
  pluralize,
  summarizeKeyValues,
  summarizeSource,
} from './section-summaries';

type CreateRunPermissions = {
  organization: OrganizationPermissions | undefined;
  product: ProductPermissions | undefined;
  repository: RepositoryPermissions | undefined;
};

type FormControlOf = Control<CreateRunFormValues>;

export type CreateRunFormProps = {
  /**
   * The plugins that are enabled by default for each plugin type. They are undefined only while
   * they are loading or if they could not be loaded, when creating a run is blocked.
   */
  defaultPlugins?: DefaultPlugins[];
  isSubmitting: boolean;
  isSuperuser: boolean;
  onConfigContextChange?: (configContext: string) => void;
  onSubmit: (payload: PostRepositoryRun) => Promise<void> | void;
  permissions: CreateRunPermissions;
  plugins: PreconfiguredPluginDescriptor[];
  pluginsLoading?: boolean;
  pluginsLoadFailed?: boolean;
  /**
   * The suggestions for includes and excludes from the projects of the last analyzed run of the
   * repository. Null if there is no such run, undefined if they are not available.
   */
  projectSuggestions?: ProjectSuggestions | null;
  projectSuggestionsLoading?: boolean;
  rerun: OrtRun | null;
  secrets: Secret[];
};

export const CreateRunForm = ({
  defaultPlugins,
  isSubmitting,
  isSuperuser,
  onConfigContextChange,
  onSubmit,
  permissions,
  plugins,
  pluginsLoading = false,
  pluginsLoadFailed = false,
  projectSuggestions,
  projectSuggestionsLoading = false,
  rerun,
  secrets,
}: CreateRunFormProps) => {
  const [showRequest, setShowRequest] = useState(false);
  // A run must not be created without knowing which plugins are available.
  const pluginsUnavailable = pluginsLoading || pluginsLoadFailed;

  const requestShown = showRequest && !pluginsUnavailable;
  // Move to the request when it is opened from the bar at the bottom, but not when it comes back
  // after the plugins are loaded again. The request stands above the bar, so the focus moves
  // with it.
  const scrollToRequestPending = useRef(false);
  useEffect(() => {
    if (!requestShown || !scrollToRequestPending.current) return;
    scrollToRequestPending.current = false;
    const request = document.getElementById(REQUEST_PREVIEW_ID);
    request?.focus({ preventScroll: true });
    scrollToElement(request, 'start');
  }, [requestShown]);

  // Keep a field that gets the focus clear of the bar at the bottom, which covers the page.
  const barRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const bar = barRef.current;
    if (!bar || typeof ResizeObserver === 'undefined') return;
    const root = document.documentElement;
    const observer = new ResizeObserver(() => {
      root.style.scrollPaddingBottom = `${bar.offsetHeight}px`;
    });
    observer.observe(bar);
    return () => {
      observer.disconnect();
      root.style.scrollPaddingBottom = '';
    };
  }, []);

  // Memoize the grouping so that its identity only changes with the plugins.
  const pluginGroups = useMemo((): PluginGroups => {
    const byType = (type: PreconfiguredPluginDescriptor['type']) =>
      plugins.filter((plugin) => plugin.type === type);
    return {
      advisorPlugins: byType('ADVISOR'),
      reporterPlugins: byType('REPORTER'),
      scannerPlugins: byType('SCANNER'),
      packageCurationProviderPlugins: byType('PACKAGE_CURATION_PROVIDER'),
      packageConfigurationProviderPlugins: byType(
        'PACKAGE_CONFIGURATION_PROVIDER'
      ),
      // The 'Unmanaged' package manager is always enabled and therefore not offered for selection.
      packageManagerPlugins: byType('PACKAGE_MANAGER').filter(
        (plugin) => plugin.id !== UNMANAGED_PACKAGE_MANAGER_ID
      ),
    };
  }, [plugins]);
  const {
    advisorPlugins,
    reporterPlugins,
    scannerPlugins,
    packageCurationProviderPlugins,
    packageConfigurationProviderPlugins,
    packageManagerPlugins,
  } = pluginGroups;

  const formSchema = createRunFormSchema(
    advisorPlugins,
    scannerPlugins,
    reporterPlugins,
    packageCurationProviderPlugins,
    packageConfigurationProviderPlugins,
    packageManagerPlugins
  );

  // The plugins selected by default, independent of a rerun, once they are loaded.
  const defaultPluginSelections = useMemo(
    () =>
      defaultPlugins &&
      getDefaultPluginSelections(defaultPlugins, pluginGroups),
    [defaultPlugins, pluginGroups]
  );

  // `values` lets React Hook Form update untouched fields when the plugins change.
  // Memoize them so unrelated form renders do not trigger a reset.
  const pluginDefaults = useMemo(
    () =>
      defaultValues(rerun, pluginGroups, isSuperuser, defaultPluginSelections),
    [pluginGroups, rerun, isSuperuser, defaultPluginSelections]
  );

  const form = useForm<z.infer<typeof formSchema>>({
    resolver: zodResolver(formSchema),
    values: pluginDefaults,
    // `keepDirty` keeps the form counted as changed when the defaults arrive after an edit, so
    // that leaving it still asks first.
    resetOptions: { keepDirtyValues: true, keepDirty: true, keepTouched: true },
    // The form focuses the first invalid field itself, once the render that shows the errors
    // has opened the section or the options that contain it.
    shouldFocusError: false,
  });

  // Dirty values kept by React Hook Form can still refer to removed plugins.
  const appliedPluginGroups = useRef(pluginGroups);
  useEffect(() => {
    if (appliedPluginGroups.current === pluginGroups) return;
    appliedPluginGroups.current = pluginGroups;

    // Prune these references even when their job section is collapsed / unmounted.
    const ids = (descriptors: PreconfiguredPluginDescriptor[]) =>
      new Set(descriptors.map((plugin) => plugin.id));
    const pruneSelection = (
      path:
        | 'jobConfigs.analyzer.packageManagers'
        | 'jobConfigs.analyzer.packageCurationProviders'
        | 'jobConfigs.advisor.advisors'
        | 'jobConfigs.scanner.scanners'
        | 'jobConfigs.evaluator.packageConfigurationProviders'
        | 'jobConfigs.reporter.packageConfigurationProviders'
        | 'jobConfigs.reporter.formats',
      available: Set<string>
    ) => {
      const selected = form.getValues(path);
      const retained = selected.filter((id) => available.has(id));
      if (retained.length !== selected.length) form.setValue(path, retained);
    };
    const pruneMap = (
      path:
        | 'jobConfigs.analyzer.packageManagerConfig'
        | 'jobConfigs.analyzer.packageCurationProviderConfig'
        | 'jobConfigs.advisor.config'
        | 'jobConfigs.scanner.config'
        | 'jobConfigs.scanner.scannerScopes'
        | 'jobConfigs.evaluator.packageConfigurationProviderConfig'
        | 'jobConfigs.reporter.packageConfigurationProviderConfig'
        | 'jobConfigs.reporter.config',
      available: Set<string>
    ) => {
      const current = form.getValues(path);
      if (!current) return;
      const retained = Object.fromEntries(
        Object.entries(current).filter(([id]) => available.has(id))
      );
      if (Object.keys(retained).length !== Object.keys(current).length) {
        form.setValue(path, retained);
      }
    };

    const managerIds = ids(pluginGroups.packageManagerPlugins);
    const advisorIds = ids(pluginGroups.advisorPlugins);
    const scannerIds = ids(pluginGroups.scannerPlugins);
    const reporterIds = ids(pluginGroups.reporterPlugins);
    const curationIds = ids(pluginGroups.packageCurationProviderPlugins);
    const configurationIds = ids(
      pluginGroups.packageConfigurationProviderPlugins
    );

    pruneSelection('jobConfigs.analyzer.packageManagers', managerIds);
    pruneSelection('jobConfigs.analyzer.packageCurationProviders', curationIds);
    pruneSelection('jobConfigs.advisor.advisors', advisorIds);
    pruneSelection('jobConfigs.scanner.scanners', scannerIds);
    pruneSelection(
      'jobConfigs.evaluator.packageConfigurationProviders',
      configurationIds
    );
    pruneSelection(
      'jobConfigs.reporter.packageConfigurationProviders',
      configurationIds
    );
    pruneSelection('jobConfigs.reporter.formats', reporterIds);

    pruneMap('jobConfigs.analyzer.packageManagerConfig', managerIds);
    pruneMap('jobConfigs.analyzer.packageCurationProviderConfig', curationIds);
    pruneMap('jobConfigs.advisor.config', advisorIds);
    pruneMap('jobConfigs.scanner.config', scannerIds);
    pruneMap('jobConfigs.scanner.scannerScopes', scannerIds);
    pruneMap(
      'jobConfigs.evaluator.packageConfigurationProviderConfig',
      configurationIds
    );
    pruneMap(
      'jobConfigs.reporter.packageConfigurationProviderConfig',
      configurationIds
    );
    pruneMap('jobConfigs.reporter.config', reporterIds);

    const mustRunAfter = form.getValues(
      'jobConfigs.analyzer.packageManagerMustRunAfter'
    );
    const retainedMustRunAfter = Object.fromEntries(
      Object.entries(mustRunAfter)
        .filter(([id]) => managerIds.has(id))
        .map(([id, dependencies]) => [
          id,
          dependencies?.filter((dependency) => managerIds.has(dependency)),
        ])
    );
    const mustRunAfterChanged =
      Object.keys(retainedMustRunAfter).length !==
        Object.keys(mustRunAfter).length ||
      Object.entries(mustRunAfter).some(
        ([id, dependencies]) =>
          retainedMustRunAfter[id]?.length !== dependencies?.length
      );
    if (mustRunAfterChanged) {
      form.setValue(
        'jobConfigs.analyzer.packageManagerMustRunAfter',
        retainedMustRunAfter
      );
    }
  }, [pluginGroups, form]);

  // `values` supplies a complete form, including on plugin refresh. Deriving the
  // full value keeps the preview typed without treating useWatch's partial return
  // as a complete payload; it also follows setValue when selections are pruned.
  const watchedValues = useWatch({
    control: form.control,
    compute: (values) => values,
  });

  // Reload the available plugins when the configuration context changes, as it
  // may influence which plugins are available for the repository. The value is
  // debounced so that the plugins are not reloaded on every keystroke.
  const watchedConfigContext =
    useWatch({ control: form.control, name: 'jobConfigContext' }) ?? '';
  const debouncedConfigContext = useDebounce(watchedConfigContext);

  useEffect(() => {
    onConfigContextChange?.(debouncedConfigContext);
  }, [debouncedConfigContext, onConfigContextChange]);

  // After a failed start, changing the plugins of a job checks the jobs again, so that the errors
  // of a plugin that is no longer selected go away. React Hook Form checks only the changed field.
  useEffect(
    () =>
      form.subscribe({
        formState: { values: true, isSubmitted: true },
        // Only changes made in the form count, not the values that the form fills in itself
        // when the plugins change.
        callback: ({ name, type, isSubmitted }) => {
          if (
            isSubmitted &&
            type === 'change' &&
            name &&
            PLUGIN_SELECTION_FIELD.test(name)
          ) {
            void form.trigger('jobConfigs');
          }
        },
      }),
    [form]
  );

  // After a failed start, focus the first invalid field once the render that shows the errors
  // has opened the sections and options that contain it. While the plugins load, the jobs are
  // not shown, so neither are their errors.
  const formState = useFormState({ control: form.control });
  const errors = listFormErrors(formState, watchedValues, plugins).filter(
    (error) => !pluginsUnavailable || !isJobSection(sectionForPath(error.path))
  );
  const focusFirstErrorPending = useRef(false);
  const [revealRequest, setRevealRequest] = useState<RevealFieldRequest | null>(
    null
  );
  useEffect(() => {
    if (!focusFirstErrorPending.current) return;
    const [first] = errors;
    if (!first) return;
    focusFirstErrorPending.current = false;
    focusField(form, first.path);
  }, [errors, form]);

  async function submitForm(values: CreateRunFormValues) {
    if (pluginsUnavailable) return;
    await onSubmit(formValuesToPayload(values, plugins));
  }

  return (
    <div className='flex flex-col gap-8'>
      <PageHeader
        title={rerun ? `Rerun run ${rerun.index}` : 'New run'}
        adornment={<HelpButton topic='runs' />}
        description='Choose the revision to analyze and configure the jobs of the run.'
      />
      <RunForm form={form} revealRequest={revealRequest}>
        <UnsavedChangesGuard control={form.control} />
        <div className='lg:grid lg:grid-cols-[10.5rem_minmax(0,1fr)] lg:items-start lg:gap-12'>
          <SectionNav control={form.control} showJobs={!pluginsUnavailable} />
          <form
            onSubmit={(event) =>
              form.handleSubmit(submitForm, () => {
                focusFirstErrorPending.current = true;
              })(event)
            }
            // Only the create button creates a run, not Enter in a text field.
            onKeyDown={(event) => {
              if (
                event.key === 'Enter' &&
                event.target instanceof HTMLInputElement
              ) {
                event.preventDefault();
              }
            }}
            className='flex max-w-3xl min-w-0 flex-col gap-6'
          >
            {rerun && <RerunNote runIndex={rerun.index} />}
            <SourceSection control={form.control} />
            <KeyValueSection
              control={form.control}
              section='parameters'
              name='jobConfigs.parameters'
              title={jobConfigFields.parameters.label}
              description={jobConfigFields.parameters.description}
              help='runs#parameters'
              noun='parameter'
            />
            <KeyValueSection
              control={form.control}
              section='labels'
              name='labels'
              title={runConfigFields.labels.label}
              description={runConfigFields.labels.description}
              help='runs#labels'
              noun='label'
            />
            <IncludesExcludesSection
              form={form}
              projectSuggestions={projectSuggestions}
              projectSuggestionsLoading={projectSuggestionsLoading}
            />
            {pluginsLoading ? (
              <JobsPlaceholder>
                <Loader2 className='size-4 animate-spin motion-reduce:animate-none' />
                Loading available plugins...
              </JobsPlaceholder>
            ) : pluginsLoadFailed ? (
              <JobsPlaceholder className='text-err'>
                The available plugins could not be loaded.
              </JobsPlaceholder>
            ) : (
              <>
                <AnalyzerFields
                  form={form}
                  defaultPluginSelections={defaultPluginSelections}
                  isSuperuser={isSuperuser}
                  packageCurationProviderPlugins={
                    packageCurationProviderPlugins
                  }
                  packageManagerPlugins={packageManagerPlugins}
                  pluginSecrets={secrets}
                  permissions={permissions}
                />
                <AdvisorFields
                  form={form}
                  defaultPluginSelections={defaultPluginSelections}
                  advisorPlugins={advisorPlugins}
                  secrets={secrets}
                  isSuperuser={isSuperuser}
                />
                <ScannerFields
                  form={form}
                  defaultPluginSelections={defaultPluginSelections}
                  scannerPlugins={scannerPlugins}
                  secrets={secrets}
                  isSuperuser={isSuperuser}
                />
                <EvaluatorFields
                  form={form}
                  defaultPluginSelections={defaultPluginSelections}
                  isSuperuser={isSuperuser}
                  packageConfigurationProviderPlugins={
                    packageConfigurationProviderPlugins
                  }
                  secrets={secrets}
                />
                <ReporterFields
                  form={form}
                  defaultPluginSelections={defaultPluginSelections}
                  reporterPlugins={reporterPlugins}
                  isSuperuser={isSuperuser}
                  packageConfigurationProviderPlugins={
                    packageConfigurationProviderPlugins
                  }
                  secrets={secrets}
                />
                <NotifierFields form={form} isSuperuser={isSuperuser} />
              </>
            )}
            {showRequest && !pluginsUnavailable && (
              <RequestPreview
                payload={formValuesToPayload(watchedValues, plugins)}
              />
            )}
            {/* Starting the run stays in view at the bottom of the page. */}
            <div
              ref={barRef}
              className='bg-background/95 supports-[backdrop-filter]:bg-background/80 sticky bottom-0 z-20 -mx-4 -mb-6 flex flex-wrap items-center gap-x-4 gap-y-2 border-t px-4 py-3 backdrop-blur'
            >
              <Button
                type='submit'
                disabled={isSubmitting || pluginsUnavailable}
              >
                {pluginsLoading ? (
                  <>
                    <Loader2 size={16} className='animate-spin' />
                    Loading available plugins...
                  </>
                ) : pluginsLoadFailed ? (
                  <>
                    <TriangleAlert size={16} />
                    The plugins could not be loaded
                  </>
                ) : isSubmitting ? (
                  <>
                    <span className='sr-only'>Starting run...</span>
                    <Loader2 size={16} className='mx-3 animate-spin' />
                  </>
                ) : (
                  'Start run'
                )}
              </Button>
              {rerun && (
                <span className='text-muted-foreground text-xs'>
                  Based on run {rerun.index}
                </span>
              )}
              {/* Tell screen readers that the run did not start, and how much is left to fix. */}
              <span role='status' className='sr-only'>
                {errors.length > 0 &&
                  `Fix ${pluralize(errors.length, 'problem')} to start the run`}
              </span>
              {errors.length > 0 && (
                <ErrorList
                  items={errors}
                  plugins={plugins}
                  onSelect={(path) => {
                    // Open what hides the field first, so that it can be focused.
                    flushSync(() =>
                      setRevealRequest((request) => ({
                        path,
                        id: (request?.id ?? 0) + 1,
                      }))
                    );
                    focusField(form, path);
                  }}
                />
              )}
              <Button
                type='button'
                variant='ghost'
                size='sm'
                className='ml-auto'
                aria-expanded={requestShown}
                aria-controls={requestShown ? REQUEST_PREVIEW_ID : undefined}
                disabled={pluginsUnavailable}
                onClick={() => {
                  scrollToRequestPending.current = !showRequest;
                  setShowRequest(!showRequest);
                }}
              >
                <Braces />
                View request
              </Button>
            </div>
          </form>
        </div>
      </RunForm>
    </div>
  );
};

const prefersReducedMotion = () =>
  typeof window.matchMedia === 'function' &&
  window.matchMedia('(prefers-reduced-motion: reduce)').matches;

const scrollToElement = (
  element: Element | null | undefined,
  block: ScrollLogicalPosition
) => {
  // `scrollIntoView` is missing in jsdom.
  // eslint-disable-next-line @typescript-eslint/no-unnecessary-condition
  element?.scrollIntoView?.({
    block,
    behavior: prefersReducedMotion() ? 'auto' : 'smooth',
  });
};

/** Scroll to a section and move the focus to its heading. */
const goToSection = (section: SectionId) => {
  scrollToElement(document.getElementById(sectionDomId(section)), 'start');
  document
    .getElementById(sectionHeadingId(section))
    ?.focus({ preventScroll: true });
};

/**
 * Scroll to the field with the given form path and focus it. A field without a focusable element
 * registered in the form, such as a list of plugins, falls back to the first invalid control of
 * its section, or else to the heading of the section.
 */
const focusField = (form: UseFormReturn<CreateRunFormValues>, path: string) => {
  const previous = document.activeElement;
  form.setFocus(path as FieldPath<CreateRunFormValues>);
  // The form focuses the field only after a timeout, so the result is checked after it.
  setTimeout(() => {
    // A browser shows no focus ring on a button, such as a select, focused after a click on a
    // link, so the field is focused again with the ring asked for.
    const focus = (element: HTMLElement | null) => {
      element?.blur();
      element?.focus({ preventScroll: true, focusVisible: true });
      return element !== null && document.activeElement === element;
    };
    const section = sectionForPath(path);
    const heading = document.getElementById(sectionHeadingId(section));
    let target =
      document.activeElement !== previous
        ? (document.activeElement as HTMLElement | null)
        : null;
    target ??=
      document
        .getElementById(sectionDomId(section))
        ?.querySelector<HTMLElement>('[aria-invalid="true"]') ?? heading;
    // An invalid element that cannot take the focus, such as a message, leaves it to the heading.
    if (!focus(target)) {
      target = heading;
      focus(target);
    }
    scrollToElement(target, 'center');
  });
};

/** The form, which also passes on the field that the list of errors asks to show. */
const RunForm = ({
  form,
  revealRequest,
  children,
}: {
  form: UseFormReturn<CreateRunFormValues>;
  revealRequest: RevealFieldRequest | null;
  children: ReactNode;
}) => (
  <RevealFieldContext value={revealRequest}>
    <Form {...form}>{children}</Form>
  </RevealFieldContext>
);

/** The fields that select the plugins of a job. */
const PLUGIN_SELECTION_FIELD =
  /^jobConfigs\.\w+\.(advisors|scanners|formats|packageManagers|packageCurationProviders|packageConfigurationProviders)$/;

const REQUEST_PREVIEW_ID = 'create-run-request';

/** The request that starting the run sends, for use with the API or the CLI. */
const RequestPreview = ({ payload }: { payload: unknown }) => (
  <section
    id={REQUEST_PREVIEW_ID}
    tabIndex={-1}
    aria-label='Request'
    className='flex scroll-mt-16 flex-col border-t pt-2'
  >
    <PayloadView
      id='payload'
      title='Request'
      description='You can copy this payload to use it when triggering runs via the API or CLI.'
      payload={payload}
    />
  </section>
);

/**
 * The number of errors in the bar at the bottom, which opens the list of the errors with links
 * to the invalid fields.
 */
const ErrorList = ({
  items,
  plugins,
  onSelect,
}: {
  items: ReturnType<typeof listFormErrors>;
  plugins: PreconfiguredPluginDescriptor[];
  onSelect: (path: string) => void;
}) => {
  const [open, setOpen] = useState(false);
  // A picked error moves the focus to its field, so closing the list must not move it back.
  const picked = useRef(false);

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <Button
          type='button'
          variant='ghost'
          size='sm'
          className='text-err hover:text-err text-xs font-medium'
        >
          {pluralize(items.length, 'problem')} to fix
          <ChevronUp />
        </Button>
      </PopoverTrigger>
      <PopoverContent
        side='top'
        align='start'
        aria-labelledby='create-run-errors-title'
        className='flex max-h-[60vh] w-auto max-w-[calc(100vw-2rem)] flex-col gap-2 overflow-y-auto sm:max-w-xl'
        onCloseAutoFocus={(event) => {
          if (picked.current) event.preventDefault();
          picked.current = false;
        }}
      >
        <h2
          id='create-run-errors-title'
          className='text-err text-xs font-semibold'
        >
          Fix {pluralize(items.length, 'problem')} to start the run
        </h2>
        <ul className='flex flex-col gap-1 text-xs'>
          {items.map(({ path, message }) => (
            <li key={path} className='wrap-break-word'>
              <a
                href={`#${sectionDomId(sectionForPath(path))}`}
                className='link underline'
                onClick={(event) => {
                  event.preventDefault();
                  picked.current = true;
                  setOpen(false);
                  onSelect(path);
                }}
              >
                {describeFieldPath(path, plugins)}
              </a>
              <span aria-hidden> · </span>
              <span>{message}</span>
            </li>
          ))}
        </ul>
      </PopoverContent>
    </Popover>
  );
};

/** The list of the sections beside the form, with the state of each job and the errors. */
const SectionNav = ({
  control,
  showJobs,
}: {
  control: FormControlOf;
  showJobs: boolean;
}) => {
  const enabled = useWatch({
    control,
    name: JOB_SECTION_IDS.map((job) => `jobConfigs.${job}.enabled` as const),
  });
  const formState = useFormState({ control });
  const [current, setCurrent] = useState<SectionId>('source');
  const sections = SECTION_IDS.filter(
    (section) => showJobs || !isJobSection(section)
  );

  // Mark the topmost section in the upper half of the screen as the current one. At the end of
  // the page the last section is the current one, as a short last section may never reach the
  // upper half.
  useEffect(() => {
    if (typeof IntersectionObserver === 'undefined') return;
    const last = SECTION_IDS.filter(
      (section) => showJobs || !isJobSection(section)
    ).at(-1);
    const atEnd = () =>
      window.innerHeight + window.scrollY >=
      document.documentElement.scrollHeight - 1;
    const visible = new Set<string>();
    const update = () => {
      const first = atEnd()
        ? last
        : SECTION_IDS.find((section) => visible.has(sectionDomId(section)));
      if (first) setCurrent(first);
    };
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) visible.add(entry.target.id);
          else visible.delete(entry.target.id);
        }
        update();
      },
      // Below the top bar, in the upper half of the screen.
      { rootMargin: '-48px 0px -50% 0px' }
    );
    for (const section of SECTION_IDS) {
      const element = document.getElementById(sectionDomId(section));
      if (element) observer.observe(element);
    }
    // The observer reports only sections that enter or leave the upper half of the screen, not
    // reaching or leaving the end of the page.
    window.addEventListener('scroll', update, { passive: true });
    return () => {
      observer.disconnect();
      window.removeEventListener('scroll', update);
    };
  }, [showJobs]);

  return (
    <nav
      aria-label='Form sections'
      // On a low screen, the list scrolls rather than running past its bottom.
      className='sticky top-16 hidden max-h-[calc(100dvh-5rem)] flex-col gap-2 overflow-y-auto lg:flex'
    >
      <span className='label-caps'>Sections</span>
      <ul className='flex flex-col border-l'>
        {sections.map((section) => {
          const job = isJobSection(section) ? section : undefined;
          const jobEnabled = job
            ? enabled[JOB_SECTION_IDS.indexOf(job)]
            : undefined;
          const hasErrors = sectionHasErrors(formState, section);
          const isCurrent = current === section;

          return (
            <li key={section}>
              <a
                href={`#${sectionDomId(section)}`}
                // Name the state that the marks show, such as "Scanner, off".
                aria-label={[
                  SECTION_LABELS[section],
                  job && !jobEnabled && 'off',
                  hasErrors && 'has errors',
                ]
                  .filter(Boolean)
                  .join(', ')}
                aria-current={isCurrent ? 'location' : undefined}
                onClick={(event) => {
                  event.preventDefault();
                  setCurrent(section);
                  goToSection(section);
                }}
                className={cn(
                  // The global focus outline, drawn inside the link, so that the scrolling list does
                  // not cut it off.
                  'text-muted-foreground hover:text-foreground relative -ml-px flex items-center gap-2 py-1.5 pr-1 pl-3 text-xs focus-visible:-outline-offset-2',
                  isCurrent &&
                    'text-foreground before:bg-brand font-medium before:absolute before:inset-y-1 before:left-0 before:w-0.5'
                )}
              >
                {job && (
                  <span
                    aria-hidden
                    className={cn(
                      'size-2 shrink-0',
                      JOB_COLORS[job],
                      !jobEnabled && 'opacity-30'
                    )}
                  />
                )}
                <span className='flex-1 truncate'>
                  {SECTION_LABELS[section]}
                </span>
                {job && !jobEnabled && (
                  <span className='text-muted-foreground text-xs font-normal'>
                    Off
                  </span>
                )}
                {hasErrors && (
                  <span
                    aria-hidden
                    className='bg-err size-1.5 shrink-0 rounded-full'
                  />
                )}
              </a>
            </li>
          );
        })}
      </ul>
    </nav>
  );
};

/** A note that the form starts from the configuration of an earlier run. */
const RerunNote = ({ runIndex }: { runIndex: number }) => {
  const { orgId, productId, repoId } = useParams({ strict: false });

  return (
    <p className='bg-muted flex items-center gap-2 rounded-xs px-3 py-2 text-xs'>
      <History aria-hidden className='text-muted-foreground size-3.5' />
      <span>
        Configuration copied from{' '}
        <Link
          to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex'
          params={{
            orgId: orgId ?? '',
            productId: productId ?? '',
            repoId: repoId ?? '',
            runIndex: String(runIndex),
          }}
          className='inline-link'
        >
          run {runIndex}
        </Link>
        .
      </span>
    </p>
  );
};

/** The source of the run and the configuration it uses. */
const SourceSection = ({ control }: { control: FormControlOf }) => {
  const [revision, path, jobConfigContext, ruleSet] = useWatch({
    control,
    name: ['revision', 'path', 'jobConfigContext', 'jobConfigs.ruleSet'],
  });

  return (
    <FormSection
      section='source'
      title='Source and configuration'
      summary={summarizeSource({ revision, path, jobConfigContext, ruleSet })}
    >
      <div className='grid items-start gap-x-6 gap-y-5 md:grid-cols-2'>
        <FormField
          control={control}
          name='revision'
          render={({ field }) => (
            <FormItem>
              <FormLabel>{runConfigFields.revision.label}</FormLabel>
              <FormControl autoFocus>
                <Input {...field} />
              </FormControl>
              <FormDescription>
                {runConfigFields.revision.description}
              </FormDescription>
              <FormMessage />
            </FormItem>
          )}
        />
        <FormField
          control={control}
          name='path'
          render={({ field }) => (
            <FormItem>
              <FormLabel>{runConfigFields.path.label}</FormLabel>
              <FormControl>
                <Input {...field} placeholder='(optional)' />
              </FormControl>
              <FormDescription>
                {runConfigFields.path.description}
              </FormDescription>
              <FormMessage />
            </FormItem>
          )}
        />
        <FormField
          control={control}
          name='jobConfigContext'
          render={({ field }) => (
            <FormItem>
              <div className='flex items-center gap-1'>
                <FormLabel>{runConfigFields.jobConfigContext.label}</FormLabel>
                <HelpButton topic='runs#job-config-context' />
              </div>
              <FormControl>
                <Input {...field} placeholder='(optional)' />
              </FormControl>
              <FormDescription>
                {runConfigFields.jobConfigContext.description}
              </FormDescription>
              <FormMessage />
            </FormItem>
          )}
        />
        <FormField
          control={control}
          name='environmentConfigPath'
          render={({ field }) => (
            <FormItem>
              <div className='flex items-center gap-1'>
                <FormLabel>
                  {runConfigFields.environmentConfigPath.label}
                </FormLabel>
                <HelpButton topic='runs#environment-config-path' />
              </div>
              <FormControl>
                <Input {...field} placeholder='(optional)' />
              </FormControl>
              <FormDescription>
                {runConfigFields.environmentConfigPath.description}
              </FormDescription>
              <FormMessage />
            </FormItem>
          )}
        />
        <FormField
          control={control}
          name='jobConfigs.ruleSet'
          render={({ field }) => (
            <FormItem>
              <div className='flex items-center gap-1'>
                <FormLabel>{jobConfigFields.ruleSet.label}</FormLabel>
                <HelpButton topic='runs#rule-set' />
              </div>
              <FormControl>
                <Input {...field} placeholder='(optional)' />
              </FormControl>
              <FormDescription>
                {jobConfigFields.ruleSet.description}
              </FormDescription>
              <FormMessage />
            </FormItem>
          )}
        />
      </div>
    </FormSection>
  );
};

/** A section with a list of key and value pairs, such as the configuration parameters. */
const KeyValueSection = ({
  control,
  section,
  name,
  title,
  description,
  help,
  noun,
}: {
  control: FormControlOf;
  section: SectionId;
  name: 'jobConfigs.parameters' | 'labels';
  title: string;
  description: ReactNode;
  help: HelpTopic;
  noun: string;
}) => {
  const { fields, append, remove } = useFieldArray({ name, control });
  const rows = useWatch({ control, name });

  return (
    <FormSection
      section={section}
      title={title}
      summary={summarizeKeyValues(rows, noun)}
      help={help}
    >
      <div className='flex flex-col gap-3'>
        <p className='text-muted-foreground text-sm'>{description}</p>
        {fields.map((field, index) => (
          <div key={field.id} className='flex flex-row items-end gap-2'>
            <div className='min-w-0 flex-1'>
              <FormField
                control={control}
                name={`${name}.${index}.key`}
                render={({ field }) => (
                  <FormItem>
                    <FormLabel className={cn(index > 0 && 'sr-only')}>
                      {index === 0 ? 'Key' : `Key ${index + 1}`}
                    </FormLabel>
                    <FormControl>
                      <Input {...field} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </div>
            <div className='min-w-0 flex-1'>
              <FormField
                control={control}
                name={`${name}.${index}.value`}
                render={({ field }) => (
                  <FormItem>
                    <FormLabel className={cn(index > 0 && 'sr-only')}>
                      {index === 0 ? 'Value' : `Value ${index + 1}`}
                    </FormLabel>
                    <FormControl>
                      <Input {...field} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </div>
            <Button
              type='button'
              variant='outline'
              size='icon'
              aria-label={`Remove ${noun} ${index + 1}`}
              onClick={() => {
                remove(index);
              }}
            >
              <TrashIcon className='text-err h-4 w-4' />
            </Button>
          </div>
        ))}
        <Button
          className='w-fit'
          variant='outline'
          size='sm'
          type='button'
          onClick={() => {
            append({ key: '', value: '' });
          }}
        >
          <PlusIcon />
          Add {noun}
        </Button>
      </div>
    </FormSection>
  );
};

/** Stands in for the job sections while the plugins load or after they failed to load. */
const JobsPlaceholder = ({
  className,
  children,
}: {
  className?: string;
  children: ReactNode;
}) => (
  <div
    className={cn(
      'text-muted-foreground flex items-center gap-2 border-t pt-6 text-xs',
      className
    )}
  >
    {children}
  </div>
);
