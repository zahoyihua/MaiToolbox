package com.sdgb.toolbox

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.nav.AppNav
import com.sdgb.toolbox.theme.MaiToolboxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = AppStore(applicationContext)
        setContent {
            // 观察本地外观设置：改模式/配色后整棵界面立即重组
            val mode by store.themeMode.collectAsState(initial = "system")
            val seed by store.themeSeed.collectAsState(initial = "#6750A4")
            MaiToolboxTheme(mode = mode, seed = seed) {
                AppNav(store)
            }
        }
    }
}
