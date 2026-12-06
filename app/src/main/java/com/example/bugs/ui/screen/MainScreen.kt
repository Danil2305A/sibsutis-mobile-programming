package com.example.bugs.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.bugs.R
import com.example.bugs.data.repository.rememberGameSettings
import com.example.bugs.duel.DuelViewModel
import com.example.bugs.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.dsl.module

@Composable
fun MainScreen(
    mainViewModel: MainViewModel = koinViewModel(),
    duelViewModel: DuelViewModel = koinViewModel(),
) {
    val tabIcons = listOf(
        R.drawable.auth,
        R.drawable.settings,
        R.drawable.rules,
        R.drawable.authors,
        R.drawable.game,
        R.drawable.leaderboard,
        R.drawable.leaderboard, // 6: История дуэлей
        R.drawable.game,        // 7: Сетевая дуэль
    )

    val tabTitles = stringArrayResource(R.array.tabs)
    val pagerState = rememberPagerState(pageCount = { tabIcons.size })
    val scope = rememberCoroutineScope()

    val currentPlayer by mainViewModel.currentPlayer
    val gameSettings = rememberGameSettings()
    val isDuelActive = duelViewModel.uiState.isMatchActive

    val disableSwipe = pagerState.currentPage == 4 || (pagerState.currentPage == 7 && isDuelActive)

    Scaffold(
        topBar = {
            TabRow(
                selectedTabIndex = pagerState.currentPage
            ) {
                tabIcons.forEachIndexed { i, iconRes ->
                    val tabEnabled = !(i in 0..6 && isDuelActive)
                    Tab(
                        selected = pagerState.currentPage == i,
                        onClick = {
                            if (tabEnabled) {
                                scope.launch { pagerState.animateScrollToPage(i) }
                            }
                        },
                        enabled = tabEnabled,
                        icon = {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = null,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    )
                }
            }
        }
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !disableSwipe,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) { page ->
            when (page) {
                0 -> TabContentWithTitle(tabTitles[0]) {
                    RegistrationFormScreen(
                        currentPlayer = currentPlayer,
                        onCurrentPlayerChange = mainViewModel::setCurrentPlayer,
                        gameSettings = gameSettings
                    )
                }
                1 -> TabContentWithTitle(tabTitles[1]) { SettingsScreen(gameSettings) }
                2 -> TabContentWithTitle(tabTitles[2]) { RulesScreen() }
                3 -> TabContentWithTitle(tabTitles[3]) { AuthorsScreen() }
                4 -> GameScreen(gameSettings, currentPlayer)
                5 -> TabContentWithTitle(tabTitles[4]) { LeaderboardScreen() }
                6 -> TabContentWithTitle("История дуэлей") { DuelHistoryScreen() }
                7 -> TabContentWithTitle("Сетевая Дуэль") { DuelScreen(
                    duelViewModel = duelViewModel,
                    currentPlayer = currentPlayer,
                    currentSettings = gameSettings.value
                ) }
            }
        }
    }
}

@Composable
private fun TabContentWithTitle(
    title: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}
