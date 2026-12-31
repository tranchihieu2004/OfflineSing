package com.tranchihieu.offlinesing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tranchihieu.offlinesing.core.data.settings.AppearanceStore
import com.tranchihieu.offlinesing.core.data.settings.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class AppearanceViewModel @Inject constructor(store: AppearanceStore) : ViewModel() {

    /** Null until the saved choice has been read, so that no other theme is shown first. */
    val themeMode: StateFlow<ThemeMode?> =
        store.themeMode.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
