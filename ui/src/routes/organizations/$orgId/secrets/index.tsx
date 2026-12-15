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

import {
  useMutation,
  useQuery,
  useQueryClient,
  useSuspenseQuery,
} from '@tanstack/react-query';
import { createFileRoute, Link } from '@tanstack/react-router';
import { EditIcon, PlusIcon } from 'lucide-react';

import { Secret } from '@/api';
import {
  deleteOrganizationSecretMutation,
  getOrganizationOptions,
  getOrganizationSecretsOptions,
  getOrganizationSecretsQueryKey,
} from '@/api/@tanstack/react-query.gen';
import { ActionTooltipTrigger } from '@/components/action-tooltip-trigger';
import { DataTable } from '@/components/data-table/data-table';
import { EmptyList } from '@/components/data-table/no-results';
import { DeleteDialog } from '@/components/delete-dialog';
import { DeleteIconButton } from '@/components/delete-icon-button';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import { PageHeader } from '@/components/page-header';
import { Button } from '@/components/ui/button';
import { buttonVariants } from '@/components/ui/button-variants';
import { Tooltip, TooltipContent } from '@/components/ui/tooltip';
import { selectNoTableState, useAppTable } from '@/hooks/use-app-table';
import type { AppCellContext, AppColumnDef } from '@/hooks/use-app-table';
import { useOrganizationPermission } from '@/hooks/use-authorization';
import { ApiError } from '@/lib/api-error';
import { toast, toastError } from '@/lib/toast';
import { cn } from '@/lib/utils';
import { paginationSearchParameterSchema } from '@/schemas';

const defaultPageSize = 10;

const ActionCell = ({ row }: AppCellContext<Secret, unknown>) => {
  const params = Route.useParams();
  // Unresolved permissions leave the controls disabled until they are known.
  const { isAllowed: canWriteSecrets } = useOrganizationPermission(
    Number.parseInt(params.orgId),
    'WRITE_SECRETS'
  );
  const queryClient = useQueryClient();

  const { data: organization } = useSuspenseQuery({
    ...getOrganizationOptions({
      path: { organizationId: Number.parseInt(params.orgId) },
    }),
  });

  const { mutateAsync: delSecret } = useMutation({
    ...deleteOrganizationSecretMutation(),
    onSuccess() {
      toast.info('Delete Secret', {
        description: `Secret "${row.original.name}" deleted successfully.`,
      });
      queryClient.invalidateQueries({
        queryKey: getOrganizationSecretsQueryKey({
          path: { organizationId: organization.id },
        }),
      });
    },
    onError(error: ApiError) {
      toastError(error.message, error);
    },
  });

  return (
    <div className='flex items-center justify-end gap-1'>
      <Tooltip>
        <ActionTooltipTrigger disabled={canWriteSecrets !== true}>
          <Link
            to='/organizations/$orgId/secrets/$secretName/edit'
            params={{ orgId: params.orgId, secretName: row.original.name }}
            className={cn(buttonVariants({ variant: 'outline' }), 'h-8 px-2')}
            disabled={canWriteSecrets !== true}
          >
            <span className='sr-only'>Edit</span>
            <EditIcon size={16} />
          </Link>
        </ActionTooltipTrigger>
        <TooltipContent>
          {canWriteSecrets === true
            ? 'Edit this secret'
            : 'Insufficient permissions.'}
        </TooltipContent>
      </Tooltip>
      <DeleteDialog
        thingName={'secret'}
        thingLabel={row.original.name}
        uiComponent={<DeleteIconButton />}
        disabled={canWriteSecrets !== true}
        onDelete={async () =>
          await delSecret({
            path: {
              organizationId: organization.id,
              secretName: row.original.name,
            },
          })
        }
      />
    </div>
  );
};

const columns: AppColumnDef<Secret>[] = [
  {
    accessorKey: 'name',
    header: 'Name',
    enableColumnFilter: false,
  },
  {
    accessorKey: 'description',
    header: 'Description',
    enableColumnFilter: false,
  },
  {
    id: 'actions',
    cell: ActionCell,
    enableColumnFilter: false,
  },
];

