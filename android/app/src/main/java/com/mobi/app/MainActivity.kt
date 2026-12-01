package com.mobi.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mobi.app.data.Session
import com.mobi.app.ui.ChatThreadScreen
import com.mobi.app.ui.ChatsScreen
import com.mobi.app.ui.DiscoverScreen
import com.mobi.app.ui.GrabberScreen
import com.mobi.app.ui.GroupInfoScreen
import com.mobi.app.ui.GroupMembersScreen
import com.mobi.app.ui.HomeScreen
import com.mobi.app.ui.LoginScreen
import com.mobi.app.ui.NovelScreen
import com.mobi.app.ui.ProfileScreen
import com.mobi.app.ui.ReaderScreen
import com.mobi.app.ui.SearchScreen
import com.mobi.app.ui.SettingsScreen
import com.mobi.app.ui.SpeedReadScreen
import com.mobi.app.ui.UserProfileScreen
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.MobiTheme
import com.mobi.app.ui.theme.WaDeep

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MobiTheme { AppRoot() }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Home", Icons.Filled.Home),
    Tab("chats", "Chats", Icons.AutoMirrored.Filled.Chat),
    Tab("grabber", "Grabber", Icons.Filled.CardGiftcard),
    Tab("profile", "Profile", Icons.Filled.Person)
)

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    var loggedIn by remember { mutableStateOf(Session.loggedIn(ctx)) }

    if (!loggedIn) {
        LoginScreen(onSuccess = { loggedIn = true })
        return
    }

    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination
    val showBar = tabs.any { tab -> current?.hierarchy?.any { it.route == tab.route } == true }

    Scaffold(
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected = current?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = WaDeep,
                                selectedTextColor = WaDeep,
                                unselectedIconColor = InkSecondary,
                                unselectedTextColor = InkSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { inner ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.padding(inner)
        ) {
            composable("home") { HomeScreen(onSearch = { nav.navigate("search") }, onOpenNovel = { nav.navigate("novel") }) }
            composable("chats") {
                ChatsScreen(
                    onOpenChat = { nav.navigate("chat") },
                    onDiscover = { nav.navigate("discover") }
                )
            }
            composable("discover") {
                DiscoverScreen(onBack = { nav.popBackStack() }, onOpenUser = { nav.navigate("userProfile") })
            }
            composable("userProfile") { UserProfileScreen(onBack = { nav.popBackStack() }) }
            composable("members") {
                GroupMembersScreen(onBack = { nav.popBackStack() }, onOpenUser = { nav.navigate("userProfile") })
            }
            composable("search") {
                SearchScreen(onBack = { nav.popBackStack() }, onOpenNovel = { nav.navigate("novel") })
            }
            composable("novel") {
                NovelScreen(
                    onBack = { nav.popBackStack() },
                    onRead = { nav.navigate("reader") },
                    onSpeed = { nav.navigate("speed") }
                )
            }
            composable("reader") { ReaderScreen(onBack = { nav.popBackStack() }) }
            composable("speed") { SpeedReadScreen(onBack = { nav.popBackStack() }) }
            composable("grabber") { GrabberScreen() }
            composable("profile") { ProfileScreen(onOpenSettings = { nav.navigate("settings") }) }
            composable("settings") {
                SettingsScreen(
                    onBack = { nav.popBackStack() },
                    onSignOut = {
                        Session.clear(ctx)
                        loggedIn = false
                    }
                )
            }
            composable("chat") {
                ChatThreadScreen(
                    onBack = { nav.popBackStack() },
                    onOpenMembers = { nav.navigate("members") },
                    onOpenInfo = { nav.navigate("groupInfo") }
                )
            }
            composable("groupInfo") {
                GroupInfoScreen(onBack = { nav.popBackStack() }, onOpenMembers = { nav.navigate("members") })
            }
        }
    }
}
