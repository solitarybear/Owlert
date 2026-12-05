package com.owlert.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.owlert.app.data.Store
import com.owlert.app.ui.ActivityScreen
import com.owlert.app.ui.CallersScreen
import com.owlert.app.ui.GroupsScreen
import com.owlert.app.ui.HomeScreen
import com.owlert.app.ui.RulesScreen
import com.owlert.app.ui.theme.OwlertTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    Store.init(this)
    enableEdgeToEdge()
    setContent { OwlertTheme { OwlertRoot() } }
  }
}

private enum class Tab(val label: String, val icon: ImageVector) {
  HOME("Home", Icons.Filled.Home),
  RULES("Rules", Icons.Filled.Settings),
  GROUPS("Groups", Icons.Filled.Face),
  CALLERS("Callers", Icons.Filled.Person),
  ACTIVITY("Activity", Icons.Filled.Notifications),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OwlertRoot() {
  val settings by Store.settings.collectAsStateWithLifecycle()
  val state by Store.state.collectAsStateWithLifecycle()
  var tab by rememberSaveable { mutableIntStateOf(0) }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    topBar = { CenterAlignedTopAppBar(title = { Text(if (tab == 0) "Owlert" else Tab.entries[tab].label) }) },
    bottomBar = {
      NavigationBar {
        Tab.entries.forEachIndexed { i, t ->
          NavigationBarItem(
            selected = tab == i,
            onClick = { tab = i },
            icon = { Icon(t.icon, contentDescription = null) },
            label = { Text(t.label) },
          )
        }
      }
    },
  ) { padding ->
    val m = Modifier.padding(padding).fillMaxSize()
    when (Tab.entries[tab]) {
      Tab.HOME -> HomeScreen(settings, state, m)
      Tab.RULES -> RulesScreen(settings, m)
      Tab.GROUPS -> GroupsScreen(state, m)
      Tab.CALLERS -> CallersScreen(settings, state, m)
      Tab.ACTIVITY -> ActivityScreen(state, m)
    }
  }
}
