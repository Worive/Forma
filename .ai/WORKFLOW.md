# Working on Forma

Check `git status --short --branch` before editing. Preserve concurrent changes. Start with named files and symbols. For unclear ownership or callers, use Codebase Memory when available and confirm against source.

## Where to look

- [Architecture](../docs/ARCHITECTURE.md) for package boundaries, viewport input and edit history.
- [Visual language](../docs/VISUAL-LANGUAGE.md) for overlay roles, depth and draw order.
- [Tool catalog](../docs/TOOL-CATALOG.md) for editing tools. Update the [player guide](../docs/PLAYER-GUIDE.md) and [changelog](../CHANGELOG.md) when behavior changes.
- [Testing](../docs/TESTING.md) for builds and runtime profiles. Check available Gradle tasks. Use supported GTNH convention and RetroFuturaGradle properties or addon scripts and mapped Minecraft 1.7.10 APIs.

Implement Forma independently. Research other editors through public documentation, videos and written observations. Exclude their source code, binaries and assets.

## Longer tasks

For audits, multiple features, delegated work or resumption, verify one workflow at a time. Keep a checklist under `.gradle/forma-progress/<task>.md` with finding IDs, acceptance criteria and evidence. Skip planning files for small changes.

- On resumption, read the checkpoint and compare branch, HEAD, staged, unstaged and untracked files, reports and running tests.
- At each boundary, replace the handoff with decisions, changed paths, checks, blockers, running commands and the next step. Keep it under 1,500 tokens.
- When delegation is authorized, give each worker a distinct scope, owned files, source locations, findings and checks.

## Usage

Use targeted excerpts and small visual batches. Aim for 25–50k context tokens, prepare a handoff at 60k and compact or resume fresh by 80k when available.

Unless the user sets another budget, record the five-hour meter baseline and reset time when available. Check before expensive work and at phase boundaries. Carry the baseline across handoffs until reset. At +5 percentage points checkpoint, +10 narrow scope, +15 finish and verify the current change, +20 pause implementation, report progress and gaps, and ask before continuing. Without readings, checkpoint at workflow boundaries.

## Verification

Run relevant Gradle checks for code changes. Verify behavior in a disposable world. Start routine UI work with one focused visual check and expand on request or if it reveals a problem. Smoke-test dedicated-server loading for shared entry points or side dependencies.

Check documentation links and examples. Review the diff and run `git diff --check`. Report commands, results, runtime profile and unverified cases. Keep private details out of shared evidence. Save generated designs, logs, captures and reports under ignored paths such as `build/`.
