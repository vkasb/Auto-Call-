package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.db.OutreachChannel
import com.example.ui.screens.CampaignRunnerScreen
import com.example.ui.screens.ContactsAndGroupsScreen
import com.example.ui.screens.ReadinessDashboardScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.VoiceStudioScreen
import com.example.ui.viewmodel.CampaignsViewModel
import com.example.ui.viewmodel.ContactsViewModel
import com.example.ui.viewmodel.ReadinessViewModel
import com.example.ui.viewmodel.ReportsViewModel
import com.example.ui.viewmodel.VoiceViewModel

object AppRoutes {
    const val ROUTE_HOME = "home"
    const val ROUTE_CONTACTS = "contacts"
    const val ROUTE_VOICE = "voice"
    const val ROUTE_CAMPAIGNS = "campaigns"
    const val ROUTE_REPORTS = "reports"
}

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TopDestinations = listOf(
    NavDestinationItem(AppRoutes.ROUTE_HOME, "Readiness", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    NavDestinationItem(AppRoutes.ROUTE_CONTACTS, "Contacts", Icons.Filled.Contacts, Icons.Outlined.Contacts),
    NavDestinationItem(AppRoutes.ROUTE_VOICE, "Voice", Icons.Filled.Mic, Icons.Outlined.Mic),
    NavDestinationItem(AppRoutes.ROUTE_CAMPAIGNS, "Campaigns", Icons.Filled.Campaign, Icons.Outlined.Campaign),
    NavDestinationItem(AppRoutes.ROUTE_REPORTS, "Reports", Icons.Filled.Assessment, Icons.Outlined.Assessment)
)

@Composable
fun AutoVoiceAppShell() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.ROUTE_HOME

    val readinessViewModel: ReadinessViewModel = viewModel()
    val contactsViewModel: ContactsViewModel = viewModel()
    val voiceViewModel: VoiceViewModel = viewModel()
    val campaignsViewModel: CampaignsViewModel = viewModel()
    val reportsViewModel: ReportsViewModel = viewModel()

    var pendingCampaignChannel by remember { mutableStateOf(OutreachChannel.CALL) }
    var pendingCampaignGroupId by remember { mutableStateOf<Long?>(null) }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    if (currentRoute != AppRoutes.ROUTE_HOME) {
        BackHandler { navigateToTab(AppRoutes.ROUTE_HOME) }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(modifier = Modifier.navigationBarsPadding()) {
                        TopDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                alwaysShowLabel = true,
                                modifier = Modifier.testTag("nav_${dest.route}")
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
                if (useRail) {
                    NavigationRail {
                        TopDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppRoutes.ROUTE_HOME,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(AppRoutes.ROUTE_HOME) {
                        ReadinessDashboardScreen(
                            viewModel = readinessViewModel,
                            onNavigateToContacts = { navigateToTab(AppRoutes.ROUTE_CONTACTS) },
                            onNavigateToVoice = { navigateToTab(AppRoutes.ROUTE_VOICE) },
                            onNavigateToCampaigns = { ch ->
                                pendingCampaignChannel = ch
                                navigateToTab(AppRoutes.ROUTE_CAMPAIGNS)
                            },
                            onNavigateToReports = { navigateToTab(AppRoutes.ROUTE_REPORTS) }
                        )
                    }
                    composable(AppRoutes.ROUTE_CONTACTS) {
                        ContactsAndGroupsScreen(
                            viewModel = contactsViewModel,
                            onLaunchCampaignForGroup = { groupId ->
                                pendingCampaignGroupId = groupId
                                navigateToTab(AppRoutes.ROUTE_CAMPAIGNS)
                            }
                        )
                    }
                    composable(AppRoutes.ROUTE_VOICE) {
                        VoiceStudioScreen(viewModel = voiceViewModel)
                    }
                    composable(AppRoutes.ROUTE_CAMPAIGNS) {
                        CampaignRunnerScreen(
                            viewModel = campaignsViewModel,
                            initialChannel = pendingCampaignChannel,
                            initialGroupId = pendingCampaignGroupId,
                            onGoToContacts = { navigateToTab(AppRoutes.ROUTE_CONTACTS) },
                            onGoToVoice = { navigateToTab(AppRoutes.ROUTE_VOICE) }
                        )
                    }
                    composable(AppRoutes.ROUTE_REPORTS) {
                        ReportsScreen(viewModel = reportsViewModel)
                    }
                }
            }
        }
    }
}
