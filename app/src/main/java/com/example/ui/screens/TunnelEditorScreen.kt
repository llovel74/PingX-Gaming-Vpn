package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.TunnelEntity
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.MonoFontFamily
import com.example.wireguard.PeerDraft
import com.example.wireguard.TunnelDraft
import com.example.wireguard.WgConfigHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunnelEditorScreen(
    existingTunnel: TunnelEntity?,
    initialName: String?,
    initialRawConfig: String?,
    defaultDns: String,
    defaultMtu: Int,
    onSave: suspend (existingId: Long?, name: String, wgQuickConfig: String) -> Result<TunnelEntity>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = AegisTheme.semantic
    val scope = rememberCoroutineScope()

    val startDraft = remember(existingTunnel?.id, initialRawConfig) {
        val raw = initialRawConfig
        if (!raw.isNullOrBlank()) {
            val parsed = WgConfigHelper.parseConfig(raw).getOrNull()
            if (parsed != null) {
                WgConfigHelper.configToDraft(existingTunnel?.name ?: initialName.orEmpty(), parsed)
            } else {
                TunnelDraft(name = existingTunnel?.name ?: initialName.orEmpty())
            }
        } else {
            val (priv, _) = WgConfigHelper.generateKeyPair()
            TunnelDraft(
                name = initialName.orEmpty(),
                privateKey = priv,
                dnsServers = defaultDns,
                mtu = defaultMtu.toString()
            )
        }
    }

    var draft by remember { mutableStateOf(startDraft) }
    var rawMode by remember { mutableStateOf(false) }
    var rawText by remember { mutableStateOf(initialRawConfig.orEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    fun switchToRawMode() {
        val res = WgConfigHelper.draftToConfig(draft)
        if (res.isSuccess) {
            rawText = res.getOrThrow().toWgQuickString()
            errorMessage = null
        } else if (rawText.isBlank()) {
            rawText = buildString {
                appendLine("[Interface]")
                appendLine("PrivateKey = ${draft.privateKey}")
                appendLine("Address = ${draft.addresses}")
                if (draft.dnsServers.isNotBlank()) appendLine("DNS = ${draft.dnsServers}")
                if (draft.mtu.isNotBlank()) appendLine("MTU = ${draft.mtu}")
                draft.peers.forEach { p ->
                    appendLine()
                    appendLine("[Peer]")
                    appendLine("PublicKey = ${p.publicKey}")
                    if (p.presharedKey.isNotBlank()) appendLine("PresharedKey = ${p.presharedKey}")
                    if (p.endpoint.isNotBlank()) appendLine("Endpoint = ${p.endpoint}")
                    appendLine("AllowedIPs = ${p.allowedIps}")
                    if (p.persistentKeepalive.isNotBlank()) appendLine("PersistentKeepalive = ${p.persistentKeepalive}")
                }
            }
        }
        rawMode = true
    }

    fun switchToFormMode() {
        if (rawText.isNotBlank()) {
            WgConfigHelper.parseConfig(rawText).onSuccess { cfg ->
                draft = WgConfigHelper.configToDraft(draft.name, cfg)
                errorMessage = null
                rawMode = false
            }.onFailure { err ->
                errorMessage = "Fix raw config before switching: ${err.message}"
            }
        } else {
            rawMode = false
        }
    }

    fun saveNow() {
        if (isSaving) return
        val name = draft.name.trim()
        if (name.isEmpty()) {
            errorMessage = "Enter a tunnel name."
            return
        }
        val configString = if (rawMode) {
            rawText
        } else {
            val built = WgConfigHelper.draftToConfig(draft)
            if (built.isFailure) {
                errorMessage = built.exceptionOrNull()?.message
                return
            }
            built.getOrThrow().toWgQuickString()
        }

        isSaving = true
        errorMessage = null
        scope.launch {
            val result = onSave(existingTunnel?.id, name, configString)
            isSaving = false
            result.onSuccess { onBack() }
                .onFailure { err -> errorMessage = err.message ?: "Failed to save tunnel." }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (existingTunnel != null) "Edit Tunnel" else "New Tunnel",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("editor_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { saveNow() },
                        enabled = !isSaving,
                        modifier = Modifier.testTag("editor_save_button")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !rawMode,
                            onClick = { if (rawMode) switchToFormMode() },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        ) {
                            Text("Form Editor")
                        }
                        SegmentedButton(
                            selected = rawMode,
                            onClick = { if (!rawMode) switchToRawMode() },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = { Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        ) {
                            Text("wg-quick Raw")
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = semantic.errorContainer,
                            border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.error,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = { draft = draft.copy(name = it) },
                        label = { Text("Tunnel Name") },
                        placeholder = { Text("home-gateway, office-wg, etc.") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_name_input")
                    )
                }

                if (rawMode) {
                    item {
                        SectionHeader("Raw WireGuard Configuration")
                        OutlinedTextField(
                            value = rawText,
                            onValueChange = { rawText = it },
                            placeholder = {
                                Text("[Interface]\nPrivateKey = ...\nAddress = 10.0.0.2/32\nDNS = 1.1.1.1\n\n[Peer]\nPublicKey = ...\nEndpoint = vpn.example.com:51820\nAllowedIPs = 0.0.0.0/0, ::/0")
                            },
                            minLines = 14,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("editor_raw_config_input")
                        )
                    }
                } else {
                    item {
                        SectionHeader(
                            title = "Interface",
                            trailing = {
                                TextButton(
                                    onClick = {
                                        val (priv, _) = WgConfigHelper.generateKeyPair()
                                        draft = draft.copy(privateKey = priv)
                                    },
                                    modifier = Modifier.testTag("editor_generate_keypair_button")
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Generate Keypair")
                                }
                            }
                        )
                        GlassSurfaceCard {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = draft.privateKey,
                                    onValueChange = { draft = draft.copy(privateKey = it) },
                                    label = { Text("PrivateKey (Curve25519 Base64)") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (draft.derivedPublicKey.isNotEmpty()) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(
                                                "Derived PublicKey (share with server)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.connected
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                draft.derivedPublicKey,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = draft.addresses,
                                    onValueChange = { draft = draft.copy(addresses = it) },
                                    label = { Text("Addresses (CIDR)") },
                                    placeholder = { Text("10.0.0.2/32, fd00::2/128") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = draft.dnsServers,
                                        onValueChange = { draft = draft.copy(dnsServers = it) },
                                        label = { Text("DNS Servers") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        modifier = Modifier.weight(1.4f)
                                    )
                                    OutlinedTextField(
                                        value = draft.mtu,
                                        onValueChange = { draft = draft.copy(mtu = it.filter(Char::isDigit)) },
                                        label = { Text("MTU") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        modifier = Modifier.weight(0.7f)
                                    )
                                }
                                OutlinedTextField(
                                    value = draft.excludedApps,
                                    onValueChange = { draft = draft.copy(excludedApps = it) },
                                    label = { Text("Excluded Apps (optional package names)") },
                                    placeholder = { Text("com.example.lanapp, ...") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    item {
                        SectionHeader(
                            title = "Peers (${draft.peers.size})",
                            trailing = {
                                TextButton(
                                    onClick = { draft = draft.copy(peers = draft.peers + PeerDraft()) }
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add Peer")
                                }
                            }
                        )
                    }

                    itemsIndexed(draft.peers, key = { _, p -> p.id }) { idx, peer ->
                        GlassSurfaceCard {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Peer ${idx + 1}", style = MaterialTheme.typography.titleMedium)
                                    if (draft.peers.size > 1) {
                                        IconButton(
                                            onClick = {
                                                draft = draft.copy(peers = draft.peers.filterNot { it.id == peer.id })
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Remove peer",
                                                tint = semantic.error
                                            )
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = peer.publicKey,
                                    onValueChange = { v ->
                                        draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(publicKey = v) else it })
                                    },
                                    label = { Text("Peer PublicKey") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = peer.endpoint,
                                    onValueChange = { v ->
                                        draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(endpoint = v) else it })
                                    },
                                    label = { Text("Endpoint (host:port)") },
                                    placeholder = { Text("vpn.example.com:51820") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = peer.allowedIps,
                                    onValueChange = { v ->
                                        draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(allowedIps = v) else it })
                                    },
                                    label = { Text("AllowedIPs") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = peer.allowedIps.trim() == "0.0.0.0/0, ::/0",
                                        onClick = {
                                            draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(allowedIps = "0.0.0.0/0, ::/0") else it })
                                        },
                                        label = { Text("Full Tunnel") }
                                    )
                                    FilterChip(
                                        selected = peer.allowedIps.trim() == "0.0.0.0/0",
                                        onClick = {
                                            draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(allowedIps = "0.0.0.0/0") else it })
                                        },
                                        label = { Text("IPv4 Only") }
                                    )
                                    FilterChip(
                                        selected = peer.allowedIps.trim() == "10.0.0.0/8, 192.168.0.0/16",
                                        onClick = {
                                            draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(allowedIps = "10.0.0.0/8, 192.168.0.0/16") else it })
                                        },
                                        label = { Text("LAN Split") }
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = peer.presharedKey,
                                        onValueChange = { v ->
                                            draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(presharedKey = v) else it })
                                        },
                                        label = { Text("PresharedKey (optional)") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            val psk = WgConfigHelper.generatePresharedKey()
                                            draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(presharedKey = psk) else it })
                                        }
                                    ) {
                                        Text("Gen PSK")
                                    }
                                }
                                OutlinedTextField(
                                    value = peer.persistentKeepalive,
                                    onValueChange = { v ->
                                        draft = draft.copy(peers = draft.peers.map { if (it.id == peer.id) it.copy(persistentKeepalive = v.filter(Char::isDigit)) else it })
                                    },
                                    label = { Text("PersistentKeepalive (seconds)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(36.dp)) }
            }
        }
    }
}
