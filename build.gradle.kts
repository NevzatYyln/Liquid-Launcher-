plugins {
    // AGP 9 içinde Kotlin desteği hazır gelir, ayrı kotlin-android eklentisi gerekmez
    id("com.android.application") version "9.2.0" apply false
    // Compose derleyici eklentisi, Kotlin sürümüyle aynı olmalı (AGP 9.2.0 → Kotlin 2.3.10)
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.10" apply false
}
