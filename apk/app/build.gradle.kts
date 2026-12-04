plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// เวอร์ชันมาจาก gradle.properties (appVersion) หรือ -PreleaseVersionName ตอน CI ออก release
val distributionVersion = providers.gradleProperty("releaseVersionName").orElse(providers.gradleProperty("appVersion")).get()
val versionParts = distributionVersion.split('.').map { it.toInt() }
val distributionCode = versionParts[0] * 1_000_000 + versionParts[1] * 1000 + versionParts[2]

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
    compileSdk = 35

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
        targetSdk = 35
        versionCode = providers.gradleProperty("releaseVersionCode").orNull?.toInt() ?: distributionCode
        versionName = distributionVersion
        buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
        buildConfigField("String", "UPDATE_FEED", "\"$updateFeed\"")
    }

    // github = ไฟล์ .apk ใน GitHub release (อัปเดตตัวเองจาก release ล่าสุด)
    // store  = สำหรับ F-Droid / store อื่น (store อัปเดตให้ — ไม่มีโค้ดโหลด/ติดตั้งแอป ไม่มีสิทธิ์ REQUEST_INSTALL_PACKAGES)
    flavorDimensions += "distribution"
    productFlavors {
        create("github") { dimension = "distribution" }
        create("store") { dimension = "distribution" }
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

    testImplementation("junit:junit:4.13.2")
    // android.jar ตอนเทสบน JVM ไม่มี org.json จริง
    testImplementation("org.json:json:20240303")
}
