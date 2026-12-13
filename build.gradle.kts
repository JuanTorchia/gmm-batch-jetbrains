import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

// Security alignment of build-only dependencies; plugin runtime libraries are unchanged.
buildscript {
    dependencies {
        classpath(platform("com.fasterxml.jackson:jackson-bom:2.23.0"))
        classpath("org.jsoup:jsoup:1.24.1")
    }
}

plugins {
    id("java")
    id("org.jetbrains.intellij.platform") version "2.20.1"
    id("org.jetbrains.kotlin.jvm") version "2.4.20"
}

group = "net.gmmhub"
version = project.findProperty("pluginVersion")?.toString() ?: "0.1.0"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        intellijIdea("2026.1.4")
        bundledPlugin("org.jetbrains.plugins.terminal")
        testFramework(TestFrameworkType.Platform)
    }

    testImplementation("junit:junit:4.13.2")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

val fetchCorpus = tasks.register<Exec>("fetchCorpus") {
    group = "verification"
    description = "Downloads the pinned real-world .bat/.cmd corpus and checks every SHA-256."
    inputs.file(layout.projectDirectory.file("test/corpus/sources.json"))
    inputs.file(layout.projectDirectory.file("scripts/fetch-corpus.py"))
    outputs.dir(layout.projectDirectory.dir(".cache/batch-corpus"))
    commandLine("python3", layout.projectDirectory.file("scripts/fetch-corpus.py").asFile.absolutePath)
}

tasks {
    withType<JavaCompile>().configureEach {
        sourceCompatibility = "21"
        targetCompatibility = "21"
    }

    withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
            apiVersion.set(KotlinVersion.KOTLIN_2_3)
            languageVersion.set(KotlinVersion.KOTLIN_2_3)
        }
    }

    test {
        dependsOn(fetchCorpus)
        inputs.dir(layout.projectDirectory.dir("examples"))
        inputs.dir(layout.projectDirectory.dir("test/corpus"))
        systemProperty("batch.corpus.dir", layout.projectDirectory.dir(".cache/batch-corpus").asFile.absolutePath)
        systemProperty("batch.corpus.expected", layout.projectDirectory.file("test/corpus/expected-findings.txt").asFile.absolutePath)
        systemProperty("batch.examples.dir", layout.projectDirectory.dir("examples").asFile.absolutePath)
    }

    // The verifier's default ~/.pluginVerifier extraction directory is unsafe when repositories run it concurrently.
    withType<VerifyPluginTask>().configureEach {
        jvmArgs("-Dplugin.verifier.home.dir=${layout.buildDirectory.dir("plugin-verifier-home").get().asFile.absolutePath}")
    }

    runIde {
        argumentProviders += CommandLineArgumentProvider {
            listOf(layout.projectDirectory.dir("examples").asFile.absolutePath)
        }
        jvmArgumentProviders += CommandLineArgumentProvider {
            listOf(
                "-Didea.trust.all.projects=true",
                "-Djb.consents.confirmation.enabled=false",
                "-Djb.privacy.policy.text=<!--999.999-->",
                "-Dide.show.tips.on.startup.default.value=false",
            )
        }
    }
}

intellijPlatform {
    buildSearchableOptions = false

    pluginConfiguration {
        ideaVersion {
            sinceBuild = "261"
            untilBuild = provider { null }
        }
    }

    pluginVerification {
        ides {
            // -PverifierLocalIdes=/path/a,/path/b reuses already extracted IDEs (saves several GB per IDE).
            val localIdes = providers.gradleProperty("verifierLocalIdes").orNull
            if (localIdes != null) {
                localIdes.split(",").forEach { local(file(it.trim())) }
            } else {
                create(IntelliJPlatformType.IntellijIdea, "2026.1.4")
                create(IntelliJPlatformType.IntellijIdea, "2026.2.3")
                create(IntelliJPlatformType.IntellijIdea, "2026.3")
                // 2026.3.1, latest stable as of 2026-12-13; keep an explicit build for reproducible verification.
                create(IntelliJPlatformType.IntellijIdea, "263.8311.190")
                create(IntelliJPlatformType.PyCharm, "2026.3.1")
            }
        }
    }

    signing {
        certificateChain = System.getenv("CERTIFICATE_CHAIN")
        privateKey = System.getenv("PRIVATE_KEY")
        password = System.getenv("PRIVATE_KEY_PASSWORD")
    }

    publishing {
        token = System.getenv("PUBLISH_TOKEN")
    }
}
