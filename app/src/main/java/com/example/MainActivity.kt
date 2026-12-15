package com.example

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.ui.platform.LocalContext
import com.example.data.ai.GeminiExamGenerator
import com.example.data.ai.buildAppCheckDiagnosticMessage
import com.example.data.ai.configureAppCheck
import com.example.data.ai.verifyAppCheckBeforeAiCall
import com.example.data.local.CbtDatabase
import com.example.data.local.StudentProfileEntity
import com.example.data.repository.CbtRepository
import com.example.ui.screens.CbtExamScreen
import com.example.ui.screens.ExamConfigScreen
import com.example.ui.screens.ExamResultScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ProfileEditorScreen
import com.example.ui.theme.CerdasCbtTheme
import com.example.ui.viewmodel.CbtViewModelFactory
import com.example.ui.viewmodel.ExamConfigViewModel
import com.example.ui.viewmodel.ExamSessionViewModel
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.ProfileGateState

private const val ROUTE_HOME = "home"
private const val ROUTE_HISTORY = "history"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_EXAM_CONFIG = "exam_config?subject={subject}&topic={topic}"
private const val ROUTE_CBT_EXAM = "cbt_exam/{sessionId}"
private const val ROUTE_EXAM_RESULT = "exam_result/{sessionId}"

private data class BottomTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check before UI, ViewModels, or any Firebase operations.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val database = CbtDatabase.getInstance(applicationContext)
        val repository = CbtRepository(
            profileDao = database.studentProfileDao(),
            examDao = database.examDao(),
            geminiGenerator = GeminiExamGenerator()
        )

        setContent {
            CerdasCbtTheme {
                CerdasCbtApp(repository = repository)
            }
        }
    }
}

@Composable
private fun CerdasCbtApp(repository: CbtRepository) {
    val factory = remember(repository) { CbtViewModelFactory(repository) }
    val mainViewModel: MainViewModel = viewModel(factory = factory)
    val gateState by mainViewModel.profileGateState.collectAsStateWithLifecycle()

    when (val state = gateState) {
        is ProfileGateState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        is ProfileGateState.NeedsOnboarding -> {
            ProfileEditorScreen(
                existingProfile = null,
                isOnboarding = true,
                onSaveProfile = { name, level, grade, major, subjects, difficulty ->
                    mainViewModel.saveProfile(
                        name = name,
                        educationLevel = level,
                        grade = grade,
                        vocationalMajor = major,
                        selectedSubjects = subjects,
                        preferredDifficulty = difficulty
                    )
                }
            )
        }

        is ProfileGateState.Ready -> {
            MainNavHost(
                profile = state.profile,
                repository = repository,
                mainViewModel = mainViewModel
            )
        }
    }
}

