// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

// Manual microbenchmark module: decimal128 vs java.math.BigDecimal.
// Not a shipping module — depends on wrapper_core, run with `./gradlew :benchmark:run`.
plugins {
    id("java")
    id("application")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(28)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":wrapper_core"))
}

application {
    mainClass.set(project.findProperty("mainClass") as String? ?: "bench.telco.TelcoBench")
}

// The JVM has no compile-time source-path anchor, so hand the run task the
// absolute path to the decimal128-resources submodule (cwd-independent).
tasks.named<JavaExec>("run") {
    systemProperty("resources.dir", rootProject.file("resources").absolutePath)
}

