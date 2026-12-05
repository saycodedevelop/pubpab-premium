plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// เวอร์ชันมาจาก gradle.properties (appVersion) หรือ -PreleaseVersionName ตอน CI ออก release
val distributionVersion = providers.gradleProperty("releaseVersionName").orElse(providers.gradleProperty("appVersion")).get()
val versionParts = distributionVersion.split('.').map { it.toInt() }
val distributionCode = versionParts[0] * 1_000_000 + versionParts[1] * 1000 + versionParts[2]

// appVersionCode ใน gradle.properties เขียนเลขไว้ตรง ๆ ให้ F-Droid อ่านเวอร์ชันใหม่ได้เอง — ต้องตรงกับ appVersion
if (!providers.gradleProperty("releaseVersionName").isPresent) {
    val written = providers.gradleProperty("appVersionCode").get().toInt()
    check(written == distributionCode) {
        "gradle.properties: appVersionCode=$written ไม่ตรงกับ appVersion=$distributionVersion (ต้องเป็น $distributionCode)"
    }
}

/** เว็บ PubPab ที่แอปเข้าห้องด้วย — เปลี่ยนตอน build ได้: -PserverUrl=https://... */
val serverUrl = providers.gradleProperty("serverUrl").orElse("https://pubpab.olilo.online").get().trimEnd('/')

/**
 * latest.json ที่แอป (flavor github) ใช้เช็กอัปเดต — release ใช้ของ GitHub เสมอ
 * เปลี่ยนได้ตอน build เพื่อเทสบน emulator เท่านั้น: -PupdateFeed=http://10.0.2.2:8765/latest.json
 * (แอปโหลด APK ได้เฉพาะจากที่เดียวกับไฟล์นี้)
 */
val updateFeed = providers.gradleProperty("updateFeed")
    .orElse("https://github.com/saycodedevelop/pubpab-premium/releases/latest/download/latest.json").get()

android {
    namespace = "online.olilo.pubpab"
    compileSdk = 36

    // กุญแจเซ็นจริงส่งมาทาง env ตอน CI เท่านั้น (ไม่เก็บใน repo)
    val releaseKey = System.getenv("PUBPAB_KEYSTORE_PATH")
    if (!releaseKey.isNullOrBlank()) {
        val distribution = signingConfigs.create("distribution") {
            storeFile = file(releaseKey)
            storePassword = System.getenv("PUBPAB_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("PUBPAB_KEY_ALIAS")
            keyPassword = System.getenv("PUBPAB_KEY_PASSWORD")
        }
        buildTypes.getByName("release").signingConfig = distribution
    }

    defaultConfig {
        applicationId = "online.olilo.pubpab"
        minSdk = 29
        targetSdk = 36
        versionCode = providers.gradleProperty("releaseVersionCode").orNull?.toInt() ?: distributionCode
        versionName = distributionVersion
        buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
        buildConfigField("String", "UPDATE_FEED", "\"$updateFeed\"")
    }

    // ติดตั้งจากไหน อัปเดตจากที่นั่น:
    // github = ไฟล์ .apk ใน GitHub release — แอปโหลดและติดตั้งเวอร์ชันใหม่เอง (สิทธิ์ REQUEST_INSTALL_PACKAGES)
    // play   = Google Play (.aab) — Play อัปเดตให้ แอปแค่บอกว่ามีเวอร์ชันใหม่ผ่าน In-app updates ของ Play
    // fdroid = F-Droid — แอป F-Droid อัปเดตให้ ไม่มีโค้ดอัปเดตและไม่มีไลบรารีของ Google เลย
    flavorDimensions += "distribution"
    productFlavors {
        create("github") { dimension = "distribution" }
        create("play") { dimension = "distribution" }
        create("fdroid") { dimension = "distribution" }
    }

    // .aab ของ Play: เก็บทุกภาษาไว้ในแอปเดียว — ผู้ใช้เลือกภาษาของแอปแยกจากเครื่องได้ (Locales.kt)
    // ถ้าให้ Play แยกตามภาษา เครื่องจะมีแค่ภาษาของเครื่อง แล้วภาษาที่เลือกในแอปกลายเป็นอังกฤษ
    bundle {
        language { enableSplit = false }
    }

    // ไม่ฝังรายชื่อไลบรารี (เข้ารหัสด้วยกุญแจของ Google) ใน .apk — F-Droid ไม่รับ, Play ใช้จาก .aab อยู่แล้ว
    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

/**
 * CHANGELOG.md (ที่ root ของ repo) ฝังในแอปเป็น assets/CHANGELOG.md — หน้า "เกี่ยวกับ" → "มีอะไรใหม่" อ่านจากไฟล์นี้
 * ได้ changelog ตรงกับเวอร์ชันที่ติดตั้งอยู่ ไม่ต้องใช้เน็ต (ทุก flavor รวม F-Droid ที่ build จาก repo ทั้งก้อน)
 */
abstract class BundleChangelog : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val changelog: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        changelog.get().asFile.copyTo(out.resolve("CHANGELOG.md"))
    }
}

val changelogFile = rootProject.layout.projectDirectory.file("../CHANGELOG.md")

androidComponents {
    onVariants { variant ->
        val bundle = tasks.register<BundleChangelog>("bundle${variant.name.replaceFirstChar { it.uppercase() }}Changelog") {
            changelog.set(changelogFile)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleChangelog::outputDir)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // WebSocket เข้าห้องแชท + โหลดไฟล์จากแอปอื่นในวง LAN
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // เฉพาะแอปจาก Google Play: In-app updates (ไลบรารีของ Google — แอป github/fdroid ไม่มี)
    "playImplementation"("com.google.android.play:app-update-ktx:2.1.0")
    // app-update ดึง fragment รุ่นเก่ามาด้วย (ก่อน 1.3.0 registerForActivityResult ใช้ไม่ได้)
    "playImplementation"("androidx.fragment:fragment:1.8.9")

    testImplementation("junit:junit:4.13.2")
    // android.jar ตอนเทสบน JVM ไม่มี org.json จริง
    testImplementation("org.json:json:20240303")
}
