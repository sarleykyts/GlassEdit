buildscript {
    configurations.all {
        resolutionStrategy {
            force("com.google.errorprone:error_prone_annotations:2.36.0")
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
