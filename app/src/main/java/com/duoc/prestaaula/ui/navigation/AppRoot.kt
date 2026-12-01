package com.duoc.prestaaula.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.navigation.NavType
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.duoc.prestaaula.data.local.entity.Role
import com.duoc.prestaaula.data.repository.ResourcesSync
import com.duoc.prestaaula.domain.model.UserProfile
import com.duoc.prestaaula.nativeaccess.NotificationHelper
import com.duoc.prestaaula.ui.components.appViewModel
import com.duoc.prestaaula.ui.screens.auth.LoginScreen
import com.duoc.prestaaula.ui.screens.auth.RegisterScreen
import com.duoc.prestaaula.ui.screens.equipment.CatalogoScreen
import com.duoc.prestaaula.ui.screens.equipment.DetalleRemotoScreen
import com.duoc.prestaaula.ui.screens.equipment.EquipmentDetailScreen
import com.duoc.prestaaula.ui.screens.equipment.EquipmentFormScreen
import com.duoc.prestaaula.ui.screens.equipment.EquipmentListScreen
import com.duoc.prestaaula.ui.screens.loans.LoanDetailScreen
import com.duoc.prestaaula.ui.screens.loans.LoansScreen
import com.duoc.prestaaula.ui.screens.loans.ReturnScreen
import com.duoc.prestaaula.ui.screens.profile.ProfileScreen
import com.duoc.prestaaula.ui.screens.reports.ReportsScreen
import com.duoc.prestaaula.ui.screens.reservation.ReservationScreen
import com.duoc.prestaaula.PrestaAulaApp
import com.duoc.prestaaula.viewmodel.SessionState
import com.duoc.prestaaula.viewmodel.SessionViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AppRoot() {
    val sessionVm = appViewModel { SessionViewModel(it.userRepository, it.sessionManager) }
    val state by sessionVm.state.collectAsStateWithLifecycle()
    AnimatedContent(
        targetState = state,
        contentKey = { if (it is SessionState.LoggedIn) it.user.id else it::class },
        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
        label = "root"
    ) { s ->
        when (s) {
            SessionState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            SessionState.LoggedOut -> AuthNavHost()
            is SessionState.LoggedIn -> MainScaffold(user = s.user, onLogout = sessionVm::logout)
        }
    }
}

@Composable
private fun AuthNavHost() {
    val nav = rememberNavController()
    NavHost(
        navController = nav,
        startDestination = "login",
        enterTransition = { slideInHorizontally(tween(300)) { it } + fadeIn(tween(300)) },
        exitTransition = { slideOutHorizontally(tween(300)) { -it / 3 } + fadeOut(tween(300)) },
        popEnterTransition = { slideInHorizontally(tween(300)) { -it / 3 } + fadeIn(tween(300)) },
        popExitTransition = { slideOutHorizontally(tween(300)) { it } + fadeOut(tween(300)) }
    ) {
        composable("login") { LoginScreen(onRegister = { nav.navigate("register") }) }
        composable("register") { RegisterScreen(onBack = { nav.popBackStack() }) }
    }
}

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

private fun bottomItemsFor(role: Role): List<BottomItem> {
    val equipment = BottomItem(Routes.EQUIPMENT, "Equipos", Icons.Default.Inventory2)
    val profile = BottomItem(Routes.PROFILE, "Perfil", Icons.Default.AccountCircle)
    return when (role) {
        Role.DOCENTE -> listOf(
            equipment,
            BottomItem(Routes.LOANS, "Mis reservas", Icons.Default.EventAvailable),
            profile
        )
        else -> listOf(
            equipment,
            BottomItem(Routes.LOANS, "Préstamos", Icons.AutoMirrored.Filled.Assignment),
            BottomItem(Routes.REPORTS, "Reportes", Icons.Default.BarChart),
            profile
        )
    }
}

