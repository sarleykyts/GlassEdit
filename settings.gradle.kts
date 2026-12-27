pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "GlassEdit"

// Single Android module target for Code On The Go (CoGo) Quick Build.
// Shared pure-Kotlin domain/util files are already mirrored inside app/src/main/java/com/glassedit/
// so CoGo builds :app standalone with zero multi-module errors.
include(":app")

// Optional desktop build target for PC / GitHub Actions only:
//   ./gradlew -Pglassedit.includeDesktop=true :desktopApp:run
//   ./gradlew -Pglassedit.includeDesktop=true :desktopApp:packageDistributionForCurrentOS
val includeDesktop = providers.gradleProperty("glassedit.includeDesktop")
    .map { it.toBoolean() }
    .getOrElse(false)
if (includeDesktop) {
    include(":shared")
    include(":desktopApp")
}
