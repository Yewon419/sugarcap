package com.sugarcap.app.app

import android.content.Context
import android.content.SharedPreferences

/** 기기 단위 작은 값(iOS UserDefaults 자리). 화면 모델·알림 예약이 같은 파일을 쓴다. */
object AppPreferences {
    private const val NAME = "sugarcap"

    fun of(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
}
