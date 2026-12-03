# Snippet Findings

A snippet finding is a piece of code in a package that a snippet scanner, such as ScanOSS or
FossID, has also found in another open source component. It can mean that the code was copied from
that component, and so may be under its license, even if the package declares a different one.
Snippet findings often have harmless reasons, such as generated code or code that both components
copied from a common source, so check each one before you act on it.

The **Detected Snippets** page lists the scanned source code of each package that has snippet
findings. The badge shows whether the scanner scanned the source **ARTIFACT**, the archive with
the source code of the package, or its **REPOSITORY**. Expand an entry to see its snippet
findings, and expand a finding to see the snippets that match it. The page is empty if the run did
not include the [scanner](runs.md#scanner) or no snippet scanner is configured.

## Path {#path}

The file of the package that contains the matching code, relative to the root directory of its
source code.

## Lines {#lines}

The lines of the file that match. `UNKNOWN` means that the scanner did not report the lines.

## Snippet Count {#snippet-count}

The number of snippets in other components that match this code. Expand the finding to see them.

## Snippet {#snippet}

A matching piece of code in another open source component:

- The [PURL](packages.md#package-id) at the top identifies the component and its version.
- **Path** and **Lines** locate the matching code in that component.
- **License** is the license of the component, as the scanner reports it.
- **Provenance** links to the source code archive or the repository of the component in which the
  scanner found the code.

## Score {#score}

How closely the code matches the snippet, as reported by the scanner. For ScanOSS, it is the
percentage of the file that matches.
