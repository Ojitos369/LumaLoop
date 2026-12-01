package com.ojitos369.lumaloop.ui.screens

import androidx.lifecycle.ViewModel
import com.ojitos369.lumaloop.preferences.SharedPreferencesManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsUiState(
        val interval: Int = 5,
        val transitionDuration: Int = 1000,
        val muteVideos: Boolean = false,
        val playbackOrder: String = "Sequential",
        val displayMode: String = "Fit",
        val swipeToChange: Boolean = false,
        val galleryColumns: Int = 3,
        val thumbnailRatio: String = "3:4",
        val tagFilterMode: SharedPreferencesManager.TagFilterMode = SharedPreferencesManager.TagFilterMode.HAS_ANY,
        val hiddenTags: Set<String> = emptySet(),
        val ignoredFilterTags: Set<String> = emptySet(),
        val autoTagEnabled: Boolean = false,
        val availableTags: Set<String> = emptySet()
)

class SettingsViewModel(private val preferencesManager: SharedPreferencesManager) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    // Reload whenever any preference changes (e.g. gallery pinch-zoom updates
    // thumbnail_ratio/gallery_columns, tag screens update hidden/available tags)
    private val prefListener =
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                loadSettings()
            }

    init {
        loadSettings()
        preferencesManager.preferences.registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onCleared() {
        preferencesManager.preferences.unregisterOnSharedPreferenceChangeListener(prefListener)
        super.onCleared()
    }

    fun refresh() = loadSettings()

    private fun loadSettings() {
        val prefs = preferencesManager.preferences

        // Read ordering from preferences (defaults to "selection")
        val orderingValue = prefs.getString("ordering", "selection") ?: "selection"
        val playbackOrderDisplay =
                when (orderingValue) {
                    "random" -> "Random"
                    else -> "Sequential"
                }

        // Read display mode from preferences (uses too_wide_images_rule key)
        val displayModeValue = prefs.getString("too_wide_images_rule", "scale_up") ?: "scale_up"
        val displayModeDisplay =
                when (displayModeValue) {
                    "scale_down" -> "Fit"
                    "scale_up", "scroll_forward", "scroll_backward" -> "Fill"
                    "stretch" -> "Stretch"
                    "center" -> "Center"
                    else -> "Fill"
                }

        _uiState.value =
                _uiState.value.copy(
                        interval = preferencesManager.secondsBetweenImages,
                        transitionDuration = preferencesManager.transitionDuration,
                        muteVideos = preferencesManager.muteVideos,
                        playbackOrder = playbackOrderDisplay,
                        displayMode = displayModeDisplay,
                        swipeToChange = preferencesManager.swipeToChange,
                        galleryColumns = prefs.getInt("gallery_columns", 3).coerceIn(2, 6),
                        thumbnailRatio = prefs.getString("thumbnail_ratio", "3:4") ?: "3:4",
                        tagFilterMode = preferencesManager.getTagFilterMode(),
                        hiddenTags = preferencesManager.getHiddenTags(),
                        ignoredFilterTags = preferencesManager.getIgnoredFilterTags(),
                        autoTagEnabled = preferencesManager.isAutoTagEnabled(),
                        availableTags = preferencesManager.allTags
                )
    }

    fun setInterval(interval: Int) {
        _uiState.value = _uiState.value.copy(interval = interval)
        preferencesManager.secondsBetweenImages = interval
    }

    fun setTransitionDuration(duration: Int) {
        _uiState.value = _uiState.value.copy(transitionDuration = duration)
        preferencesManager.transitionDuration = duration
    }

    fun setMuteVideos(muted: Boolean) {
        _uiState.value = _uiState.value.copy(muteVideos = muted)
        preferencesManager.preferences.edit().putBoolean("mute_videos", muted).apply()
    }

    fun setPlaybackOrder(order: String) {
        _uiState.value = _uiState.value.copy(playbackOrder = order)
        // Map "Random" to "random" preference value
        val value =
                when (order) {
                    "Random" -> "random"
                    else -> "selection"
                }
        preferencesManager.preferences.edit().putString("ordering", value).apply()
    }

    fun setDisplayMode(mode: String) {
        _uiState.value = _uiState.value.copy(displayMode = mode)
        val value =
                when (mode) {
                    "Fit" -> "scale_down"
                    "Fill" -> "scale_up"
                    "Stretch" -> "stretch"
                    "Center" -> "center"
                    else -> "scale_up"
                }
        preferencesManager.preferences.edit().putString("too_wide_images_rule", value).apply()
    }

    fun setSwipeToChange(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(swipeToChange = enabled)
        preferencesManager.preferences.edit().putBoolean("swipe", enabled).apply()
    }

    fun setGalleryColumns(columns: Int) {
        val clamped = columns.coerceIn(2, 6)
        _uiState.value = _uiState.value.copy(galleryColumns = clamped)
        preferencesManager.preferences.edit().putInt("gallery_columns", clamped).apply()
    }

    fun setThumbnailRatio(ratio: String) {
        _uiState.value = _uiState.value.copy(thumbnailRatio = ratio)
        preferencesManager.preferences.edit().putString("thumbnail_ratio", ratio).apply()
    }

    fun setTagFilterMode(mode: SharedPreferencesManager.TagFilterMode) {
        _uiState.value = _uiState.value.copy(tagFilterMode = mode)
        preferencesManager.setTagFilterMode(mode)
    }

    fun setHiddenTags(tags: Set<String>) {
        _uiState.value = _uiState.value.copy(hiddenTags = tags)
        preferencesManager.setHiddenTags(tags)
    }

    fun setIgnoredFilterTags(tags: Set<String>) {
        _uiState.value = _uiState.value.copy(ignoredFilterTags = tags)
        preferencesManager.setIgnoredFilterTags(tags)
    }

    fun setAutoTagEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(autoTagEnabled = enabled)
        preferencesManager.setAutoTagEnabled(enabled)
    }
}
