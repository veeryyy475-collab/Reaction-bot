plugins {
    id 'com.android.application'
}

android {
    namespace 'com.reaction.trainer'
    compileSdk 34

    defaultConfig {
        applicationId 'com.reaction.trainer'
        minSdk 24
        targetSdk 34
        versionCode 1
        versionName '0.1'
    }

    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
    }
}
