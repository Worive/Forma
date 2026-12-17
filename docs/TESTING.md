# Development

Run from the repository root with Java 25. Set `export VERSION=0.1.0` for local builds.

| Goal | Command |
| --- | --- |
| List tasks | `./gradlew tasks --all` |
| Build | `./gradlew build` |
| Check | `./gradlew check` |
| Focused suite | `./gradlew test --tests '*WorkspaceTest'` |
| Interactive client | `./gradlew runClient25` |

Development clients have a **Forma UI Preview** button on the title screen that uses sample data. Test real edits and rendering in a disposable Creative world with Angelica. See [architecture](ARCHITECTURE.md) and [runtime dependencies](../addon.late.gradle).

## GitHub Actions

Pull requests into `main` and pushes to `main` run the build, checks and Java 8 server tests. The mod and sources JARs are available for seven days.

Write clear commit subjects and summarize player-facing changes in [GitHub Releases](https://github.com/Worive/Forma/releases). Link to the comparison between tags for the full commit history.

Publish a GitHub release with a new numeric tag like `0.1.1` (no `v`) to write your own notes, or push the tag directly for generated notes. After checks pass, Actions attaches both JARs, preserving existing notes and uploaded files.

## Game tests

**Each launch deletes its game and report directories.** Run one process per profile. Defaults are `run/gametest/<profile>` and `build/gametest/<profile>`. To keep earlier evidence, pass `-PgametestReports=build/gametest/<fresh-name>`.

| Profile | Command |
| --- | --- |
| Client, Java 8 | `scripts/gametests-headless.sh forma:WorkspaceTests.workspaceImpact` |
| Server, Java 25 | `./gradlew runServer25 -Pgametests=forma` |
| Server, Java 8 | `./gradlew runServer -Pgametests=forma` |

The [client launcher](../scripts/gametests-headless.sh) needs Bash, Python 3, Xvfb and libX11. Set `GAMETEST_DISPLAY` to a free display number if needed. For the full 1920×1080 suite and screenshot checks, install Pillow and run

```sh
scripts/gametests-headless.sh forma
python3 scripts/check-workspace-visuals.py build/gametest/client
```

For Java 25 with Angelica, publish an SDL-capable Horizon-QA dev jar to Maven Local and set `HQA_VERSION` to its version.

```sh
GAMETEST_JAVA=25 scripts/gametests-headless.sh forma:WorkspaceTests.workspaceImpact -PhorizonQaLocalVersion="$HQA_VERSION"
```

Confirm the intended scenarios in `TEST-horizonqa.xml` and exit code zero in `horizonqa-result.json`. Inspect text, focus and hit targets in the client.

### GregTech controller checks

The controller check used a disposable GT New Horizons 2.9.2 Creative world with GregTech 5.09.54.277 and CraftPresence disabled. Test an Electric Blast Furnace, Vacuum Freezer, Implosion Compressor, Large Chemical Reactor and GregTech Coke Oven in each horizontal facing. Compare the expected bounds to the controller offsets before adding service clearance.

Paste an architecture-only copy across the controllers with both solid blocks and copied air. Include a plain destination to check the write. Verify the result counts the equipment as masked, then undo and check each original tile instance and the plain destination. This checks unformed controllers. It does not validate assembly, running machines or interactions between separate network clients.