const OrganizationSecrets = () => {
  const params = Route.useParams();
  const search = Route.useSearch();
  // Unresolved permissions leave the controls disabled until they are known.
  const { isAllowed: canWriteSecrets } = useOrganizationPermission(
    Number.parseInt(params.orgId),
    'WRITE_SECRETS'
  );
  const pageIndex = search.page ? search.page - 1 : 0;
  const pageSize = search.pageSize ? search.pageSize : defaultPageSize;

  const {
    data: organization,
    error: orgError,
    isPending: orgIsPending,
    isError: orgIsError,
  } = useQuery({
    ...getOrganizationOptions({
      path: { organizationId: Number.parseInt(params.orgId) },
    }),
  });

  const {
    data: secrets,
    error: secretsError,
    isPending: secretsIsPending,
    isError: secretsIsError,
  } = useQuery({
    ...getOrganizationSecretsOptions({
      path: { organizationId: Number.parseInt(params.orgId) },
      query: { limit: pageSize, offset: pageIndex * pageSize },
    }),
  });

  const table = useAppTable(
    {
      data: secrets?.data || [],
      columns,
      pageCount: Math.ceil((secrets?.pagination.totalCount ?? 0) / pageSize),
      state: {
        pagination: {
          pageIndex,
          pageSize,
        },
      },
      manualPagination: true,
    },
    selectNoTableState
  );

  if (orgIsPending) {
    return <LoadingIndicator />;
  }

  if (orgIsError) {
    return <LoadError what='the organization' error={orgError} />;
  }

  return (
    <div className='flex flex-col gap-6'>
      <PageHeader
        title='Secrets'
        description={`Manage secrets for ${organization.name}`}
        actions={
          <Tooltip>
            <ActionTooltipTrigger disabled={canWriteSecrets !== true}>
              <Button
                asChild
                size='sm'
                className='ml-auto gap-1'
                disabled={canWriteSecrets !== true}
              >
                <Link
                  to='/organizations/$orgId/secrets/create-secret'
                  params={{ orgId: params.orgId }}
                >
                  Add secret
                  <PlusIcon className='h-4 w-4' />
                </Link>
              </Button>
            </ActionTooltipTrigger>
            <TooltipContent>
              {canWriteSecrets === true
                ? 'Create a new secret for this organization'
                : 'Insufficient permissions.'}
            </TooltipContent>
          </Tooltip>
        }
      />
      {secretsIsError ? (
        <LoadError what='secrets' error={secretsError} />
      ) : secretsIsPending ? (
        <LoadingIndicator />
      ) : (
        <DataTable
          table={table}
          noResultsContent={
            <EmptyList
              nextStep={canWriteSecrets && 'Add one with "Add secret".'}
            >
              No secrets yet.
            </EmptyList>
          }
          setCurrentPageOptions={(currentPage) => {
            return {
              to: Route.to,
              search: { ...search, page: currentPage },
            };
          }}
          setPageSizeOptions={(size) => {
            return {
              to: Route.to,
              search: { ...search, page: 1, pageSize: size },
            };
          }}
        />
      )}
    </div>
  );
};

export const Route = createFileRoute('/organizations/$orgId/secrets/')({
  validateSearch: paginationSearchParameterSchema,
  loaderDeps: ({ search: { page, pageSize } }) => ({ page, pageSize }),
  loader: async ({
    context: { queryClient },
    params,
    deps: { page, pageSize },
  }) => {
    await Promise.allSettled([
      queryClient.prefetchQuery({
        ...getOrganizationOptions({
          path: { organizationId: Number.parseInt(params.orgId) },
        }),
      }),
      queryClient.prefetchQuery({
        ...getOrganizationSecretsOptions({
          path: { organizationId: Number.parseInt(params.orgId) },
          query: {
            limit: pageSize || defaultPageSize,
            offset: page ? (page - 1) * (pageSize || defaultPageSize) : 0,
          },
        }),
      }),
    ]);
  },
  component: OrganizationSecrets,
  pendingComponent: LoadingIndicator,
});
