package com.ojitos369.lumaloop.ui

import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.preference.PreferenceManager
import com.ojitos369.lumaloop.ui.theme.BotleryMetrics
import com.ojitos369.lumaloop.ui.components.LocalPageIndicator
import com.ojitos369.lumaloop.ui.components.PageIndicatorDots
import com.ojitos369.lumaloop.ui.components.PageIndicatorState
import com.ojitos369.lumaloop.ui.navigation.NavigationDestination
import com.ojitos369.lumaloop.ui.screens.GalleryScreen
import com.ojitos369.lumaloop.ui.screens.PreviewScreen
import com.ojitos369.lumaloop.ui.screens.SettingsScreen
import com.ojitos369.lumaloop.ui.screens.TagCatalogScreen
import com.ojitos369.lumaloop.ui.utils.MediaStoreHelper
import com.ojitos369.lumaloop.ui.utils.WatchRepo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun MainScreen(sharedUris: List<Uri>? = null, activity: ComponentActivity) {
    // Observable: activar/desactivar "Watch" en Ajustes agrega o quita la página al momento
    var watchEnabled by remember { mutableStateOf(WatchRepo.isEnabled(activity)) }
    val items = remember(watchEnabled) {
        listOfNotNull(
            NavigationDestination.Gallery,
            NavigationDestination.Preview,
            NavigationDestination.Tags,
            NavigationDestination.Watch.takeIf { watchEnabled },
            NavigationDestination.Settings
        )
    }
    val pagerState = rememberPagerState(initialPage = 0) { items.size }
    // Página en la que estaba el usuario cuando cambió la lista, para no saltar a otra
    var keepDestination by remember { mutableStateOf<NavigationDestination?>(null) }
    val currentItems by rememberUpdatedState(items)
    DisposableEffect(activity) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "watch_enabled") {
                val enabled = WatchRepo.isEnabled(activity)
                if (enabled != watchEnabled) {
                    keepDestination = currentItems.getOrNull(pagerState.currentPage)
                    watchEnabled = enabled
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(items) {
        val target = keepDestination ?: return@LaunchedEffect
        keepDestination = null
        val index = items.indexOf(target)
        if (index >= 0 && index != pagerState.currentPage) pagerState.scrollToPage(index)
    }
    var pagerLocked by remember { mutableStateOf(false) }
    var showPageIndicator by remember { mutableStateOf(false) }
    // Páginas cuya barra "Buscar o filtrar" está expandida: ahí los puntos van abajo
    var expandedBarPages by remember { mutableStateOf(emptySet<Int>()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        showPageIndicator = true
        delay(1_200)
        showPageIndicator = false
    }
    BackHandler(enabled = pagerState.currentPage != 0 && !pagerLocked) {
        scope.launch { pagerState.animateScrollToPage(0) }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalPageIndicator provides PageIndicatorState(items.size, pagerState.currentPage)
        ) {
        HorizontalPager(
            state = pagerState,
            beyondBoundsPageCount = 1,
            pageSpacing = BotleryMetrics.PageSpacing,
            userScrollEnabled = !pagerLocked,
            // Clave estable por pantalla: al aparecer/desaparecer Watch no se pierde el estado (scroll)
            key = { index -> items[index].route },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (items[page]) {
                NavigationDestination.Gallery -> GalleryScreen(
                    sharedUris = sharedUris,
                    activity = activity,
                    onGestureLockChanged = { pagerLocked = it },
                    onSearchBarExpandedChange = { expanded ->
                        expandedBarPages = if (expanded) expandedBarPages + page else expandedBarPages - page
                    }
                )
                NavigationDestination.Tags -> TagCatalogScreen(
                    onSearchBarExpandedChange = { expanded ->
                        expandedBarPages = if (expanded) expandedBarPages + page else expandedBarPages - page
                    }
                )
                NavigationDestination.Preview -> PreviewScreen()
                NavigationDestination.Watch -> GalleryScreen(
                    activity = activity,
                    albumName = MediaStoreHelper.WATCH_ALBUM_NAME,
                    isWatch = true,
                    onGestureLockChanged = { pagerLocked = it },
                    onSearchBarExpandedChange = { expanded ->
                        expandedBarPages = if (expanded) expandedBarPages + page else expandedBarPages - page
                    }
                )
                NavigationDestination.Settings -> SettingsScreen()
            }
        }
        }

        AnimatedVisibility(
            visible = showPageIndicator && pagerState.currentPage !in expandedBarPages,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
        ) {
            PageIndicatorDots(count = items.size, current = pagerState.currentPage)
        }
    }
    }
}
