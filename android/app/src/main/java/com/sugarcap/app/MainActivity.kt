package com.sugarcap.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sugarcap.app.app.SugarCapApp
import com.sugarcap.app.design.SugarCapTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // 라이트 모드만 쓴다(SPEC §5). 기기가 다크 모드여도 상태 막대 글자는 어둡게.
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        setContent {
            SugarCapTheme {
                SugarCapApp()
            }
        }
    }
}
