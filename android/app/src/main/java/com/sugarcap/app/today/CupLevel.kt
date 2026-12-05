package com.sugarcap.app.today

/**
 * 남은 비율을 컵 장면 단계로 바꾼다(SPEC §9-10). iOS SugarCap/Sources/Today/CupLevel.swift.
 *
 * 구간: 다 마심·넘김 → 0, 0 초과~50% 미만 → 30, 50~80% 미만 → 50, 80~100% 미만 → 80, 안 마심 → 100.
 * 가까운 쪽이 아니라 무조건 더 적은 쪽 사진이다(50 중 23 남으면 46%라 30). 단, 조금이라도 남으면 0은 아니다.
 */
object CupLevel {
    /** 세트마다 이 단계들의 이미지가 있어야 한다. */
    val steps = listOf(0, 30, 50, 80, 100)

    // 에셋 이름은 iOS xcassets 이름 그대로다. 빌드가 SugarCap/Resources에서 가져간다.
    fun assetName(setId: String, step: Int): String = "cup-$setId-$step"

    /** 같은 단계 사진을 원본에서 좌우로 넓게 자른 것. 오늘 화면 넘기기 이음매용. */
    fun wideName(setId: String, step: Int): String = "cupwide-$setId-$step"

    /** 같은 단계의 오린 컵(배경 없음). 추이 선반·영향 미리보기용. */
    fun cutoutName(setId: String, step: Int): String = "cutout-$setId-$step"

    /** 같은 단계의 유리 선(입구 앞·뒤 호, 벽). 오늘 화면 큰 숫자를 끊는 지우개. */
    fun rimLineName(setId: String, step: Int): String = "rimline-$setId-$step"

    /** 같은 단계의 토핑. 큰 숫자를 통째로 가린다. 토핑이 숫자 자리에 안 닿는 단계는 에셋이 없다. */
    fun toppingName(setId: String, step: Int): String = "topping-$setId-$step"

    /** @param remaining 남은 양. `limit`과 같은 단위여야 한다. */
    fun step(remaining: Double, limit: Double): Int {
        if (limit <= 0) return 0
        return step(remainingRatio = remaining / limit)
    }

    fun step(remainingRatio: Double): Int {
        // 0% 장면은 정확히 0일 때만, 100% 장면은 한 잔도 줄지 않았을 때만.
        if (remainingRatio <= 0) return 0
        if (remainingRatio >= 1) return 100
        if (remainingRatio < 0.50) return 30
        if (remainingRatio < 0.80) return 50
        return 80
    }
}
