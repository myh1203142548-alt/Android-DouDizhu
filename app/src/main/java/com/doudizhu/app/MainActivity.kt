package com.doudizhu.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.doudizhu.app.game.GamePhase
import com.doudizhu.app.game.GameViewModel
import com.doudizhu.app.game.LanMode
import com.doudizhu.app.game.SavedMatchPrompt
import com.doudizhu.app.game.Screen
import com.doudizhu.app.ui.components.BackupDialog
import com.doudizhu.app.ui.components.ExitConfirmDialog
import com.doudizhu.app.ui.components.ImportPreviewDialog
import com.doudizhu.app.ui.components.RulesDialog
import com.doudizhu.app.ui.components.SavedMatchPromptDialog
import com.doudizhu.app.ui.components.SettingsDialog
import com.doudizhu.app.ui.components.SettlementDialog
import com.doudizhu.app.ui.components.StatsDialog
import com.doudizhu.app.ui.screens.GameTableScreen
import com.doudizhu.app.ui.screens.HomeScreen
import com.doudizhu.app.ui.screens.LanLobbyScreen
import com.doudizhu.app.ui.theme.DouDizhuTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()

        setContent {
            DouDizhuTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                val exportBackupLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri != null) {
                        viewModel.exportBackupToUri(uri, queryDisplayName(uri))
                    }
                }

                val importBackupLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        viewModel.importBackupFromUri(uri)
                    }
                }

                BackHandler(enabled = state.screen == Screen.TABLE || state.screen == Screen.LAN_LOBBY) {
                    when (state.screen) {
                        Screen.LAN_LOBBY -> {
                            if (state.lan.lobby != null) {
                                viewModel.leaveLanRoom(backToLobbyBrowser = true)
                            } else {
                                viewModel.closeLanLobby()
                            }
                        }
                        Screen.TABLE -> {
                            if (state.phase == GamePhase.SETTLEMENT || state.phase == GamePhase.IDLE) {
                                viewModel.exitToHome()
                            } else {
                                viewModel.setExitDialogVisible(true)
                            }
                        }
                        Screen.HOME -> Unit
                    }
                }

                when (state.screen) {
                    Screen.HOME -> HomeScreen(
                        state = state,
                        onSelectRoom = viewModel::selectRoom,
                        onStartGame = { viewModel.requestStartNewMatch() },
                        onResumeSavedMatch = viewModel::resumeSavedMatch,
                        onRequestDiscardSavedMatch = viewModel::requestDiscardSavedMatch,
                        onOpenLanLobby = viewModel::openLanLobby,
                        onOpenStats = { viewModel.setStatsDialogVisible(true) },
                        onOpenBackup = { viewModel.setBackupDialogVisible(true) },
                        onOpenRules = { viewModel.setRulesDialogVisible(true) },
                        onOpenSettings = { viewModel.setSettingsDialogVisible(true) },
                        onClaimRelief = viewModel::claimReliefBeans,
                        onDismissBackupFeedback = viewModel::clearBackupFeedback
                    )
                    Screen.LAN_LOBBY -> LanLobbyScreen(
                        state = state,
                        onBack = {
                            if (state.lan.lobby != null) {
                                viewModel.leaveLanRoom(backToLobbyBrowser = true)
                            } else {
                                viewModel.closeLanLobby()
                            }
                        },
                        onRefresh = viewModel::refreshLanNetwork,
                        onUpdateNickname = viewModel::updatePlayerNickname,
                        onCreateRoom = viewModel::createLanRoom,
                        onJoinRoom = viewModel::joinLanRoom,
                        onStartMatch = viewModel::startLanMatch,
                        onLeaveRoom = { viewModel.leaveLanRoom(backToLobbyBrowser = true) },
                        onCopyAddress = { addr ->
                            copyToClipboard(addr)
                            Toast.makeText(this@MainActivity, "已复制主机地址: $addr", Toast.LENGTH_SHORT).show()
                        }
                    )
                    Screen.TABLE -> GameTableScreen(
                        state = state,
                        onBackClick = {
                            if (state.phase == GamePhase.SETTLEMENT || state.phase == GamePhase.IDLE) {
                                viewModel.exitToHome()
                            } else {
                                viewModel.setExitDialogVisible(true)
                            }
                        },
                        onToggleCounter = viewModel::toggleCardCounter,
                        onToggleAutoPlay = viewModel::toggleAutoPlay,
                        onToggleSound = viewModel::toggleSound,
                        onOpenRules = { viewModel.setRulesDialogVisible(true) },
                        onBid = viewModel::onHumanBid,
                        onDouble = viewModel::onHumanDouble,
                        onToggleCardRange = viewModel::toggleCardSelectionRange,
                        onClearSelection = viewModel::clearSelection,
                        onHintClick = viewModel::onHintClick,
                        onPlayClick = viewModel::onHumanPlay,
                        onPassClick = viewModel::onHumanPass
                    )
                }

                val settlement = state.settlement
                if (state.phase == GamePhase.SETTLEMENT && settlement != null) {
                    SettlementDialog(
                        settlement = settlement,
                        currentBeans = state.playerStats.beans,
                        onPlayAgain = { viewModel.startNewMatch() },
                        onBackHome = viewModel::exitToHome,
                        onClaimRelief = viewModel::claimReliefBeans,
                        isLanMode = state.lan.mode != LanMode.NONE,
                        isLanHost = state.lan.mode == LanMode.HOST
                    )
                }

                if (state.showRulesDialog) {
                    RulesDialog(onDismiss = { viewModel.setRulesDialogVisible(false) })
                }

                if (state.showStatsDialog) {
                    StatsDialog(
                        stats = state.playerStats,
                        matchHistory = state.matchHistory,
                        onClaimRelief = viewModel::claimReliefBeans,
                        onResetStats = viewModel::resetStats,
                        onOpenBackup = {
                            viewModel.setStatsDialogVisible(false)
                            viewModel.setBackupDialogVisible(true)
                        },
                        onDismiss = { viewModel.setStatsDialogVisible(false) }
                    )
                }

                if (state.showBackupDialog) {
                    BackupDialog(
                        stats = state.playerStats,
                        matchHistoryCount = state.matchHistory.size,
                        metadata = state.backupMetadata,
                        feedbackMessage = state.backupFeedbackMessage,
                        feedbackIsError = state.backupFeedbackIsError,
                        onExportFile = {
                            exportBackupLauncher.launch(viewModel.buildDefaultBackupFileName())
                        },
                        onImportFile = {
                            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        onCopyTransferCode = {
                            val code = viewModel.generateTransferCode()
                            copyToClipboard(code)
                        },
                        onReadClipboardText = ::readFromClipboard,
                        onParseTransferCode = viewModel::parseTransferCodeForImport,
                        onToggleAutoBackup = viewModel::toggleAutoBackupFile,
                        onUnlinkAutoBackup = viewModel::unlinkAutoBackupFile,
                        onReportFeedback = viewModel::reportBackupFeedback,
                        onDismiss = { viewModel.setBackupDialogVisible(false) }
                    )
                }

                val pendingSnapshot = state.pendingImportSnapshot
                if (pendingSnapshot != null) {
                    ImportPreviewDialog(
                        currentStats = state.playerStats,
                        currentHistoryCount = state.matchHistory.size,
                        currentSavedMatch = state.savedMatch,
                        snapshot = pendingSnapshot,
                        sourceLabel = state.pendingImportSourceLabel ?: "存档",
                        onConfirm = viewModel::confirmPendingImport,
                        onCancel = viewModel::cancelPendingImport
                    )
                }

                if (state.showSettingsDialog) {
                    SettingsDialog(
                        settings = state.settings,
                        onUpdateSettings = viewModel::updateSettings,
                        onDismiss = { viewModel.setSettingsDialogVisible(false) }
                    )
                }

                if (state.showExitDialog) {
                    ExitConfirmDialog(
                        onConfirmExit = viewModel::exitToHome,
                        onSaveAndExit = viewModel::saveAndExitToHome,
                        onAbandonAndExit = viewModel::abandonAndExitToHome,
                        onDismiss = { viewModel.setExitDialogVisible(false) },
                        isLanMode = state.lan.mode != LanMode.NONE,
                        isLanHost = state.lan.mode == LanMode.HOST
                    )
                }

                val savedForPrompt = state.savedMatch
                if (state.savedMatchPrompt != SavedMatchPrompt.NONE && savedForPrompt != null) {
                    SavedMatchPromptDialog(
                        prompt = state.savedMatchPrompt,
                        savedMatch = savedForPrompt,
                        onResume = viewModel::resumeSavedMatch,
                        onConfirmOverwrite = viewModel::confirmOverwriteAndStartNewMatch,
                        onConfirmDiscard = viewModel::confirmDiscardSavedMatch,
                        onDismiss = viewModel::dismissSavedMatchPrompt
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.persistActiveMatchIfNeeded()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }.getOrNull()

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("doudizhu_backup_code", text))
    }

    private fun readFromClipboard(): String? {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(this)?.toString()
    }
}
