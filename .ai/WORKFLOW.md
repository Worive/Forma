# Working on Forma

Before editing, check `git status --short --branch` and preserve existing changes. Read named files directly. For unclear ownership or callers, use Codebase Memory when available and confirm in source.

## Where to look

- [Architecture](../docs/ARCHITECTURE.md) for boundaries, viewport input and history. [Visual language](../docs/VISUAL-LANGUAGE.md) for overlays and depth.
- [Tool catalog](../docs/TOOL-CATALOG.md) for tools. Update the [player guide](../docs/PLAYER-GUIDE.md) when behavior changes.
- [Testing](../docs/TESTING.md) for profiles and Gradle tasks. Use supported GTNH convention and RetroFuturaGradle properties or addon scripts and mapped Minecraft 1.7.10 APIs.

Implement Forma independently. Research other editors through public documentation, videos and written observations. Exclude their source code, binaries and assets.

## Longer tasks

For audits, multiple features, delegated work or resumption, verify one workflow at a time. Keep a checklist under `.gradle/forma-progress/<task>.md` with finding IDs, acceptance criteria and evidence. Skip planning files for small changes.

If the owner already maintains a local handoff, use it in place of a separate checklist. For milestone planning, status or resumption, look for `START.md` one directory below the common Git directory (`git rev-parse --path-format=absolute --git-common-dir`).

- Define the player task, current limitation and observable success. Try existing controls first. Continue authorized local work across batches while a push awaits approval.
- When authorized, delegate independent work to at most three concurrent workers by default. Give each an outcome, files and checks. Keep one writer for shared state. Prefer medium effort for implementation, high for difficult debugging and extra high for consequential audits.

## Context and usage

Use targeted excerpts and reuse unchanged evidence. At major phase changes, update the same local record with revision, changes, checks, live jobs, budget and next action. Resume fresh when useful. Reconcile the handoff with the checkout and running jobs.

Honor the user's budget. Otherwise record the available meter's window, baseline and reset per milestone. Recheck before costly work and at phase changes. Carry the baseline until reset or completion. For weekly usage, aim for +3 percentage points and reassess scope at +5. Account usage includes other sessions. With another window or no reading, track outcomes, workers and expensive runs.

## Verify and report

- Run focused Gradle checks for code changes. Exercise affected preview, apply, cancel, Undo, reopen and protection paths in a disposable world. Add regression tests for reproduced data loss or recovery failures.
- Start UI checks with one view. Expand for affected layouts or failures. Smoke-test dedicated servers for shared entry points or side dependencies. Broaden suites for changed contracts, compatibility risks or milestone integration.
- Check changed links and examples. Review the diff and run `git diff --check`. Keep logs and captures under ignored paths such as `build/`. Report player impact, commands, results, profiles and gaps once per milestone. Exclude private material from shared evidence.