@Composable
private fun MainNavHost(
    profile: StudentProfileEntity,
    repository: CbtRepository,
    mainViewModel: MainViewModel
) {
    val navController = rememberNavController()
    val sessions by mainViewModel.allSessions.collectAsStateWithLifecycle()
    val activeSession by mainViewModel.activeSession.collectAsStateWithLifecycle()

    val tabs = remember {
        listOf(
            BottomTab(ROUTE_HOME, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
            BottomTab(ROUTE_HISTORY, R.string.nav_history, Icons.Filled.History, Icons.Outlined.History, "nav_history"),
            BottomTab(ROUTE_PROFILE, R.string.nav_profile, Icons.Filled.Person, Icons.Outlined.Person, "nav_profile")
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showTopLevelNav = currentDestination?.route in listOf(ROUTE_HOME, ROUTE_HISTORY, ROUTE_PROFILE)

    fun openExamConfig(subject: String? = null, topic: String? = null) {
        val encodedSub = Uri.encode(subject.orEmpty())
        val encodedTopic = Uri.encode(topic.orEmpty())
        navController.navigate("exam_config?subject=$encodedSub&topic=$encodedTopic")
    }

    fun openExamSession(sessionId: Long) {
        navController.navigate("cbt_exam/$sessionId") {
            launchSingleTop = true
        }
    }

    fun openExamResult(sessionId: Long) {
        navController.navigate("exam_result/$sessionId") {
            launchSingleTop = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Spacer(modifier = Modifier.weight(0.1f))
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_HOME) {
                        HomeScreen(
                            profile = profile,
                            sessions = sessions,
                            activeSession = activeSession,
                            onStartNewExam = { subject -> openExamConfig(subject = subject) },
                            onResumeExam = { id -> openExamSession(id) },
                            onOpenResult = { id -> openExamResult(id) },
                            onOpenProfile = {
                                navController.navigate(ROUTE_PROFILE) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onOpenHistory = {
                                navController.navigate(ROUTE_HISTORY) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable(ROUTE_HISTORY) {
                        HistoryScreen(
                            sessions = sessions,
                            onResumeExam = { id -> openExamSession(id) },
                            onOpenResult = { id -> openExamResult(id) },
                            onRetakeOffline = { sourceId ->
                                mainViewModel.retakeSession(sourceId) { newId ->
                                    openExamSession(newId)
                                }
                            },
                            onDeleteSession = { id -> mainViewModel.deleteSession(id) },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable(ROUTE_PROFILE) {
                        ProfileEditorScreen(
                            existingProfile = profile,
                            isOnboarding = false,
                            onSaveProfile = { name, level, grade, major, subjects, difficulty ->
                                mainViewModel.saveProfile(
                                    name = name,
                                    educationLevel = level,
                                    grade = grade,
                                    vocationalMajor = major,
                                    selectedSubjects = subjects,
                                    preferredDifficulty = difficulty
                                )
                            },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable(
                        route = ROUTE_EXAM_CONFIG,
                        arguments = listOf(
                            navArgument("subject") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument("topic") {
                                type = NavType.StringType
                                defaultValue = ""
                            }
                        )
                    ) { backStackEntry ->
                        val appContext = LocalContext.current.applicationContext
                        val configVm: ExamConfigViewModel = viewModel(
                            factory = CbtViewModelFactory(
                                repository = repository,
                                appCheckDiagnosticProvider = { raw ->
                                    buildAppCheckDiagnosticMessage(appContext, raw)
                                },
                                appCheckPreflightCheck = {
                                    verifyAppCheckBeforeAiCall(appContext)
                                }
                            )
                        )
                        val generationState by configVm.generationState.collectAsStateWithLifecycle()
                        val preSub = backStackEntry.arguments?.getString("subject")
                        val preTopic = backStackEntry.arguments?.getString("topic")

                        ExamConfigScreen(
                            profile = profile,
                            preselectedSubject = preSub,
                            preselectedTopic = preTopic,
                            generationState = generationState,
                            onGenerateExam = { subject, examType, difficulty, count, duration, topic ->
                                configVm.generateExam(
                                    profile = profile,
                                    subject = subject,
                                    examType = examType,
                                    difficulty = difficulty,
                                    questionCount = count,
                                    durationMinutes = duration,
                                    topicFocus = topic
                                )
                            },
                            onExamGenerated = { sessionId ->
                                navController.navigate("cbt_exam/$sessionId") {
                                    popUpTo(ROUTE_HOME)
                                }
                            },
                            onResetGeneration = { configVm.resetState() },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = ROUTE_CBT_EXAM,
                        arguments = listOf(
                            navArgument("sessionId") { type = NavType.LongType }
                        )
                    ) { backStackEntry ->
                        val sessionId = backStackEntry.arguments?.getLong("sessionId") ?: 0L
                        val sessionVm: ExamSessionViewModel = viewModel(
                            key = "cbt_exam_$sessionId",
                            factory = CbtViewModelFactory(repository, sessionId)
                        )
                        CbtExamScreen(
                            viewModel = sessionVm,
                            onExamFinished = { finishedId ->
                                navController.navigate("exam_result/$finishedId") {
                                    popUpTo(ROUTE_HOME)
                                }
                            },
                            onExitToHome = {
                                navController.popBackStack(ROUTE_HOME, inclusive = false)
                            }
                        )
                    }

                    composable(
                        route = ROUTE_EXAM_RESULT,
                        arguments = listOf(
                            navArgument("sessionId") { type = NavType.LongType }
                        )
                    ) { backStackEntry ->
                        val sessionId = backStackEntry.arguments?.getLong("sessionId") ?: 0L
                        val appContext = LocalContext.current.applicationContext
                        val sessionVm: ExamSessionViewModel = viewModel(
                            key = "exam_result_$sessionId",
                            factory = CbtViewModelFactory(
                                repository = repository,
                                sessionId = sessionId,
                                appCheckDiagnosticProvider = { raw ->
                                    buildAppCheckDiagnosticMessage(appContext, raw)
                                },
                                appCheckPreflightCheck = {
                                    verifyAppCheckBeforeAiCall(appContext)
                                }
                            )
                        )
                        ExamResultScreen(
                            viewModel = sessionVm,
                            onRetakeOffline = { sourceId ->
                                mainViewModel.retakeSession(sourceId) { newId ->
                                    navController.navigate("cbt_exam/$newId") {
                                        popUpTo(ROUTE_HOME)
                                    }
                                }
                            },
                            onPracticeSimilarAi = { subject, topicHint ->
                                navController.navigate(
                                    "exam_config?subject=${Uri.encode(subject)}&topic=${Uri.encode(topicHint)}"
                                ) {
                                    popUpTo(ROUTE_HOME)
                                }
                            },
                            onBackHome = {
                                navController.popBackStack(ROUTE_HOME, inclusive = false)
                            }
                        )
                    }
                }
            }
        }
    }
}
