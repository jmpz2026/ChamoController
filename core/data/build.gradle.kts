plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.chamo.controller.core.data"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":protocol:api"))
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
