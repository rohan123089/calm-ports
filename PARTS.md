# Borrowed parts

Everything below comes from **HarlenPostill/Sidekit**, MIT license, commit `d0d3fd33ca74c24cd0cb6a04a5145fcd385387c6`.
Only the "reading" layer of its Sideport feature was taken: how it reads another app's screen and
decides what each part means. Its Sidekit-themed screens, overlay and keypad code were not taken;
this project draws its own calm UIs.

| Here (`reader/src/main/java/com/rohan/calmports/reader/`) | There (`app/.../apps/sideport/`) | What it does | Changed |
| --- | --- | --- | --- |
| `model/UiNode.kt` | `model/UiNode.kt` | A plain copy of one accessibility node | package only |
| `service/NodeReader.kt` | `service/NodeReader.kt` | Reads the live accessibility tree into UiNodes | package only |
| `service/TreeJson.kt` | `service/TreeJson.kt` | UiNode tree to JSON (for inspecting screens) | package only |
| `interpret/Interpreter.kt` | `interpret/Interpreter.kt` | Tree to titles, rows, fields, buttons | package only |
| `interpret/ListStitcher.kt` | `interpret/ListStitcher.kt` | Joins scrolled list windows into one list | package only |
| `interpret/ScreenModel.kt` | `interpret/ScreenModel.kt` | The shape of an interpreted screen | package, one comment |
| `recipes/Recipe.kt`, `RecipeJson.kt` | `recipes/` | Per-app rules, loaded from JSON | package; asset folder is now `calmports/recipes` |
| `assets/calmports/recipes/*.json` | `assets/sideport/recipes/` | Generic recipes (dialogs, permissions, settings lists) | moved |
| `reader/src/test/...` | `app/src/test/.../sideport/` | Their tests for the above | package only |

Not copied: `SideportService`, `ProjectionController`, `OverlayHost`, `ProjectionScreens`, the hub and
registry, the installer, and anything under `hrln.interactive.sidekit.design`.
