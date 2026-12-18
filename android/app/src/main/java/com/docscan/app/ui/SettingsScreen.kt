package com.docscan.app.ui

import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material.icons.outlined.Check
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.docscan.app.AppLanguage
import com.docscan.app.AppLock
import com.docscan.app.BuildConfig
import com.docscan.app.R
import com.docscan.app.data.AppSettings
import com.docscan.app.data.ScanFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shortest password for a new backup: the file can be copied and guessed at elsewhere. */
private const val BACKUP_PASSWORD_MIN = 10

@Composable
fun SettingsScreen(settings: AppSettings, vm: AppViewModel) {
    val context = LocalContext.current
    // null: no default look chosen; then "Choose the look automatically" decides per page, or Magic while that is off.
    var filter by remember { mutableStateOf(if (settings.defaultFilterChosen) settings.defaultFilter else null) }
    var autoCrop by remember { mutableStateOf(settings.autoCrop) }
    var autoCapture by remember { mutableStateOf(settings.autoCapture) }
    var autoOcr by remember { mutableStateOf(settings.autoOcr) }
    var waitForSharp by remember { mutableStateOf(settings.waitForSharp) }
    var bookAutoTurn by remember { mutableStateOf(settings.bookAutoTurn) }
    var autoRotate by remember { mutableStateOf(settings.autoRotate) }
    var flattenCurves by remember { mutableStateOf(settings.flattenCurves) }
    var autoClean by remember { mutableStateOf(settings.autoClean) }
    var autoLook by remember { mutableStateOf(settings.autoLook) }
    var lock by remember { mutableStateOf(settings.appLock) }
    var filterMenu by remember { mutableStateOf(false) }
    var languageMenu by remember { mutableStateOf(false) }
    var showLicences by remember { mutableStateOf(false) }
    val language = remember { AppLanguage.current(context) }
    val canLock = remember { AppLock.canUse(context) }

    // Backup: ask for a password, then where to save / which file to read.
    var askPassword by remember { mutableStateOf(if (vm.takeBackup()) true else null) } // true = export, false = restore
    var pendingPassword by remember { mutableStateOf("") }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportBackup(pendingPassword, uri)
        pendingPassword = ""
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { restoreUri = uri; askPassword = false }
    }

    Column(Modifier.fillMaxSize().background(Ground)) {
        TabTitle(stringResource(R.string.settings))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 40.dp)) {
            Row(
                Modifier.padding(bottom = 16.dp).fillMaxWidth().clip(RoundedCornerShape(RadiusContainer)).background(Ink).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(Icons.Outlined.Lock, null, tint = Color.White)
                Column {
                    Text(stringResource(R.string.privacy_title), style = txt(16, FontWeight.SemiBold, Color.White))
                    Text(stringResource(R.string.privacy_body), style = txt(14, color = Color(0xFFC3CCD2)))
                }
            }
            Section(stringResource(R.string.section_scanning)) {
                Box {
                    val chosen = filter ?: if (autoLook) null else settings.defaultFilter
                    ValueRow(stringResource(R.string.default_look), if (chosen == null) stringResource(R.string.look_automatic) else filterLabel(chosen)) { filterMenu = true }
                    if (filterMenu) PickerSheet(stringResource(R.string.default_look), { filterMenu = false }) {
                        Column(Modifier.selectableGroup()) {
                            ChoiceLine(stringResource(R.string.look_automatic), chosen == null) {
                                filter = null; settings.clearDefaultFilter(); filterMenu = false
                                autoLook = true; settings.autoLook = true // "Automatic" means it
                            }
                            for (f in ScanFilter.entries) ChoiceLine(filterLabel(f), chosen == f) { filter = f; settings.defaultFilter = f; filterMenu = false }
                        }
                    }
                }
                Sep()
                ToggleRow(stringResource(R.string.auto_crop), autoCrop) { autoCrop = it; settings.autoCrop = it }
                Sep()
                ToggleRow(stringResource(R.string.auto_capture), autoCapture, sub = stringResource(if (autoCapture) R.string.auto_capture_on else R.string.auto_capture_off)) { autoCapture = it; settings.autoCapture = it }
                Sep()
                ToggleRow(stringResource(R.string.wait_for_sharp), waitForSharp, sub = stringResource(R.string.wait_for_sharp_sub)) { waitForSharp = it; settings.waitForSharp = it }
                Sep()
                ToggleRow(stringResource(R.string.book_auto_turn), bookAutoTurn, sub = stringResource(R.string.book_auto_turn_sub)) { bookAutoTurn = it; settings.bookAutoTurn = it }
            }
            Section(stringResource(R.string.section_after_photo)) {
                ToggleRow(stringResource(R.string.auto_rotate), autoRotate, sub = stringResource(R.string.auto_rotate_sub)) { autoRotate = it; settings.autoRotate = it }
                Sep()
                ToggleRow(stringResource(R.string.flatten_curves), flattenCurves, sub = stringResource(R.string.flatten_curves_sub)) { flattenCurves = it; settings.flattenCurves = it }
                Sep()
                ToggleRow(stringResource(R.string.auto_clean), autoClean, sub = stringResource(R.string.auto_clean_sub)) { autoClean = it; settings.autoClean = it }
                Sep()
                ToggleRow(stringResource(R.string.auto_look), autoLook, sub = stringResource(R.string.auto_look_sub)) { autoLook = it; settings.autoLook = it }
            }
            Section(stringResource(R.string.section_text)) {
                ValueRow(stringResource(R.string.ocr_languages), stringResource(R.string.ocr_languages_value), chevron = false)
                Sep()
                ToggleRow(stringResource(R.string.auto_ocr), autoOcr) { autoOcr = it; settings.autoOcr = it }
            }
            Section(stringResource(R.string.section_privacy)) {
                ToggleRow(stringResource(R.string.app_lock), lock, enabled = canLock || lock, sub = stringResource(if (canLock || lock) R.string.app_lock_sub else R.string.app_lock_needs_pin)) { on ->
                    // Turning it on or off needs the fingerprint or phone lock, so someone handed the open phone cannot.
                    (context as? FragmentActivity)?.let { activity ->
                        val change = { lock = on; settings.appLock = on; AppLock.protect(activity, on) }
                        if (AppLock.nothingToAsk(activity)) change() else AppLock.ask(activity, change)
                    }
                }
                Sep()
                ValueRow(stringResource(R.string.network_access), stringResource(R.string.network_never), chevron = false, valueColor = Green)
            }
            Section(stringResource(R.string.section_backup)) {
                ValueRow(stringResource(R.string.backup_export), "") { askPassword = true }
                Sep()
                ValueRow(stringResource(R.string.backup_restore), "") { openFile.launch(arrayOf("*/*")) }
            }
            Section(stringResource(R.string.section_app)) {
                Box {
                    ValueRow(stringResource(R.string.language), languageLabel(language)) { languageMenu = true }
                    if (languageMenu) PickerSheet(stringResource(R.string.language), { languageMenu = false }) {
                        Column(Modifier.selectableGroup()) {
                            for (l in AppLanguage.choices) ChoiceLine(languageLabel(l), l == language) {
                                languageMenu = false
                                (context as? Activity)?.let { AppLanguage.set(it, l) }
                            }
                        }
                    }
                }
                Sep()
                ValueRow(stringResource(R.string.licences), "") { showLicences = true }
                Sep()
                ValueRow(stringResource(R.string.version), BuildConfig.VERSION_NAME, chevron = false)
            }
        }
    }

    when (askPassword) {
        true -> PasswordSheet(confirm = true, body = stringResource(R.string.backup_password_body), onDismiss = { askPassword = null }) { pw ->
            askPassword = null
            pendingPassword = pw
            createFile.launch("DocScan-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".docscan")
        }
        false -> PasswordSheet(confirm = false, body = stringResource(R.string.restore_password_body), onDismiss = { askPassword = null }) { pw ->
            askPassword = null
            restoreUri?.let { vm.restoreBackup(pw, it) }
        }
        null -> Unit
    }
    if (showLicences) LicencesSheet { showLicences = false }
}

