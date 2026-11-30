package com.ojitos369.lumaloop.ui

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.statusBarsPadding
import com.ojitos369.lumaloop.ui.theme.BotleryMetrics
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
    val items = listOfNotNull(
        NavigationDestination.Gallery,
        NavigationDestination.Tags,
        NavigationDestination.Preview,
        NavigationDestination.Watch.takeIf { WatchRepo.isEnabled(activity) },
        NavigationDestination.Settings
    )
    val pagerState = rememberPagerState(initialPage = 0) { items.size }
    var pagerLocked by remember { mutableStateOf(false) }
    var showPageIndicator by remember { mutableStateOf(false) }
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
        HorizontalPager(
            state = pagerState,
            beyondBoundsPageCount = 1,
            pageSpacing = BotleryMetrics.PageSpacing,
            userScrollEnabled = !pagerLocked,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (items[page]) {
                NavigationDestination.Gallery -> GalleryScreen(
                    sharedUris = sharedUris,
                    activity = activity,
                    onGestureLockChanged = { pagerLocked = it }
                )
                NavigationDestination.Tags -> TagCatalogScreen()
                NavigationDestination.Preview -> PreviewScreen()
                NavigationDestination.Watch -> GalleryScreen(
                    activity = activity,
                    albumName = MediaStoreHelper.WATCH_ALBUM_NAME,
                    isWatch = true,
                    onGestureLockChanged = { pagerLocked = it }
                )
                NavigationDestination.Settings -> SettingsScreen()
            }
        }

        AnimatedVisibility(
            visible = showPageIndicator,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.indices.forEach { index ->
                    Box(
                        Modifier
                            .size(if (index == pagerState.currentPage) 7.dp else 5.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = if (index == pagerState.currentPage) 0.72f else 0.28f
                                )
                            )
                    )
                }
            }
        }
    }
    }
}
