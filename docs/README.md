# Forma documentation

The player site lives here alongside the engineering references. Use Node.js 24 to build or preview the site. Building the mod with Gradle does not require Node.

```sh
cd docs
npm ci
npm run dev
```

Open [the local site](http://localhost:4321/Forma/). For the production site with Pagefind search, run `npm run build` then `npm run preview` from this directory and follow the printed URL under `/Forma/`.

## Edit the docs

Player pages live in [src/content/docs](src/content/docs). The sidebar follows the folders and their frontmatter order. Keep the [tool index](src/content/docs/tools/index.md), shortcuts and settings aligned with the labels in the game. Use `/Forma/` for internal site links and public assets. The site follows the code in its checkout. Keep the site header, homepage and installation notes explicit about which build the instructions describe.

- **Getting started** teaches one complete exercise in a disposable world. Give the expected result and a way to undo or recover.
- **Building guides** solve a concrete player task with a small, reproducible example and a way to check the result.
- **Tool reference** lists prerequisites, controls, modes, settings and limits, including what happens on preview, apply, cancel and undo.
- **Core concepts** explain how systems interact, such as a mask filtering the selected destinations before a material is applied. Link back to the tools and guides that use them.

Use exact UI labels alongside terms players search for, such as blueprint, keybind and paint grass. Check changed steps against the source and build the site. Follow changed links and anchors. Report player walkthroughs separately from scripted checks.

The [GitHub player guide](PLAYER-GUIDE.md) and [tool catalog](TOOL-CATALOG.md) also render directly in the repository. Update affected instructions there when they overlap the site. Keep [architecture](ARCHITECTURE.md), [testing](TESTING.md) and [visual language](VISUAL-LANGUAGE.md) here with the engineering docs.

## Private material and assets

The static build reads player pages from `src/content/docs/` and copies public assets from `branding/`. Keep both paths suitable for public distribution. Reuse the existing artwork and use small, generic test builds for examples. Keep private plans, personal examples, world saves, captures and raw review notes in the owner's local handoff or another Git-ignored location. Exclude those files and links to them from commits and the site, including the search index.

## Publishing

The [documentation workflow](../.github/workflows/documentation.yml) builds changes to the site on pull requests and on main. To publish, first confirm the docs describe the intended release, then enable **GitHub Actions** in **Settings → Pages** and dispatch **Player documentation** on main in `Worive/Forma`. Only `docs/dist/` is uploaded to Pages at `https://worive.github.io/Forma/`. The GitHub player guide remains available for readers before the site is published.
