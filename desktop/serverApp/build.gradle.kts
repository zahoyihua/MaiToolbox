import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.json:json:20240303")
    implementation("com.sun.mail:jakarta.mail:2.0.1")
}

compose.desktop {
    application {
        mainClass = "com.sdgb.server.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.AppImage)
            modules("jdk.httpserver")
            packageName = "MaiDesktop"
            packageVersion = "1.0.0"
            description = "MaiToolbox phone server"
            vendor = "SDGB"
            windows {
                menuGroup = "MaiToolbox"
                shortcut = true
            }
        }
    }
}

/**
 * 无界面服务端：`java -jar maitoolbox-server.jar --port 8737`
 * 产物在 build/libs/maitoolbox-server.jar，带全部依赖，只需要 JDK 17。
 */
tasks.register<Jar>("serverJar") {
    group = "distribution"
    description = "打包无界面服务端（含依赖）"
    archiveBaseName.set("maitoolbox-server")
    archiveVersion.set("1.0.0")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes["Main-Class"] = "com.sdgb.server.ServerMainKt"
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get()
            .filter { it.name.endsWith(".jar") }
            .map { zipTree(it) }
    })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**/module-info.class")
}
