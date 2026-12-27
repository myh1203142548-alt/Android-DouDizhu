package com.doudizhu.app.engine

import kotlin.random.Random

/**
 * Playing card suit. Jokers use [NONE].
 */
enum class Suit(
    val symbol: String,
    val isRed: Boolean,
    val sortOrder: Int
) {
    SPADE("♠", false, 0),
    HEART("♥", true, 1),
    CLUB("♣", false, 2),
    DIAMOND("♦", true, 3),
    NONE("", false, 4)
}

/**
 * Card rank ordered from 3 (lowest, 3) up to Red Joker (highest, 17).
 */
enum class Rank(
    val value: Int,
    val label: String,
    val shortLabel: String
) {
    THREE(3, "3", "3"),
    FOUR(4, "4", "4"),
    FIVE(5, "5", "5"),
    SIX(6, "6", "6"),
    SEVEN(7, "7", "7"),
    EIGHT(8, "8", "8"),
    NINE(9, "9", "9"),
    TEN(10, "10", "10"),
    JACK(11, "J", "J"),
    QUEEN(12, "Q", "Q"),
    KING(13, "K", "K"),
    ACE(14, "A", "A"),
    TWO(15, "2", "2"),
    BLACK_JOKER(16, "小王", "小"),
    RED_JOKER(17, "大王", "大");

    companion object {
        const val SEQUENCE_MAX: Int = 14 // Rank.ACE.value

        private val byValue = entries.associateBy { it.value }

        fun fromValue(value: Int): Rank =
            byValue[value] ?: throw IllegalArgumentException("Invalid rank value: $value")
    }
}

/**
 * Immutable playing card with a unique deck identifier [id] in 0..53.
 * Sorting puts the strongest cards on the left (descending rank, then suit order).
 */
data class Card(
    val id: Int,
    val rank: Rank,
    val suit: Suit
) : Comparable<Card> {

    val isRed: Boolean
        get() = suit.isRed || rank == Rank.RED_JOKER

    val isJoker: Boolean
        get() = rank == Rank.BLACK_JOKER || rank == Rank.RED_JOKER

    val displayName: String
        get() = if (isJoker) rank.label else "${suit.symbol}${rank.label}"

    override fun compareTo(other: Card): Int {
        val rankCmp = other.rank.value.compareTo(rank.value)
        if (rankCmp != 0) return rankCmp
        val suitCmp = suit.sortOrder.compareTo(other.suit.sortOrder)
        if (suitCmp != 0) return suitCmp
        return id.compareTo(other.id)
    }
}

data class DealResult(
    val bottom: List<Card>,
    val right: List<Card>,
    val left: List<Card>,
    val bottomCards: List<Card>
)

/**
 * Standard 54-card Dou Dizhu deck and shuffling/dealing utilities.
 */
object Deck {
    private val standardRanks = listOf(
        Rank.THREE, Rank.FOUR, Rank.FIVE, Rank.SIX, Rank.SEVEN,
        Rank.EIGHT, Rank.NINE, Rank.TEN, Rank.JACK, Rank.QUEEN,
        Rank.KING, Rank.ACE, Rank.TWO
    )
    private val standardSuits = listOf(Suit.SPADE, Suit.HEART, Suit.CLUB, Suit.DIAMOND)

    fun createFullDeck(): List<Card> {
        val cards = ArrayList<Card>(54)
        var id = 0
        for (rank in standardRanks) {
            for (suit in standardSuits) {
                cards.add(Card(id = id++, rank = rank, suit = suit))
            }
        }
        cards.add(Card(id = 52, rank = Rank.BLACK_JOKER, suit = Suit.NONE))
        cards.add(Card(id = 53, rank = Rank.RED_JOKER, suit = Suit.NONE))
        return cards
    }

    fun deal(random: Random = Random.Default): DealResult {
        val shuffled = createFullDeck().shuffled(random)
        return DealResult(
            bottom = shuffled.subList(0, 17).sorted(),
            right = shuffled.subList(17, 34).sorted(),
            left = shuffled.subList(34, 51).sorted(),
            bottomCards = shuffled.subList(51, 54).sorted()
        )
    }
}

/**
 * Counter-clockwise turn order: BOTTOM (Human) -> RIGHT (下家) -> LEFT (上家) -> BOTTOM.
 */
enum class Seat {
    BOTTOM,
    RIGHT,
    LEFT;

    fun next(): Seat = when (this) {
        BOTTOM -> RIGHT
        RIGHT -> LEFT
        LEFT -> BOTTOM
    }

    fun prev(): Seat = when (this) {
        BOTTOM -> LEFT
        RIGHT -> BOTTOM
        LEFT -> RIGHT
    }
}

enum class Role(val label: String) {
    UNDECIDED("待定"),
    LANDLORD("地主"),
    FARMER("农民")
}

enum class Difficulty(val label: String) {
    EASY("简单"),
    NORMAL("普通"),
    HARD("困难")
}

enum class RoomTier(
    val id: String,
    val title: String,
    val subtitle: String,
    val baseAnte: Int,
    val difficulty: Difficulty,
    val minBeans: Int
) {
    NOVICE("novice", "新手场", "轻松上手 · 简单AI", 100, Difficulty.EASY, 0),
    CLASSIC("classic", "经典场", "势均力敌 · 普通AI", 300, Difficulty.NORMAL, 0),
    MASTER("master", "大师场", "高手过招 · 困难AI", 1000, Difficulty.HARD, 0);

    companion object {
        fun fromId(id: String): RoomTier = entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}
