package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveSearchTest {
    @Test fun escapeQueryHandlesBackslashesAndApostrophes() {
        assertEquals("quinn\\\\\\'s paper", DriveFormat.escapeQuery("  quinn\\'s paper "))
    }

    @Test fun buildSearchUrlIncludesAllDrivesAndMetadataFields() {
        val url = DriveFormat.buildSearchUrl("tax 2026")
        assertTrue(url.startsWith("https://www.googleapis.com/drive/v3/files?"))
        assertTrue(url.contains("includeItemsFromAllDrives=true"))
        assertTrue(url.contains("supportsAllDrives=true"))
        assertTrue(url.contains("trashed%3Dfalse"))
        assertTrue(url.contains("tax+2026"))
    }

    @Test fun parseFilesJsonHandlesEscapesCommasAndOptionalLink() {
        val json = """
            {
              "kind": "drive#fileList",
              "files": [
                {
                  "id": "abc123",
                  "name": "Q4 \"Budget\", final\\v2",
                  "mimeType": "application/vnd.google-apps.spreadsheet",
                  "modifiedTime": "2026-12-20T18:30:00.000Z",
                  "webViewLink": "https://docs.google.com/spreadsheets/d/abc123/edit"
                },
                {
                  "mimeType": "application/pdf",
                  "name": "Lease.pdf",
                  "id": "pdf9"
                }
              ]
            }
        """.trimIndent()
        val files = DriveFormat.parseFilesJson(json, "me@work.com", "Work")
        assertEquals(2, files.size)
        assertEquals("Q4 \"Budget\", final\\v2", files[0].name)
        assertEquals("2026-12-20", files[0].modifiedDate)
        assertEquals("https://docs.google.com/spreadsheets/d/abc123/edit", files[0].webViewLink)
        assertEquals("pdf9", files[1].id)
        assertEquals("https://drive.google.com/file/d/pdf9/view", files[1].webViewLink)
        assertEquals("", files[1].modifiedDate)
    }

    @Test fun parseFilesJsonReturnsEmptyOnMalformedOrMissingFiles() {
        assertEquals(emptyList<DriveFile>(), DriveFormat.parseFilesJson("{}", "a@b.com", ""))
        assertEquals(emptyList<DriveFile>(), DriveFormat.parseFilesJson("not json", "a@b.com", ""))
    }

    @Test fun parseEmailJsonExtractsValidEmail() {
        assertEquals("rohan@example.com", DriveFormat.parseEmailJson("""{"id":"1","email":"rohan@example.com","verified_email":true}"""))
        assertNull(DriveFormat.parseEmailJson("""{"id":"1","email":"nope"}"""))
        assertNull(DriveFormat.parseEmailJson("""{"id":"1"}"""))
    }

    @Test fun shortAccountTagHiddenForSingleAccountAndShownForMultiple() {
        assertEquals("", DriveFormat.shortAccountTag("rohan@gmail.com", "Personal", totalAccounts = 1))
        assertEquals("Personal", DriveFormat.shortAccountTag("rohan@gmail.com", "Personal", totalAccounts = 2))
        assertEquals("rohan", DriveFormat.shortAccountTag("rohan@gmail.com", "", totalAccounts = 2))
    }

    @Test fun toSearchEntryFormatsTypeAccountAndDate() {
        val file = DriveFile(
            accountEmail = "rohan@company.org",
            accountLabel = "Work",
            id = "f1",
            name = "Roadmap 2027",
            mimeType = "application/vnd.google-apps.document",
            modifiedDate = "2026-12-21",
            webViewLink = "https://docs.google.com/document/d/f1/edit",
        )
        val single = DriveFormat.toSearchEntry(file, totalAccounts = 1)
        assertEquals(SearchKind.Drive, single.kind)
        assertEquals("Doc", single.detail)
        assertEquals("2026-12-21", single.trailing)

        val multi = DriveFormat.toSearchEntry(file, totalAccounts = 2)
        assertEquals("Doc \u00B7 Work", multi.detail)
    }

    @Test fun serializeAndDeserializeMultipleAccountsRoundTrip() {
        val accounts = listOf(
            DriveAccount("rohan@gmail.com", "Personal"),
            DriveAccount("rohan@work.com", "Work"),
            DriveAccount("ROHAN@gmail.com", "Duplicate"),
            DriveAccount("school@edu.org", ""),
        )
        val raw = DriveFormat.serializeAccounts(accounts)
        val parsed = DriveFormat.deserializeAccounts(raw)
        assertEquals(
            listOf(
                DriveAccount("rohan@gmail.com", "Personal"),
                DriveAccount("rohan@work.com", "Work"),
                DriveAccount("school@edu.org", ""),
            ),
            parsed,
        )
    }
}
