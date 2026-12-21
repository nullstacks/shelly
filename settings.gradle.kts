pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "Shelly"
include(":app")
if (providers.gradleProperty("shellyBenchmark").orNull == "true") include(":benchmark")
