# Users

You give a user access to an organization, a product or a repository by assigning them a role on
it. The role decides what the user can do there, from only viewing results to managing other
users.

A role applies to the organization, product or repository that you assign it on and to everything
below it:

- A role on an organization applies to all products and repositories of the organization.
- A role on a product applies to all repositories of the product.

A role on a product or repository can give a user more rights than they have from the organization
or product above it, but never fewer. For example, you can make a writer of a product an admin of
one of its repositories. Assigning the reader role on that repository, however, has no effect,
because the user is already a writer of it through the product.

A user with a role on a product or repository can also view the organization and product above it,
but not their other products and repositories.

To add users or change their roles, you need the admin role. If you create a product or a
repository, you become an admin of it.

[Read more about users and roles](https://eclipse-apoapsis.github.io/ort-server/docs/user-guide/concepts/structure#users-and-roles)

## Username {#username}

The exact username of an existing user account. You cannot create user accounts here; ask the
administrators of this ORT Server instance to create one.

A user has at most one role on each organization, product or repository. If the user already has
a role here, the new role replaces it.

## Role {#role}

What the user can do in this organization, product or repository and everything below it:

- **READER**: View it and everything below it, including the results of runs.
- **WRITER**: Everything a reader can do. Additionally, edit it, manage its secrets and
  infrastructure services, add products and repositories, and start runs. On repositories, also
  manage resolutions.
- **ADMIN**: Everything a writer can do. Additionally, assign roles to other users and delete it.
  On organizations, also manage the plugins that are enabled by default.

If the user already has a higher role through the organization or product above, a lower role
here has no effect.
