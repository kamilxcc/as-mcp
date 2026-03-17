// ~/code/as-mcp-plugin/build.gradle.kts
plugins {
    id("org.jetbrains.intellij") version "1.17.4"
    kotlin("jvm") version "1.9.25"
}

group = "com.tencent.asmcp"
version = "1.0.0"

repositories {
    mavenCentral()
}

intellij {
    version.set("2024.2")
    type.set("IC")  // IntelliJ IDEA Community，兼容 Android Studio
    plugins.set(listOf("com.intellij.java"))  // 提供 JavaPsiFacade、PsiShortNamesCache 等 API
}

kotlin {
    jvmToolchain(17)
}

tasks {
    patchPluginXml {
        sinceBuild.set("242")
        untilBuild.set("243.*")
    }
}
