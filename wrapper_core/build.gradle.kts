// SPDX-FileCopyrightText: 2026 MiguelDecimal128
// SPDX-License-Identifier: MIT

plugins {
    id("java")
    id("com.vanniktech.maven.publish")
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
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Rosetta conformance corpora live once in the shared decimal128-resources
// submodule (mounted at <repo>/resources); expose resources/rosetta on the
// test classpath so the getResourceAsStream("/dectest|/fptest|/intel|/native|
// /golden/...") loaders resolve unchanged.
sourceSets {
    test {
        resources {
            srcDir(rootDir.resolve("resources/rosetta"))
            // The Cairo vectors (988 MB) are read from the submodule in place
            // (resources.dir), not copied onto the classpath on every build.
            exclude("cairo/**")
        }
    }
}

tasks.test {
    useJUnitPlatform()
    // The JVM has no compile-time source-path anchor, so hand the telco
    // cross-check test the absolute path to the shared decimal128-resources
    // submodule (mounted at <repo>/resources). Absent files -> the test skips.
    systemProperty("resources.dir", rootProject.file("resources").absolutePath)
}

// --- Maven Central (Central Portal) publication -----------------------------
// vanniktech auto-detects the `java` plugin and configures the main jar plus real
// sources and javadoc jars, all GPG-signed. The former `primitive` module is folded
// into this one (sealed internal.primitive package), so this is a single
// self-contained artifact with no extra coordinate.
mavenPublishing {
    publishToMavenCentral() // Central Portal (default host in 0.37.0)
    signAllPublications()

    coordinates("com.decimal128", "decimal128-java-value-class", rootProject.version.toString())

    pom {
        name.set("decimal128-java-value-class")
        description.set("IEEE 754-2019 decimal128 arithmetic for Java, using Valhalla value classes (JEP 401).")
        inceptionYear.set("2026")
        url.set("https://github.com/migueldecimal128/decimal128-java-value-class")
        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/licenses/MIT")
                distribution.set("https://opensource.org/licenses/MIT")
            }
        }
        developers {
            developer {
                id.set("migueldecimal128")
                name.set("Miguel")
                email.set("miguel@decimal128.com")
                url.set("https://github.com/migueldecimal128")
            }
        }
        scm {
            url.set("https://github.com/migueldecimal128/decimal128-java-value-class")
            connection.set("scm:git:git://github.com/migueldecimal128/decimal128-java-value-class.git")
            developerConnection.set("scm:git:ssh://git@github.com/migueldecimal128/decimal128-java-value-class.git")
        }
    }
}
