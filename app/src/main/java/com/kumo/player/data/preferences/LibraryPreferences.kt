package com.kumo.player.data.preferences

import android.content.Context
import com.kumo.player.data.model.VideoSortOption

class LibraryPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun getGridColumns(): Int = prefs.getInt(KEY_GRID_COLUMNS, DEFAULT_GRID_COLUMNS).coerceIn(1, 4)

    fun setGridColumns(columns: Int) {
        prefs.edit().putInt(KEY_GRID_COLUMNS, columns.coerceIn(1, 4)).apply()
    }

    fun getSortOption(): VideoSortOption {
        val raw = prefs.getString(KEY_SORT_OPTION, VideoSortOption.NAME.name)
        return runCatching { VideoSortOption.valueOf(raw ?: VideoSortOption.NAME.name) }
            .getOrDefault(VideoSortOption.NAME)
    }

    fun setSortOption(option: VideoSortOption) {
        prefs.edit().putString(KEY_SORT_OPTION, option.name).apply()
    }

    fun isSortAscending(): Boolean = prefs.getBoolean(KEY_SORT_ASCENDING, true)

    fun setSortAscending(ascending: Boolean) {
        prefs.edit().putBoolean(KEY_SORT_ASCENDING, ascending).apply()
    }

    fun isVaultBiometricEnabled(): Boolean = prefs.getBoolean(KEY_VAULT_BIOMETRIC, true)

    fun setVaultBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VAULT_BIOMETRIC, enabled).apply()
    }

    fun isVaultDiscreetMode(): Boolean = prefs.getBoolean(KEY_VAULT_DISCREET, false)

    fun setVaultDiscreetMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VAULT_DISCREET, enabled).apply()
    }

    private companion object {
        const val PREFS_NAME = "kumo_preferences"
        const val KEY_GRID_COLUMNS = "grid_columns"
        const val KEY_SORT_OPTION = "sort_option"
        const val KEY_SORT_ASCENDING = "sort_ascending"
        const val KEY_VAULT_BIOMETRIC = "vault_biometric_enabled"
        const val KEY_VAULT_DISCREET = "vault_discreet_mode"
        const val DEFAULT_GRID_COLUMNS = 1
    }
}
