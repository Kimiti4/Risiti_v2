package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.ai.RisitiAiService
import com.example.data.model.LedgerEntry
import com.example.data.model.UiState
import com.example.data.model.computeCustomerBalances
import com.example.data.model.normalizeCustomerKey
import com.example.data.repository.RisitiRepository
import com.example.ui.components.CustomerPhoneDialog
import com.example.ui.components.EntryEditorDialog
import com.example.ui.components.ReceiptDetailSheet
import com.example.ui.components.ShopSettingsSheet
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.LedgerScreen
import com.example.ui.screens.SummaryScreen
import com.example.ui.screens.WhoOwesScreen
import com.example.ui.theme.RisitiTheme
import com.example.ui.viewmodel.RisitiViewModel
import com.example.util.CurrencyFormatter
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.Serializable

@Serializable
data object AssistantRoute

@Serializable
data object LedgerRoute

@Serializable
data object WhoOwesRoute

@Serializable
data object SummaryRoute

private data class NavTab(
    val label: String,
    val route: Any,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val NAV_TABS = listOf(
    NavTab(
        label = "Assistant",
        route = AssistantRoute,
        selectedIcon = Icons.AutoMirrored.Filled.Chat,
        unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
        testTag = "nav_tab_assistant"
    ),
    NavTab(
        label = "Ledger",
        route = LedgerRoute,
        selectedIcon = Icons.Default.ReceiptLong,
        unselectedIcon = Icons.Outlined.ReceiptLong,
        testTag = "nav_tab_ledger"
    ),
    NavTab(
        label = "Who Owes",
        route = WhoOwesRoute,
        selectedIcon = Icons.Default.People,
        unselectedIcon = Icons.Outlined.People,
        testTag = "nav_tab_who_owes"
    ),
    NavTab(
        label = "Summary",
        route = SummaryRoute,
        selectedIcon = Icons.Default.Assessment,
        unselectedIcon = Icons.Outlined.Assessment,
        testTag = "nav_tab_summary"
    )
)

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            RisitiTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation(widthSizeClass = windowSizeClass.widthSizeClass)
                }
            }
        }
    }
}

