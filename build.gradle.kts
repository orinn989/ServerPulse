import java.time.Instant

plugins {
    java
}

group = "io.github.orinn989"
version = "0.2.0"

val paperApi = "1.21.11-R0.1-SNAPSHOT"
val sqlite = "org.xerial:sqlite-jdbc:3.47.1.0"
val embedded by configurations.creating
val cloudEmbedded by configurations.creating

repositories {
    if (providers.gradleProperty("useMavenLocal").isPresent) {
        mavenLocal()
    }
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/") {
        content {
            includeGroup("io.papermc.paper")
            includeGroup("net.md-5")
            includeGroup("com.mojang")
        }
    }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApi")
    implementation(sqlite)
    embedded(sqlite) { isTransitive = false }
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

val buildTimestamp = providers.environmentVariable("SOURCE_DATE_EPOCH")
    .map { Instant.ofEpochSecond(it.toLong()).toString() }.orElse("unknown")

val buildMetadata = mapOf(
    "version" to version.toString(),
    "apiVersion" to "1.21.11",
    "paperApi" to paperApi,
    "gradleVersion" to gradle.gradleVersion,
    "javaTarget" to "21",
    "revision" to providers.environmentVariable("GITHUB_SHA").orElse("unknown").get(),
    "gitBranch" to providers.environmentVariable("GITHUB_REF_NAME").orElse("unknown").get(),
    "buildId" to providers.environmentVariable("GITHUB_RUN_ID").orElse("local").get(),
    "buildTimestamp" to buildTimestamp.get()
)

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
}

tasks.processResources {
    inputs.properties(buildMetadata)
    filesMatching(listOf("plugin.yml", "serverpulse-build.properties")) {
        expand(buildMetadata)
    }
}

tasks.jar {
    from({ embedded.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF", "META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA",
            "META-INF/versions/**/module-info.class", "module-info.class")
    }
    manifest.attributes("Multi-Release" to "true")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.test {
    useJUnitPlatform()
    val postgresIntegration = providers.environmentVariable("SP_TEST_POSTGRES_URL").isPresent
    inputs.property("postgresIntegration", postgresIntegration)
    outputs.upToDateWhen { !postgresIntegration }
    val testTemp = layout.buildDirectory.dir("tmp/serverpulse-tests")
    systemProperty("java.io.tmpdir", testTemp.get().asFile.absolutePath)
    doFirst { testTemp.get().asFile.mkdirs() }
}

val watchdog by sourceSets.creating
val cloud by sourceSets.creating {
    java.srcDir("src/shared/java")
}
sourceSets.main { java.srcDir("src/shared/java") }

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    add(cloud.implementationConfigurationName, "org.postgresql:postgresql:42.7.10")
    add(cloud.implementationConfigurationName, "com.google.code.gson:gson:2.11.0")
    cloudEmbedded("org.postgresql:postgresql:42.7.10") { isTransitive = false }
    cloudEmbedded("com.google.code.gson:gson:2.11.0") { isTransitive = false }
    testImplementation(cloud.output)
    testImplementation(watchdog.output)
    testRuntimeOnly("org.postgresql:postgresql:42.7.10")
}

val watchdogJar by tasks.registering(Jar::class) {
    archiveClassifier = "watchdog"
    from(watchdog.output)
    manifest.attributes("Main-Class" to "io.github.orinn989.serverpulse.watchdog.WatchdogMain")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

val cloudJar by tasks.registering(Jar::class) {
    archiveClassifier = "cloud"
    from(cloud.output)
    from({ cloudEmbedded.map { zipTree(it) } }) {
        exclude("META-INF/MANIFEST.MF", "META-INF/versions/**/module-info.class", "module-info.class")
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest.attributes("Main-Class" to "io.github.orinn989.serverpulse.cloud.CloudMain", "Multi-Release" to "true")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.register<Jar>("foliaTestJar") {
    val normal = tasks.jar
    dependsOn(normal)
    archiveClassifier = "folia-qa"
    from({ zipTree(normal.get().archiveFile.get().asFile) }) {
        exclude("plugin.yml", "META-INF/MANIFEST.MF")
    }
    from(layout.buildDirectory.file("resources/main/plugin.yml")) {
        filter { line: String -> if (line.startsWith("name:")) "$line\nfolia-supported: true" else line }
    }
    manifest.attributes("Multi-Release" to "true")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.assemble { dependsOn(watchdogJar, cloudJar) }
