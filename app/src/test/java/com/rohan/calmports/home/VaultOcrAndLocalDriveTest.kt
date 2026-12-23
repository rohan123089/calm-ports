package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultOcrAndLocalDriveTest {
    @Test fun vaultOcrSkipsInternalDirsAndPicksCandidates() {
        assertTrue(VaultOcr.shouldSkipDir("Todo"))
        assertTrue(VaultOcr.shouldSkipDir("Inbox"))
        assertTrue(VaultOcr.shouldSkipDir(".obsidian"))
        assertFalse(VaultOcr.shouldSkipDir("OCR"))
        assertFalse(VaultOcr.shouldSkipDir("Library"))

        assertTrue(VaultOcr.isCandidateFile("receipt.ocr.txt"))
        assertTrue(VaultOcr.isCandidateFile("scan.ocr.json"))
        assertTrue(VaultOcr.isCandidateFile("notes.md"))
        assertFalse(VaultOcr.isCandidateFile("_lists.md"))
        assertFalse(VaultOcr.isCandidateFile("package.json"))
        assertFalse(VaultOcr.isCandidateFile("photo.png"))
    }

    @Test fun vaultOcrExtractsMarkdownJsonAndSidecarNames() {
        assertEquals("invoice.pdf", VaultOcr.pairedBaseName("invoice.pdf.ocr.txt"))
        assertNull(VaultOcr.pairedBaseName("plain.md"))

        val md = "---\ntitle: Lab\n---\nPatient hemoglobin 14.2"
        assertEquals("Patient hemoglobin 14.2", VaultOcr.extractText("lab.md", md))

        val json = """{"pages":[{"text":"First \"page\""},{"text":"Second page"}]}"""
        assertEquals("First \"page\"\nSecond page", VaultOcr.extractText("scan.ocr.json", json))
    }

    @Test fun vaultOcrSnippetCentersOnMatch() {
        val text = "Header filler words here and there. Total due is \$412.50 before January 15. More footer words follow."
        val snippet = VaultOcr.snippet(text, "412.50", radius = 20)
        assertTrue(snippet.contains("412.50"))
        assertTrue(snippet.startsWith("\u2026"))
        assertTrue(snippet.endsWith("\u2026"))
    }

    @Test fun localDriveFormatSerializesMultipleFolders() {
        val folders = listOf(
            LocalDriveFolder("content://tree/primary%3ADrivePersonal", "Personal"),
            LocalDriveFolder("content://tree/primary%3ADriveWork", ""),
            LocalDriveFolder("content://tree/primary%3ADrivePersonal", "Dup"),
        )
        val raw = LocalDriveFormat.serializeFolders(folders)
        val parsed = LocalDriveFormat.deserializeFolders(raw)
        assertEquals(2, parsed.size)
        assertEquals("Personal", parsed[0].displayName)
        assertEquals("DriveWork", parsed[1].displayName)
    }
}
