package com.kumo.player.data.preferences

import android.content.Context
import com.kumo.player.data.model.VideoSortOption
import com.kumo.player.player.OrientationMode

class LibraryPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun getGridColumns(): Int = prefs.getInt(KEY_GRID_COLUMNS, DEFAULT_GRID_COLUMNS).coerceIn(1, 4)

    fun setGridColumns(columns: Int) {
        prefs.edit().putInt(KEY_GRID_COLUMNS, columns.coerceIn(1, 4)).apply()
    }

    fun getLibraryGridColumns(): Int =
        prefs.getInt(KEY_LIBRARY_GRID_COLUMNS, DEFAULT_LIBRARY_GRID_COLUMNS).coerceIn(1, 3)

    fun setLibraryGridColumns(columns: Int) {
        prefs.edit().putInt(KEY_LIBRARY_GRID_COLUMNS, columns.coerceIn(1, 3)).apply()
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

    fun getFavoriteVideoIds(): Set<Long> {
        val raw = prefs.getStringSet(KEY_FAVORITE_VIDEO_IDS, emptySet()).orEmpty()
        return raw.mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun setFavoriteVideoIds(ids: Set<Long>) {
        val encoded = ids.map { it.toString() }.toSet()
        prefs.edit().putStringSet(KEY_FAVORITE_VIDEO_IDS, encoded).apply()
    }

    fun getPlayerOrientationMode(): OrientationMode {
        val raw = prefs.getString(KEY_PLAYER_ORIENTATION_MODE, OrientationMode.AUTO.name)
        return runCatching { OrientationMode.valueOf(raw ?: OrientationMode.AUTO.name) }
            .getOrDefault(OrientationMode.AUTO)
    }

    fun setPlayerOrientationMode(mode: OrientationMode) {
        prefs.edit().putString(KEY_PLAYER_ORIENTATION_MODE, mode.name).apply()
    }

    private companion object {
        const val PREFS_NAME = "kumo_preferences"
        const val KEY_GRID_COLUMNS = "grid_columns"
        const val KEY_LIBRARY_GRID_COLUMNS = "library_grid_columns"
        const val KEY_SORT_OPTION = "sort_option"
        const val KEY_SORT_ASCENDING = "sort_ascending"
        const val KEY_VAULT_BIOMETRIC = "vault_biometric_enabled"
        const val KEY_VAULT_DISCREET = "vault_discreet_mode"
        const val KEY_FAVORITE_VIDEO_IDS = "favorite_video_ids"
        const val KEY_PLAYER_ORIENTATION_MODE = "player_orientation_mode"
        const val DEFAULT_GRID_COLUMNS = 1
        const val DEFAULT_LIBRARY_GRID_COLUMNS = 2
    }
}
