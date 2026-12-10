package com.binbin.seedtime.ui.nav

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.binbin.seedtime.R
import com.binbin.seedtime.ui.achievement.AchievementScreen
import com.binbin.seedtime.ui.components.NavIcon
import com.binbin.seedtime.ui.components.glass.lightBackdrop
import com.binbin.seedtime.ui.dday.DdayScreen
import com.binbin.seedtime.ui.guide.PermissionGuideScreen
import com.binbin.seedtime.ui.home.HomeScreen
import com.binbin.seedtime.ui.lockconfig.LockConfigScreen
import com.binbin.seedtime.ui.motion.EmphasisEasing
import com.binbin.seedtime.ui.motion.MotionSpec
import com.binbin.seedtime.ui.prism.prismReveal
import com.binbin.seedtime.ui.settings.SettingsScreen
import com.binbin.seedtime.ui.stats.StatsScreen
import com.binbin.seedtime.ui.subject.SubjectManageScreen
import com.binbin.seedtime.ui.task.InboxScreen
import com.binbin.seedtime.ui.task.ProjectsScreen
import com.binbin.seedtime.ui.task.TaskDetailScreen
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
@OptIn(ExperimentalSharedTransitionApi::class)
fun SeedTimeNavHost(navController: NavHostController = rememberNavController()) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // 详情页点了「编辑」之后，回到任务页再弹出编辑对话框：
    // 表单的接线（保存/删除/子任务）只在任务页存在，不为一个按钮复制到详情页。
    var editRequestId by remember { mutableStateOf<Long?>(null) }

    Scaffold(
        // 透明底：真正的页面底是这层固定的柔光场（`lightBackdrop`）。
        // 这里若继续填 `Bg`，光场会被整块盖住，玻璃就“透”不到任何东西。
        containerColor = Color.Transparent,
        modifier = Modifier
            .fillMaxSize()
            .lightBackdrop()
            // 棱镜开屏画在最上层（含底部导航栏），播完自己淡出
            .prismReveal(),
        bottomBar = {
            if (currentRoute in TOP_LEVELS.map { it.route }) {
                BottomBar(currentRoute = currentRoute, navController = navController)
            }
        }
    ) { innerPadding ->
        SharedTransitionLayout {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                // 只吃底部内边距（底部导航栏），顶部交给各页面自己的 statusBarsPadding：
                // 两者都加会变成双重留白，顶部会多出一条空白带。
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
                // 目的地间的淡入淡出也必须落在 0.20s 预算内：
                // navigation-compose 默认 700ms，留默认会把整个转场拖到红线以上。
                enterTransition = { fadeIn(tween(MotionSpec.EMPHASIS_DURATION_MS, easing = EmphasisEasing)) },
                exitTransition = { fadeOut(tween(MotionSpec.EMPHASIS_DURATION_MS)) },
                popEnterTransition = { fadeIn(tween(MotionSpec.EMPHASIS_DURATION_MS, easing = EmphasisEasing)) },
                popExitTransition = { fadeOut(tween(MotionSpec.EMPHASIS_DURATION_MS)) }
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
                    // 共享元素的两个作用域要递给目的地内部（见 ui/nav/SharedTransition.kt）
                    val animatedScope = this
                    CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalSharedVisibilityScope provides animatedScope
                    ) {
                        TasksScreen(
                            onOpenInbox = { navController.navigate(Routes.INBOX) },
                            onOpenProjects = { navController.navigate(Routes.PROJECTS) },
                            onOpenReview = { navController.navigate(Routes.WEEKLY_REVIEW) },
                            onOpenTask = { taskId -> navController.navigate(Routes.taskDetail(taskId)) },
                            editRequestId = editRequestId,
                            onEditRequestHandled = { editRequestId = null }
                        )
                    }
                }
                composable(
                    route = Routes.TASK_DETAIL,
                    arguments = listOf(navArgument(Routes.ARG_TASK_ID) { type = NavType.LongType })
                ) { entry ->
                    val animatedScope = this
                    CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalSharedVisibilityScope provides animatedScope
                    ) {
                        TaskDetailScreen(
                            taskId = entry.arguments?.getLong(Routes.ARG_TASK_ID) ?: 0L,
                            onBack = { navController.popBackStack() },
                            // 编辑请求交回任务页：那里已经有完整的对话框接线
                            onEdit = { id ->
                                editRequestId = id
                                navController.popBackStack()
                            }
                        )
                    }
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
