package com.dcode9.openoffice

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.dcode9.openoffice.data.AppPreferences
import com.dcode9.openoffice.data.DocumentFileHelper
import com.dcode9.openoffice.data.DocumentRecord
import com.dcode9.openoffice.data.DocumentType
import com.dcode9.openoffice.data.RecentDocumentsRepository
import com.dcode9.openoffice.data.SampleDocumentGenerator
import com.dcode9.openoffice.ui.home.HomeScreen
import com.dcode9.openoffice.ui.theme.OpenOfficeTheme
import com.dcode9.openoffice.ui.viewer.DocumentViewerScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val incomingUriState = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        extractIncomingUri(intent)?.let { incomingUriState.value = it }

        val repository = RecentDocumentsRepository(applicationContext)

        setContent {
            val recentDocs by repository.recentDocuments.collectAsState(initial = emptyList())
            val prefs by repository.preferences.collectAsState(initial = AppPreferences())
            var activeDocument by remember { mutableStateOf<DocumentRecord?>(null) }
            var isGeneratingSamples by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()

            fun openUri(uri: Uri) {
                DocumentFileHelper.tryTakePersistablePermission(this@MainActivity, uri)
                val record = DocumentFileHelper.resolveRecord(this@MainActivity, uri)
                if (record == null) {
                    Toast.makeText(
                        this@MainActivity,
                        "Unsupported file type. Supported: PDF, Word, Excel, PowerPoint, CSV.",
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
                activeDocument = record
                scope.launch { repository.recordOpen(record) }
            }

            // Handle external ACTION_VIEW intents (cold start or onNewIntent)
            val pendingUri = incomingUriState.value
            LaunchedEffect(pendingUri) {
                if (pendingUri != null) {
                    incomingUriState.value = null
                    openUri(pendingUri)
                }
            }

            val filePickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) openUri(uri)
            }

            BackHandler(enabled = activeDocument != null) {
                activeDocument = null
            }

            OpenOfficeTheme(
                darkModeSetting = prefs.darkMode,
                useDynamicColor = prefs.useDynamicColor
            ) {
                AnimatedContent(
                    targetState = activeDocument,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "root_navigation"
                ) { doc ->
                    if (doc == null) {
                        HomeScreen(
                            recentDocuments = recentDocs,
                            preferences = prefs,
                            isGeneratingSamples = isGeneratingSamples,
                            onOpenFilePicker = { filterType ->
                                val mimes = filterType?.mimeTypes?.toTypedArray()
                                    ?: DocumentType.supportedMimeTypes
                                filePickerLauncher.launch(mimes)
                            },
                            onOpenDocument = { rec ->
                                activeDocument = rec
                                scope.launch { repository.recordOpen(rec) }
                            },
                            onTogglePin = { rec ->
                                scope.launch { repository.togglePin(rec.uriString) }
                            },
                            onRemoveRecent = { rec ->
                                scope.launch { repository.removeRecord(rec.uriString) }
                            },
                            onGenerateSamples = {
                                if (!isGeneratingSamples) {
                                    isGeneratingSamples = true
                                    scope.launch {
                                        runCatching {
                                            val samples = SampleDocumentGenerator.generateAllSamples(this@MainActivity)
                                            samples.forEach { repository.recordOpen(it) }
                                        }.onFailure {
                                            Toast.makeText(this@MainActivity, "Failed to create sample files", Toast.LENGTH_SHORT).show()
                                        }
                                        isGeneratingSamples = false
                                    }
                                }
                            },
                            onUpdateDynamicColor = { enabled ->
                                scope.launch { repository.setDynamicColor(enabled) }
                            },
                            onUpdateDarkMode = { mode ->
                                scope.launch { repository.setDarkMode(mode) }
                            },
                            onUpdatePdfInvert = { enabled ->
                                scope.launch { repository.setPdfNightInvert(enabled) }
                            },
                            onClearRecents = {
                                scope.launch { repository.clearRecents() }
                            }
                        )
                    } else {
                        DocumentViewerScreen(
                            record = doc,
                            defaultPdfNightInvert = prefs.pdfNightInvert,
                            onBack = { activeDocument = null },
                            onPositionChanged = { pos ->
                                scope.launch { repository.updateLastPosition(doc.uriString, pos) }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingUri(intent)?.let { incomingUriState.value = it }
    }

    private fun extractIncomingUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
    }
}
