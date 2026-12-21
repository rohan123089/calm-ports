package com.rohan.calmports.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rohan.calmports.reader.interpret.ButtonBlock
import com.rohan.calmports.reader.interpret.FieldBlock
import com.rohan.calmports.reader.interpret.Interpreter
import com.rohan.calmports.reader.interpret.ItemBlock
import com.rohan.calmports.reader.interpret.ScreenModel
import com.rohan.calmports.reader.interpret.TextBlock
import com.rohan.calmports.reader.model.IntRect
import com.rohan.calmports.reader.model.UiNode
import com.rohan.calmports.reader.model.WindowSnapshot
import com.rohan.calmports.reader.recipes.RecipeBook
import com.rohan.calmports.reader.recipes.RecipeJson
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Data-driven recipe check. For every `<name>.dump.json` (a TreeJson export) in
 * src/test/resources/calmports/fixtures with a sibling `<name>.expect.json`, loads the recipe
 * file named in the expectation and asserts what the interpreter produces. See fixtures/README.md.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class RecipeFixtureTest {
    private fun moduleFile(rel: String): File {
        val a = File(rel)
        return if (a.exists()) a else File("reader/$rel")
    }

    private val recipeDir get() = moduleFile("src/main/assets/calmports/recipes")
    private val fixtureDir get() = moduleFile("src/test/resources/calmports/fixtures")

    @Test fun `every bundled recipe parses and its selectors compile`() {
        val files = recipeDir.listFiles { f -> f.extension == "json" }.orEmpty()
        assertTrue("no recipe files found in $recipeDir", files.isNotEmpty())
        for (f in files) {
            // Selector.parse runs inside RecipeJson.parse, so a bad selector fails here.
            val recipes = try { RecipeJson.parse(f.readText(), f.name) } catch (e: Exception) {
                throw AssertionError("${f.name} failed to parse: ${e.message}", e)
            }
            assertTrue("${f.name} holds no recipes", recipes.isNotEmpty())
        }
    }

    @Test fun `fixtures match their expectations`() {
        val dumps = fixtureDir.listFiles { f -> f.name.endsWith(".dump.json") }.orEmpty().sortedBy { it.name }
        val failures = ArrayList<String>()
        for (dump in dumps) {
            val base = dump.name.removeSuffix(".dump.json")
            val expectFile = File(fixtureDir, "$base.expect.json")
            if (!expectFile.exists()) continue
            try {
                check(base, dump, JSONObject(expectFile.readText()))
            } catch (e: AssertionError) {
                failures += "[$base] ${e.message}"
            }
        }
        if (failures.isNotEmpty()) throw AssertionError(failures.joinToString("\n"))
    }

    private fun check(name: String, dump: File, expect: JSONObject) {
        val recipeFile = File(recipeDir, expect.getString("recipeFile"))
        assertTrue("recipe file ${recipeFile.name} not found", recipeFile.exists())
        val book = RecipeBook(RecipeJson.parse(recipeFile.readText(), recipeFile.name))

        val json = JSONObject(dump.readText())
        val snapshot = WindowSnapshot(
            packageName = json.optString("package", ""),
            screenName = json.optString("screen").takeIf { it.isNotEmpty() && it != "null" },
            root = node(json.getJSONObject("root"), intArrayOf(1)),
            screenWidth = 1080,
            screenHeight = 2400,
        )

        val recipe = book.forScreen(snapshot)
        assertEquals("recipe that applies", expect.getString("recipeName"), recipe?.name)

        val model = Interpreter.interpret(snapshot, recipe)
        expect.optString("title").takeIf { it.isNotEmpty() }?.let { assertEquals("title", it, model.title) }

        val rows = model.items.mapNotNull { rowText(it) }
        val min = expect.optInt("minRows", 0)
        assertTrue("expected at least $min list rows, got ${model.items.size}: $rows", model.items.size >= min)

        expect.optJSONArray("requiredRowTitles")?.strings().orEmpty().forEach { t ->
            assertTrue("missing row title '$t' in $rows", t in rows)
        }
        expect.optString("secondaryPattern").takeIf { it.isNotEmpty() }?.let { p ->
            val re = Regex(p)
            val ok = model.items.any { b -> (b as? ItemBlock)?.secondary?.let(re::containsMatchIn) == true || (b as? TextBlock)?.detail?.let(re::containsMatchIn) == true }
            assertTrue("no row secondary line matches /$p/", ok)
        }
        val all = allTexts(model)
        expect.optJSONArray("forbiddenTexts")?.strings().orEmpty().forEach { f ->
            assertTrue("forbidden text '$f' appears in the screen", all.none { it.contains(f, ignoreCase = true) })
        }
    }

    private fun rowText(b: Any): String? = when (b) {
        is ItemBlock -> b.title
        is TextBlock -> b.text
        is ButtonBlock -> b.label
        is FieldBlock -> b.text
        else -> null
    }

    private fun allTexts(m: ScreenModel): List<String> {
        val out = ArrayList<String>()
        m.title?.let(out::add)
        (m.header + m.items + m.footer).forEach { b ->
            when (b) {
                is ItemBlock -> { out += b.title; b.secondary?.let(out::add) }
                is TextBlock -> { out += b.text; b.detail?.let(out::add) }
                is ButtonBlock -> out += b.label
                is FieldBlock -> { out += b.text; b.hint?.let(out::add) }
                else -> {}
            }
        }
        (m.actions + m.options).forEach { out += it.label }
        return out
    }

    private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

    /** Inverse of TreeJson.node; handles are assigned in reading order. */
    private fun node(o: JSONObject, next: IntArray): UiNode {
        val handle = next[0]++
        val b = o.optString("bounds", "0,0,0,0").split(",").map { it.trim().toIntOrNull() ?: 0 }
        val flags = o.optString("flags").split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val kids = o.optJSONArray("children")
        val children = if (kids == null) emptyList() else (0 until kids.length()).map { node(kids.getJSONObject(it), next) }
        return UiNode(
            handle = handle,
            className = o.optString("class", ""),
            viewId = o.optString("id").takeIf { o.has("id") },
            text = o.optString("text").takeIf { o.has("text") },
            description = o.optString("desc").takeIf { o.has("desc") },
            hint = o.optString("hint").takeIf { o.has("hint") },
            bounds = IntRect(b.getOrElse(0) { 0 }, b.getOrElse(1) { 0 }, b.getOrElse(2) { 0 }, b.getOrElse(3) { 0 }),
            clickable = "click" in flags,
            longClickable = "long" in flags,
            editable = "edit" in flags,
            scrollable = "scroll" in flags,
            // TreeJson does not record scroll direction; assume a scrollable list can go forward.
            canScrollForward = "scroll" in flags,
            checkable = "checked" in flags || "unchecked" in flags,
            checked = "checked" in flags,
            selected = "selected" in flags,
            enabled = "disabled" !in flags,
            password = "password" in flags,
            heading = "heading" in flags,
            collection = "collection" in flags,
            children = children,
        )
    }
}
