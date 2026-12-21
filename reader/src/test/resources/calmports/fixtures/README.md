# Recipe fixtures

Drop a real screen dump and an expectation here; `RecipeFixtureTest` picks them up with no new Kotlin.

- `<name>.dump.json` - the Inspector export (TreeJson: `package`, `screen`, `root`).
- `<name>.expect.json`:
  - `recipeFile` (required) - file under `src/main/assets/calmports/recipes`.
  - `recipeName` (required) - name of the recipe that must apply to the dump.
  - `title` - expected screen title.
  - `minRows` - minimum number of list rows.
  - `requiredRowTitles` - row titles that must be present.
  - `secondaryPattern` - regex some row's secondary line must match.
  - `forbiddenTexts` - texts that must not appear anywhere on the screen (case-insensitive).

A dump without an expect file is ignored. `sample.*` is a hand-written example, not a real capture.
