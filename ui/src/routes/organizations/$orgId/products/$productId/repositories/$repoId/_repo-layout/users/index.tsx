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
import {
  useMutation,
  useQueryClient,
  useSuspenseQuery,
} from '@tanstack/react-query';
import { createFileRoute } from '@tanstack/react-router';
import { Loader2 } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';

import {
  getRepositoryOptions,
  getRepositoryUsersQueryKey,
  putRepositoryRoleToUserMutation,
} from '@/api/@tanstack/react-query.gen';
import { DisabledReasonTooltip } from '@/components/action-tooltip-trigger';
import { HelpButton } from '@/components/help/help-button';
import { RoleSelect } from '@/components/role-select';
import { Button } from '@/components/ui/button';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@/components/ui/card';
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
import { useRepositoryPermission } from '@/hooks/use-authorization';
import { ApiError } from '@/lib/api-error';
import { toast, toastError } from '@/lib/toast';
import { roleSchema } from '@/schemas';
import { RepositoryUsersTable } from './-components/repository-users-table';

const formSchema = z.object({
  username: z.string().trim().min(1),
  role: roleSchema,
});

const ManageUsers = () => {
  const params = Route.useParams();

  const form = useForm<z.infer<typeof formSchema>>({
    resolver: zodResolver(formSchema),
    defaultValues: {
      username: '',
      role: 'READER',
    },
  });

  const { data: repository } = useSuspenseQuery({
    ...getRepositoryOptions({
      path: {
        repositoryId: Number.parseInt(params.repoId),
      },
    }),
  });

  // Unresolved permissions leave the controls disabled until they are known.
  const { isAllowed } = useRepositoryPermission(
    Number.parseInt(params.repoId),
    'MANAGE_ROLES'
  );
  const canManageRoles = isAllowed === true;

  const queryClient = useQueryClient();

  const { mutateAsync: addUser, isPending: isAddUserPending } = useMutation({
    ...putRepositoryRoleToUserMutation(),
    onSuccess() {
      queryClient.invalidateQueries({
        queryKey: getRepositoryUsersQueryKey({
          path: {
            repositoryId: Number.parseInt(params.repoId),
          },
        }),
      });
      toast.info('Add User', {
        description: `Successfully assigned role "${form.getValues().role}" to user "${form.getValues().username}".`,
      });
    },
    onError(error: ApiError) {
      toastError(error.message, error);
    },
  });

  async function onAddUser(values: z.infer<typeof formSchema>) {
    if (!canManageRoles) return;

    await addUser({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        role: values.role,
      },
      body: {
        username: values.username,
      },
    });

    form.setValue('username', '');
  }

  return (
    <Card>
      <CardHeader>
        <div className='flex items-center gap-1'>
          <CardTitle>Manage Users</CardTitle>
          <HelpButton topic='users' />
        </div>
        <CardDescription>
          Assign or remove roles to users in the{' '}
          <span className='font-semibold'>
            {repository.name ?? repository.url}
          </span>{' '}
          repository.
        </CardDescription>
      </CardHeader>
      <CardContent className='space-y-4'>
        <Form {...form}>
          <form className='space-y-8'>
            <div className='grid items-start gap-4 md:grid-cols-[minmax(0,1fr)_auto]'>
              <FormField
                control={form.control}
                name='username'
                render={({ field }) => (
                  <FormItem>
                    <div className='flex items-center gap-1'>
                      <FormLabel>Username</FormLabel>
                      <HelpButton topic='users#username' />
                    </div>
                    <DisabledReasonTooltip
                      disabled={!canManageRoles}
                      className='w-full'
                    >
                      <FormControl autoFocus>
                        <Input {...field} disabled={!canManageRoles} />
                      </FormControl>
                    </DisabledReasonTooltip>
                    <FormDescription>
                      Enter the exact username of an existing user account.
                    </FormDescription>
                    <FormMessage />
                  </FormItem>
                )}
              />
              <FormField
                control={form.control}
                name='role'
                render={({ field }) => (
                  <FormItem>
                    <div className='flex items-center gap-1'>
                      <FormLabel>Role</FormLabel>
                      <HelpButton topic='users#role' />
                    </div>
                    <DisabledReasonTooltip
                      disabled={!canManageRoles}
                      className='w-full'
                    >
                      <RoleSelect
                        value={field.value}
                        onChange={field.onChange}
                        disabled={!canManageRoles}
                        level='repository'
                      />
                    </DisabledReasonTooltip>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </div>
            <DisabledReasonTooltip disabled={!canManageRoles}>
              <Button
                size='sm'
                className='ml-auto gap-1'
                type='submit'
                disabled={!canManageRoles || isAddUserPending}
                onClick={form.handleSubmit(onAddUser)}
              >
                {isAddUserPending ? (
                  <>
                    <span className='sr-only'>Adding user...</span>
                    <Loader2 size={16} className='mx-3 animate-spin' />
                  </>
                ) : (
                  'Assign role'
                )}
              </Button>
            </DisabledReasonTooltip>
          </form>
        </Form>
        <RepositoryUsersTable canManageRoles={canManageRoles} />
      </CardContent>
    </Card>
  );
};

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/users/'
)({
  component: ManageUsers,
});
