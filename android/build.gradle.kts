// AGP 9.5.3이 플러그인 클래스패스로 끌어오는 라이브러리 중 Dependabot 알림이 걸린 것을 해결 버전으로 올린다(2026-12-14).
// 빌드 도구 전용이라 APK에는 들어가지 않는다. AGP가 이 버전 이상을 직접 쓰게 되면 해당 줄을 지운다.
buildscript {
    dependencies {
        constraints {
            add("classpath", "com.google.guava:guava:33.7.2-jre")
            add("classpath", "org.bouncycastle:bcprov-jdk18on:1.85")
            add("classpath", "org.bouncycastle:bcpkix-jdk18on:1.85")
            add("classpath", "org.bouncycastle:bcutil-jdk18on:1.85")
            add("classpath", "org.bitbucket.b_c:jose4j:0.9.6")
            add("classpath", "org.jdom:jdom2:2.0.6.1")
            add("classpath", "org.apache.commons:commons-lang3:3.18.0")
        }
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
    id("com.google.devtools.ksp") version "2.3.15" apply false
    id("androidx.room3") version "3.0.3" apply false
}
