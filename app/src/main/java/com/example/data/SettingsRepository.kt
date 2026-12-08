package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.CoreArchiveEngine
import com.example.model.CompressionLevel
import com.example.model.CreateArchiveFormat
import com.example.model.FtpProfile
import com.example.model.SortField
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Base64

private val Context.zrustDataStore by preferencesDataStore(name = "zrust_settings")

data class ZRustPreferences(
    val fuseBypassEnabled: Boolean = true,
    val sortField: SortField = SortField.NAME,
    val sortAscending: Boolean = true,
    val maxThreads: Int = CoreArchiveEngine.thermalThreadCap(),
    val defaultFormat: CreateArchiveFormat = CreateArchiveFormat.ZIP,
    val defaultCompression: CompressionLevel = CompressionLevel.NORMAL,
    val pinnedFolders: List<String> = emptyList(),
    val ftpProfiles: List<FtpProfile> = emptyList(),
    val firstLaunchPermissionsPrompted: Boolean = false
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val FUSE_BYPASS = booleanPreferencesKey("fuse_bypass")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ASC = booleanPreferencesKey("sort_asc")
        val MAX_THREADS = intPreferencesKey("max_threads")
        val DEFAULT_FORMAT = stringPreferencesKey("default_format")
        val DEFAULT_COMPRESSION = stringPreferencesKey("default_compression")
        val PINNED_FOLDERS = stringPreferencesKey("pinned_folders")
        val FTP_PROFILES = stringPreferencesKey("ftp_profiles")
        val FIRST_LAUNCH_PERMS_PROMPTED = booleanPreferencesKey("first_launch_perms_prompted")
    }

    val preferencesFlow: Flow<ZRustPreferences> = context.zrustDataStore.data.map { prefs ->
        val pinnedRaw = prefs[Keys.PINNED_FOLDERS].orEmpty()
        val pinned = if (pinnedRaw.isEmpty()) {
            emptyList()
        } else {
            pinnedRaw.split('\n').filter { it.isNotBlank() }.distinct()
        }
        val ftpProfiles = decodeFtpProfiles(prefs[Keys.FTP_PROFILES].orEmpty())
        ZRustPreferences(
            fuseBypassEnabled = prefs[Keys.FUSE_BYPASS] ?: true,
            sortField = prefs[Keys.SORT_FIELD]?.let {
                runCatching { SortField.valueOf(it) }.getOrNull()
            } ?: SortField.NAME,
            sortAscending = prefs[Keys.SORT_ASC] ?: true,
            maxThreads = prefs[Keys.MAX_THREADS] ?: CoreArchiveEngine.thermalThreadCap(),
            defaultFormat = prefs[Keys.DEFAULT_FORMAT]?.let {
                runCatching { CreateArchiveFormat.valueOf(it) }.getOrNull()
            } ?: CreateArchiveFormat.ZIP,
            defaultCompression = prefs[Keys.DEFAULT_COMPRESSION]?.let {
                runCatching { CompressionLevel.valueOf(it) }.getOrNull()
            } ?: CompressionLevel.NORMAL,
            pinnedFolders = pinned,
            ftpProfiles = ftpProfiles,
            firstLaunchPermissionsPrompted = prefs[Keys.FIRST_LAUNCH_PERMS_PROMPTED] ?: false
        )
    }

    suspend fun setFirstLaunchPermissionsPrompted(prompted: Boolean) {
        context.zrustDataStore.edit { it[Keys.FIRST_LAUNCH_PERMS_PROMPTED] = prompted }
    }

    suspend fun isFirstLaunchPermissionsPrompted(): Boolean {
        return context.zrustDataStore.data.first()[Keys.FIRST_LAUNCH_PERMS_PROMPTED] ?: false
    }

    suspend fun setFuseBypass(enabled: Boolean) {
        context.zrustDataStore.edit { it[Keys.FUSE_BYPASS] = enabled }
    }

    suspend fun setSort(field: SortField, ascending: Boolean) {
        context.zrustDataStore.edit {
            it[Keys.SORT_FIELD] = field.name
            it[Keys.SORT_ASC] = ascending
        }
    }

    suspend fun pinFolder(path: String) {
        context.zrustDataStore.edit { prefs ->
            val current = prefs[Keys.PINNED_FOLDERS].orEmpty()
                .split('\n')
                .filter { it.isNotBlank() }
                .toMutableList()
            if (!current.contains(path)) {
                current.add(path)
                prefs[Keys.PINNED_FOLDERS] = current.joinToString("\n")
            }
        }
    }

    suspend fun unpinFolder(path: String) {
        context.zrustDataStore.edit { prefs ->
            val updated = prefs[Keys.PINNED_FOLDERS].orEmpty()
                .split('\n')
                .filter { it.isNotBlank() && it != path }
            prefs[Keys.PINNED_FOLDERS] = updated.joinToString("\n")
        }
    }

    suspend fun saveFtpProfile(profile: FtpProfile) {
        context.zrustDataStore.edit { prefs ->
            val list = decodeFtpProfiles(prefs[Keys.FTP_PROFILES].orEmpty()).toMutableList()
            val idx = list.indexOfFirst { it.id == profile.id }
            if (idx >= 0) {
                list[idx] = profile
            } else {
                list.add(profile)
            }
            prefs[Keys.FTP_PROFILES] = encodeFtpProfiles(list)
        }
    }

    suspend fun deleteFtpProfile(profileId: String) {
        context.zrustDataStore.edit { prefs ->
            val updated = decodeFtpProfiles(prefs[Keys.FTP_PROFILES].orEmpty())
                .filter { it.id != profileId }
            prefs[Keys.FTP_PROFILES] = encodeFtpProfiles(updated)
        }
    }

    companion object {
        private fun b64Encode(s: String): String =
            Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))

        private fun b64Decode(s: String): String =
            String(Base64.getDecoder().decode(s), Charsets.UTF_8)

        fun encodeFtpProfiles(profiles: List<FtpProfile>): String {
            return profiles.joinToString("\n") { p ->
                listOf(
                    b64Encode(p.id),
                    b64Encode(p.label),
                    b64Encode(p.host),
                    p.port.toString(),
                    b64Encode(p.username),
                    b64Encode(p.password),
                    b64Encode(p.initialPath),
                    p.passiveMode.toString()
                ).joinToString("|")
            }
        }

        fun decodeFtpProfiles(raw: String): List<FtpProfile> {
            if (raw.isBlank()) return emptyList()
            return raw.split('\n').mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val parts = line.split('|')
                if (parts.size < 8) return@mapNotNull null
                runCatching {
                    FtpProfile(
                        id = b64Decode(parts[0]),
                        label = b64Decode(parts[1]),
                        host = b64Decode(parts[2]),
                        port = parts[3].toIntOrNull()?.coerceIn(1, 65535) ?: 21,
                        username = b64Decode(parts[4]),
                        password = b64Decode(parts[5]),
                        initialPath = b64Decode(parts[6]).ifBlank { "/" },
                        passiveMode = parts[7].toBooleanStrictOrNull() ?: true
                    )
                }.getOrNull()
            }
        }
    }
}
