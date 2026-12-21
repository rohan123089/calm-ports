package com.rohan.calmports.kula

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class JournalTest {

    private val fixedTs = Instant.parse("2026-12-21T14:30:45Z")

    @Test
    fun hashesMatchStandardVectors() {
        assertEquals("da39a3ee5e6b4b0d3255bfef95601890afd80709", Journal.sha1Hex(""))
        assertEquals("aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d", Journal.sha1Hex("hello"))
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Journal.sha256Hex(""),
        )
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            Journal.sha256Hex("hello"),
        )
    }

    @Test
    fun jsonStringEscapesSpecialAndControlChars() {
        assertEquals("\"\\\\\\\"\\n\\r\\t\"", Journal.jsonString("\\\"\n\r\t"))
        assertEquals("\"\\u0000\\u0008\\u001f\"", Journal.jsonString("\u0000\u0008\u001f"))
        assertEquals("\"plain text\"", Journal.jsonString("plain text"))
    }

    @Test
    fun deviceFolderSanitizesStripsLeadingDotsAndTruncates() {
        assertEquals("Pixel_9-Pro.1", Journal.deviceFolder(".._Pixel 9-Pro.1"))
        assertEquals("phone", Journal.deviceFolder(""))
        assertEquals("phone", Journal.deviceFolder("...___"))
        assertEquals(60, Journal.deviceFolder("a".repeat(80)).length)
    }

    @Test
    fun prepareCreateProducesValidJsonAndAfterBlobOnly() {
        val prepared = Journal.prepare(
            Journal.Entry(
                path = "Inbox/note.md",
                op = "create",
                reason = "quick capture \"test\"\nline2",
                before = null,
                after = "hello",
                created = true,
                batchId = "abc123def456",
                ts = fixedTs,
                device = "My Phone!",
            ),
        )
        assertEquals(".journal/My_Phone_/2026-12-21.jsonl", prepared.dayRel)
        assertEquals("abc123def456", prepared.batchId)
        assertEquals(1, prepared.blobRels.size)
        val afterHash = Journal.sha256Hex("hello")
        assertEquals(".journal/blobs/$afterHash", prepared.blobRels[0].first)
        assertEquals("hello", String(prepared.blobRels[0].second, Charsets.UTF_8))

        val obj = parseJsonObject(prepared.jsonLine)
        assertEquals("satchel", obj["actor"])
        assertEquals("My_Phone_", obj["device"])
        assertEquals("2026-12-21T14:30:45Z", obj["ts"])
        assertEquals("abc123def456", obj["id"])
        assertEquals("abc123def456", obj["batch_id"])
        assertEquals("create", obj["op"])
        assertEquals("Inbox/note.md", obj["path"])
        assertEquals(true, obj["created"])
        assertEquals("", obj["before_sha1"])
        assertEquals(Journal.sha1Hex("hello"), obj["after_sha1"])
        assertEquals("", obj["base_hash"])
        assertEquals(afterHash, obj["new_hash"])
        assertEquals("quick capture \"test\"\nline2", obj["reason"])
        assertFalse(obj.containsKey("removed"))
    }

    @Test
    fun prepareEditIncludesBeforeAndAfterBlobs() {
        val prepared = Journal.prepare(
            Journal.Entry(
                path = "Todo/To-do.md",
                op = "tick",
                reason = "",
                before = "old",
                after = "new",
                batchId = "010203040506",
                ts = fixedTs,
                device = "phone",
            ),
        )
        assertEquals(2, prepared.blobRels.size)
        val oldHash = Journal.sha256Hex("old")
        val newHash = Journal.sha256Hex("new")
        assertEquals(".journal/blobs/$oldHash", prepared.blobRels[0].first)
        assertEquals(".journal/blobs/$newHash", prepared.blobRels[1].first)

        val obj = parseJsonObject(prepared.jsonLine)
        assertEquals("satchel", obj["actor"])
        assertEquals(Journal.sha1Hex("old"), obj["before_sha1"])
        assertEquals(Journal.sha1Hex("new"), obj["after_sha1"])
        assertEquals(oldHash, obj["base_hash"])
        assertEquals(newHash, obj["new_hash"])
        assertFalse(obj.containsKey("reason"))
    }

    @Test
    fun prepareRemovedIncludesBeforeBlobOnlyAndRemovedFlag() {
        val prepared = Journal.prepare(
            Journal.Entry(
                path = "Inbox/old.md",
                op = "delete",
                reason = "cleanup",
                before = "old",
                after = "",
                removed = true,
                batchId = "fedcba987654",
                ts = fixedTs,
                device = "phone",
            ),
        )
        assertEquals(1, prepared.blobRels.size)
        val oldHash = Journal.sha256Hex("old")
        assertEquals(".journal/blobs/$oldHash", prepared.blobRels[0].first)

        val obj = parseJsonObject(prepared.jsonLine)
        assertEquals(true, obj["removed"])
        assertEquals(Journal.sha1Hex("old"), obj["before_sha1"])
        assertEquals("", obj["after_sha1"])
        assertEquals(oldHash, obj["base_hash"])
        assertEquals("", obj["new_hash"])
    }

    @Test
    fun newBatchIdIsTwelveHexChars() {
        val id = Journal.newBatchId()
        assertTrue(id.matches(Regex("^[0-9a-f]{12}$")))
    }

    /** Minimal strict JSON object parser so tests verify real JSON syntax without extra dependencies. */
    private fun parseJsonObject(json: String): Map<String, Any?> = JsonObjectParser(json).parseRoot()

    private class JsonObjectParser(private val json: String) {
        private var i = 0

        fun parseRoot(): Map<String, Any?> {
            skipWs()
            val result = parseObj()
            skipWs()
            assertEquals("Trailing data in JSON", json.length, i)
            return result
        }

        private fun skipWs() {
            while (i < json.length && json[i] in " \t\r\n") i++
        }

        private fun parseString(): String {
            assertEquals('"', json[i])
            i++
            val sb = StringBuilder()
            while (i < json.length) {
                val ch = json[i++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val esc = json[i++]
                        when (esc) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val code = json.substring(i, i + 4).toInt(16)
                                i += 4
                                sb.append(code.toChar())
                            }
                            else -> throw AssertionError("Unexpected escape: \\$esc")
                        }
                    }
                    else -> {
                        assertTrue("Unescaped control char in JSON", ch.code >= 0x20)
                        sb.append(ch)
                    }
                }
            }
            throw AssertionError("Unterminated string")
        }

        private fun parseValue(): Any? {
            skipWs()
            return when (json[i]) {
                '"' -> parseString()
                '{' -> parseObj()
                't' -> {
                    assertEquals("true", json.substring(i, i + 4))
                    i += 4
                    true
                }
                'f' -> {
                    assertEquals("false", json.substring(i, i + 5))
                    i += 5
                    false
                }
                else -> {
                    val start = i
                    while (i < json.length && json[i] in "-0123456789") i++
                    json.substring(start, i).toLong()
                }
            }
        }

        private fun parseObj(): Map<String, Any?> {
            assertEquals('{', json[i])
            i++
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (json[i] == '}') {
                i++
                return map
            }
            while (true) {
                skipWs()
                val k = parseString()
                skipWs()
                assertEquals(':', json[i])
                i++
                map[k] = parseValue()
                skipWs()
                when (json[i++]) {
                    ',' -> continue
                    '}' -> return map
                    else -> throw AssertionError("Expected , or } at $i in $json")
                }
            }
        }
    }
}
