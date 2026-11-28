package com.dcode9.openoffice.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.openOfficeDataStore: DataStore<Preferences> by preferencesDataStore(name = "openoffice_prefs")

data class AppPreferences(
    val useDynamicColor: Boolean = true,
    val darkMode: String = "system", // "system", "light", "dark"
    val pdfNightInvert: Boolean = false
)

class RecentDocumentsRepository(private val context: Context) {

    private val recentsKey = stringPreferencesKey("recent_documents_json")
    private val dynamicColorKey = booleanPreferencesKey("use_dynamic_color")
    private val darkModeKey = stringPreferencesKey("dark_mode")
    private val pdfNightInvertKey = booleanPreferencesKey("pdf_night_invert")

    val recentDocuments: Flow<List<DocumentRecord>> = context.openOfficeDataStore.data.map { prefs ->
        parseRecords(prefs[recentsKey] ?: "[]")
            .sortedWith(compareByDescending<DocumentRecord> { it.isPinned }.thenByDescending { it.lastOpenedMillis })
    }

    val preferences: Flow<AppPreferences> = context.openOfficeDataStore.data.map { prefs ->
        AppPreferences(
            useDynamicColor = prefs[dynamicColorKey] ?: true,
            darkMode = prefs[darkModeKey] ?: "system",
            pdfNightInvert = prefs[pdfNightInvertKey] ?: false
        )
    }

    suspend fun recordOpen(record: DocumentRecord) {
        context.openOfficeDataStore.edit { prefs ->
            val current = parseRecords(prefs[recentsKey] ?: "[]").toMutableList()
            val existing = current.firstOrNull { it.uriString == record.uriString }
            current.removeAll { it.uriString == record.uriString }
            val merged = record.copy(
                isPinned = existing?.isPinned ?: record.isPinned,
                lastPosition = existing?.lastPosition ?: record.lastPosition,
                lastOpenedMillis = System.currentTimeMillis()
            )
            current.add(0, merged)
            prefs[recentsKey] = serializeRecords(current.take(MAX_RECENTS))
        }
    }

    suspend fun updateLastPosition(uriString: String, position: Int) {
        context.openOfficeDataStore.edit { prefs ->
            val current = parseRecords(prefs[recentsKey] ?: "[]").map {
                if (it.uriString == uriString) it.copy(lastPosition = position) else it
            }
            prefs[recentsKey] = serializeRecords(current)
        }
    }

    suspend fun togglePin(uriString: String) {
        context.openOfficeDataStore.edit { prefs ->
            val current = parseRecords(prefs[recentsKey] ?: "[]").map {
                if (it.uriString == uriString) it.copy(isPinned = !it.isPinned) else it
            }
            prefs[recentsKey] = serializeRecords(current)
        }
    }

    suspend fun removeRecord(uriString: String) {
        context.openOfficeDataStore.edit { prefs ->
            val current = parseRecords(prefs[recentsKey] ?: "[]").filterNot { it.uriString == uriString }
            prefs[recentsKey] = serializeRecords(current)
        }
    }

    suspend fun clearRecents() {
        context.openOfficeDataStore.edit { prefs ->
            val pinnedOnly = parseRecords(prefs[recentsKey] ?: "[]").filter { it.isPinned }
            prefs[recentsKey] = serializeRecords(pinnedOnly)
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.openOfficeDataStore.edit { it[dynamicColorKey] = enabled }
    }

    suspend fun setDarkMode(mode: String) {
        context.openOfficeDataStore.edit { it[darkModeKey] = mode }
    }

    suspend fun setPdfNightInvert(enabled: Boolean) {
        context.openOfficeDataStore.edit { it[pdfNightInvertKey] = enabled }
    }

    private fun parseRecords(json: String): List<DocumentRecord> {
        return runCatching {
            val array = JSONArray(json)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val typeName = obj.optString("type", "PDF")
                    val type = runCatching { DocumentType.valueOf(typeName) }.getOrDefault(DocumentType.PDF)
                    add(
                        DocumentRecord(
                            uriString = obj.getString("uri"),
                            displayName = obj.getString("name"),
                            type = type,
                            sizeBytes = obj.optLong("size", 0L),
                            lastOpenedMillis = obj.optLong("opened", System.currentTimeMillis()),
                            isPinned = obj.optBoolean("pinned", false),
                            lastPosition = obj.optInt("pos", 0),
                            mimeType = obj.optString("mime", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeRecords(records: List<DocumentRecord>): String {
        val array = JSONArray()
        records.forEach { rec ->
            array.put(
                JSONObject().apply {
                    put("uri", rec.uriString)
                    put("name", rec.displayName)
                    put("type", rec.type.name)
                    put("size", rec.sizeBytes)
                    put("opened", rec.lastOpenedMillis)
                    put("pinned", rec.isPinned)
                    put("pos", rec.lastPosition)
                    put("mime", rec.mimeType)
                }
            )
        }
        return array.toString()
    }

    companion object {
        private const val MAX_RECENTS = 60
    }
}
