package com.binbin.seedtime.ui.nav

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.binbin.seedtime.R
import com.binbin.seedtime.ui.achievement.AchievementScreen
import com.binbin.seedtime.ui.components.NavIcon
import com.binbin.seedtime.ui.components.glass.lightBackdrop
import com.binbin.seedtime.ui.dday.DdayScreen
import com.binbin.seedtime.ui.guide.PermissionGuideScreen
import com.binbin.seedtime.ui.home.HomeScreen
import com.binbin.seedtime.ui.lockconfig.LockConfigScreen
import com.binbin.seedtime.ui.settings.SettingsScreen
import com.binbin.seedtime.ui.stats.StatsScreen
import com.binbin.seedtime.ui.subject.SubjectManageScreen
import com.binbin.seedtime.ui.task.InboxScreen
import com.binbin.seedtime.ui.task.ProjectsScreen
import com.binbin.seedtime.ui.task.TasksScreen
import com.binbin.seedtime.ui.task.WeeklyReviewScreen
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.AccentBright
import com.binbin.seedtime.ui.theme.Surface
import com.binbin.seedtime.ui.theme.TextTertiary
import com.binbin.seedtime.ui.whitelist.WhitelistPickerScreen

/**
 * 导航骨架：5 个顶级页签 + 8 个二级页。
 *
 * 页面本身不碰 NavController（见契约层约定），接线全部集中在这里：
 * 好处是「哪个页面能跳到哪」只有一处事实源，二级页的 onBack 一律是 popBackStack。
 */
private data class TopLevel(
    val route: String,
    val labelRes: Int,
    val iconKind: Int
)

private val TOP_LEVELS = listOf(
    TopLevel(Routes.HOME, R.string.nav_home, 0),
    TopLevel(Routes.STATS, R.string.nav_stats, 1),
    TopLevel(Routes.TASKS, R.string.nav_task, 2),
    TopLevel(Routes.ACHIEVEMENTS, R.string.nav_achievement, 3),
    TopLevel(Routes.SETTINGS, R.string.nav_settings, 4)
)

@Composable
fun SeedTimeNavHost(navController: NavHostController = rememberNavController()) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        // 透明底：真正的页面底是这层固定的柔光场（`lightBackdrop`）。
        // 这里若继续填 `Bg`，光场会被整块盖住，玻璃就“透”不到任何东西。
        containerColor = Color.Transparent,
        modifier = Modifier
            .fillMaxSize()
            .lightBackdrop(),
        bottomBar = {
            if (currentRoute in TOP_LEVELS.map { it.route }) {
                BottomBar(currentRoute = currentRoute, navController = navController)
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            // 只吃底部内边距（底部导航栏），顶部交给各页面自己的 statusBarsPadding：
            // 两者都加会变成双重留白，顶部会多出一条空白带。
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenSubjects = { navController.navigate(Routes.SUBJECTS) },
                    onOpenDdays = { navController.navigate(Routes.DDAYS) },
                    onOpenLockConfig = { navController.navigate(Routes.LOCK_CONFIG) }
                )
            }
            composable(Routes.STATS) { StatsScreen() }
            composable(Routes.TASKS) {
                TasksScreen(
                    onOpenInbox = { navController.navigate(Routes.INBOX) },
                    onOpenProjects = { navController.navigate(Routes.PROJECTS) },
                    onOpenReview = { navController.navigate(Routes.WEEKLY_REVIEW) }
                )
            }
            composable(Routes.ACHIEVEMENTS) {
                AchievementScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onOpenLockConfig = { navController.navigate(Routes.LOCK_CONFIG) },
                    onOpenWhitelist = { navController.navigate(Routes.WHITELIST) },
                    onOpenGuide = { navController.navigate(Routes.PERMISSION_GUIDE) }
                )
            }

            composable(Routes.SUBJECTS) {
                SubjectManageScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.DDAYS) {
                DdayScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.LOCK_CONFIG) {
                LockConfigScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.WHITELIST) {
                WhitelistPickerScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.PERMISSION_GUIDE) {
                PermissionGuideScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.INBOX) {
                InboxScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.PROJECTS) {
                ProjectsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.WEEKLY_REVIEW) {
                WeeklyReviewScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

@Composable
private fun BottomBar(currentRoute: String?, navController: NavHostController) {
    NavigationBar(containerColor = Surface) {
        TOP_LEVELS.forEach { item ->
            val selected = currentRoute == item.route
            NavigationBarItem(
                selected = selected,
                onClick = {
                    if (!selected) {
                        navController.navigate(item.route) {
                            // 页签之间切换不堆栈：回到该页签时清掉中间层
                            popUpTo(navController.graph.startDestinationId) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = { NavIcon(item.iconKind, selected) },
                label = {
                    Text(
                        text = androidx.compose.ui.res.stringResource(item.labelRes),
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Accent,
                    indicatorColor = Color.Transparent,
                    selectedTextColor = AccentBright,
                    unselectedIconColor = TextTertiary,
                    unselectedTextColor = TextTertiary
                )
            )
        }
    }
}
