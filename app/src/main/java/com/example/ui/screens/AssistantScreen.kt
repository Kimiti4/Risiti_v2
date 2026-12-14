package com.example.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.ChatMessage
import com.example.data.model.EntryKind
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentMethod
import com.example.data.model.PendingChatDraft
import com.example.data.model.QuickItem
import com.example.data.model.ShopProfile
import com.example.data.model.UiState
import com.example.data.model.computeCustomerBalances
import com.example.data.model.normalizeCustomerKey
import com.example.ui.components.CleanReceiptCard
import com.example.ui.components.EntryEditorDialog
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.IncomingBubbleDark
import com.example.ui.theme.IncomingBubbleLight
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.OutgoingBubbleDark
import com.example.ui.theme.OutgoingBubbleLight
import com.example.ui.theme.WhatsAppChatBg
import com.example.util.CurrencyFormatter
import com.example.util.VoiceRecorder
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(
    messagesState: UiState<List<ChatMessage>>,
    entries: List<LedgerEntry>,
    shop: ShopProfile?,
    customerPhonesByKey: Map<String, String>,
    pendingDraft: PendingChatDraft?,
    isProcessingAi: Boolean,
    aiError: String?,
    onDismissError: () -> Unit,
    onSendInput: (String, ByteArray?, Long?, Bitmap?) -> Unit,
    onUndoEntry: (LedgerEntry) -> Unit,
    onMarkPaid: (LedgerEntry, PaymentMethod) -> Unit,
    onOpenEntryDetail: (LedgerEntry) -> Unit,
    onNavigateToLedger: () -> Unit,
    onNavigateToWhoOwes: () -> Unit,
    onQuickLogItem: (QuickItem) -> Unit,
    onAddQuickItem: (String, Double, PaymentMethod) -> Unit,
    onRemoveQuickItem: (String) -> Unit,
    onConfirmDraft: (PendingChatDraft) -> Unit,
    onEditDraftSave: (PendingChatDraft, EntryKind, Double, PaymentMethod, String?, String) -> Unit,
    onCancelDraft: () -> Unit
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val chatBg = if (isDark) DarkBackground else WhatsAppChatBg

    var inputText by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }
    var permissionDeniedNote by remember { mutableStateOf(false) }
    var cameraUnavailableNote by remember { mutableStateOf(false) }
    var showQuickItemsDialog by remember { mutableStateOf(false) }
    var editingDraft by remember { mutableStateOf<PendingChatDraft?>(null) }

    val voiceRecorder = remember(context) { VoiceRecorder(context.applicationContext) }
    DisposableEffect(Unit) {
        onDispose { voiceRecorder.stopAndDiscard() }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0L
            while (isRecording) {
                delay(1000L)
                recordingSeconds += 1L
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            cameraUnavailableNote = false
            attachedBitmap = loadScaledBitmap(context, uri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            cameraUnavailableNote = false
            pendingCaptureUri?.let { uri ->
                attachedBitmap = loadScaledBitmap(context, uri)
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedNote = false
            if (voiceRecorder.startRecording()) {
                isRecording = true
            }
        } else {
            permissionDeniedNote = true
        }
    }

    val entriesById = remember(entries) { entries.associateBy { it.id } }
    val currency = shop?.currency ?: "KES"
    val todaySummary = remember(entries) {
        val nowCal = Calendar.getInstance()
        val currentYear = nowCal.get(Calendar.YEAR)
        val currentDay = nowCal.get(Calendar.DAY_OF_YEAR)
        val activeToday = entries.filter { entry ->
            if (!entry.isActive) return@filter false
            val date = entry.createdAt?.toDate() ?: return@filter false
            val cal = Calendar.getInstance().apply { time = date }
            cal.get(Calendar.YEAR) == currentYear && cal.get(Calendar.DAY_OF_YEAR) == currentDay
        }
        val salesMinor = activeToday
            .filter { it.entryKind == EntryKind.SALE }
            .sumOf { it.amountMinor }
        val expensesMinor = activeToday
            .filter { it.entryKind == EntryKind.EXPENSE }
            .sumOf { it.amountMinor }
        val balances = computeCustomerBalances(entries)
        Triple(salesMinor, expensesMinor, balances)
    }
    val quickItems = remember(shop?.quickItems) {
        shop?.quickItems.orEmpty().mapNotNull { QuickItem.parse(it) }
    }
    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(messages.size, isProcessingAi) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(chatBg)
    ) {
        StickyTodayStrip(
            salesMinor = todaySummary.first,
            expensesMinor = todaySummary.second,
            debtorsCount = todaySummary.third.size,
            owedMinor = todaySummary.third.sumOf { it.owedMinor },
            currency = currency,
            onLedgerClick = onNavigateToLedger,
            onWhoOwesClick = onNavigateToWhoOwes
        )

        AnimatedVisibility(visible = aiError != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = aiError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissError) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Dismiss error",
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = permissionDeniedNote) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Microphone permission is needed to record voice notes. You can still type or attach receipt photos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { permissionDeniedNote = false }) {
                        Icon(Icons.Default.Close, contentDescription = "Close notice")
                    }
                }
            }
        }

        AnimatedVisibility(visible = cameraUnavailableNote) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "No camera app was found on this device. You can still pick a receipt photo from your gallery.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { cameraUnavailableNote = false }) {
                        Icon(Icons.Default.Close, contentDescription = "Close notice")
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (messagesState) {
                is UiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is UiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    ) {
                        Text(
                            text = messagesState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                is UiState.Success -> {
                    if (messages.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .widthIn(max = 520.dp)
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isDark) IncomingBubbleDark else IncomingBubbleLight,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Karibu, ${shop?.shopName ?: "Shopkeeper"}!",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Type a sale, expense, or credit payment—or tap the mic for a voice note or photo icon for a receipt/M-Pesa screenshot.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Try tapping an example:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val examples = listOf(
                                            "Sold 3 sacks of flour to Mama Njeri, 4,500 M-Pesa",
                                            "Mama Otis took sugar 650 credit",
                                            "Bought cooking oil stock 2,800 cash",
                                            "Who owes me?"
                                        )
                                        examples.forEach { sample ->
                                            AssistChip(
                                                onClick = { onSendInput(sample, null, null, null) },
                                                label = { Text(sample, style = MaterialTheme.typography.labelMedium) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                val isUser = msg.sender == "user"
                                val linkedEntry = msg.linkedEntryId?.let { entriesById[it] }
                                val linkedPhone = linkedEntry?.customerName
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let { customerPhonesByKey[normalizeCustomerKey(it)] }
                                val activeDraft = if (pendingDraft?.botMessageId == msg.id) pendingDraft else null
                                ChatBubbleRow(
                                    message = msg,
                                    isUser = isUser,
                                    linkedEntry = linkedEntry,
                                    pendingDraft = activeDraft,
                                    hasWhatsAppNumber = !linkedPhone.isNullOrBlank(),
                                    shop = shop,
                                    isDark = isDark,
                                    onShareEntry = { entry ->
                                        val receiptText = CurrencyFormatter.buildReceiptShareText(entry, shop)
                                        CurrencyFormatter.openWhatsAppOrShare(
                                            context = context,
                                            phoneNumber = linkedPhone,
                                            currency = entry.currency,
                                            fallbackTitle = "Share Receipt",
                                            messageText = receiptText
                                        )
                                    },
                                    onUndoEntry = onUndoEntry,
                                    onMarkPaid = { entry -> onMarkPaid(entry, PaymentMethod.MPESA) },
                                    onOpenEntryDetail = onOpenEntryDetail,
                                    onConfirmDraft = { activeDraft?.let(onConfirmDraft) },
                                    onEditDraft = { activeDraft?.let { editingDraft = it } },
                                    onCancelDraft = onCancelDraft
                                )
                            }
                            if (isProcessingAi) {
                                item(key = "typing_indicator") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Start
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (isDark) IncomingBubbleDark else IncomingBubbleLight
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp
                                                )
                                                Text(
                                                    text = "Risiti is logging...",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Composer bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                AnimatedVisibility(visible = attachedBitmap != null) {
                    attachedBitmap?.let { bmp ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Attached receipt preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Receipt photo attached",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { attachedBitmap = null }) {
                                Icon(Icons.Default.Close, contentDescription = "Remove photo")
                            }
                        }
                    }
                }

                if (isRecording) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.GraphicEq,
                                contentDescription = "Recording audio",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Recording voice note (${recordingSeconds}s)...",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = {
                                    isRecording = false
                                    voiceRecorder.stopAndDiscard()
                                }
                            ) {
                                Text("Cancel")
                            }
                            FilledIconButton(
                                onClick = {
                                    isRecording = false
                                    val result = voiceRecorder.stopAndReadBytes()
                                    if (result != null) {
                                        onSendInput(inputText, result.first, result.second, null)
                                        inputText = ""
                                    }
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("stop_send_voice_button")
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop and send voice note")
                            }
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(quickItems, key = { it.raw }) { item ->
                            val priceMinor = (item.priceMajor * 100.0).roundToLong()
                            val slug = item.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                            AssistChip(
                                onClick = { onQuickLogItem(item) },
                                enabled = !isProcessingAi,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Bolt,
                                        contentDescription = null,
                                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                label = {
                                    Text(
                                        text = "${item.name} • ${CurrencyFormatter.formatAmount(priceMinor, currency)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("quick_item_chip_$slug")
                            )
                        }

                        item(key = "manage_quick_items") {
                            AssistChip(
                                onClick = { showQuickItemsDialog = true },
                                enabled = !isProcessingAi,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(AssistChipDefaults.IconSize)
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (quickItems.isEmpty()) "Pin Quick Item" else "Quick Items",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                modifier = Modifier.testTag("manage_quick_items_button")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val uri = createReceiptCaptureUri(context)
                                if (uri != null) {
                                    pendingCaptureUri = uri
                                    try {
                                        takePictureLauncher.launch(uri)
                                    } catch (_: ActivityNotFoundException) {
                                        cameraUnavailableNote = true
                                    }
                                } else {
                                    cameraUnavailableNote = true
                                }
                            },
                            enabled = !isProcessingAi,
                            modifier = Modifier.testTag("take_receipt_photo_button")
                        ) {
                            Icon(
                                Icons.Default.PhotoCamera,
                                contentDescription = "Take receipt photo",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isProcessingAi,
                            modifier = Modifier.testTag("attach_receipt_photo_button")
                        ) {
                            Icon(
                                Icons.Default.AddPhotoAlternate,
                                contentDescription = "Choose receipt photo",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    "e.g. Sold 2 bread 120 M-Pesa",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input")
                        )

                        val canSend = (inputText.isNotBlank() || attachedBitmap != null) && !isProcessingAi
                        if (canSend) {
                            FilledIconButton(
                                onClick = {
                                    val txt = inputText
                                    val bmp = attachedBitmap
                                    inputText = ""
                                    attachedBitmap = null
                                    onSendInput(txt, null, null, bmp)
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("send_message_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message")
                            }
                        } else {
                            FilledIconButton(
                                onClick = {
                                    val hasPermission = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPermission) {
                                        if (voiceRecorder.startRecording()) {
                                            isRecording = true
                                        }
                                    } else {
                                        audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                enabled = !isProcessingAi,
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("record_voice_button")
                            ) {
                                Icon(Icons.Default.Mic, contentDescription = "Record voice note")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQuickItemsDialog) {
        QuickItemsDialog(
            quickItems = quickItems,
            currency = currency,
            onDismiss = { showQuickItemsDialog = false },
            onAddQuickItem = onAddQuickItem,
            onRemoveQuickItem = onRemoveQuickItem
        )
    }

    editingDraft?.let { draft ->
        EntryEditorDialog(
            title = "Review & Edit Entry",
            initialKind = draft.kind,
            initialAmountMajor = if (draft.amountMajor > 0.0) {
                draft.amountMajor.toString().removeSuffix(".0")
            } else "",
            initialPayment = draft.paymentMethod,
            initialCustomer = draft.customerName.orEmpty(),
            initialSummary = draft.itemsSummary,
            currency = draft.currency,
            onDismiss = { editingDraft = null },
            onConfirm = { kind, amountMajor, payment, customer, summary ->
                onEditDraftSave(draft, kind, amountMajor, payment, customer, summary)
                editingDraft = null
            }
        )
    }
}

@Composable
private fun StickyTodayStrip(
    salesMinor: Long,
    expensesMinor: Long,
    debtorsCount: Int,
    owedMinor: Long,
    currency: String,
    onLedgerClick: () -> Unit,
    onWhoOwesClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            onClick = onLedgerClick,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier
                .weight(1.85f)
                .testTag("today_strip_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TodayMetricColumn(
                    label = "Today Sales",
                    value = CurrencyFormatter.formatAmount(salesMinor, currency),
                    valueColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                TodayMetricColumn(
                    label = "Expenses",
                    value = CurrencyFormatter.formatAmount(expensesMinor, currency),
                    valueColor = if (expensesMinor > 0L) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open Ledger",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Surface(
            onClick = onWhoOwesClick,
            color = if (owedMinor > 0L) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier
                .weight(1f)
                .testTag("today_strip_who_owes_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TodayMetricColumn(
                    label = if (debtorsCount > 0) "Owed ($debtorsCount)" else "Who Owes",
                    value = CurrencyFormatter.formatAmount(owedMinor, currency),
                    valueColor = if (owedMinor > 0L) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open Who Owes",
                    tint = if (owedMinor > 0L) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun TodayMetricColumn(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickItemsDialog(
    quickItems: List<QuickItem>,
    currency: String,
    onDismiss: () -> Unit,
    onAddQuickItem: (String, Double, PaymentMethod) -> Unit,
    onRemoveQuickItem: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var selectedMethod by remember { mutableStateOf(PaymentMethod.MPESA) }

    val parsedPrice = priceText.toDoubleOrNull()
    val canAdd = name.isNotBlank() && parsedPrice != null && parsedPrice > 0.0 && quickItems.size < 12

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick-Sell Items") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Pin everyday items for 1-tap logging in chat (max 12).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Item name (e.g. Milk 500ml)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_item_name_input")
                )

                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Price ($currency)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_item_price_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(PaymentMethod.MPESA, PaymentMethod.CASH, PaymentMethod.CREDIT).forEach { method ->
                        FilterChip(
                            selected = selectedMethod == method,
                            onClick = { selectedMethod = method },
                            label = { Text(method.displayLabel) },
                            modifier = Modifier.testTag("quick_item_method_${method.rawValue}")
                        )
                    }
                }

                Button(
                    onClick = {
                        val price = parsedPrice ?: return@Button
                        onAddQuickItem(name.trim(), price, selectedMethod)
                        name = ""
                        priceText = ""
                    },
                    enabled = canAdd,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_quick_item_button")
                ) {
                    Text(if (quickItems.size >= 12) "Max 12 items reached" else "Pin Quick Item")
                }

                if (quickItems.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Pinned (${quickItems.size}/12)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        quickItems.forEach { item ->
                            val minor = (item.priceMajor * 100.0).roundToLong()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${CurrencyFormatter.formatAmount(minor, currency)} • ${item.paymentMethod.displayLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveQuickItem(item.raw) },
                                    modifier = Modifier.testTag("remove_quick_item_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove ${item.name}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun ChatBubbleRow(
    message: ChatMessage,
    isUser: Boolean,
    linkedEntry: LedgerEntry?,
    pendingDraft: PendingChatDraft?,
    hasWhatsAppNumber: Boolean,
    shop: ShopProfile?,
    isDark: Boolean,
    onShareEntry: (LedgerEntry) -> Unit,
    onUndoEntry: (LedgerEntry) -> Unit,
    onMarkPaid: (LedgerEntry) -> Unit,
    onOpenEntryDetail: (LedgerEntry) -> Unit,
    onConfirmDraft: () -> Unit,
    onEditDraft: () -> Unit,
    onCancelDraft: () -> Unit
) {
    val bubbleColor = when {
        isUser && isDark -> OutgoingBubbleDark
        isUser -> OutgoingBubbleLight
        isDark -> IncomingBubbleDark
        else -> IncomingBubbleLight
    }
    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isUser) 18.dp else 4.dp,
        bottomEnd = if (isUser) 4.dp else 18.dp
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = bubbleColor,
            shape = bubbleShape,
            tonalElevation = 1.dp,
            modifier = Modifier.widthIn(max = 340.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge
                )

                if (linkedEntry != null) {
                    CleanReceiptCard(
                        entry = linkedEntry,
                        shop = shop,
                        onShare = { onShareEntry(linkedEntry) },
                        onUndo = if (linkedEntry.isActive) { { onUndoEntry(linkedEntry) } } else null,
                        onMarkPaid = if (linkedEntry.isActive && linkedEntry.payment == PaymentMethod.CREDIT) {
                            { onMarkPaid(linkedEntry) }
                        } else null,
                        onClick = { onOpenEntryDetail(linkedEntry) },
                        hasWhatsAppNumber = hasWhatsAppNumber
                    )
                }

                if (pendingDraft != null) {
                    PendingDraftConfirmationCard(
                        draft = pendingDraft,
                        onConfirm = onConfirmDraft,
                        onEdit = onEditDraft,
                        onCancel = onCancelDraft
                    )
                }

                Text(
                    text = CurrencyFormatter.formatTimestampShort(message.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

@Composable
private fun PendingDraftConfirmationCard(
    draft: PendingChatDraft,
    onConfirm: () -> Unit,
    onEdit: () -> Unit,
    onCancel: () -> Unit
) {
    val amountMinor = (draft.amountMajor * 100.0).roundToLong()
    val hasAmount = amountMinor > 0L

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)),
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_draft_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!draft.reason.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Review: ${draft.reason}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${draft.kind.displayLabel}: ${draft.itemsSummary}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val details = buildString {
                        append(draft.paymentMethod.displayLabel)
                        if (!draft.customerName.isNullOrBlank()) {
                            append(" • ${draft.customerName}")
                        }
                    }
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (hasAmount) {
                        CurrencyFormatter.formatAmount(amountMinor, draft.currency)
                    } else {
                        "${draft.currency} ?"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (hasAmount) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasAmount) {
                    Button(
                        onClick = onConfirm,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("draft_confirm_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Confirm entry", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Confirm", style = MaterialTheme.typography.labelMedium)
                    }
                }
                OutlinedButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("draft_edit_button")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit draft", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("draft_cancel_button")
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun loadScaledBitmap(context: android.content.Context, uri: Uri): Bitmap? {
    return try {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = false
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        val maxDim = 1280
        val scale = minOf(1f, maxDim.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
        if (scale < 1f) {
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else raw
    } catch (_: Exception) {
        null
    }
}

private fun createReceiptCaptureUri(context: android.content.Context): Uri? {
    return try {
        val captureDir = File(context.cacheDir, "receipt_captures").apply { mkdirs() }
        val photoFile = File.createTempFile("receipt_${System.currentTimeMillis()}_", ".jpg", captureDir)
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
    } catch (_: Exception) {
        null
    }
}