@Composable
fun AppNavigation(
    widthSizeClass: WindowWidthSizeClass,
    auth: FirebaseAuth = Firebase.auth
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            val defaultShopName = user.displayName?.takeIf { it.isNotBlank() }?.let { "$it's Shop" } ?: "My Shop"
            val risitiViewModel: RisitiViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        RisitiViewModel(
                            repository = RisitiRepository(db),
                            aiService = RisitiAiService(),
                            currentUserId = user.uid,
                            defaultShopName = defaultShopName
                        )
                    }
                }
            )
            RisitiMainShell(
                viewModel = risitiViewModel,
                userEmail = user.email,
                widthSizeClass = widthSizeClass,
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RisitiMainShell(
    viewModel: RisitiViewModel,
    userEmail: String?,
    widthSizeClass: WindowWidthSizeClass,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val shopState by viewModel.shopProfileState.collectAsStateWithLifecycle()
    val entriesState by viewModel.entriesState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val isProcessingAi by viewModel.isProcessingAi.collectAsStateWithLifecycle()
    val aiError by viewModel.aiError.collectAsStateWithLifecycle()
    val actionFeedback by viewModel.actionFeedback.collectAsStateWithLifecycle()
    val summaryState by viewModel.summaryGenerationState.collectAsStateWithLifecycle()
    val customerPhonesByKey by viewModel.customerPhonesByKey.collectAsStateWithLifecycle()
    val pendingDraft by viewModel.pendingDraft.collectAsStateWithLifecycle()

    val shop = (shopState as? UiState.Success)?.data
    val entries = (entriesState as? UiState.Success)?.data.orEmpty()
    val debtorsCount = remember(entries) { computeCustomerBalances(entries).size }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionFeedback) {
        actionFeedback?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionFeedback()
        }
    }

    var inspectedEntry by remember { mutableStateOf<LedgerEntry?>(null) }
    var editingEntry by remember { mutableStateOf<LedgerEntry?>(null) }
    var phoneEditingCustomerName by remember { mutableStateOf<String?>(null) }
    var showAddEntryDialog by remember { mutableStateOf(false) }
    var showShopSettings by remember { mutableStateOf(false) }

    val useNavRail = widthSizeClass != WindowWidthSizeClass.Compact

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Column {
                        Text(
                            text = shop?.shopName ?: "Risiti",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "${shop?.place ?: "Nairobi"} • ${shop?.currency ?: "KES"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showShopSettings = true },
                        modifier = Modifier.testTag("shop_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Shop settings"
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (!useNavRail) {
                NavigationBar {
                    NAV_TABS.forEach { tab ->
                        val selected = when (tab.route) {
                            is AssistantRoute -> currentDestination?.hasRoute<AssistantRoute>() == true
                            is LedgerRoute -> currentDestination?.hasRoute<LedgerRoute>() == true
                            is WhoOwesRoute -> currentDestination?.hasRoute<WhoOwesRoute>() == true
                            is SummaryRoute -> currentDestination?.hasRoute<SummaryRoute>() == true
                            else -> false
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                NavTabIcon(
                                    tab = tab,
                                    selected = selected,
                                    debtorsCount = debtorsCount
                                )
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (useNavRail) {
                NavigationRail(modifier = Modifier.fillMaxHeight()) {
                    NAV_TABS.forEach { tab ->
                        val selected = when (tab.route) {
                            is AssistantRoute -> currentDestination?.hasRoute<AssistantRoute>() == true
                            is LedgerRoute -> currentDestination?.hasRoute<LedgerRoute>() == true
                            is WhoOwesRoute -> currentDestination?.hasRoute<WhoOwesRoute>() == true
                            is SummaryRoute -> currentDestination?.hasRoute<SummaryRoute>() == true
                            else -> false
                        }
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                NavTabIcon(
                                    tab = tab,
                                    selected = selected,
                                    debtorsCount = debtorsCount
                                )
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .testTag(tab.testTag)
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = AssistantRoute
                ) {
                    composable<AssistantRoute> {
                        AssistantScreen(
                            messagesState = messagesState,
                            entries = entries,
                            shop = shop,
                            customerPhonesByKey = customerPhonesByKey,
                            pendingDraft = pendingDraft,
                            isProcessingAi = isProcessingAi,
                            aiError = aiError,
                            onDismissError = viewModel::clearAiError,
                            onSendInput = viewModel::sendBookkeepingInput,
                            onUndoEntry = viewModel::undoEntry,
                            onMarkPaid = viewModel::markEntryPaid,
                            onOpenEntryDetail = { inspectedEntry = it },
                            onNavigateToLedger = {
                                navController.navigate(LedgerRoute) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onNavigateToWhoOwes = {
                                navController.navigate(WhoOwesRoute) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onQuickLogItem = viewModel::quickLogItem,
                            onAddQuickItem = viewModel::addQuickItem,
                            onRemoveQuickItem = viewModel::removeQuickItem,
                            onConfirmDraft = viewModel::confirmPendingDraft,
                            onEditDraftSave = viewModel::confirmEditedDraft,
                            onCancelDraft = viewModel::cancelPendingDraft
                        )
                    }
                    composable<LedgerRoute> {
                        LedgerScreen(
                            entriesState = entriesState,
                            shop = shop,
                            onOpenEntryDetail = { inspectedEntry = it },
                            onAddManualClick = { showAddEntryDialog = true }
                        )
                    }
                    composable<WhoOwesRoute> {
                        WhoOwesScreen(
                            entriesState = entriesState,
                            shop = shop,
                            customerPhonesByKey = customerPhonesByKey,
                            onRecordDebtPayment = viewModel::recordDebtPayment,
                            onSaveCustomerPhone = viewModel::saveCustomerPhone,
                            onDeleteCustomerPhone = viewModel::deleteCustomerPhone
                        )
                    }
                    composable<SummaryRoute> {
                        SummaryScreen(
                            entriesState = entriesState,
                            shop = shop,
                            summaryState = summaryState,
                            onGenerateAiSummary = viewModel::generateMonthEndSummary
                        )
                    }
                }
            }
        }
    }

    inspectedEntry?.let { entry ->
        val latest = entries.firstOrNull { it.id == entry.id } ?: entry
        val customerName = latest.customerName?.takeIf { it.isNotBlank() }
        val customerPhone = customerName?.let { customerPhonesByKey[normalizeCustomerKey(it)] }
        ReceiptDetailSheet(
            entry = latest,
            shop = shop,
            customerPhone = customerPhone,
            onDismiss = { inspectedEntry = null },
            onShare = {
                val text = CurrencyFormatter.buildReceiptShareText(latest, shop)
                CurrencyFormatter.openWhatsAppOrShare(
                    context = context,
                    phoneNumber = customerPhone,
                    currency = latest.currency,
                    fallbackTitle = "Share Receipt",
                    messageText = text
                )
            },
            onMarkPaid = { method -> viewModel.markEntryPaid(latest, method) },
            onEdit = {
                inspectedEntry = null
                editingEntry = latest
            },
            onUndo = {
                viewModel.undoEntry(latest)
                inspectedEntry = null
            },
            onDelete = { viewModel.deleteEntry(latest.id) },
            onEditCustomerPhone = if (customerName != null) {
                { phoneEditingCustomerName = customerName }
            } else null
        )
    }

    phoneEditingCustomerName?.let { customerName ->
        val existingPhone = customerPhonesByKey[normalizeCustomerKey(customerName)]
        CustomerPhoneDialog(
            customerName = customerName,
            initialPhone = existingPhone,
            currency = shop?.currency ?: "KES",
            onDismiss = { phoneEditingCustomerName = null },
            onSavePhone = { phone -> viewModel.saveCustomerPhone(customerName, phone) },
            onRemovePhone = if (!existingPhone.isNullOrBlank()) {
                { viewModel.deleteCustomerPhone(customerName) }
            } else null
        )
    }

    editingEntry?.let { entry ->
        EntryEditorDialog(
            title = "Edit Entry ${CurrencyFormatter.formatReceiptNumber(entry.receiptNo)}",
            initialKind = entry.entryKind,
            initialAmountMajor = (entry.amountMinor / 100.0).toString().removeSuffix(".0"),
            initialPayment = entry.payment,
            initialCustomer = entry.customerName.orEmpty(),
            initialSummary = entry.itemsSummary,
            currency = entry.currency,
            onDismiss = { editingEntry = null },
            onConfirm = { kind, amountMajor, payment, customer, summary ->
                viewModel.updateEntry(entry.id, kind, amountMajor, payment, customer, summary)
            }
        )
    }

    if (showAddEntryDialog) {
        EntryEditorDialog(
            title = "Add Ledger Entry",
            currency = shop?.currency ?: "KES",
            onDismiss = { showAddEntryDialog = false },
            onConfirm = { kind, amountMajor, payment, customer, summary ->
                viewModel.addManualEntry(kind, amountMajor, payment, customer, summary)
            }
        )
    }

    if (showShopSettings) {
        ShopSettingsSheet(
            shop = shop,
            userEmail = userEmail,
            onDismiss = { showShopSettings = false },
            onSaveShop = viewModel::updateShopProfile,
            onSignOut = onSignOut
        )
    }
}

@Composable
private fun NavTabIcon(
    tab: NavTab,
    selected: Boolean,
    debtorsCount: Int
) {
    val iconVector = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab.route is WhoOwesRoute && debtorsCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(debtorsCount.toString())
                }
            }
        ) {
            Icon(imageVector = iconVector, contentDescription = tab.label)
        }
    } else {
        Icon(imageVector = iconVector, contentDescription = tab.label)
    }
}
