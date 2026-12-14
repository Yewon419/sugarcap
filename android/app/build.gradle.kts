import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("androidx.room3")
}

// 카탈로그 SSOT는 리포 루트 data/다(iOS와 같은 파일). 복사본을 커밋하지 않고 빌드가 가져간다.
val catalogDir: File = rootDir.resolve("../data").canonicalFile
val catalogFiles = fileTree(catalogDir) { include("catalog*.json") }

abstract class BundleCatalogs : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val catalogs: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        catalogs.forEach { it.copyTo(out.resolve(it.name)) }
    }
}

val bundleCatalogs = tasks.register<BundleCatalogs>("bundleCatalogs") {
    catalogs.from(catalogFiles)
}

// 글꼴·컵 사진 SSOT는 iOS SugarCap/Resources다. 리소스 이름 규칙(소문자·밑줄)에 맞춰 이름만 바꿔 가져간다.
val iosResources: File = rootDir.resolve("../SugarCap/Resources").canonicalFile
val appFonts = listOf(
    "Pretendard-Regular.otf", "Pretendard-Medium.otf", "Pretendard-SemiBold.otf", "Pretendard-Bold.otf",
    "Pretendard-ExtraBold.otf", "Pretendard-Black.otf", "ArchivoBlack-Regular.ttf", "Anton-Regular.ttf",
)
val cupSets = listOf("strawberry-latte", "iced-americano")
val cupKinds = listOf("cup", "cupwide", "rimline", "cutout")
val cupSteps = listOf(0, 30, 50, 80, 100)
val idleSteps = cupSteps.filter { it > 0 }

