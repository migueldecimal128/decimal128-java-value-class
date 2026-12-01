plugins {
    id("java")
    id("com.vanniktech.maven.publish") version "0.37.0" apply false
}

group = "com.decimal128"
version = "1.0.0-beta1" // single source of truth; the published module reads rootProject.version

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
// Valhalla (JEP 401) value classes are a preview feature of the Valhalla EA JDK
// (openjdk-27-jep401ea3, installed at ~/Library/Java/JavaVirtualMachines/
// jdk-27-valhalla-jep401ea3.jdk; subprojects select it via toolchain 27). Every
// compile, test, run and javadoc step must pass --enable-preview.
subprojects {
    tasks.withType<JavaCompile>().configureEach {
        options.compilerArgs.add("--enable-preview")
    }
    tasks.withType<Test>().configureEach {
        jvmArgs("--enable-preview")
    }
    tasks.withType<JavaExec>().configureEach {
        jvmArgs("--enable-preview")
    }
    tasks.withType<Javadoc>().configureEach {
        (options as StandardJavadocDocletOptions).apply {
            addBooleanOption("-enable-preview", true)
            addStringOption("source", "27")
        }
    }
}
