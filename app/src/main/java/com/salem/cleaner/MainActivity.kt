package com.salem.cleaner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.salem.cleaner.ui.AppsScreen
import com.salem.cleaner.ui.DashboardScreen
import com.salem.cleaner.ui.FilesScreen
import com.salem.cleaner.ui.WhatsAppScreen
import com.salem.cleaner.ui.theme.SalemTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SalemTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MainContent(vm)
                }
            }
        }
    }
}

@Composable
private fun MainContent(vm: MainViewModel) {
    val snackbar = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    LaunchedEffect(vm.message) {
        val m = vm.message ?: return@LaunchedEffect
        snackbar.showSnackbar(m)
        vm.message = null
    }

    val tabs = listOf(
        Triple("الرئيسية", Icons.Filled.Home, 0),
        Triple("التطبيقات", Icons.Filled.Apps, 1),
        Triple("الملفات", Icons.Filled.FolderOpen, 2),
        Triple("واتساب", Icons.Filled.Forum, 3),
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                tabs.forEach { (title, icon, index) ->
                    NavigationBarItem(
                        selected = vm.mainTab == index,
                        onClick = { vm.mainTab = index },
                        icon = { Icon(icon, contentDescription = title) },
                        label = { Text(title) },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (vm.mainTab) {
                0 -> DashboardScreen(vm)
                1 -> AppsScreen(vm)
                2 -> FilesScreen(vm)
                else -> WhatsAppScreen(vm)
            }
        }
    }
}
