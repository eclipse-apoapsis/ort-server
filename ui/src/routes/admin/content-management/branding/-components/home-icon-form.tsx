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

import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Loader2 } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';

import {
  getServerSettingByKeyOptions,
  setServerSettingByKeyMutation,
} from '@/api/@tanstack/react-query.gen';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator.tsx';
import { SheetSection } from '@/components/page-header';
import { Button } from '@/components/ui/button.tsx';
import { Card, CardContent, CardFooter } from '@/components/ui/card.tsx';
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import { Switch } from '@/components/ui/switch';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip.tsx';
import { UnsavedChangesGuard } from '@/components/unsaved-changes-guard';
import { ApiError } from '@/lib/api-error';
import { toast, toastError } from '@/lib/toast';
import { showSavedSetting } from './show-saved-setting';

// In both URL fields, a valid URL or an empty string is accepted
const formSchema = z.object({
  iconUrl: z.url().or(z.literal('')),
  iconUrlDark: z.url().or(z.literal('')),
  isEnabled: z.boolean(),
});

export function HomeIconForm() {
  const queryClient = useQueryClient();

  const {
    data: dbHomeIcon,
    isPending: isHomeIconLoading,
    isLoadingError: isHomeIconError,
    error: homeIconError,
  } = useQuery({
    ...getServerSettingByKeyOptions({ path: { key: 'HOME_ICON_URL' } }),
  });

  const {
    data: dbHomeIconDark,
    isPending: isHomeIconDarkLoading,
    isLoadingError: isHomeIconDarkError,
    error: homeIconDarkError,
  } = useQuery({
    ...getServerSettingByKeyOptions({ path: { key: 'HOME_ICON_URL_DARK' } }),
  });

  const form = useForm<z.infer<typeof formSchema>>({
    resolver: zodResolver(formSchema),
    values: {
      iconUrl: dbHomeIcon?.value || '',
      iconUrlDark: dbHomeIconDark?.value || '',
      isEnabled: dbHomeIcon?.isEnabled || false,
    },
  });

  const { mutateAsync: saveHomeIcon, isPending: isLightPending } = useMutation({
    ...setServerSettingByKeyMutation(),
    onSuccess() {
      toast.info('Home icon (light mode) saved', {
        description: `Home icon for light mode saved successfully.`,
      });
    },
    onError(error: ApiError) {
      toastError(error.message, error);
    },
  });

  const { mutateAsync: saveHomeIconDark, isPending: isDarkPending } =
    useMutation({
      ...setServerSettingByKeyMutation(),
      onSuccess() {
        toast.info('Home icon (dark mode) saved', {
          description: `Home icon for dark mode saved successfully.`,
        });
      },
      onError(error) {
        toastError(error.message, error);
      },
    });

  async function onSubmit(values: z.infer<typeof formSchema>) {
    await saveHomeIcon({
      body: {
        isEnabled: values.isEnabled,
        value: values.iconUrl,
      },
      path: {
        key: 'HOME_ICON_URL',
      },
    });
    await saveHomeIconDark({
      body: {
        isEnabled: values.isEnabled,
        value: values.iconUrlDark,
      },
      path: {
        key: 'HOME_ICON_URL_DARK',
      },
    });
    // Both settings are shown only when both are saved. Showing one of them would start the whole
    // form over from the saved settings and lose the other, unsaved one.
    showSavedSetting(queryClient, 'HOME_ICON_URL', {
      isEnabled: values.isEnabled,
      value: values.iconUrl,
    });
    showSavedSetting(queryClient, 'HOME_ICON_URL_DARK', {
      isEnabled: values.isEnabled,
      value: values.iconUrlDark,
    });
  }

  // The fields and Reset wait while saving, as the form starts over from the saved setting
  // afterwards.
  const isSaving = form.formState.isSubmitting;

  if (isHomeIconLoading || isHomeIconDarkLoading) {
    return <LoadingIndicator />;
  }

  if (isHomeIconError || isHomeIconDarkError) {
    return (
      <LoadError
        what='the home icon settings'
        error={homeIconError || homeIconDarkError}
      />
    );
  }

  return (
    <SheetSection title='Home Icons'>
      <p className='text-muted-foreground max-w-[75ch] text-sm text-pretty'>
        Customise the home icons for light/dark mode by providing URLs to icon
        images. The toggle specifies whether the default ORT Server icon should
        be used or the icons from the provided URLs. In case only one URL is
        provided (in either of the fields), it will be used for both light and
        dark modes.
      </p>
      <Card className='max-w-2xl'>
        <Form {...form}>
          <UnsavedChangesGuard control={form.control} />
          <form onSubmit={form.handleSubmit(onSubmit)} className='space-y-8'>
            <CardContent className='space-y-4'>
              <FormField
                control={form.control}
                name='iconUrl'
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>Light mode</FormLabel>
                    <FormControl>
                      <Input {...field} disabled={isSaving} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
              <FormField
                control={form.control}
                name='iconUrlDark'
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>Dark mode</FormLabel>
                    <FormControl>
                      <Input {...field} disabled={isSaving} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
              <FormField
                control={form.control}
                name='isEnabled'
                render={({ field }) => (
                  <FormItem className='flex items-center gap-2'>
                    <FormControl>
                      <Switch
                        checked={field.value}
                        onCheckedChange={field.onChange}
                        disabled={isSaving}
                      />
                    </FormControl>
                    <FormLabel>Enable customization</FormLabel>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </CardContent>
            <CardFooter className='flex gap-2'>
              <Tooltip>
                <TooltipTrigger asChild>
                  <Button
                    type='button'
                    variant='outline'
                    onClick={() => form.reset()}
                    disabled={isSaving}
                  >
                    Reset
                  </Button>
                </TooltipTrigger>
                <TooltipContent>
                  Revert to the saved home icon and clear unsaved edits.
                </TooltipContent>
              </Tooltip>
              <Button type='submit' disabled={isLightPending || isDarkPending}>
                {isLightPending || isDarkPending ? (
                  <>
                    <span className='sr-only'>Saving ...</span>
                    <Loader2 size={16} className='mx-3 animate-spin' />
                  </>
                ) : (
                  'Save'
                )}
              </Button>
            </CardFooter>
          </form>
        </Form>
      </Card>
    </SheetSection>
  );
}
