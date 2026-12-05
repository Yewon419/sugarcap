package com.sugarcap.app.settlement

import com.sugarcap.app.today.CupSide

/** 기다리는 단계 상승 무대 하나(iOS `GiftEvent(kind: .levelUp)`). 선물과 떼어 따로 줄 세운다(선물은 2차). */
data class LevelUpCue(val id: String, val side: CupSide, val level: Int)

/**
 * 단계 상승 무대 줄(iOS GiftStore.swift `queueLevelUps`·`queueFirstMeeting`). 순수 함수만 둔다. 앱이 기기 설정에 글자로 적어 둔다.
 */
object LevelUpQueue {
    /** 적립으로 단계가 오른 면마다 오른 단계 무대 하나. */
    fun raised(credited: List<FeedResult>, newId: () -> String): List<LevelUpCue> =
        credited.filter { it.leveledUp }.map { LevelUpCue(newId(), it.side, it.levelAfter) }

    /** 첫 먹이기 직후 "처음 만난 사이"(Lv1). 무대를 한 번도 받은 적 없는 면에만. */
    fun firstMeetings(sides: List<CupSide>, staged: Set<CupSide>, newId: () -> String): List<LevelUpCue> =
        sides.filter { it !in staged }.map { LevelUpCue(newId(), it, 1) }

    /** "id:면:단계"를 쉼표로 잇는다. */
    fun encode(cues: List<LevelUpCue>): String = cues.joinToString(",") { "${it.id}:${it.side.code}:${it.level}" }

    /** 읽지 못하는 칸은 버린다(무대 하나를 못 보는 것이 앱이 못 뜨는 것보다 낫다). */
    fun decode(text: String): List<LevelUpCue> = text.split(",").mapNotNull { item ->
        val parts = item.split(":")
        if (parts.size != 3) return@mapNotNull null
        val side = CupSide.entries.firstOrNull { it.code == parts[1] } ?: return@mapNotNull null
        val level = parts[2].toIntOrNull() ?: return@mapNotNull null
        LevelUpCue(parts[0], side, level.coerceIn(1, AffinityMath.MAX_LEVEL))
    }
}