@Composable
private fun languageLabel(language: String) = when (language) {
    "en" -> "English"
    "ar" -> "العربية"
    else -> stringResource(R.string.language_system)
}

/** One answer in a picker sheet; the chosen one has a tick. */
@Composable
private fun ChoiceLine(label: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(RadiusElement)).selectable(on, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = txt(16, if (on) FontWeight.SemiBold else FontWeight.Normal), modifier = Modifier.weight(1f))
        if (on) Icon(Icons.Outlined.Check, null, tint = Accent)
    }
}

@Composable
private fun PasswordSheet(confirm: Boolean, body: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val error = when {
        confirm && a.isNotEmpty() && a.length < BACKUP_PASSWORD_MIN -> stringResource(R.string.backup_password_short, BACKUP_PASSWORD_MIN)
        confirm && b.isNotEmpty() && a != b -> stringResource(R.string.passwords_differ)
        else -> null
    }
    val ok = if (confirm) a.length >= BACKUP_PASSWORD_MIN && a == b else a.isNotEmpty()
    var shown by remember { mutableStateOf(false) }
    val hidden = if (shown) VisualTransformation.None else PasswordVisualTransformation()
    PickerSheet(stringResource(R.string.backup_password_title), onDismiss, buttons = {
        SheetButton(stringResource(R.string.cancel), onClick = onDismiss)
        SheetButton(stringResource(R.string.done), primary = true, enabled = ok) { onOk(a) }
    }) {
        Text(body, style = txt(14, color = Sub))
        OutlinedTextField(a, { a = it }, label = { Text(stringResource(R.string.password)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = hidden, trailingIcon = { ShowPassword(shown) { shown = !shown } }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        if (confirm) OutlinedTextField(b, { b = it }, label = { Text(stringResource(R.string.password_repeat)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = hidden, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        if (error != null) Text(error, style = txt(13, color = ErrorText), modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = txt(14, FontWeight.SemiBold, Sub), modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() })
        Group { content() }
    }
}

@Composable
private fun Sep() = Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))

@Composable
private fun ToggleRow(label: String, value: Boolean, enabled: Boolean = true, sub: String? = null, onChange: (Boolean) -> Unit) {
    // The whole row is the switch, so a screen reader says its name with its state.
    Row(
        Modifier.fillMaxWidth().toggleable(value, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 60.dp).padding(vertical = if (sub != null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = txt(16))
            if (sub != null) Text(sub, style = txt(12, color = Sub), modifier = Modifier.padding(top = 2.dp))
        }
        Switch(value, null, enabled = enabled, colors = switchColors())
    }
}

@Composable
private fun ValueRow(label: String, value: String, chevron: Boolean = true, valueColor: Color = Sub, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = txt(16), modifier = Modifier.weight(1f).padding(end = 8.dp))
        // At most half the row, so large text never squeezes the label into a column.
        Text(value, style = txt(16, color = valueColor), textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f, fill = false))
        if (chevron && onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = Control)
    }
}
