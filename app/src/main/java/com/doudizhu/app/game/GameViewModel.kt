package com.doudizhu.app.game

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.doudizhu.app.audio.SoundEffects
import com.doudizhu.app.data.BackupCodec
import com.doudizhu.app.data.BackupParseResult
import com.doudizhu.app.data.GameSettings
import com.doudizhu.app.data.SavedMatchSnapshot
import com.doudizhu.app.data.SavedMatchValidator
import com.doudizhu.app.data.SavedSeatSnapshot
import com.doudizhu.app.data.StatsRepository
import com.doudizhu.app.lan.LanClientSession
import com.doudizhu.app.lan.LanConstants
import com.doudizhu.app.lan.LanGameSnapshot
import com.doudizhu.app.lan.LanHostServer
import com.doudizhu.app.lan.LanNetworkUtils
import com.doudizhu.app.lan.LanRoomScanner
import com.doudizhu.app.lan.SeatMapper
import com.doudizhu.app.engine.Rank
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.doudizhu.app.engine.AIContext
import com.doudizhu.app.engine.Deck
import com.doudizhu.app.engine.DouDizhuAI
import com.doudizhu.app.engine.HandEvaluator
import com.doudizhu.app.engine.HandType
import com.doudizhu.app.engine.MoveGenerator
import com.doudizhu.app.engine.PlayedHand
import com.doudizhu.app.engine.Role
import com.doudizhu.app.engine.RoomTier
import com.doudizhu.app.engine.Seat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val statsRepository = StatsRepository(application.applicationContext)
    private val soundEffects = SoundEffects()

    private val _uiState = MutableStateFlow(createInitialState())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private var turnJob: Job? = null
    private var effectJob: Job? = null
    private var effectCounter = 0L
    private var redealCount = 0
    private var startingBidder = Seat.BOTTOM
    private var hintIndex = 0
    private var lastHintSignature: String? = null

    private val deckById = Deck.createFullDeck().associateBy { it.id }
    private var lanScanner: LanRoomScanner? = null
    private var lanScannerJob: Job? = null
    private var lanHostServer: LanHostServer? = null
    private var lanClientSession: LanClientSession? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var lastAppliedLanEffectId = 0L
    private var lastAppliedLanSoundEventId = 0L
    private var lastRecordedLanRoundId = -1L
    private var lastAppliedLanRoundId = -1L
    private var lastAppliedLanSeq = -1L

    private fun createInitialState(): GameUiState {
        val stats = statsRepository.loadStats()
        val settings = statsRepository.loadSettings()
        val history = statsRepository.loadMatchHistory()
        val backupMetadata = statsRepository.loadBackupMetadata()
        val nickname = statsRepository.loadPlayerNickname()
        val savedMatch = statsRepository.loadSavedMatch()
        soundEffects.enabled = settings.soundEnabled
        val room = RoomTier.fromId(settings.selectedRoomId)
        return GameUiState(
            screen = Screen.HOME,
            roomTier = room,
            phase = GamePhase.IDLE,
            seats = GameUiState.defaultSeats(humanBeans = stats.beans),
            cardCounterVisible = settings.showCardCounterByDefault,
            playerStats = stats,
            settings = settings,
            matchHistory = history,
            backupMetadata = backupMetadata,
            savedMatch = savedMatch,
            lan = LanUiState(playerNickname = nickname)
        )
    }

    fun selectRoom(tier: RoomTier) {
        val newSettings = _uiState.value.settings.copy(selectedRoomId = tier.id)
        statsRepository.saveSettings(newSettings)
        _uiState.update { it.copy(roomTier = tier, settings = newSettings) }
    }

    fun requestStartNewMatch(tier: RoomTier = _uiState.value.roomTier) {
        val state = _uiState.value
        if (state.lan.mode != LanMode.NONE) {
            startNewMatch(tier)
            return
        }
        if (state.screen == Screen.HOME && state.savedMatch != null) {
            _uiState.update {
                it.copy(
                    roomTier = tier,
                    savedMatchPrompt = SavedMatchPrompt.OVERWRITE_FOR_NEW_GAME
                )
            }
            return
        }
        startNewMatch(tier)
    }

    fun confirmOverwriteAndStartNewMatch() {
        val tier = _uiState.value.roomTier
        _uiState.update { it.copy(savedMatchPrompt = SavedMatchPrompt.NONE) }
        startNewMatch(tier)
    }

    fun requestDiscardSavedMatch() {
        if (_uiState.value.savedMatch == null) return
        _uiState.update { it.copy(savedMatchPrompt = SavedMatchPrompt.DISCARD_ONLY) }
    }

    fun confirmDiscardSavedMatch() {
        clearSavedMatchState()
    }

    fun dismissSavedMatchPrompt() {
        _uiState.update { it.copy(savedMatchPrompt = SavedMatchPrompt.NONE) }
    }

    fun startNewMatch(tier: RoomTier = _uiState.value.roomTier) {
        val lanMode = _uiState.value.lan.mode
        if (lanMode == LanMode.HOST) {
            lanHostServer?.startRematch()
            return
        }
        if (lanMode == LanMode.CLIENT) {
            return
        }
        turnJob?.cancel()
        effectJob?.cancel()
        redealCount = 0
        hintIndex = 0
        lastHintSignature = null
        startingBidder = Seat.entries.random()
        dealFreshRound(tier)
    }

    private fun dealFreshRound(tier: RoomTier) {
        val deal = Deck.deal()
        val stats = _uiState.value.playerStats
        val settings = _uiState.value.settings
        val prevLeftBeans = _uiState.value.seats[Seat.LEFT]?.beans ?: 14_800
        val prevRightBeans = _uiState.value.seats[Seat.RIGHT]?.beans ?: 16_200

        val freshSeats = mapOf(
            Seat.BOTTOM to SeatState(Seat.BOTTOM, "我", cards = deal.bottom, beans = stats.beans),
            Seat.LEFT to SeatState(Seat.LEFT, "阿强", cards = deal.left, beans = prevLeftBeans),
            Seat.RIGHT to SeatState(Seat.RIGHT, "小美", cards = deal.right, beans = prevRightBeans)
        )

        _uiState.update {
            it.copy(
                screen = Screen.TABLE,
                roomTier = tier,
                phase = GamePhase.BIDDING,
                seats = freshSeats,
                bottomCards = deal.bottomCards,
                bottomCardsRevealed = false,
                currentTurn = startingBidder,
                landlordSeat = null,
                highestBid = 0,
                highestBidder = null,
                bidCount = 0,
                doubledSeats = emptySet(),
                lastTablePlay = null,
                lastTablePlaySeat = null,
                selectedCardIds = emptySet(),
                selectionEvaluation = null,
                canPlaySelected = false,
                canBeatTable = true,
                bombCount = 0,
                landlordPlayCount = 0,
                farmerPlayCount = 0,
                playedHistory = emptyList(),
                cardCounterVisible = settings.showCardCounterByDefault || it.cardCounterVisible,
                autoPlayEnabled = false,
                settlement = null,
                showExitDialog = false,
                savedMatchPrompt = SavedMatchPrompt.NONE
            )
        }
        persistActiveMatchIfNeeded()
        scheduleNextTurn()
    }

    fun saveAndExitToHome() {
        if (_uiState.value.lan.mode != LanMode.NONE) {
            leaveLanRoom(backToLobbyBrowser = false)
            return
        }
        turnJob?.cancel()
        effectJob?.cancel()
        persistActiveMatchIfNeeded(normalizeCompletedDoubling = true)
        _uiState.update {
            it.copy(
                screen = Screen.HOME,
                phase = GamePhase.IDLE,
                activeEffect = null,
                settlement = null,
                showExitDialog = false,
                autoPlayEnabled = false,
                savedMatchPrompt = SavedMatchPrompt.NONE
            )
        }
    }

    fun abandonAndExitToHome() {
        if (_uiState.value.lan.mode != LanMode.NONE) {
            leaveLanRoom(backToLobbyBrowser = false)
            return
        }
        turnJob?.cancel()
        effectJob?.cancel()
        clearSavedMatchState()
        _uiState.update {
            it.copy(
                screen = Screen.HOME,
                phase = GamePhase.IDLE,
                activeEffect = null,
                settlement = null,
                showExitDialog = false,
                autoPlayEnabled = false
            )
        }
    }

    fun resumeSavedMatch() {
        if (_uiState.value.lan.mode != LanMode.NONE) return
        val raw = _uiState.value.savedMatch ?: statsRepository.loadSavedMatch() ?: return
        val saved = SavedMatchValidator.sanitize(raw) ?: run {
            clearSavedMatchState()
            return
        }

        turnJob?.cancel()
        effectJob?.cancel()

        val currentHumanBeans = _uiState.value.playerStats.beans
        val restoredSeats = LinkedHashMap<Seat, SeatState>(3)
        for (seatSnap in saved.seats) {
            val resolvedCards = seatSnap.cardIds.mapNotNull { deckById[it] }.sorted()
            val playedHand = if (seatSnap.lastPlayedCardIds.isNotEmpty() &&
                seatSnap.lastPlayedType != null &&
                seatSnap.lastPlayedMainRank != null
            ) {
                PlayedHand(
                    type = seatSnap.lastPlayedType,
                    mainRank = Rank.fromValue(seatSnap.lastPlayedMainRank),
                    cards = seatSnap.lastPlayedCardIds.mapNotNull { deckById[it] }.sorted(),
                    sequenceLength = seatSnap.lastPlayedSeqLen
                )
            } else {
                null
            }
            restoredSeats[seatSnap.seat] = SeatState(
                seat = seatSnap.seat,
                name = seatSnap.name,
                role = seatSnap.role,
                cards = resolvedCards,
                lastPlayedHand = playedHand,
                statusBubble = seatSnap.statusBubble,
                doubleMultiplier = seatSnap.doubleMultiplier,
                beans = if (seatSnap.seat == Seat.BOTTOM) currentHumanBeans else seatSnap.beans,
                isAlarming = seatSnap.isAlarming
            )
        }

        val bottomCards = saved.bottomCardIds.mapNotNull { deckById[it] }.sorted()
        val playedHistory = saved.playedHistoryIds.mapNotNull { deckById[it] }
        val lastTablePlay = if (saved.lastTablePlayCardIds.isNotEmpty() &&
            saved.lastTablePlayType != null &&
            saved.lastTablePlayMainRank != null
        ) {
            PlayedHand(
                type = saved.lastTablePlayType,
                mainRank = Rank.fromValue(saved.lastTablePlayMainRank),
                cards = saved.lastTablePlayCardIds.mapNotNull { deckById[it] }.sorted(),
                sequenceLength = saved.lastTablePlaySeqLen
            )
        } else {
            null
        }
        val roomTier = RoomTier.fromId(saved.roomTierId)

        redealCount = saved.redealCount
        startingBidder = saved.startingBidder
        hintIndex = 0
        lastHintSignature = null

        _uiState.update {
            it.copy(
                screen = Screen.TABLE,
                roomTier = roomTier,
                phase = saved.phase,
                seats = restoredSeats,
                bottomCards = bottomCards,
                bottomCardsRevealed = saved.bottomCardsRevealed,
                currentTurn = saved.currentTurn,
                landlordSeat = saved.landlordSeat,
                highestBid = saved.highestBid,
                highestBidder = saved.highestBidder,
                bidCount = saved.bidCount,
                doubledSeats = saved.doubledSeats,
                lastTablePlay = lastTablePlay,
                lastTablePlaySeat = saved.lastTablePlaySeat,
                selectedCardIds = emptySet(),
                selectionEvaluation = null,
                canPlaySelected = false,
                canBeatTable = true,
                bombCount = saved.bombCount,
                landlordPlayCount = saved.landlordPlayCount,
                farmerPlayCount = saved.farmerPlayCount,
                playedHistory = playedHistory,
                cardCounterVisible = saved.cardCounterVisible || it.settings.showCardCounterByDefault,
                autoPlayEnabled = false,
                settlement = null,
                showExitDialog = false,
                savedMatch = saved,
                savedMatchPrompt = SavedMatchPrompt.NONE
            )
        }

        showEffect("已恢复残局", "${roomTier.title} · ${saved.phaseLabel}", EffectStyle.INFO)

        when (saved.phase) {
            GamePhase.BIDDING -> scheduleNextTurn()
            GamePhase.DOUBLING -> schedulePendingAiDoubles()
            GamePhase.PLAYING -> onTurnStarted(saved.currentTurn)
            else -> Unit
        }
    }

    fun persistActiveMatchIfNeeded(normalizeCompletedDoubling: Boolean = false) {
        val snapshot = buildSavedMatchSnapshot(_uiState.value, normalizeCompletedDoubling) ?: return
        statsRepository.saveSavedMatch(snapshot)
        _uiState.update { it.copy(savedMatch = snapshot) }
    }

    private fun clearSavedMatchState() {
        statsRepository.clearSavedMatch()
        _uiState.update {
            it.copy(
                savedMatch = null,
                savedMatchPrompt = SavedMatchPrompt.NONE
            )
        }
    }

    private fun buildSavedMatchSnapshot(
        state: GameUiState,
        normalizeCompletedDoubling: Boolean
    ): SavedMatchSnapshot? {
        if (state.lan.mode != LanMode.NONE || state.screen != Screen.TABLE) return null
        val isCompletedDoubling = state.phase == GamePhase.DOUBLING && state.doubledSeats.size >= 3
        if (state.phase == GamePhase.BIDDING && state.bidCount >= 3) return null
        if (isCompletedDoubling && !normalizeCompletedDoubling) return null
        if (state.phase == GamePhase.PLAYING && state.seats.values.any { it.cards.isEmpty() }) return null
        if (state.phase != GamePhase.BIDDING &&
            state.phase != GamePhase.DOUBLING &&
            state.phase != GamePhase.PLAYING
        ) {
            return null
        }

        val targetPhase = if (isCompletedDoubling) GamePhase.PLAYING else state.phase
        val targetTurn = if (isCompletedDoubling) {
            state.landlordSeat ?: Seat.BOTTOM
        } else {
            state.currentTurn
        }
        val seatSnaps = listOf(Seat.BOTTOM, Seat.LEFT, Seat.RIGHT).map { seat ->
            val st = state.seats.getValue(seat)
            val played = if (isCompletedDoubling) null else st.lastPlayedHand
            SavedSeatSnapshot(
                seat = seat,
                name = st.name,
                role = st.role,
                cardIds = st.cards.map { it.id },
                lastPlayedCardIds = played?.cards?.map { it.id } ?: emptyList(),
                lastPlayedType = played?.type,
                lastPlayedMainRank = played?.mainRank?.value,
                lastPlayedSeqLen = played?.sequenceLength ?: 1,
                statusBubble = if (isCompletedDoubling) null else st.statusBubble,
                doubleMultiplier = st.doubleMultiplier,
                beans = st.beans,
                isAlarming = st.isAlarming
            )
        }

        val lastTable = if (isCompletedDoubling) null else state.lastTablePlay
        val rawSnapshot = SavedMatchSnapshot(
            savedAtMs = System.currentTimeMillis(),
            roomTierId = state.roomTier.id,
            phase = targetPhase,
            seats = seatSnaps,
            bottomCardIds = state.bottomCards.map { it.id },
            bottomCardsRevealed = state.bottomCardsRevealed,
            currentTurn = targetTurn,
            landlordSeat = state.landlordSeat,
            startingBidder = startingBidder,
            redealCount = redealCount,
            highestBid = state.highestBid,
            highestBidder = state.highestBidder,
            bidCount = state.bidCount,
            doubledSeats = state.doubledSeats,
            lastTablePlayCardIds = lastTable?.cards?.map { it.id } ?: emptyList(),
            lastTablePlayType = lastTable?.type,
            lastTablePlayMainRank = lastTable?.mainRank?.value,
            lastTablePlaySeqLen = lastTable?.sequenceLength ?: 1,
            lastTablePlaySeat = if (isCompletedDoubling) null else state.lastTablePlaySeat,
            bombCount = state.bombCount,
            landlordPlayCount = state.landlordPlayCount,
            farmerPlayCount = state.farmerPlayCount,
            playedHistoryIds = state.playedHistory.map { it.id },
            cardCounterVisible = state.cardCounterVisible
        )
        return SavedMatchValidator.sanitize(rawSnapshot)
    }

    fun exitToHome() {
        if (_uiState.value.lan.mode != LanMode.NONE) {
            leaveLanRoom(backToLobbyBrowser = false)
            return
        }
        turnJob?.cancel()
        effectJob?.cancel()
        _uiState.update {
            it.copy(
                screen = Screen.HOME,
                phase = GamePhase.IDLE,
                activeEffect = null,
                settlement = null,
                showExitDialog = false,
                autoPlayEnabled = false
            )
        }
    }

    fun onHumanBid(score: Int) {
        val state = _uiState.value
        if (state.phase != GamePhase.BIDDING || state.currentTurn != Seat.BOTTOM) return
        if (score != 0 && (score !in 1..3 || score <= state.highestBid)) return
        when (state.lan.mode) {
            LanMode.HOST -> lanHostServer?.submitHostBid(score)
            LanMode.CLIENT -> lanClientSession?.sendBid(score)
            LanMode.NONE -> applyBid(Seat.BOTTOM, score)
        }
    }

    private fun applyBid(seat: Seat, score: Int) {
        val state = _uiState.value
        if (state.phase != GamePhase.BIDDING || state.currentTurn != seat) return

        soundEffects.playBid(score)

        val bubble = if (score == 0) "不叫" else "叫${score}分"
        val updatedSeats = state.seats.toMutableMap()
        updatedSeats[seat] = updatedSeats.getValue(seat).copy(statusBubble = bubble)

        val newHighestBid = if (score > state.highestBid) score else state.highestBid
        val newHighestBidder = if (score > state.highestBid) seat else state.highestBidder
        val newBidCount = state.bidCount + 1

        _uiState.update {
            it.copy(
                seats = updatedSeats,
                highestBid = newHighestBid,
                highestBidder = newHighestBidder,
                bidCount = newBidCount
            )
        }

        if (score == 3) {
            finalizeLandlord(seat, 3)
            return
        }

        if (newBidCount >= 3) {
            if (newHighestBidder != null) {
                finalizeLandlord(newHighestBidder, newHighestBid)
            } else {
                // Everyone passed
                if (redealCount < 2) {
                    redealCount++
                    showEffect("无人叫分", "正在重新发牌...", EffectStyle.INFO)
                    turnJob?.cancel()
                    turnJob = viewModelScope.launch {
                        delay(900L)
                        startingBidder = startingBidder.next()
                        dealFreshRound(_uiState.value.roomTier)
                    }
                } else {
                    showEffect("连续流局", "先手自动成为1分地主", EffectStyle.INFO)
                    finalizeLandlord(startingBidder, 1)
                }
            }
            return
        }

        _uiState.update { it.copy(currentTurn = seat.next()) }
        persistActiveMatchIfNeeded()
        scheduleNextTurn()
    }

    private fun finalizeLandlord(landlordSeat: Seat, bid: Int) {
        val state = _uiState.value
        val updatedSeats = state.seats.toMutableMap()
        for (seat in Seat.entries) {
            val prev = updatedSeats.getValue(seat)
            val role = if (seat == landlordSeat) Role.LANDLORD else Role.FARMER
            val newCards = if (seat == landlordSeat) (prev.cards + state.bottomCards).sorted() else prev.cards
            updatedSeats[seat] = prev.copy(
                role = role,
                cards = newCards,
                statusBubble = null,
                doubleMultiplier = 1,
                isAlarming = false
            )
        }

        // Pre-highlight bottom cards if Human became landlord so they see which 3 cards arrived
        val bottomHighlightIds = if (landlordSeat == Seat.BOTTOM) {
            state.bottomCards.map { it.id }.toSet()
        } else {
            emptySet()
        }

        val stateAfterRoles = _uiState.updateAndGetCompat {
            it.copy(
                phase = GamePhase.DOUBLING,
                seats = updatedSeats,
                bottomCardsRevealed = true,
                landlordSeat = landlordSeat,
                highestBid = bid.coerceAtLeast(1),
                highestBidder = landlordSeat,
                doubledSeats = emptySet(),
                selectedCardIds = bottomHighlightIds,
                currentTurn = landlordSeat
            )
        }
        recomputeHumanSelection(stateAfterRoles.selectedCardIds)
        persistActiveMatchIfNeeded()
        schedulePendingAiDoubles()
    }

    private fun schedulePendingAiDoubles() {
        turnJob?.cancel()
        val initial = _uiState.value
        if (initial.phase != GamePhase.DOUBLING) return
        if (initial.doubledSeats.size >= 3) {
            val clearedSeats = initial.seats.mapValues { (_, s) -> s.copy(statusBubble = null) }
            val landlord = initial.landlordSeat ?: Seat.BOTTOM
            _uiState.update {
                it.copy(
                    phase = GamePhase.PLAYING,
                    seats = clearedSeats,
                    currentTurn = landlord,
                    lastTablePlay = null,
                    lastTablePlaySeat = null
                )
            }
            onTurnStarted(landlord)
            return
        }

        // Schedule AI doubling decisions cleanly
        turnJob = viewModelScope.launch {
            val delayStep = if (_uiState.value.settings.fastAiSpeed) 250L else 420L
            for (aiSeat in listOf(Seat.LEFT, Seat.RIGHT)) {
                if (aiSeat in _uiState.value.doubledSeats) continue
                delay(delayStep)
                val current = _uiState.value
                if (current.phase != GamePhase.DOUBLING) return@launch
                val seatState = current.seats.getValue(aiSeat)
                val mult = withContext(Dispatchers.Default) {
                    DouDizhuAI.decideDouble(
                        hand = seatState.cards,
                        role = seatState.role,
                        difficulty = current.roomTier.difficulty
                    )
                }
                applyDoubleDecision(aiSeat, mult)
            }
            if (_uiState.value.autoPlayEnabled && Seat.BOTTOM !in _uiState.value.doubledSeats) {
                delay(delayStep)
                val current = _uiState.value
                if (current.phase == GamePhase.DOUBLING) {
                    val seatState = current.seats.getValue(Seat.BOTTOM)
                    val mult = withContext(Dispatchers.Default) {
                        DouDizhuAI.decideDouble(
                            hand = seatState.cards,
                            role = seatState.role,
                            difficulty = current.roomTier.difficulty
                        )
                    }
                    applyDoubleDecision(Seat.BOTTOM, mult)
                }
            }
        }
    }

    fun onHumanDouble(multiplier: Int) {
        val state = _uiState.value
        if (state.phase != GamePhase.DOUBLING) return
        if (Seat.BOTTOM in state.doubledSeats) return
        if (multiplier !in listOf(1, 2, 4)) return
        soundEffects.playCardSelect()
        when (state.lan.mode) {
            LanMode.HOST -> lanHostServer?.submitHostDouble(multiplier)
            LanMode.CLIENT -> lanClientSession?.sendDouble(multiplier)
            LanMode.NONE -> applyDoubleDecision(Seat.BOTTOM, multiplier)
        }
    }

    private fun applyDoubleDecision(seat: Seat, multiplier: Int) {
        val state = _uiState.value
        if (state.phase != GamePhase.DOUBLING) return
        if (seat in state.doubledSeats) return

        val bubble = when (multiplier) {
            4 -> "超级加倍 ×4"
            2 -> "加倍 ×2"
            else -> "不加倍"
        }
        val updatedSeats = state.seats.toMutableMap()
        updatedSeats[seat] = updatedSeats.getValue(seat).copy(
            doubleMultiplier = multiplier,
            statusBubble = bubble
        )
        val newDoubled = state.doubledSeats + seat

        _uiState.update {
            it.copy(
                seats = updatedSeats,
                doubledSeats = newDoubled
            )
        }

        if (newDoubled.size == 3) {
            viewModelScope.launch {
                delay(if (_uiState.value.settings.fastAiSpeed) 280L else 480L)
                val latest = _uiState.value
                if (latest.phase != GamePhase.DOUBLING) return@launch
                val clearedSeats = latest.seats.mapValues { (_, s) -> s.copy(statusBubble = null) }
                val landlord = latest.landlordSeat ?: Seat.BOTTOM
                _uiState.update {
                    it.copy(
                        phase = GamePhase.PLAYING,
                        seats = clearedSeats,
                        currentTurn = landlord,
                        lastTablePlay = null,
                        lastTablePlaySeat = null
                    )
                }
                onTurnStarted(landlord)
            }
        } else {
            persistActiveMatchIfNeeded()
        }
    }

    fun toggleCardSelection(cardId: Int) {
        toggleCardSelectionRange(listOf(cardId))
    }

    fun toggleCardSelectionRange(cardIds: List<Int>) {
        val state = _uiState.value
        if (state.screen != Screen.TABLE) return
        if (cardIds.isEmpty()) return

        soundEffects.playCardSelect()
        val nextSelected = state.selectedCardIds.toMutableSet()
        for (id in cardIds) {
            if (!nextSelected.add(id)) {
                nextSelected.remove(id)
            }
        }
        recomputeHumanSelection(nextSelected)
    }

    fun clearSelection() {
        if (_uiState.value.selectedCardIds.isEmpty()) return
        soundEffects.playCardSelect()
        recomputeHumanSelection(emptySet())
    }

    private fun recomputeHumanSelection(selectedIds: Set<Int>) {
        val state = _uiState.value
        val hand = state.humanSeat.cards
        val selectedCards = hand.filter { it.id in selectedIds }
        val activeTarget = activeTargetFor(Seat.BOTTOM, state)
        val freeEval = if (selectedCards.isNotEmpty()) HandEvaluator.evaluate(selectedCards) else null
        val beatEval = if (selectedCards.isNotEmpty() && activeTarget != null) {
            HandEvaluator.evaluate(selectedCards, activeTarget)
        } else {
            freeEval
        }

        val canPlay = state.phase == GamePhase.PLAYING &&
            state.currentTurn == Seat.BOTTOM &&
            selectedCards.isNotEmpty() &&
            beatEval != null

        _uiState.update {
            it.copy(
                selectedCardIds = selectedIds,
                selectionEvaluation = beatEval ?: freeEval,
                canPlaySelected = canPlay
            )
        }
    }

    fun onHintClick() {
        val state = _uiState.value
        if (state.phase != GamePhase.PLAYING || state.currentTurn != Seat.BOTTOM) return

        val hand = state.humanSeat.cards
        val target = activeTargetFor(Seat.BOTTOM, state)
        val signature = "${hand.size}_${target?.type}_${target?.mainRank}_${state.playedHistory.size}"
        if (signature != lastHintSignature) {
            lastHintSignature = signature
            hintIndex = 0
        }

        val hints = if (target != null) {
            MoveGenerator.findBeatingMoves(hand, target)
        } else {
            MoveGenerator.findLeadingHints(hand)
        }

        if (hints.isEmpty()) {
            showEffect("要不起", "没有牌能大过上家", EffectStyle.INFO)
            onHumanPass()
            return
        }

        val picked = hints[hintIndex % hints.size]
        hintIndex++
        soundEffects.playCardSelect()
        recomputeHumanSelection(picked.cards.map { it.id }.toSet())
    }

    fun onHumanPlay() {
        val state = _uiState.value
        if (state.phase != GamePhase.PLAYING || state.currentTurn != Seat.BOTTOM) return
        val selectedCards = state.humanSeat.cards.filter { it.id in state.selectedCardIds }
        if (selectedCards.isEmpty()) return

        val target = activeTargetFor(Seat.BOTTOM, state)
        val eval = HandEvaluator.evaluate(selectedCards, target) ?: return
        when (state.lan.mode) {
            LanMode.HOST -> lanHostServer?.submitHostPlay(eval.cards.map { it.id })
            LanMode.CLIENT -> lanClientSession?.sendPlay(eval.cards.map { it.id })
            LanMode.NONE -> applyPlay(Seat.BOTTOM, eval)
        }
    }

    fun onHumanPass() {
        val state = _uiState.value
        if (state.phase != GamePhase.PLAYING || state.currentTurn != Seat.BOTTOM) return
        if (!state.isFollowingOnHumanTurn) return
        when (state.lan.mode) {
            LanMode.HOST -> lanHostServer?.submitHostPass()
            LanMode.CLIENT -> lanClientSession?.sendPass()
            LanMode.NONE -> applyPlay(Seat.BOTTOM, null)
        }
    }

    private fun onTurnStarted(seat: Seat) {
        val state = _uiState.value
        if (state.phase != GamePhase.PLAYING) return

        val clearedAllForNewLead = state.lastTablePlaySeat == seat
        val updatedSeats = state.seats.mapValues { (s, seatState) ->
            when {
                clearedAllForNewLead -> seatState.copy(lastPlayedHand = null, statusBubble = null)
                s == seat -> seatState.copy(lastPlayedHand = null, statusBubble = null)
                else -> seatState
            }
        }

        val newLastPlay = if (clearedAllForNewLead) null else state.lastTablePlay
        val newLastPlaySeat = if (clearedAllForNewLead) null else state.lastTablePlaySeat

        val canBeat = if (seat == Seat.BOTTOM && newLastPlay != null) {
            MoveGenerator.findBeatingMoves(updatedSeats.getValue(Seat.BOTTOM).cards, newLastPlay).isNotEmpty()
        } else {
            true
        }

        _uiState.update {
            it.copy(
                seats = updatedSeats,
                lastTablePlay = newLastPlay,
                lastTablePlaySeat = newLastPlaySeat,
                canBeatTable = canBeat
            )
        }
        recomputeHumanSelection(_uiState.value.selectedCardIds)
        if (_uiState.value.lan.mode == LanMode.NONE) {
            persistActiveMatchIfNeeded()
        }
        scheduleNextTurn()
    }

    private fun scheduleNextTurn() {
        turnJob?.cancel()
        val state = _uiState.value
        val seat = state.currentTurn

        val shouldAutoRun = when (state.phase) {
            GamePhase.BIDDING -> seat != Seat.BOTTOM || state.autoPlayEnabled
            GamePhase.PLAYING -> seat != Seat.BOTTOM || state.autoPlayEnabled
            else -> false
        }
        if (!shouldAutoRun) return

        val delayMs = when {
            state.autoPlayEnabled && seat == Seat.BOTTOM -> 450L
            state.settings.fastAiSpeed -> 450L
            else -> 780L
        }

        turnJob = viewModelScope.launch {
            delay(delayMs)
            val current = _uiState.value
            if (current.currentTurn != seat) return@launch

            when (current.phase) {
                GamePhase.BIDDING -> {
                    val hand = current.seats.getValue(seat).cards
                    val bid = withContext(Dispatchers.Default) {
                        DouDizhuAI.decideBid(hand, current.highestBid, current.roomTier.difficulty)
                    }
                    applyBid(seat, bid)
                }
                GamePhase.PLAYING -> {
                    val seatState = current.seats.getValue(seat)
                    val landlord = current.landlordSeat ?: Seat.BOTTOM
                    val remainingMap = current.seats.mapValues { it.value.cards.size }
                    val ctx = AIContext(
                        seat = seat,
                        hand = seatState.cards,
                        role = seatState.role,
                        landlordSeat = landlord,
                        lastPlay = current.lastTablePlay,
                        lastPlaySeat = current.lastTablePlaySeat,
                        remainingCounts = remainingMap,
                        playedCards = current.playedHistory,
                        difficulty = if (seat == Seat.BOTTOM) com.doudizhu.app.engine.Difficulty.HARD else current.roomTier.difficulty
                    )
                    val play = withContext(Dispatchers.Default) {
                        DouDizhuAI.decidePlay(ctx)
                    }
                    applyPlay(seat, play)
                }
                else -> Unit
            }
        }
    }

    private fun applyPlay(seat: Seat, play: PlayedHand?) {
        val state = _uiState.value
        if (state.phase != GamePhase.PLAYING || state.currentTurn != seat) return

        if (play == null) {
            // Pass is only legal when following another player
            if (state.lastTablePlay == null || state.lastTablePlaySeat == seat) return
            soundEffects.playPass()
            val updatedSeats = state.seats.toMutableMap()
            updatedSeats[seat] = updatedSeats.getValue(seat).copy(
                lastPlayedHand = null,
                statusBubble = "不出"
            )
            val next = seat.next()
            _uiState.update {
                it.copy(
                    seats = updatedSeats,
                    currentTurn = next
                )
            }
            onTurnStarted(next)
            return
        }

        // Remove played cards from seat's hand
        val seatState = state.seats.getValue(seat)
        val playedIds = play.cards.map { it.id }.toSet()
        val remainingCards = seatState.cards.filter { it.id !in playedIds }
        val isAlarming = remainingCards.size in 1..2

        val updatedSeats = state.seats.toMutableMap()
        updatedSeats[seat] = seatState.copy(
            cards = remainingCards,
            lastPlayedHand = play,
            statusBubble = null,
            isAlarming = isAlarming
        )

        val isBombOrRocket = play.type.isBombOrRocket
        val newBombCount = state.bombCount + if (isBombOrRocket) 1 else 0
        val landlordSeat = state.landlordSeat ?: Seat.BOTTOM
        val newLandlordPlays = state.landlordPlayCount + if (seat == landlordSeat) 1 else 0
        val newFarmerPlays = state.farmerPlayCount + if (seat != landlordSeat) 1 else 0

        when (play.type) {
            HandType.ROCKET -> {
                soundEffects.playRocket()
                showEffect("王炸!", "倍数 ×2", EffectStyle.ROCKET)
            }
            HandType.BOMB -> {
                soundEffects.playBomb()
                showEffect("炸弹!", "倍数 ×2", EffectStyle.BOMB)
            }
            HandType.AIRPLANE,
            HandType.AIRPLANE_WITH_SINGLES,
            HandType.AIRPLANE_WITH_PAIRS -> {
                soundEffects.playCardOut()
                showEffect("飞机!", play.type.displayName, EffectStyle.COMBO)
            }
            HandType.STRAIGHT,
            HandType.DOUBLE_STRAIGHT -> {
                soundEffects.playCardOut()
                showEffect(play.type.displayName, null, EffectStyle.COMBO)
            }
            else -> soundEffects.playCardOut()
        }

        if (isAlarming && remainingCards.isNotEmpty()) {
            soundEffects.playWarning()
        }

        val newPlayedHistory = state.playedHistory + play.cards
        val clearedSelection = if (seat == Seat.BOTTOM) emptySet() else state.selectedCardIds
        if (seat == Seat.BOTTOM) hintIndex = 0

        if (remainingCards.isEmpty()) {
            // Round finished!
            val settlement = GameRules.computeSettlement(
                winner = seat,
                landlordSeat = landlordSeat,
                seats = updatedSeats,
                baseBid = state.highestBid,
                baseAnte = state.roomTier.baseAnte,
                bombCount = newBombCount,
                landlordPlayCount = newLandlordPlays,
                farmerPlayCount = newFarmerPlays
            )
            val wasSpring = settlement.isSpring || settlement.isAntiSpring
            if (settlement.isSpring) {
                showEffect("春天!", "地主大获全胜 · 倍数 ×2", EffectStyle.SPRING)
            } else if (settlement.isAntiSpring) {
                showEffect("反春!", "农民逆袭翻倍 · 倍数 ×2", EffectStyle.SPRING)
            }

            if (settlement.humanWon) soundEffects.playWin() else soundEffects.playLose()

            val humanDouble = updatedSeats.getValue(Seat.BOTTOM).doubleMultiplier
            val recorded = statsRepository.recordMatchResult(
                won = settlement.humanWon,
                wasLandlord = landlordSeat == Seat.BOTTOM,
                beanDelta = settlement.humanBeanDelta,
                bombsPlayed = newBombCount,
                wasSpring = wasSpring,
                roomTierId = state.roomTier.id,
                baseBid = settlement.baseBid,
                isSpring = settlement.isSpring,
                isAntiSpring = settlement.isAntiSpring,
                humanDouble = humanDouble
            )
            val newStats = recorded.stats

            // Also update AI display beans
            val finalSeats = updatedSeats.mapValues { (s, st) ->
                val delta = settlement.seats.first { it.seat == s }.beanDelta
                val nextBeans = if (s == Seat.BOTTOM) newStats.beans else (st.beans + delta).coerceAtLeast(1_000)
                st.copy(beans = nextBeans)
            }

            turnJob?.cancel()
            _uiState.update {
                it.copy(
                    phase = GamePhase.SETTLEMENT,
                    seats = finalSeats,
                    lastTablePlay = play,
                    lastTablePlaySeat = seat,
                    selectedCardIds = emptySet(),
                    selectionEvaluation = null,
                    canPlaySelected = false,
                    bombCount = newBombCount,
                    landlordPlayCount = newLandlordPlays,
                    farmerPlayCount = newFarmerPlays,
                    playedHistory = newPlayedHistory,
                    settlement = settlement,
                    playerStats = newStats,
                    matchHistory = recorded.history,
                    autoPlayEnabled = false
                )
            }
            clearSavedMatchState()
            syncAutoBackupIfEnabled()
            return
        }

        val next = seat.next()
        _uiState.update {
            it.copy(
                seats = updatedSeats,
                currentTurn = next,
                lastTablePlay = play,
                lastTablePlaySeat = seat,
                selectedCardIds = clearedSelection,
                selectionEvaluation = null,
                canPlaySelected = false,
                bombCount = newBombCount,
                landlordPlayCount = newLandlordPlays,
                farmerPlayCount = newFarmerPlays,
                playedHistory = newPlayedHistory
            )
        }
        onTurnStarted(next)
    }

    private fun activeTargetFor(seat: Seat, state: GameUiState): PlayedHand? {
        val last = state.lastTablePlay ?: return null
        return if (state.lastTablePlaySeat == seat) null else last
    }

    private fun showEffect(title: String, subtitle: String?, style: EffectStyle) {
        effectJob?.cancel()
        val id = ++effectCounter
        _uiState.update { it.copy(activeEffect = TableEffect(id, title, subtitle, style)) }
        effectJob = viewModelScope.launch {
            delay(1450L)
            _uiState.update { state ->
                if (state.activeEffect?.id == id) state.copy(activeEffect = null) else state
            }
        }
    }

    fun toggleCardCounter() {
        _uiState.update { it.copy(cardCounterVisible = !it.cardCounterVisible) }
        val state = _uiState.value
        if (state.lan.mode == LanMode.NONE && state.screen == Screen.TABLE) {
            persistActiveMatchIfNeeded()
        }
    }

    fun toggleAutoPlay() {
        val nextAuto = !_uiState.value.autoPlayEnabled
        _uiState.update { it.copy(autoPlayEnabled = nextAuto) }
        val state = _uiState.value
        if (state.lan.mode != LanMode.NONE) {
            if (nextAuto) scheduleLanLocalAutoPlay(state)
            return
        }
        if (nextAuto && state.currentTurn == Seat.BOTTOM &&
            (state.phase == GamePhase.BIDDING || state.phase == GamePhase.PLAYING)
        ) {
            scheduleNextTurn()
        } else if (nextAuto && state.phase == GamePhase.DOUBLING && Seat.BOTTOM !in state.doubledSeats) {
            val seatState = state.seats.getValue(Seat.BOTTOM)
            viewModelScope.launch {
                val mult = withContext(Dispatchers.Default) {
                    DouDizhuAI.decideDouble(seatState.cards, seatState.role, state.roomTier.difficulty)
                }
                applyDoubleDecision(Seat.BOTTOM, mult)
            }
        }
    }

    fun toggleSound() {
        val updated = _uiState.value.settings.copy(soundEnabled = !_uiState.value.settings.soundEnabled)
        updateSettings(updated)
    }

    fun updateSettings(newSettings: GameSettings) {
        soundEffects.enabled = newSettings.soundEnabled
        statsRepository.saveSettings(newSettings)
        _uiState.update { it.copy(settings = newSettings) }
    }

    fun claimReliefBeans() {
        val newStats = statsRepository.claimReliefBeans()
        soundEffects.playBid(3)
        _uiState.update { state ->
            val updatedSeats = state.seats.toMutableMap()
            updatedSeats[Seat.BOTTOM] = updatedSeats.getValue(Seat.BOTTOM).copy(beans = newStats.beans)
            state.copy(playerStats = newStats, seats = updatedSeats)
        }
    }

    fun resetStats() {
        val fresh = statsRepository.resetStats()
        _uiState.update { state ->
            val updatedSeats = state.seats.toMutableMap()
            updatedSeats[Seat.BOTTOM] = updatedSeats.getValue(Seat.BOTTOM).copy(beans = fresh.beans)
            state.copy(
                playerStats = fresh,
                matchHistory = emptyList(),
                seats = updatedSeats,
                savedMatch = null,
                savedMatchPrompt = SavedMatchPrompt.NONE
            )
        }
    }

    fun buildDefaultBackupFileName(): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return "doudizhu_backup_${formatter.format(Date())}.json"
    }

    fun exportBackupToUri(uri: Uri, displayName: String?) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val snapshot = statsRepository.createBackupSnapshot()
                    val json = BackupCodec.encodeToJson(snapshot)
                    val stream = app.contentResolver.openOutputStream(uri, "wt")
                        ?: error("无法打开目标文件进行写入")
                    stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }

                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    val persistGranted = runCatching {
                        app.contentResolver.takePersistableUriPermission(uri, flags)
                    }.isSuccess

                    val now = System.currentTimeMillis()
                    if (persistGranted) {
                        statsRepository.setAutoBackupTarget(
                            uri = uri.toString(),
                            fileName = displayName?.takeIf { it.isNotBlank() } ?: "doudizhu_backup.json",
                            enabled = true
                        )
                    }
                    statsRepository.markBackupExported(now)
                }
            }

            result.onSuccess { meta ->
                _uiState.update {
                    it.copy(
                        backupMetadata = meta,
                        backupFeedbackMessage = "已导出存档文件，卸载重装或换机时导入即可恢复",
                        backupFeedbackIsError = false
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        backupFeedbackMessage = "导出失败：${err.message ?: "无法写入文件"}",
                        backupFeedbackIsError = true
                    )
                }
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val parseResult = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = app.contentResolver.openInputStream(uri)
                        ?: return@runCatching BackupParseResult.Error("无法读取所选文件")
                    val bytes = stream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            total += read
                            if (total > BackupCodec.MAX_DECOMPRESSED_BYTES) {
                                return@runCatching BackupParseResult.Error("文件过大（超过 2MB），不是有效的斗地主存档")
                            }
                            out.write(buf, 0, read)
                        }
                        out.toByteArray()
                    }
                    BackupCodec.decodeAny(bytes.toString(Charsets.UTF_8))
                }.getOrElse {
                    BackupParseResult.Error("读取存档文件失败，请重新选择")
                }
            }

            when (parseResult) {
                is BackupParseResult.Success -> {
                    _uiState.update {
                        it.copy(
                            pendingImportSnapshot = parseResult.snapshot,
                            pendingImportSourceLabel = "存档文件",
                            backupFeedbackMessage = null,
                            backupFeedbackIsError = false
                        )
                    }
                }
                is BackupParseResult.Error -> {
                    _uiState.update {
                        it.copy(
                            backupFeedbackMessage = parseResult.message,
                            backupFeedbackIsError = true
                        )
                    }
                }
            }
        }
    }

    fun generateTransferCode(): String {
        val snapshot = statsRepository.createBackupSnapshot()
        val code = BackupCodec.encodeToTransferCode(snapshot)
        val meta = statsRepository.markBackupExported(snapshot.exportedAtMs)
        _uiState.update {
            it.copy(
                backupMetadata = meta,
                backupFeedbackMessage = "存档码已复制到剪贴板，请粘贴至备忘录或发给新手机",
                backupFeedbackIsError = false
            )
        }
        return code
    }

    fun parseTransferCodeForImport(rawCode: String) {
        when (val result = BackupCodec.decodeAny(rawCode)) {
            is BackupParseResult.Success -> {
                _uiState.update {
                    it.copy(
                        pendingImportSnapshot = result.snapshot,
                        pendingImportSourceLabel = "存档码",
                        backupFeedbackMessage = null,
                        backupFeedbackIsError = false
                    )
                }
            }
            is BackupParseResult.Error -> {
                _uiState.update {
                    it.copy(
                        backupFeedbackMessage = result.message,
                        backupFeedbackIsError = true
                    )
                }
            }
        }
    }

    fun confirmPendingImport() {
        val snapshot = _uiState.value.pendingImportSnapshot ?: return
        val restored = statsRepository.restoreFromSnapshot(snapshot)
        soundEffects.enabled = restored.settings.soundEnabled
        val room = RoomTier.fromId(restored.settings.selectedRoomId)
        _uiState.update { state ->
            val updatedSeats = state.seats.toMutableMap()
            updatedSeats[Seat.BOTTOM] = updatedSeats.getValue(Seat.BOTTOM).copy(beans = restored.stats.beans)
            val savedSuffix = if (restored.savedMatch != null) "，含1局未完成残局" else ""
            state.copy(
                playerStats = restored.stats,
                settings = restored.settings,
                matchHistory = restored.history,
                roomTier = room,
                seats = updatedSeats,
                cardCounterVisible = restored.settings.showCardCounterByDefault,
                savedMatch = restored.savedMatch,
                savedMatchPrompt = SavedMatchPrompt.NONE,
                pendingImportSnapshot = null,
                pendingImportSourceLabel = null,
                backupFeedbackMessage = "恢复成功！已还原 ${restored.stats.beans} 欢乐豆、${restored.stats.totalGames} 局战绩与 ${restored.history.size} 条对战记录$savedSuffix",
                backupFeedbackIsError = false
            )
        }
    }

    fun cancelPendingImport() {
        _uiState.update {
            it.copy(
                pendingImportSnapshot = null,
                pendingImportSourceLabel = null
            )
        }
    }

    fun toggleAutoBackupFile(enabled: Boolean) {
        val meta = statsRepository.setAutoBackupEnabled(enabled)
        _uiState.update { it.copy(backupMetadata = meta) }
    }

    fun unlinkAutoBackupFile() {
        val app = getApplication<Application>()
        val prevUri = _uiState.value.backupMetadata.autoBackupUri
        if (!prevUri.isNullOrBlank()) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                app.contentResolver.releasePersistableUriPermission(Uri.parse(prevUri), flags)
            }
        }
        val meta = statsRepository.setAutoBackupTarget(uri = null, fileName = null, enabled = false)
        _uiState.update {
            it.copy(
                backupMetadata = meta,
                backupFeedbackMessage = "已解绑自动同步文件",
                backupFeedbackIsError = false
            )
        }
    }

    fun reportBackupFeedback(message: String, isError: Boolean) {
        _uiState.update {
            it.copy(
                backupFeedbackMessage = message,
                backupFeedbackIsError = isError
            )
        }
    }

    fun clearBackupFeedback() {
        _uiState.update {
            it.copy(
                backupFeedbackMessage = null,
                backupFeedbackIsError = false
            )
        }
    }

    private fun syncAutoBackupIfEnabled() {
        val meta = _uiState.value.backupMetadata
        val uriString = meta.autoBackupUri
        if (!meta.autoBackupEnabled || uriString.isNullOrBlank()) return
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val snapshot = statsRepository.createBackupSnapshot()
                val json = BackupCodec.encodeToJson(snapshot)
                val uri = Uri.parse(uriString)
                val stream = app.contentResolver.openOutputStream(uri, "wt") ?: return@runCatching
                stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                val updatedMeta = statsRepository.markBackupExported(snapshot.exportedAtMs)
                _uiState.update { it.copy(backupMetadata = updatedMeta) }
            }
        }
    }

    fun setRulesDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showRulesDialog = visible) }
    }

    fun setStatsDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showStatsDialog = visible) }
    }

    fun setSettingsDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = visible) }
    }

    fun setBackupDialogVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showBackupDialog = visible,
                backupFeedbackMessage = if (!visible && it.backupFeedbackIsError) null else it.backupFeedbackMessage,
                backupFeedbackIsError = if (!visible && it.backupFeedbackIsError) false else it.backupFeedbackIsError
            )
        }
    }

    fun setExitDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showExitDialog = visible) }
    }

    // ==================== LAN / Hotspot Multiplayer ====================

    fun openLanLobby() {
        turnJob?.cancel()
        val ips = LanNetworkUtils.getLocalIpv4Addresses()
        _uiState.update {
            it.copy(
                screen = Screen.LAN_LOBBY,
                lan = it.lan.copy(
                    localIps = ips,
                    statusMessage = null,
                    statusIsError = false
                )
            )
        }
        startLanScanner()
    }

    fun closeLanLobby() {
        stopLanScanner()
        if (_uiState.value.lan.mode != LanMode.NONE) {
            leaveLanRoom(backToLobbyBrowser = false)
            return
        }
        _uiState.update {
            it.copy(
                screen = Screen.HOME,
                lan = it.lan.copy(
                    isConnecting = false,
                    statusMessage = null,
                    statusIsError = false
                )
            )
        }
    }

    fun refreshLanNetwork() {
        val ips = LanNetworkUtils.getLocalIpv4Addresses()
        _uiState.update { it.copy(lan = it.lan.copy(localIps = ips)) }
        if (lanScanner == null && _uiState.value.lan.lobby == null) {
            startLanScanner()
        } else {
            lanScanner?.triggerProbe()
        }
    }

    fun updatePlayerNickname(nickname: String) {
        val saved = statsRepository.savePlayerNickname(nickname)
        _uiState.update { it.copy(lan = it.lan.copy(playerNickname = saved)) }
    }

    fun clearLanStatus() {
        _uiState.update { it.copy(lan = it.lan.copy(statusMessage = null, statusIsError = false)) }
    }

    fun createLanRoom(roomName: String, tier: RoomTier) {
        stopLanScanner()
        lanClientSession?.disconnect(notifyServer = false)
        lanClientSession = null
        lastAppliedLanEffectId = 0L
        lastAppliedLanSoundEventId = 0L
        lastRecordedLanRoundId = -1L
        lastAppliedLanRoundId = -1L
        lastAppliedLanSeq = -1L

        val hostServer = LanHostServer(
            scope = viewModelScope,
            onLobbyChanged = { lobby ->
                _uiState.update { state ->
                    state.copy(
                        roomTier = RoomTier.fromId(lobby.roomTierId),
                        lan = state.lan.copy(
                            mode = LanMode.HOST,
                            lobby = lobby,
                            assignedCanonicalSeat = 0,
                            isConnecting = false,
                            localIps = if (lobby.hostIp.isNotBlank()) {
                                listOf(lobby.hostIp) + state.lan.localIps.filterNot { ip -> ip == lobby.hostIp }
                            } else {
                                state.lan.localIps
                            }
                        )
                    )
                }
            },
            onHostSnapshot = { snapshot ->
                applyLanSnapshot(snapshot, localCanonicalSeat = 0)
            },
            onStatusMessage = { msg, isError ->
                _uiState.update {
                    it.copy(lan = it.lan.copy(statusMessage = msg, statusIsError = isError))
                }
            },
            aiDelayMsProvider = { if (_uiState.value.settings.fastAiSpeed) 420L else 720L }
        )
        lanHostServer = hostServer

        val state = _uiState.value
        val lobby = hostServer.startHost(
            roomName = roomName,
            hostName = state.lan.playerNickname,
            hostBeans = state.playerStats.beans,
            roomTier = tier
        )
        _uiState.update {
            it.copy(
                roomTier = tier,
                lan = it.lan.copy(
                    mode = LanMode.HOST,
                    lobby = lobby,
                    assignedCanonicalSeat = 0,
                    statusMessage = "房间已创建，等待同一 Wi-Fi / 热点下的好友加入",
                    statusIsError = false
                )
            )
        }
    }

    fun joinLanRoom(rawHostInput: String, fallbackPort: Int = LanConstants.DEFAULT_TCP_PORT) {
        val trimmed = rawHostInput.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(lan = it.lan.copy(statusMessage = "请输入房主 IP 地址", statusIsError = true))
            }
            return
        }
        val parts = trimmed.split(":")
        val hostIp = parts[0].trim()
        val port = if (parts.size >= 2) {
            parts[1].trim().toIntOrNull()
        } else {
            fallbackPort
        }
        if (hostIp.isEmpty() || port == null || port !in 1..65535) {
            _uiState.update {
                it.copy(lan = it.lan.copy(statusMessage = "地址格式无效，示例：192.168.43.1 或 192.168.43.1:45888", statusIsError = true))
            }
            return
        }

        stopLanScanner()
        lanHostServer?.stopHost()
        lanHostServer = null
        lastAppliedLanEffectId = 0L
        lastAppliedLanSoundEventId = 0L
        lastRecordedLanRoundId = -1L
        lastAppliedLanRoundId = -1L
        lastAppliedLanSeq = -1L

        _uiState.update {
            it.copy(
                lan = it.lan.copy(
                    isConnecting = true,
                    statusMessage = "正在连接 $hostIp:$port ...",
                    statusIsError = false
                )
            )
        }

        val session = LanClientSession(
            scope = viewModelScope,
            onWelcome = { welcome ->
                _uiState.update {
                    it.copy(
                        roomTier = RoomTier.fromId(welcome.roomTierId),
                        lan = it.lan.copy(
                            mode = LanMode.CLIENT,
                            isConnecting = false,
                            assignedCanonicalSeat = welcome.assignedSeat,
                            statusMessage = "已加入 ${welcome.roomName}",
                            statusIsError = false
                        )
                    )
                }
            },
            onLobbySync = { lobby ->
                _uiState.update {
                    it.copy(
                        roomTier = RoomTier.fromId(lobby.roomTierId),
                        lan = it.lan.copy(lobby = lobby, isConnecting = false)
                    )
                }
            },
            onStateSync = { snapshot ->
                val mySeat = _uiState.value.lan.assignedCanonicalSeat
                applyLanSnapshot(snapshot, localCanonicalSeat = mySeat)
            },
            onError = { errMsg ->
                _uiState.update {
                    it.copy(
                        lan = it.lan.copy(
                            isConnecting = false,
                            statusMessage = errMsg,
                            statusIsError = true
                        )
                    )
                }
            },
            onDisconnected = { reason ->
                val wasInTable = _uiState.value.screen == Screen.TABLE
                lanClientSession = null
                turnJob?.cancel()
                _uiState.update {
                    it.copy(
                        screen = if (wasInTable) Screen.LAN_LOBBY else it.screen,
                        phase = GamePhase.IDLE,
                        settlement = null,
                        showExitDialog = false,
                        autoPlayEnabled = false,
                        lan = it.lan.copy(
                            mode = LanMode.NONE,
                            lobby = null,
                            isConnecting = false,
                            statusMessage = reason,
                            statusIsError = true
                        )
                    )
                }
                if (_uiState.value.screen == Screen.LAN_LOBBY) {
                    startLanScanner()
                }
            }
        )
        lanClientSession = session
        session.connect(
            hostIp = hostIp,
            port = port,
            playerName = _uiState.value.lan.playerNickname,
            playerBeans = _uiState.value.playerStats.beans
        )
    }

    fun startLanMatch() {
        val state = _uiState.value
        if (state.lan.mode != LanMode.HOST) return
        lanHostServer?.startMatch()
    }

    fun leaveLanRoom(backToLobbyBrowser: Boolean = true) {
        turnJob?.cancel()
        lanHostServer?.stopHost()
        lanHostServer = null
        lanClientSession?.disconnect(notifyServer = true)
        lanClientSession = null
        lastAppliedLanEffectId = 0L
        lastAppliedLanSoundEventId = 0L
        lastRecordedLanRoundId = -1L
        lastAppliedLanRoundId = -1L
        lastAppliedLanSeq = -1L

        _uiState.update {
            it.copy(
                screen = if (backToLobbyBrowser) Screen.LAN_LOBBY else Screen.HOME,
                phase = GamePhase.IDLE,
                activeEffect = null,
                settlement = null,
                showExitDialog = false,
                autoPlayEnabled = false,
                selectedCardIds = emptySet(),
                selectionEvaluation = null,
                canPlaySelected = false,
                lan = it.lan.copy(
                    mode = LanMode.NONE,
                    lobby = null,
                    isConnecting = false,
                    assignedCanonicalSeat = 0,
                    statusMessage = null,
                    statusIsError = false
                )
            )
        }
        if (backToLobbyBrowser) {
            refreshLanNetwork()
            startLanScanner()
        } else {
            stopLanScanner()
        }
    }

    private fun startLanScanner() {
        stopLanScanner()
        val app = getApplication<Application>()
        val lock = LanNetworkUtils.acquireMulticastLock(app)
        multicastLock = lock
        val scanner = LanRoomScanner(viewModelScope)
        lanScanner = scanner
        scanner.start(lock)
        lanScannerJob = viewModelScope.launch {
            scanner.discoveredRooms.collect { rooms ->
                _uiState.update { it.copy(lan = it.lan.copy(discoveredRooms = rooms, isScanning = true)) }
            }
        }
    }

    private fun stopLanScanner() {
        lanScannerJob?.cancel()
        lanScannerJob = null
        lanScanner?.stop()
        lanScanner = null
        runCatching { multicastLock?.release() }
        multicastLock = null
        _uiState.update { it.copy(lan = it.lan.copy(isScanning = false, discoveredRooms = emptyList())) }
    }

    private fun applyLanSnapshot(snapshot: LanGameSnapshot, localCanonicalSeat: Int) {
        if (snapshot.roundId < lastAppliedLanRoundId ||
            (snapshot.roundId == lastAppliedLanRoundId && snapshot.seq < lastAppliedLanSeq)
        ) {
            return
        }
        lastAppliedLanRoundId = snapshot.roundId
        lastAppliedLanSeq = snapshot.seq

        val prevState = _uiState.value
        val prevPhase = prevState.phase
        val revealAll = snapshot.phase == GamePhase.SETTLEMENT

        val mappedSeats = LinkedHashMap<Seat, SeatState>(3)
        for (seatSnap in snapshot.seats) {
            val localSeat = SeatMapper.canonicalToLocal(seatSnap.canonicalSeat, localCanonicalSeat)
            val resolvedHand = if (localSeat == Seat.BOTTOM || revealAll) {
                seatSnap.cardIds.mapNotNull { deckById[it] }.sorted()
            } else {
                emptyList()
            }
            val playedHand = if (seatSnap.lastPlayedCardIds.isNotEmpty() &&
                seatSnap.lastPlayedType != null &&
                seatSnap.lastPlayedMainRank != null
            ) {
                PlayedHand(
                    type = seatSnap.lastPlayedType,
                    mainRank = Rank.fromValue(seatSnap.lastPlayedMainRank),
                    cards = seatSnap.lastPlayedCardIds.mapNotNull { deckById[it] }.sorted(),
                    sequenceLength = seatSnap.lastPlayedSeqLen
                )
            } else {
                null
            }
            mappedSeats[localSeat] = SeatState(
                seat = localSeat,
                name = seatSnap.name,
                role = seatSnap.role,
                cards = resolvedHand,
                cardCountOverride = seatSnap.cardCount,
                lastPlayedHand = playedHand,
                statusBubble = seatSnap.statusBubble,
                doubleMultiplier = seatSnap.doubleMultiplier,
                beans = seatSnap.beans,
                isAlarming = seatSnap.isAlarming
            )
        }

        val currentTurnLocal = SeatMapper.canonicalToLocal(snapshot.currentTurnCanonical, localCanonicalSeat)
        val landlordLocal = snapshot.landlordCanonical?.let {
            SeatMapper.canonicalToLocal(it, localCanonicalSeat)
        }
        val highestBidderLocal = snapshot.highestBidderCanonical?.let {
            SeatMapper.canonicalToLocal(it, localCanonicalSeat)
        }
        val doubledLocals = snapshot.doubledCanonicals
            .map { SeatMapper.canonicalToLocal(it, localCanonicalSeat) }
            .toSet()

        val lastTablePlay = if (snapshot.lastTablePlayCardIds.isNotEmpty() &&
            snapshot.lastTablePlayType != null &&
            snapshot.lastTablePlayMainRank != null
        ) {
            PlayedHand(
                type = snapshot.lastTablePlayType,
                mainRank = Rank.fromValue(snapshot.lastTablePlayMainRank),
                cards = snapshot.lastTablePlayCardIds.mapNotNull { deckById[it] }.sorted(),
                sequenceLength = snapshot.lastTablePlaySeqLen
            )
        } else {
            null
        }
        val lastTablePlayLocal = snapshot.lastTablePlayCanonical?.let {
            SeatMapper.canonicalToLocal(it, localCanonicalSeat)
        }

        val bottomCards = snapshot.bottomCardIds.mapNotNull { deckById[it] }.sorted()
        val playedHistory = snapshot.playedHistoryIds.mapNotNull { deckById[it] }

        val localHand = mappedSeats.getValue(Seat.BOTTOM).cards
        val localHandIds = localHand.map { it.id }.toSet()
        val nextSelectedIds = when {
            snapshot.phase == GamePhase.DOUBLING &&
                prevPhase == GamePhase.BIDDING &&
                landlordLocal == Seat.BOTTOM -> snapshot.bottomCardIds.toSet()
            snapshot.phase == GamePhase.BIDDING -> emptySet()
            snapshot.phase == GamePhase.SETTLEMENT -> emptySet()
            else -> prevState.selectedCardIds.filter { it in localHandIds }.toSet()
        }

        val activeTarget = if (lastTablePlayLocal == Seat.BOTTOM) null else lastTablePlay
        val canBeat = if (snapshot.phase == GamePhase.PLAYING &&
            currentTurnLocal == Seat.BOTTOM &&
            activeTarget != null
        ) {
            MoveGenerator.findBeatingMoves(localHand, activeTarget).isNotEmpty()
        } else {
            true
        }

        val selectedCards = localHand.filter { it.id in nextSelectedIds }
        val freeEval = if (selectedCards.isNotEmpty()) HandEvaluator.evaluate(selectedCards) else null
        val beatEval = if (selectedCards.isNotEmpty() && activeTarget != null) {
            HandEvaluator.evaluate(selectedCards, activeTarget)
        } else {
            freeEval
        }
        val canPlaySelected = snapshot.phase == GamePhase.PLAYING &&
            currentTurnLocal == Seat.BOTTOM &&
            selectedCards.isNotEmpty() &&
            beatEval != null

        val mappedSettlement = snapshot.settlement?.let { st ->
            val seatSettlements = st.seats.map { s ->
                val localSeat = SeatMapper.canonicalToLocal(s.canonicalSeat, localCanonicalSeat)
                SeatSettlement(
                    seat = localSeat,
                    name = s.name,
                    role = s.role,
                    doubleMultiplier = s.doubleMultiplier,
                    beanDelta = s.beanDelta,
                    remainingCards = s.remainingCardIds.mapNotNull { deckById[it] }.sorted()
                )
            }.sortedBy {
                when (it.seat) {
                    Seat.BOTTOM -> 0
                    Seat.LEFT -> 1
                    Seat.RIGHT -> 2
                }
            }
            val humanDelta = seatSettlements.first { it.seat == Seat.BOTTOM }.beanDelta
            val localIsLandlord = landlordLocal == Seat.BOTTOM
            val humanWon = if (localIsLandlord) st.landlordWon else !st.landlordWon
            RoundSettlement(
                landlordWon = st.landlordWon,
                humanWon = humanWon,
                baseBid = st.baseBid,
                baseAnte = st.baseAnte,
                bombCount = st.bombCount,
                isSpring = st.isSpring,
                isAntiSpring = st.isAntiSpring,
                commonMultiplier = st.commonMultiplier,
                humanBeanDelta = humanDelta,
                seats = seatSettlements
            )
        }

        // Play sound event once
        if (snapshot.soundEventId > lastAppliedLanSoundEventId && snapshot.soundEvent != null) {
            lastAppliedLanSoundEventId = snapshot.soundEventId
            when (snapshot.soundEvent) {
                "SELECT" -> soundEffects.playCardSelect()
                "PLAY" -> soundEffects.playCardOut()
                "PASS" -> soundEffects.playPass()
                "BID_1" -> soundEffects.playBid(1)
                "BID_2" -> soundEffects.playBid(2)
                "BID_3" -> soundEffects.playBid(3)
                "BOMB" -> soundEffects.playBomb()
                "ROCKET" -> soundEffects.playRocket()
                "WARN" -> soundEffects.playWarning()
                "SETTLEMENT" -> {
                    if (mappedSettlement?.humanWon == true) soundEffects.playWin()
                    else soundEffects.playLose()
                }
            }
        }

        // Show table effect once
        if (snapshot.effectId > lastAppliedLanEffectId && !snapshot.effectTitle.isNullOrBlank()) {
            lastAppliedLanEffectId = snapshot.effectId
            showEffect(
                title = snapshot.effectTitle,
                subtitle = snapshot.effectSubtitle,
                style = snapshot.effectStyle ?: EffectStyle.INFO
            )
        }

        var updatedStats = prevState.playerStats
        var updatedHistory = prevState.matchHistory
        if (snapshot.phase == GamePhase.SETTLEMENT &&
            mappedSettlement != null &&
            snapshot.roundId != lastRecordedLanRoundId
        ) {
            lastRecordedLanRoundId = snapshot.roundId
            val recorded = statsRepository.recordMatchResult(
                won = mappedSettlement.humanWon,
                wasLandlord = landlordLocal == Seat.BOTTOM,
                beanDelta = mappedSettlement.humanBeanDelta,
                bombsPlayed = mappedSettlement.bombCount,
                wasSpring = mappedSettlement.isSpring || mappedSettlement.isAntiSpring,
                roomTierId = snapshot.roomTierId,
                baseBid = mappedSettlement.baseBid,
                isSpring = mappedSettlement.isSpring,
                isAntiSpring = mappedSettlement.isAntiSpring,
                humanDouble = mappedSeats.getValue(Seat.BOTTOM).doubleMultiplier
            )
            updatedStats = recorded.stats
            updatedHistory = recorded.history
            mappedSeats[Seat.BOTTOM] = mappedSeats.getValue(Seat.BOTTOM).copy(beans = updatedStats.beans)
        }

        val updatedState = _uiState.updateAndGetCompat {
            it.copy(
                screen = Screen.TABLE,
                roomTier = RoomTier.fromId(snapshot.roomTierId),
                phase = snapshot.phase,
                seats = mappedSeats,
                bottomCards = bottomCards,
                bottomCardsRevealed = snapshot.bottomCardsRevealed,
                currentTurn = currentTurnLocal,
                landlordSeat = landlordLocal,
                highestBid = snapshot.highestBid,
                highestBidder = highestBidderLocal,
                bidCount = snapshot.bidCount,
                doubledSeats = doubledLocals,
                lastTablePlay = lastTablePlay,
                lastTablePlaySeat = lastTablePlayLocal,
                selectedCardIds = nextSelectedIds,
                selectionEvaluation = beatEval ?: freeEval,
                canPlaySelected = canPlaySelected,
                canBeatTable = canBeat,
                bombCount = snapshot.bombCount,
                landlordPlayCount = snapshot.landlordPlayCount,
                farmerPlayCount = snapshot.farmerPlayCount,
                playedHistory = playedHistory,
                settlement = mappedSettlement,
                playerStats = updatedStats,
                matchHistory = updatedHistory,
                autoPlayEnabled = if (snapshot.phase == GamePhase.SETTLEMENT) false else it.autoPlayEnabled
            )
        }

        if (snapshot.phase == GamePhase.SETTLEMENT && mappedSettlement != null) {
            syncAutoBackupIfEnabled()
        } else if (updatedState.autoPlayEnabled) {
            scheduleLanLocalAutoPlay(updatedState)
        }
    }

    private fun scheduleLanLocalAutoPlay(state: GameUiState) {
        if (state.lan.mode == LanMode.NONE || !state.autoPlayEnabled) return
        val needsAction = when (state.phase) {
            GamePhase.BIDDING -> state.currentTurn == Seat.BOTTOM
            GamePhase.DOUBLING -> Seat.BOTTOM !in state.doubledSeats
            GamePhase.PLAYING -> state.currentTurn == Seat.BOTTOM
            else -> false
        }
        if (!needsAction) return

        turnJob?.cancel()
        turnJob = viewModelScope.launch {
            delay(450L)
            val current = _uiState.value
            if (!current.autoPlayEnabled || current.lan.mode == LanMode.NONE) return@launch
            when (current.phase) {
                GamePhase.BIDDING -> {
                    if (current.currentTurn != Seat.BOTTOM) return@launch
                    val bid = withContext(Dispatchers.Default) {
                        DouDizhuAI.decideBid(current.humanSeat.cards, current.highestBid, current.roomTier.difficulty)
                    }
                    onHumanBid(bid)
                }
                GamePhase.DOUBLING -> {
                    if (Seat.BOTTOM in current.doubledSeats) return@launch
                    val mult = withContext(Dispatchers.Default) {
                        DouDizhuAI.decideDouble(current.humanSeat.cards, current.humanSeat.role, current.roomTier.difficulty)
                    }
                    onHumanDouble(mult)
                }
                GamePhase.PLAYING -> {
                    if (current.currentTurn != Seat.BOTTOM) return@launch
                    val landlord = current.landlordSeat ?: Seat.BOTTOM
                    val remainingMap = current.seats.mapValues { it.value.displayCardCount }
                    val ctx = AIContext(
                        seat = Seat.BOTTOM,
                        hand = current.humanSeat.cards,
                        role = current.humanSeat.role,
                        landlordSeat = landlord,
                        lastPlay = activeTargetFor(Seat.BOTTOM, current),
                        lastPlaySeat = if (current.lastTablePlaySeat == Seat.BOTTOM) null else current.lastTablePlaySeat,
                        remainingCounts = remainingMap,
                        playedCards = current.playedHistory,
                        difficulty = com.doudizhu.app.engine.Difficulty.HARD
                    )
                    val move = withContext(Dispatchers.Default) {
                        DouDizhuAI.decidePlay(ctx)
                    }
                    if (move == null) {
                        onHumanPass()
                    } else {
                        when (current.lan.mode) {
                            LanMode.HOST -> lanHostServer?.submitHostPlay(move.cards.map { it.id })
                            LanMode.CLIENT -> lanClientSession?.sendPlay(move.cards.map { it.id })
                            LanMode.NONE -> Unit
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopLanScanner()
        lanHostServer?.stopHost()
        lanClientSession?.disconnect(notifyServer = false)
        soundEffects.release()
    }

    private inline fun <T> MutableStateFlow<T>.updateAndGetCompat(transform: (T) -> T): T {
        while (true) {
            val prev = value
            val next = transform(prev)
            if (compareAndSet(prev, next)) return next
        }
    }
}