abstract class BundleIosResources : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val fonts: ConfigurableFileCollection

    /** xcassets의 `<이름>.imageset` 폴더들. 폴더마다 그림(PNG, 넓힌 사진은 JPG)이 하나다. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val imageSets: ConfigurableFileCollection

    /** 앱 아이콘 원본(1024 PNG, `AppIcon.appiconset`). 런처 적응형 아이콘의 앞 그림(`app_icon`)이 된다. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val appIcon: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        fun resourceName(name: String) = name.lowercase().replace('-', '_')
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val fontDir = out.resolve("font").apply { mkdirs() }
        fonts.forEach { it.copyTo(fontDir.resolve(resourceName(it.name))) }
        // 사진은 937×1666 한 장이라 밀도별로 나누지 않는다.
        val drawableDir = out.resolve("drawable-nodpi").apply { mkdirs() }
        appIcon.get().asFile.copyTo(drawableDir.resolve("app_icon.png"))
        imageSets.forEach { set ->
            val images = set.listFiles { file -> file.extension == "png" || file.extension == "jpg" }.orEmpty()
            require(images.size == 1) { "${set.name}: 그림이 ${images.size}개(1개여야 함)" }
            val image = images[0]
            image.copyTo(drawableDir.resolve(resourceName(set.name.removeSuffix(".imageset")) + "." + image.extension))
        }
    }
}

val bundleIosResources = tasks.register<BundleIosResources>("bundleIosResources") {
    fonts.from(appFonts.map { iosResources.resolve("Fonts/$it") })
    appIcon.set(iosResources.resolve("Assets.xcassets/AppIcon.appiconset/icon-1024.png"))
    imageSets.from(
        cupSets.flatMap { set ->
            cupKinds.flatMap { kind -> cupSteps.map { iosResources.resolve("Assets.xcassets/$kind-$set-$it.imageset") } }
        },
    )
    // 먹이기 방울(남은 양). 기본 잔 두 개 것만.
    imageSets.from(listOf("sugar", "caffeine").map { iosResources.resolve("Assets.xcassets/drop-$it.imageset") })
    // 온보딩 메뉴 국가 단계의 국기·음료 방울과 소개 영상 끝 빼꼼.
    imageSets.from(
        listOf("flag-kr", "flag-us", "flag-tw", "drop-matcha", "drop-mango", "drop-grape", "onboarding-peek-kain", "onboarding-peek-roshu")
            .map { iosResources.resolve("Assets.xcassets/$it.imageset") },
    )
    // 컵 대기 루프(얼음 영상)를 겹칠 자리를 가리는 그림. 영상과 같은 단계만(0%는 빈 잔이라 없다).
    imageSets.from(
        cupSets.flatMap { set -> idleSteps.map { iosResources.resolve("Assets.xcassets/cup-$set-$it-idle-mask.imageset") } },
    )
    // 대기 자세 조각(`idle-<캐릭터>-<그림>-<조각>`). 0.2배로 줄여 둔 PNG를 그림 정보(idle-rig.json)의 틀 크기로 늘려 그린다.
    imageSets.from(
        iosResources.resolve("Idle.xcassets").listFiles { file -> file.name.endsWith(".imageset") }.orEmpty().sortedBy { it.name },
    )
}

// 대기 자세 그림 정보·자세 정의(iOS 번들과 같은 파일, `design/assets/characters` → `export_ios.py`).
val idleDataFiles = files(iosResources.resolve("idle-rig.json"), iosResources.resolve("idle-poses.json"))

val bundleIdleData = tasks.register<BundleCatalogs>("bundleIdleData") {
    catalogs.from(idleDataFiles)
}

// 컵 대기 루프 영상·자리(`cup-<세트>-<단계>-idle.mp4`·`.json`), 첫 마감 로슈·카인 소개 영상과 온보딩 영상(한국어·영어·번체).
val videoFiles = files(
    cupSets.flatMap { set ->
        idleSteps.flatMap { step -> listOf("mp4", "json").map { iosResources.resolve("CupIdle/cup-$set-$step-idle.$it") } }
    },
    listOf("ko", "en", "zh").flatMap { listOf(iosResources.resolve("companion-intro-$it.mp4"), iosResources.resolve("onboarding-$it.mp4")) },
)

val bundleVideos = tasks.register<BundleCatalogs>("bundleVideos") {
    catalogs.from(videoFiles)
}

// 업로드 키(Play App Signing)는 리포 밖에 둔다. Gradle 속성 `sugarcap.uploadProperties`(사용자 ~/.gradle/gradle.properties)가
// storeFile·storePassword·keyAlias·keyPassword를 담은 파일을 가리킨다. storeFile은 그 파일 기준 상대 경로다.
// 속성이 없으면 release는 서명 없이 만들어진다(CI 컴파일 확인용).
val uploadKey: Properties? = providers.gradleProperty("sugarcap.uploadProperties").orNull
    ?.let { path ->
        val file = file(path)
        require(file.isFile) { "sugarcap.uploadProperties: $path 파일이 없음" }
        Properties().apply {
            file.inputStream().use { load(it) }
            setProperty("storeFile", file.parentFile.resolve(getProperty("storeFile")).absolutePath)
        }
    }

android {
    namespace = "com.sugarcap.app"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.sugarcap.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (uploadKey != null) {
            create("upload") {
                storeFile = file(uploadKey.getProperty("storeFile"))
                storePassword = uploadKey.getProperty("storePassword")
                keyAlias = uploadKey.getProperty("keyAlias")
                keyPassword = uploadKey.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("upload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        // 설정 각주의 앱 버전.
        buildConfig = true
    }
}

// DB 스키마 JSON을 커밋해 버전마다 마이그레이션을 검증한다.
room3 {
    schemaDirectory("$projectDir/schemas")
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleCatalogs, BundleCatalogs::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(bundleIdleData, BundleCatalogs::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(bundleVideos, BundleCatalogs::outputDir)
        variant.sources.res?.addGeneratedSourceDirectory(bundleIosResources, BundleIosResources::outputDir)
    }
}

tasks.withType<Test>().configureEach {
    inputs.files(catalogFiles).withPathSensitivity(PathSensitivity.NAME_ONLY)
    systemProperty("sugarcap.catalogDir", catalogDir.absolutePath)
    inputs.files(idleDataFiles).withPathSensitivity(PathSensitivity.NAME_ONLY)
    systemProperty("sugarcap.iosResourcesDir", iosResources.absolutePath)
    maxHeapSize = "2g"
}

// Dependabot 알림이 걸린 전이 의존성을 해결 버전까지 올린다(2026-12-14). 루트 build.gradle.kts buildscript 제약과 같은 목록.
// APK 런타임(Guava ← media3), Lint 도구(androidLintTool), KSP 처리기 클래스패스에 걸린다.
// 더 낮은 버전만 올리고 이미 높으면 그대로 둔다. Guava의 -android/-jre 구분은 유지한다.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        val minimumSafe = mapOf(
            "com.google.guava:guava" to "33.7.2-jre",
            "org.bouncycastle:bcprov-jdk18on" to "1.85",
            "org.bouncycastle:bcpkix-jdk18on" to "1.85",
            "org.bouncycastle:bcutil-jdk18on" to "1.85",
            "org.bitbucket.b_c:jose4j" to "0.9.6",
            "org.jdom:jdom2" to "2.0.6.1",
            "org.apache.commons:commons-lang3" to "3.18.0",
            "org.apache.httpcomponents:httpclient" to "4.5.14",
        )
        val safe = minimumSafe["${requested.group}:${requested.name}"] ?: return@eachDependency
        val current = requested.version?.takeIf { it.isNotEmpty() } ?: return@eachDependency
        fun parts(version: String): List<Int> = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(current)
        val b = parts(safe)
        val older = (0 until maxOf(a.size, b.size))
            .map { a.getOrElse(it) { 0 } to b.getOrElse(it) { 0 } }
            .firstOrNull { (x, y) -> x != y }
            ?.let { (x, y) -> x < y } ?: false
        if (older) {
            val flavor = current.substringAfter('-', "").ifEmpty { safe.substringAfter('-', "") }
            val base = safe.substringBefore('-')
            useVersion(if (flavor.isEmpty()) base else "$base-$flavor")
            because("Dependabot 알림 해결 버전")
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation3:navigation3-runtime:1.2.2")
    implementation("androidx.navigation3:navigation3-ui:1.2.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.room3:room3-runtime:3.0.3")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-ui-compose:1.11.1")
    ksp("androidx.room3:room3-compiler:3.0.3")

    testImplementation("junit:junit:4.13.2")

    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
