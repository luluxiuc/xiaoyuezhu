package com.xiaoyuezhu.app.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.xiaoyuezhu.app.ui.camera.CameraScreen
import com.xiaoyuezhu.app.ui.classui.ClassDetailScreen
import com.xiaoyuezhu.app.ui.exam.ExamDetailScreen
import com.xiaoyuezhu.app.ui.grading.GradingStartScreen
import com.xiaoyuezhu.app.ui.home.HomeScreen
import com.xiaoyuezhu.app.ui.paper.PaperEditorScreen
import com.xiaoyuezhu.app.ui.scan.ScanResultScreen
import com.xiaoyuezhu.app.ui.settings.SettingsScreen
import com.xiaoyuezhu.app.ui.student.StudentImportScreen
import com.xiaoyuezhu.app.ui.theme.AppInfoSoft
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.SystemBarAppearance
import com.xiaoyuezhu.app.ui.tutorial.TutorialScreen

data class BottomNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

@Composable
fun AppNavHost() {
    val navController = rememberNavController()

    val bottomNavItems = listOf(
        BottomNavItem(Routes.HOME, "首页", Icons.Rounded.Home, Icons.Outlined.Home),
        BottomNavItem(Routes.GRADING, "批改", Icons.Rounded.CheckCircle, Icons.Outlined.CheckCircle),
        BottomNavItem(Routes.SETTINGS, "设置", Icons.Rounded.Settings, Icons.Outlined.Settings),
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route
    val showBottomBar = currentRoute in bottomNavItems.map { it.route }
    SystemBarAppearance(
        dark = currentRoute == Routes.HOME ||
            currentRoute == Routes.CAMERA_SCAN ||
            currentRoute == Routes.CAMERA_CALIBRATE
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                Surface(color = AppSurface, shadowElevation = 12.dp) {
                    NavigationBar(
                        containerColor = AppSurface,
                        tonalElevation = 0.dp
                    ) {
                        bottomNavItems.forEach { item ->
                            val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                            NavigationBarItem(
                                icon = {
                                    Icon(
                                        if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                selected = selected,
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = BrandBlue,
                                    selectedTextColor = BrandBlue,
                                    indicatorColor = AppInfoSoft,
                                    unselectedIconColor = AppInkMuted,
                                    unselectedTextColor = AppInkMuted
                                ),
                                onClick = {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onNavigateToPaperEditor = { navController.navigate(Routes.paperEditor(it)) },
                    onNavigateToClassDetail = { navController.navigate(Routes.classDetail(it)) },
                    onStartGrading = { navController.navigate(Routes.GRADING) },
                    onCalibratePaper = { navController.navigate(Routes.cameraCalibrate(it)) }
                )
            }

            composable(Routes.GRADING) {
                GradingStartScreen(
                    onStartGrading = { classId, paperId ->
                        navController.navigate(Routes.cameraScan(classId, paperId))
                    },
                    onNavigateToHome = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.HOME)
                            launchSingleTop = true
                        }
                    },
                    onNavigateToClassDetail = { navController.navigate(Routes.classDetail(it)) }
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(onNavigateToTutorial = { navController.navigate(Routes.TUTORIAL) })
            }

            composable(
                Routes.CLASS_DETAIL,
                arguments = listOf(navArgument("classId") { type = NavType.StringType })
            ) { entry ->
                ClassDetailScreen(
                    classId = entry.arguments?.getString("classId") ?: "",
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToExam = { navController.navigate(Routes.examDetail(it)) },
                    onNavigateToImport = { navController.navigate(Routes.studentImport(it)) }
                )
            }

            composable(
                Routes.STUDENT_IMPORT,
                arguments = listOf(navArgument("classId") { type = NavType.StringType })
            ) { entry ->
                StudentImportScreen(
                    classId = entry.arguments?.getString("classId") ?: "",
                    onNavigateBack = { navController.popBackStack() },
                    onImported = { navController.popBackStack() }
                )
            }

            composable(
                Routes.PAPER_EDITOR,
                arguments = listOf(navArgument("paperId") { type = NavType.StringType })
            ) { entry ->
                PaperEditorScreen(
                    paperId = entry.arguments?.getString("paperId") ?: "",
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // Calibration camera (standalone, no class needed)
            composable(
                Routes.CAMERA_CALIBRATE,
                arguments = listOf(navArgument("paperId") { type = NavType.StringType })
            ) { entry ->
                CameraScreen(
                    classId = "",
                    paperId = entry.arguments?.getString("paperId") ?: "",
                    isCalibration = true,
                    onNavigateBack = { navController.popBackStack() },
                    onCalibrated = { navController.popBackStack() },
                    onScanComplete = { _, _ -> navController.popBackStack() }
                )
            }

            // Realtime grading camera
            composable(
                Routes.CAMERA_SCAN,
                arguments = listOf(
                    navArgument("classId") { type = NavType.StringType },
                    navArgument("paperId") { type = NavType.StringType }
                )
            ) { entry ->
                CameraScreen(
                    classId = entry.arguments?.getString("classId") ?: "",
                    paperId = entry.arguments?.getString("paperId") ?: "",
                    onNavigateBack = { navController.popBackStack() },
                    onCalibrated = { navController.popBackStack() },
                    onScanComplete = { examId, studentId ->
                        navController.navigate(Routes.scanResult(examId, studentId)) {
                            popUpTo(Routes.CAMERA_SCAN) { inclusive = true }
                        }
                    }
                )
            }

            composable(
                Routes.SCAN_RESULT,
                arguments = listOf(
                    navArgument("examId") { type = NavType.StringType },
                    navArgument("studentId") { type = NavType.StringType }
                )
            ) { entry ->
                val examId = entry.arguments?.getString("examId") ?: ""
                val studentId = entry.arguments?.getString("studentId") ?: ""
                ScanResultScreen(
                    examId = examId,
                    studentId = studentId,
                    onContinueScan = { classId, paperId ->
                        navController.navigate(Routes.cameraScan(classId, paperId)) {
                            popUpTo(Routes.HOME)
                        }
                    },
                    onViewExam = { navController.navigate(Routes.examDetail(it)) },
                    onNavigateHome = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.HOME) { inclusive = true }
                        }
                    }
                )
            }

            composable(
                Routes.EXAM_DETAIL,
                arguments = listOf(navArgument("examId") { type = NavType.StringType })
            ) { entry ->
                ExamDetailScreen(
                    examId = entry.arguments?.getString("examId") ?: "",
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(Routes.TUTORIAL) {
                TutorialScreen(onDismiss = { navController.popBackStack() })
            }
        }
    }
}
