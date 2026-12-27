package com.doudizhu.app.engine

/**
 * All 14 standard Dou Dizhu hand patterns.
 */
enum class HandType(
    val displayName: String,
    val isBombOrRocket: Boolean = false
) {
    SINGLE("单张"),
    PAIR("对子"),
    TRIPLE("三不带"),
    TRIPLE_WITH_SINGLE("三带一"),
    TRIPLE_WITH_PAIR("三带二"),
    STRAIGHT("顺子"),
    DOUBLE_STRAIGHT("连对"),
    AIRPLANE("飞机"),
    AIRPLANE_WITH_SINGLES("飞机带单"),
    AIRPLANE_WITH_PAIRS("飞机带双"),
    FOUR_WITH_TWO_SINGLES("四带二"),
    FOUR_WITH_TWO_PAIRS("四带两对"),
    BOMB("炸弹", true),
    ROCKET("王炸", true)
}

/**
 * Evaluated legal Dou Dizhu hand with its canonical [type], comparison [mainRank],
 * [sequenceLength] (count of steps for straights, double-straights, airplanes; 1 otherwise),
 * and sorted [cards].
 */
data class PlayedHand(
    val type: HandType,
    val mainRank: Rank,
    val cards: List<Card>,
    val sequenceLength: Int = 1
)
