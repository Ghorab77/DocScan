package com.docscan.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.docscan.app.BuildConfig
import com.docscan.app.R
import com.docscan.app.data.AppSettings
import com.docscan.app.data.ScanFilter

const val LOCK_AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: AppSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf(settings.defaultFilter) }
    var autoOcr by remember { mutableStateOf(settings.autoOcr) }
    var lock by remember { mutableStateOf(settings.appLock) }
    var filterMenu by remember { mutableStateOf(false) }
    val canLock = remember { BiometricManager.from(context).canAuthenticate(LOCK_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Section(stringResource(R.string.section_scanning)) {
                ListItem(
                    modifier = Modifier.clickable { filterMenu = true },
                    headlineContent = { Text(stringResource(R.string.default_look)) },
                    trailingContent = {
                        Text(filterLabel(filter), color = MaterialTheme.colorScheme.primary)
                        DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                            for (f in ScanFilter.entries) DropdownMenuItem(
                                text = { Text(filterLabel(f)) },
                                onClick = { filter = f; settings.defaultFilter = f; filterMenu = false },
                            )
                        }
                    },
                )
            }
            Section(stringResource(R.string.section_text)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.auto_ocr)) },
                    trailingContent = { Switch(autoOcr, { autoOcr = it; settings.autoOcr = it }) },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.ocr_languages)) },
                    trailingContent = { Text(stringResource(R.string.ocr_languages_value), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                )
            }
            Section(stringResource(R.string.section_privacy)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.app_lock)) },
                    trailingContent = { Switch(lock, { lock = it; settings.appLock = it }, enabled = canLock || lock) },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.network_access)) },
                    trailingContent = { Text(stringResource(R.string.network_never), color = Color(0xFF16A34A)) },
                )
            }
            Section(stringResource(R.string.section_app)) {
                if (Build.VERSION.SDK_INT >= 33) ListItem(
                    modifier = Modifier.clickable {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        )
                    },
                    headlineContent = { Text(stringResource(R.string.language)) },
                    trailingContent = { Text(java.util.Locale.getDefault().displayLanguage, color = MaterialTheme.colorScheme.primary) },
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.version)) },
                    trailingContent = { Text(BuildConfig.VERSION_NAME, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                )
            }
            Text(
                stringResource(R.string.privacy_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 6.dp),
    )
    Surface(shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        Column { content() }
    }
}
