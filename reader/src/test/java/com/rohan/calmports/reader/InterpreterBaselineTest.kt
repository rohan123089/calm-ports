package com.rohan.calmports.reader

import com.rohan.calmports.reader.interpret.Interpreter
import com.rohan.calmports.reader.interpret.ItemBlock
import com.rohan.calmports.reader.interpret.TextBlock
import com.rohan.calmports.reader.model.IntRect
import com.rohan.calmports.reader.model.UiNode
import com.rohan.calmports.reader.model.WindowSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Generic (no recipe) behaviour that most apps rely on. */
class InterpreterBaselineTest {
    private var next = 1
    private fun n(
        cls: String = "android.view.View", id: String? = null, text: String? = null, desc: String? = null,
        bounds: IntRect = IntRect(0, 0, 480, 100), click: Boolean = false, scroll: Boolean = false,
        selected: Boolean = false, vararg children: UiNode,
    ) = UiNode(
        handle = next++, className = cls, viewId = id, text = text, description = desc, bounds = bounds,
        clickable = click, scrollable = scroll, selected = selected, children = children.toList(),
    )

    private fun snap(root: UiNode) = Interpreter.interpret(WindowSnapshot("com.example", "Main", root, 480, 640))

    private fun list(vararg rows: UiNode) =
        n("androidx.recyclerview.widget.RecyclerView", scroll = true, bounds = IntRect(0, 0, 480, 640), children = rows)

    @Test fun `ad view and ad-id subtrees are dropped but add and header are kept`() {
        val root = n(bounds = IntRect(0, 0, 480, 640), children = arrayOf(
            n("com.google.android.gms.ads.AdView", text = "Buy shoes", bounds = IntRect(0, 0, 480, 60)),
            n(id = "com.example:id/native_ad_container", text = "Sponsored offer", bounds = IntRect(0, 60, 480, 120)),
            n(id = "com.example:id/add_button_label", text = "Add item", bounds = IntRect(0, 120, 480, 180)),
            n(id = "com.example:id/header", text = "Welcome", bounds = IntRect(0, 180, 480, 240)),
        ))
        val m = snap(root)
        // "Add item" opens the page, so it becomes the title; the ads never show up anywhere.
        assertEquals("Add item", m.title)
        assertEquals(listOf("Welcome"), m.header.filterIsInstance<TextBlock>().map { it.text })
    }

    @Test fun `sponsored rows in the main list are skipped`() {
        val root = n(bounds = IntRect(0, 0, 480, 640), children = arrayOf(
            list(
                n(click = true, children = arrayOf(n(text = "Real post"))),
                n(click = true, children = arrayOf(n(text = "Sponsored"), n(text = "Buy things"))),
                n(click = true, children = arrayOf(n(text = "Another post"))),
            ),
        ))
        assertEquals(listOf("Real post", "Another post"), snap(root).items.map { (it as ItemBlock).title })
    }

    @Test fun `a tab with a pressable icon inside is one option`() {
        val root = n(bounds = IntRect(0, 0, 480, 640), children = arrayOf(
            n(text = "Feed", bounds = IntRect(0, 100, 480, 200)),
            n("com.google.android.material.bottomnavigation.BottomNavigationView", bounds = IntRect(0, 560, 480, 640), children = arrayOf(
                n(click = true, desc = "Home", bounds = IntRect(0, 560, 240, 640), children = arrayOf(n(click = true, desc = "Home icon", bounds = IntRect(0, 560, 240, 640)))),
                n(click = true, desc = "Profile", bounds = IntRect(240, 560, 480, 640), children = arrayOf(n(click = true, desc = "Profile icon", bounds = IntRect(240, 560, 480, 640)))),
            )),
        ))
        assertEquals(listOf("Home", "Profile"), snap(root).options.map { it.label })
    }

    @Test fun `icon-only buttons inside a pressable row do not leak into its text`() {
        val root = n(bounds = IntRect(0, 0, 480, 640), children = arrayOf(
            list(
                n(click = true, children = arrayOf(
                    n(text = "Cooking basics"),
                    n(text = "Chef Ana · 3M views"),
                    n(click = true, desc = "More options"),
                )),
            ),
        ))
        val item = snap(root).items.single() as ItemBlock
        assertEquals("Cooking basics", item.title)
        assertEquals("Chef Ana · 3M views", item.secondary)
    }

    @Test fun `a lone icon-only pressable still uses its description`() {
        val root = n(bounds = IntRect(0, 0, 480, 640), children = arrayOf(
            list(n(click = true, desc = "Settings")),
        ))
        assertEquals("Settings", (snap(root).items.single() as ItemBlock).title)
    }

    @Test fun `a feed card with an action strip reads as one text card`() {
        val root = n(bounds = IntRect(0, 0, 480, 640), children = arrayOf(
            list(
                n(children = arrayOf(
                    n(text = "Ana"),
                    n(text = "Made soup today"),
                    n(click = true, desc = "Like"),
                    n(click = true, desc = "Share"),
                )),
                n(children = arrayOf(n(text = "Ben"), n(text = "Walked far"))),
            ),
        ))
        val items = snap(root).items
        assertEquals(2, items.size)
        val card = items[0] as TextBlock
        assertEquals("Ana", card.text)
        assertEquals("Made soup today", card.detail)
        assertFalse(card.detail!!.contains("Like"))
    }

    @Test fun `a row with a single icon action keeps it interactive`() {
        val root = n(bounds = IntRect(0, 0, 480, 640), children = arrayOf(
            list(
                n(children = arrayOf(n(text = "Mum"), n(click = true, desc = "Call"))),
                n(children = arrayOf(n(text = "Dad"))),
            ),
        ))
        val m = snap(root)
        assertTrue(m.items.any { it is ItemBlock && it.title == "Call" && it.click != null })
    }
}
