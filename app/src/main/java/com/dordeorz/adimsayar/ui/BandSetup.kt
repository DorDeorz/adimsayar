package com.dordeorz.adimsayar.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.dordeorz.adimsayar.R
import com.dordeorz.adimsayar.band.BandResult
import com.dordeorz.adimsayar.band.BandModels
import com.dordeorz.adimsayar.band.BandScanner
import com.dordeorz.adimsayar.band.FoundBand
import com.dordeorz.adimsayar.band.BandFamily
import com.dordeorz.adimsayar.band.XiaomiCloud
import com.dordeorz.adimsayar.band.ZeppCloud
import com.dordeorz.adimsayar.band.ZeppCloudDevice
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.dordeorz.adimsayar.band.XiaomiCloudDevice
import com.dordeorz.adimsayar.data.BandDirect
import com.dordeorz.adimsayar.data.ReadSource
import com.dordeorz.adimsayar.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

private const val SCAN_MS = 15_000L

@Composable
fun BandSetupScreen(actions: MainActions, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val status = remember(refresh) { BandDirect.status(context) }
    var keyText by rememberSaveable { mutableStateOf("") }
    var keyMessage by rememberSaveable { mutableStateOf<Int?>(null) }
    var addressText by rememberSaveable { mutableStateOf("") }
    var addressInvalid by rememberSaveable { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf<Int?>(null) }
    val found = remember { mutableStateListOf<FoundBand>() }
    var cloud by remember { mutableStateOf<CloudState>(CloudState.Idle) }
    var zeppEmail by rememberSaveable { mutableStateOf("") }
    var zeppPassword by remember { mutableStateOf("") }
    var zepp by remember { mutableStateOf<ZeppState>(ZeppState.Idle) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<BandResult?>(null) }
    val scanner = remember { BandScanner(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { scanner.stop() } }

    fun startScan() {
        found.clear()
        scanMessage = null
        scanning = scanner.start { band ->
            if (found.none { it.address == band.address }) found.add(band)
        }
        if (!scanning) scanMessage = R.string.band_result_bluetooth_off
    }

    fun saveCloudDevice(device: XiaomiCloudDevice): CloudState {
        BandDirect.setDevice(context, device.address, device.name)
        BandDirect.setKey(context, device.key)
        return CloudState.Message(R.string.band_cloud_done, device.name)
    }

    fun saveZeppDevice(device: ZeppCloudDevice): ZeppState {
        BandDirect.setDevice(context, device.address, null, BandFamily.Huami)
        BandDirect.setKey(context, device.key)
        return ZeppState.Message(R.string.band_cloud_done, device.address)
    }

    LaunchedEffect(scanning) {
        if (!scanning) return@LaunchedEffect
        delay(SCAN_MS)
        scanner.stop()
        scanning = false
        if (found.isEmpty()) scanMessage = R.string.band_scan_empty
    }

    val scanPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) startScan() else scanMessage = R.string.band_scan_denied
    }
    val connectPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    var adding by rememberSaveable { mutableStateOf(false) }
    var showManual by rememberSaveable { mutableStateOf(false) }
    var showKey by rememberSaveable { mutableStateOf(false) }
    val saved = remember(refresh) { BandDirect.savedBands(context) }
    val currentModel = remember(refresh) { BandDirect.model(context) }

    fun picked() {
        scanner.stop()
        scanning = false
        found.clear()
        adding = false
        testResult = null
        keyMessage = null
        refresh++
    }

    fun connect() {
        if (!BandDirect.granted(context, BandDirect.CONNECT_PERMISSIONS)) {
            connectPermission.launch(BandDirect.CONNECT_PERMISSIONS)
            return
        }
        testing = true
        testResult = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                BandDirect.sync(context.applicationContext, ReadSource.App, force = true).also {
                    Widgets.updateAll(context.applicationContext)
                }
            }
            // A watch that answered is the one to read from: no separate switch to find.
            if (result == BandResult.Ok && !BandDirect.isEnabled(context)) actions.onBandDirectChange(true)
            testing = false
            testResult = result
            refresh++
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
                }
                Text(stringResource(R.string.band_title), style = MaterialTheme.typography.titleLarge)
            }
        }
        item {
            BandCard(stringResource(R.string.band_saved_title)) {
                if (saved.isEmpty()) BandText(stringResource(R.string.band_saved_empty))
                saved.forEachIndexed { index, band ->
                    val inUse = index == 0 && status.address != null
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painterResource(deviceImage(band.model?.shape ?: BandModels.shapeOf(band.name))),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(band.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (inUse) stringResource(R.string.band_saved_in_use) else band.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (inUse) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!inUse) {
                            TextButton(onClick = {
                                BandDirect.use(context, band)
                                picked()
                            }) { Text(stringResource(R.string.band_saved_use)) }
                            IconButton(onClick = {
                                BandDirect.forget(context, band.address)
                                refresh++
                            }) {
                                Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.band_saved_forget))
                            }
                        }
                    }
                }
                if (!adding) {
                    OutlinedButton(onClick = { adding = true }) { Text(stringResource(R.string.band_add_new)) }
                }
            }
        }
        if (adding || status.address == null) {
            item {
                BandCard(stringResource(R.string.band_add_new)) {
                    BandText(stringResource(R.string.band_add_help))
                    Button(enabled = !scanning, modifier = Modifier.fillMaxWidth(), onClick = {
                        if (BandDirect.granted(context, BandDirect.SCAN_PERMISSIONS)) startScan() else scanPermission.launch(BandDirect.SCAN_PERMISSIONS)
                    }) { Text(stringResource(R.string.band_scan)) }
                    if (scanning) BandText(stringResource(R.string.band_scanning))
                    scanMessage?.let { BandText(stringResource(it)) }
                    found.forEach { band ->
                        val model = BandModels.find(band.name)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    BandDirect.setDevice(context, band.address, band.name)
                                    picked()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painterResource(deviceImage(model?.shape ?: BandModels.shapeOf(band.name))),
                                contentDescription = null,
                                modifier = Modifier.size(32.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(BandModels.displayName(band.name) ?: band.address, style = MaterialTheme.typography.bodyLarge)
                                val keyNote = stringResource(if (model?.needsKey == false) R.string.band_scan_no_key else R.string.band_scan_needs_key)
                                Text(
                                    if (model != null && !model.tested) stringResource(R.string.band_model_experimental, keyNote) else keyNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    TextButton(onClick = { showManual = !showManual }) { Text(stringResource(R.string.band_manual_toggle)) }
                    if (showManual) {
                        BandText(stringResource(R.string.band_address_help))
                        OutlinedTextField(
                            value = addressText,
                            onValueChange = { addressText = it.trim().uppercase() },
                            label = { Text(stringResource(R.string.band_address_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(enabled = addressText.isNotEmpty(), onClick = {
                            addressInvalid = !BluetoothAdapter.checkBluetoothAddress(addressText)
                            if (!addressInvalid) {
                                BandDirect.setDevice(context, addressText, null)
                                addressText = ""
                                picked()
                            }
                        }) { Text(stringResource(R.string.band_address_save)) }
                        if (addressInvalid) BandText(stringResource(R.string.band_address_invalid))
                    }
                    if (status.address != null) {
                        TextButton(onClick = {
                            scanner.stop()
                            scanning = false
                            adding = false
                        }) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }
        if (status.address != null) {
            item {
                val label = BandModels.displayName(status.name) ?: currentModel?.name ?: status.address
                BandCard(stringResource(R.string.band_current_title, label)) {
                    val needsKey = status.needsKey
                    when {
                        !needsKey -> BandText(stringResource(R.string.band_no_key_needed))
                        status.hasKey -> BandText(stringResource(R.string.band_key_ok))
                        else -> BandText(stringResource(R.string.band_needs_key))
                    }
                    if (needsKey && status.hasKey) {
                        TextButton(onClick = { showKey = !showKey }) { Text(stringResource(R.string.band_key_change)) }
                    }
                    if (needsKey && (!status.hasKey || showKey)) {
                        val huami = currentModel?.family == BandFamily.Huami
                        if (!huami) {
                            val busy = cloud is CloudState.Starting || cloud is CloudState.Waiting || cloud is CloudState.Loading
                            Button(enabled = !busy, onClick = {
                                scope.launch {
                                    cloud = CloudState.Starting
                                    val client = XiaomiCloud()
                                    val login = withContext(Dispatchers.IO) { client.startLogin() }
                                    if (login == null) {
                                        cloud = CloudState.Message(R.string.band_cloud_failed)
                                        return@launch
                                    }
                                    val qr = withContext(Dispatchers.IO) {
                                        client.qrImage(login)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                                    }
                                    cloud = CloudState.Waiting(login.loginUrl, qr)
                                    if (!withContext(Dispatchers.IO) { client.waitForLogin(login) }) {
                                        cloud = CloudState.Message(R.string.band_cloud_failed)
                                        return@launch
                                    }
                                    cloud = CloudState.Loading
                                    val devices = withContext(Dispatchers.IO) { client.devices() }
                                    val match = devices.firstOrNull { it.address.equals(status.address, ignoreCase = true) }
                                    cloud = when {
                                        match != null -> saveCloudDevice(match)
                                        devices.isEmpty() -> CloudState.Message(R.string.band_cloud_none)
                                        devices.size == 1 -> saveCloudDevice(devices.first())
                                        else -> CloudState.Devices(devices)
                                    }
                                    refresh++
                                }
                            }) { Text(stringResource(R.string.band_cloud_button)) }
                            when (val state = cloud) {
                                CloudState.Idle -> Unit
                                CloudState.Starting -> BandText(stringResource(R.string.band_cloud_waiting))
                                is CloudState.Waiting -> {
                                    BandText(stringResource(R.string.band_cloud_help))
                                    OutlinedButton(onClick = {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, state.loginUrl.toUri())) }
                                    }) { Text(stringResource(R.string.band_cloud_open)) }
                                    state.qr?.let { qr ->
                                        Image(qr, contentDescription = null, modifier = Modifier.size(180.dp))
                                        BandText(stringResource(R.string.band_cloud_qr))
                                    }
                                    BandText(stringResource(R.string.band_cloud_waiting))
                                }
                                CloudState.Loading -> BandText(stringResource(R.string.band_cloud_loading))
                                is CloudState.Devices -> state.devices.forEach { device ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                cloud = saveCloudDevice(device)
                                                refresh++
                                            }
                                            .padding(vertical = 8.dp),
                                    ) {
                                        Text(device.name, style = MaterialTheme.typography.bodyLarge)
                                        Text(device.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                is CloudState.Message -> BandText(state.arg?.let { stringResource(state.text, it) } ?: stringResource(state.text))
                            }
                        } else {
                            Text(stringResource(R.string.band_zepp_title), style = MaterialTheme.typography.bodyLarge)
                            BandText(stringResource(R.string.band_zepp_help))
                            OutlinedTextField(
                                value = zeppEmail,
                                onValueChange = { zeppEmail = it.trim() },
                                label = { Text(stringResource(R.string.band_zepp_email)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = zeppPassword,
                                onValueChange = { zeppPassword = it },
                                label = { Text(stringResource(R.string.band_zepp_password)) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                enabled = zepp != ZeppState.Loading && zeppEmail.isNotEmpty() && zeppPassword.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        zepp = ZeppState.Loading
                                        val client = ZeppCloud()
                                        val email = zeppEmail
                                        val password = zeppPassword
                                        val devices = withContext(Dispatchers.IO) { if (client.login(email, password)) client.devices() else null }
                                        zeppPassword = ""
                                        val match = devices?.firstOrNull { it.address.equals(status.address, ignoreCase = true) }
                                        zepp = when {
                                            devices == null -> ZeppState.Message(R.string.band_zepp_failed)
                                            match != null -> saveZeppDevice(match)
                                            devices.isEmpty() -> ZeppState.Message(R.string.band_cloud_none)
                                            devices.size == 1 -> saveZeppDevice(devices.first())
                                            else -> ZeppState.Devices(devices.sortedByDescending { it.active })
                                        }
                                        refresh++
                                    }
                                },
                            ) { Text(stringResource(R.string.band_zepp_button)) }
                            when (val state = zepp) {
                                ZeppState.Idle -> Unit
                                ZeppState.Loading -> BandText(stringResource(R.string.band_cloud_loading))
                                is ZeppState.Devices -> state.devices.forEach { device ->
                                    Text(
                                        device.address,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                zepp = saveZeppDevice(device)
                                                refresh++
                                            }
                                            .padding(vertical = 8.dp),
                                    )
                                }
                                is ZeppState.Message -> BandText(state.arg?.let { stringResource(state.text, it) } ?: stringResource(state.text))
                            }
                        }
                        Text(stringResource(R.string.band_key_manual), style = MaterialTheme.typography.bodyLarge)
                        if (!huami) BandText(stringResource(R.string.band_key_help))
                        OutlinedTextField(
                            value = keyText,
                            onValueChange = { keyText = it.trim() },
                            label = { Text(stringResource(R.string.band_key_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(enabled = keyText.isNotEmpty(), onClick = {
                            keyMessage = if (BandDirect.setKey(context, keyText)) R.string.band_key_saved else R.string.band_key_invalid
                            if (keyMessage == R.string.band_key_saved) {
                                keyText = ""
                                showKey = false
                            }
                            refresh++
                        }) { Text(stringResource(R.string.band_key_save)) }
                        if (keyMessage == R.string.band_key_invalid) BandText(stringResource(R.string.band_key_invalid))
                    }
                    if (keyMessage == R.string.band_key_saved) BandText(stringResource(R.string.band_key_saved))
                    Button(
                        enabled = status.ready && !testing,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        onClick = { connect() },
                    ) { Text(stringResource(R.string.band_test)) }
                    if (testing) BandText(stringResource(R.string.band_testing))
                    val result = testResult ?: status.lastResult
                    if (testResult == BandResult.Ok && status.enabled) {
                        Text(stringResource(R.string.band_connected_on), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    } else {
                        result?.let { BandText(stringResource(BandDirect.resultText(it))) }
                    }
                    if (status.lastSyncMs > 0L) {
                        val time = Instant.ofEpochMilli(status.lastSyncMs).atZone(ZoneId.systemDefault()).format(TIME_FORMAT)
                        BandText(stringResource(R.string.band_last_sync, time))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.band_enable), style = MaterialTheme.typography.bodyLarge)
                            BandText(stringResource(R.string.band_enable_hint))
                        }
                        Switch(
                            checked = status.enabled,
                            enabled = status.ready || status.enabled,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    actions.onBandDirectChange(enabled)
                                    refresh++
                                }
                            },
                        )
                    }
                }
            }
        }
        item {
            BandCard(stringResource(R.string.band_step_about)) {
                BandText(stringResource(R.string.band_about_text))
            }
        }
    }
}

private sealed interface CloudState {
    data object Idle : CloudState
    data object Starting : CloudState
    class Waiting(val loginUrl: String, val qr: ImageBitmap?) : CloudState
    data object Loading : CloudState
    class Devices(val devices: List<XiaomiCloudDevice>) : CloudState
    class Message(val text: Int, val arg: String? = null) : CloudState
}

private sealed interface ZeppState {
    data object Idle : ZeppState
    data object Loading : ZeppState
    class Devices(val devices: List<ZeppCloudDevice>) : ZeppState
    class Message(val text: Int, val arg: String? = null) : ZeppState
}

@Composable
private fun BandCard(title: String, content: @Composable () -> Unit) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun BandText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
