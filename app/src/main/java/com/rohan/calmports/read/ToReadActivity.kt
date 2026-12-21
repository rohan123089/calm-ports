package com.rohan.calmports.read

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "To read" in any app's Share sheet: saves what was shared and gets out of the way. */
class ToReadActivity : ComponentActivity() {
    private lateinit var vault: Vault

    private val folder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) done("Not saved") else { vault.remember(uri); save() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = Vault(applicationContext)
        when {
            // Rebuilt while the folder picker is open: its result still arrives. Otherwise don't linger unseen.
            savedInstanceState != null -> if (!savedInstanceState.getBoolean(PICKING)) finish()
            vault.hasVault() -> save()
            else -> folder.launch(null)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(PICKING, !vault.hasVault())
    }

    private fun save() {
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val files: List<Uri> = if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        }
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    if (files.isEmpty()) vault.addToRead(text, subject)
                    else files.map { vault.addFileToRead(it) }.all { it }
                }.getOrDefault(false)
            }
            done(if (ok) "Added to To read" else "Could not save to To read")
        }
    }

    private fun done(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        finish()
    }

    private companion object { const val PICKING = "picking" }
}
