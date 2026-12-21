# recipe-from-dump

Drafts a calm-ports recipe from inspector dumps (Menu > Copy screen, text hidden, or Inspect screen > Export).
Node >= 18, no dependencies.

    node scripts/recipe-from-dump.mjs dump.json [more-dumps.json ...]
    node scripts/recipe-from-dump.mjs --json dump.json     # recipe array only

Output: an outline (package, screen, scrollable containers, the most common row shape and which ids
appear in each row, clickable/editable nodes), then a `DRAFT <package>` recipe.

Rules: id selectors first, `desc:` only when the description is not masked. Selectors are checked
against the recipe grammar (`id:`, `text:`, `text~:`, `desc:`, `desc~:`, `class:`, joined by ` & `)
and must match a node in every dump of the same package+screen, otherwise they are dropped and
listed under "validation notes". Pass several dumps of one screen (different scroll positions or
content) to keep only stable ids. Text-hidden dumps work because nothing is read from words.

The result is a guess: check title/itemTitle/itemSecondary and the action order by eye, then save it
as `<app>.json` in `reader/src/main/assets/calmports/recipes/` (or push to the phone's recipes dir).
Sample input: `scripts/fixtures/sample-dump.json`.