@Composable
private fun MainScaffold(user: UserProfile, onLogout: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val resources = (context.applicationContext as PrestaAulaApp).container.resourcesRepository
    val sync by resources.sync.collectAsStateWithLifecycle(initialValue = ResourcesSync())
    val scope = rememberCoroutineScope()
    val nav = rememberNavController()
    val items = remember(user.role) { bottomItemsFor(user.role) }
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = items.any { it.route == currentRoute }

    LaunchedEffect(lifecycleOwner, user.id) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                resources.refresh()
                delay(5_000)
            }
        }
    }

    // Recurso nativo: permiso de notificaciones (Android 13+), se solicita al ingresar.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationHelper.canNotify(context)) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        topBar = {
            val error = sync.error
            if (error != null && currentRoute != Routes.PROFILE) {
                Surface(color = MaterialTheme.colorScheme.errorContainer) {
                    Row(Modifier.statusBarsPadding().padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (sync.snapshot == null) error else "Sin conexión. Mostrando la última copia disponible.",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = { scope.launch { resources.refresh() } }) { Text("Reintentar") }
                    }
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                NavigationBar {
                    items.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route,
                            onClick = {
                                when (item.route) {
                                    nav.currentDestination?.route -> Unit
                                    Routes.EQUIPMENT -> nav.popBackStack(
                                        route = Routes.EQUIPMENT,
                                        inclusive = false,
                                        saveState = true
                                    )
                                    else -> nav.navigate(item.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        }
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner)) {
        NavHost(
            navController = nav,
            startDestination = Routes.EQUIPMENT,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn(tween(250)) + slideInHorizontally(tween(250)) { it / 6 } },
            exitTransition = { fadeOut(tween(200)) },
            popEnterTransition = { fadeIn(tween(250)) },
            popExitTransition = { fadeOut(tween(200)) + slideOutHorizontally(tween(250)) { it / 6 } }
        ) {
            composable(Routes.EQUIPMENT) {
                EquipmentListScreen(
                    user = user,
                    onOpen = { nav.navigate(Routes.equipmentDetail(it)) },
                    onAdd = { nav.navigate(Routes.equipmentForm(0L)) },
                    onCatalogo = { nav.navigate(Routes.CATALOGO) }
                )
            }
            composable(Routes.CATALOGO) {
                CatalogoScreen({ nav.popBackStack() }, { nav.navigate(Routes.equipoRemoto(it)) })
            }
            composable(Routes.EQUIPO_REMOTO, arguments = listOf(navArgument("id") { type = NavType.IntType })) { entry ->
                DetalleRemotoScreen(requireNotNull(entry.arguments).getInt("id")) { nav.popBackStack() }
            }
            composable(Routes.LOANS) {
                LoansScreen(user = user, onOpen = { nav.navigate(Routes.loanDetail(it)) })
            }
            composable(Routes.REPORTS) { if (user.role != Role.DOCENTE) ReportsScreen() }
            composable(Routes.PROFILE) { ProfileScreen(user = user, onLogout = onLogout) }

            composable(
                Routes.EQUIPMENT_DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                EquipmentDetailScreen(
                    user = user,
                    equipmentId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onReserve = { nav.navigate(Routes.reserve(it)) },
                    onEdit = { nav.navigate(Routes.equipmentForm(it)) }
                )
            }
            composable(
                Routes.EQUIPMENT_FORM,
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                if (user.role == Role.ENCARGADO_CRA) EquipmentFormScreen(
                    equipmentId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() }
                )
            }
            composable(
                Routes.RESERVE,
                arguments = listOf(navArgument("equipmentId") { type = NavType.LongType })
            ) { entry ->
                if (user.role == Role.DOCENTE) ReservationScreen(
                    equipmentId = entry.arguments?.getLong("equipmentId") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onDone = {
                        if (nav.currentDestination?.route == Routes.RESERVE) {
                            nav.navigate(Routes.LOANS) {
                                popUpTo(nav.graph.findStartDestination().id)
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    }
                )
            }
            composable(
                Routes.LOAN_DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { entry ->
                LoanDetailScreen(
                    user = user,
                    loanId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onReturn = { nav.navigate(Routes.returnLoan(it)) }
                )
            }
            composable(
                Routes.RETURN,
                arguments = listOf(navArgument("loanId") { type = NavType.LongType })
            ) { entry ->
                if (user.role == Role.DOCENTE || user.role == Role.ENCARGADO_CRA) ReturnScreen(
                    loanId = entry.arguments?.getLong("loanId") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onFinished = { nav.popBackStack(Routes.LOANS, inclusive = false) }
                )
            }
        }
            if (sync.snapshot == null && currentRoute != Routes.PROFILE) {
                Surface(Modifier.matchParentSize()) {
                    Box(contentAlignment = Alignment.Center) {
                        if (sync.error == null) CircularProgressIndicator()
                        else Text("Conecta los servicios de PrestaAula", Modifier.padding(16.dp))
                    }
                }
            }
        }
    }
}
