# Repositories

A repository is the source code repository that runs analyze, such as a Git repository on GitHub.
It belongs to a product, and every run analyzes one revision of it.

To add a repository, enter its URL and type. If the repository is private, also enter the
credentials that runs use to download its source code. If you add a repository, you become an
[admin](users.md#role) of it.

## URL {#url}

The URL that you would use to clone the repository, such as
`https://github.com/example/project.git`. The URL must start with `https://` or `http://`; SSH URLs
such as `git@github.com:example/project.git` are not supported.

Do not include credentials in the URL. Enter them in the username and password fields instead.

If you move the repository to another server, also change the URL of its `REPOSITORY-ACCESS`
[infrastructure service](infrastructure-services.md#url), if it has one. Changing the URL of the
repository does not change the URL of the service.

## Type {#type}

The version control system of the repository:

- **Git**: A Git repository. Most repositories are of this type.
- **Git-Repo**: A set of Git repositories that the
  [repo tool](https://gerrit.googlesource.com/git-repo) puts together from a manifest file. Enter
  the URL of the repository that contains the manifest. When you start a run, enter the path of
  the manifest file in that repository as the **Path**.
- **Mercurial**: A Mercurial repository.
- **Subversion**: A Subversion repository.

## Username {#username}

The username for accessing a private repository. Leave the username and the password empty for a
public repository, or if an [infrastructure service](infrastructure-services.md) of the product or
organization already provides the credentials for its server.

If you enter credentials, adding the repository creates the [secrets](secrets.md)
`REPOSITORY-USERNAME` and `REPOSITORY-PASSWORD` of the repository, which hold the username and the
password, and an infrastructure service `REPOSITORY-ACCESS` that uses them for the URL of the
repository. To change the credentials later, edit these secrets.

If the server accepts a personal access token without a username, enter any value here.

## Password or Personal Access Token (PAT) {#password}

The password or personal access token for accessing a private repository, together with the
username. Many hosting services, such as GitHub and GitLab, do not accept the account password for
cloning; create a personal access token with read access to the repository instead.

The password cannot be displayed after the repository has been added. To change it, enter a new
value in the `REPOSITORY-PASSWORD` [secret](secrets.md#value) of the repository.
