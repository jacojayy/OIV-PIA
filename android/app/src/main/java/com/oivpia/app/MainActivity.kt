package com.oivpia.app

import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.oivpia.app.ui.AppRoot
import com.oivpia.app.ui.theme.OivPiaTheme
import com.oivpia.app.viewmodel.AppViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val night = resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        window.setBackgroundDrawable(
            ColorDrawable(if (night) 0xFF0D0B18.toInt() else 0xFFF4F1FB.toInt())
        )

        setContent {
            OivPiaTheme {
                val application = LocalContext.current.applicationContext as Application
                val vm: AppViewModel = viewModel(
                    factory = ViewModelProvider.AndroidViewModelFactory.getInstance(application)
                )

                val importLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri: Uri? -> if (uri != null) vm.importPackage(uri) }

                val treeLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { uri: Uri? -> if (uri != null) vm.setSafFolder(uri) }

                val allFilesLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { vm.refreshAllFilesAccess() }

                val incoming by remember {
                    mutableStateOf(intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data)
                }
                LaunchedEffect(incoming) {
                    incoming?.let { vm.importPackage(it) }
                }

                AppRoot(
                    vm = vm,
                    onImport = { importLauncher.launch(arrayOf("*/*")) },
                    onPickTree = { treeLauncher.launch(null) },
                    onRequestAllFiles = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val appIntent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:$packageName"),
                            )
                            runCatching { allFilesLauncher.launch(appIntent) }.onFailure {
                                allFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                            }
                        }
                    },
                )
            }
        }
    }
}
