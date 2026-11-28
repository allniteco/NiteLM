package com.allniteco.nitelm

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.allniteco.nitelm.core.NiteViewModel
import com.allniteco.nitelm.ui.NiteApp

class MainActivity : ComponentActivity() {
    private val vm: NiteViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.decorView.isForceDarkAllowed = false
        setContent { val state by vm.state.collectAsStateWithLifecycle(); NiteApp(state,vm) }
    }
}
