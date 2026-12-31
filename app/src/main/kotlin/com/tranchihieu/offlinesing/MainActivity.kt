package com.tranchihieu.offlinesing

import android.app.ActivityManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OfflineSingTheme {
                DeviceInfoScreen()
            }
        }
    }
}

@Composable
private fun OfflineSingTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

private data class InfoRow(@StringRes val label: Int, val value: String)

@Composable
private fun DeviceInfoScreen() {
    val context = LocalContext.current
    val rows = remember {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"
        } else {
            Build.HARDWARE
        }
        listOf(
            InfoRow(R.string.info_model, "${Build.MANUFACTURER} ${Build.MODEL}"),
            InfoRow(R.string.info_android, "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"),
            InfoRow(R.string.info_chip, soc),
            InfoRow(R.string.info_abi, Build.SUPPORTED_ABIS.joinToString()),
            InfoRow(R.string.info_ram, "%.1f GB".format(memory.totalMem / BYTES_PER_GIB)),
            InfoRow(R.string.info_cores, Runtime.getRuntime().availableProcessors().toString()),
        )
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            rows.forEach { row ->
                Column {
                    Text(stringResource(row.label), style = MaterialTheme.typography.labelMedium)
                    Text(row.value, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

private const val BYTES_PER_GIB = 1024.0 * 1024.0 * 1024.0
