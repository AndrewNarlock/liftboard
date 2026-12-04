import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    java
    jacoco
    id("org.springframework.boot") version "4.2.0"
    id("org.owasp.dependencycheck") version "13.0.0"
}

group = "com.liftboard"
version = "0.1.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

val springdocVersion = "3.2.1"
val archunitVersion = "1.5.1"
// Not managed by Spring Boot. Each is free and open source (docs/adr/0006, docs/adr/0007).
val bouncyCastleVersion = "1.87"   // Argon2id for Spring Security's password encoder
val bucket4jVersion = "8.23.0"     // token-bucket rate limits
val awsSdkVersion = "2.59.10"       // S3 client for Cloudflare R2 (S3-compatible)
val greenmailVersion = "2.1.15"    // in-memory SMTP server for tests

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    annotationProcessor(platform(SpringBootPlugin.BOM_COORDINATES))

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-api:$springdocVersion")
    // Signs and checks our access tokens, and checks Apple and Google ID tokens (Nimbus JOSE).
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.bouncycastle:bcprov-jdk18on:$bouncyCastleVersion")
    implementation("com.bucket4j:bucket4j_jdk17-core:$bucket4jVersion")
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation(platform("software.amazon.awssdk:bom:$awsSdkVersion"))
    implementation("software.amazon.awssdk:s3") {
        // The blocking JDK HTTP client below is enough; skip the Netty and Apache clients.
        exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
        exclude(group = "software.amazon.awssdk", module = "apache-client")
    }
    implementation("software.amazon.awssdk:url-connection-client")

    runtimeOnly("org.postgresql:postgresql")

    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("com.tngtech.archunit:archunit:$archunitVersion")
    testImplementation("com.icegreen:greenmail-junit5:$greenmailVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing", "-Xlint:-serial", "-Werror", "-parameters"))
}

springBoot {
    // Exposes the build version to the application (shown by GET /api/v1/health).
    buildInfo {
        // Leave the build time out so the jar is reproducible and Docker layers cache well.
        excludes = setOf("time")
    }
}

tasks.bootJar {
    // A fixed name, so the Dockerfile does not change when the version does.
    archiveFileName = "liftboard-api.jar"
}

tasks.processResources {
    // Folder documentation is for people reading the repo, not for the packaged application.
    exclude("**/README.md")
}

tasks.jar {
    // Only the runnable Spring Boot jar is needed, not a second "plain" one.
    enabled = false
}

// Known-vulnerability scan of every dependency (docs/PLAN.md section 7). Run by security.yml with
// ./gradlew dependencyCheckAnalyze. It needs a free NVD API key in NVD_API_KEY to finish in
// reasonable time: https://nvd.nist.gov/developers/request-an-api-key
dependencyCheck {
    failBuildOnCVSS = 7.0f
    formats = listOf("HTML", "SARIF")
    nvd {
        apiKey = System.getenv("NVD_API_KEY")
    }
}

// The committed API contract. The integration suite fails if the running API drifts from it.
val openApiSpec = rootProject.layout.projectDirectory.file("../docs/api/openapi.json")

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed", "skipped")
        showStackTraces = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    systemProperty("liftboard.openapi.spec", openApiSpec.asFile.absolutePath)
    systemProperty("liftboard.openapi.update", providers.gradleProperty("updateOpenApi").isPresent)
}

// Fast tests: no database, no Docker. Runs in seconds on any machine.
tasks.test {
    useJUnitPlatform {
        excludeTags("integration", "seed")
    }
}

// The Phase 3 check on the 1,000,000-lift seed: run tools/seed/seed.sql against the test database
// first (tools/seed/README.md). Not part of check, because it needs the seed and takes minutes.
tasks.register<Test>("seedCheck") {
    description = "Checks the SQL leaderboard against a reference ranking on the seeded database."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("seed")
    }
    testLogging {
        showStandardStreams = true
    }
    outputs.upToDateWhen { false }
}

// Integration tests: real PostgreSQL with PostGIS through Testcontainers (needs Docker),
// or an existing database when LIFTBOARD_TEST_DB_URL is set. See backend/README.md.
val integrationTest = tasks.register<Test>("integrationTest") {
    description = "Runs tests tagged 'integration' against a real PostgreSQL with PostGIS."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("integration")
    }
    shouldRunAfter(tasks.test)
    // The contract test reads (or, with -PupdateOpenApi, rewrites) the committed spec.
    inputs.files(openApiSpec).withPathSensitivity(PathSensitivity.NONE)
    if (providers.gradleProperty("updateOpenApi").isPresent) {
        outputs.upToDateWhen { false }
    }
}

// Coverage gate from docs/PLAN.md section 8: 85% of lines in domain/ and service/ packages.
val coverageGatedClasses = listOf("com/liftboard/*/domain/**", "com/liftboard/*/service/**")

tasks.jacocoTestReport {
    dependsOn(tasks.test, integrationTest)
    executionData(fileTree(layout.buildDirectory) { include("jacoco/*.exec") })
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.test, integrationTest)
    executionData(fileTree(layout.buildDirectory) { include("jacoco/*.exec") })
    classDirectories.setFrom(
        sourceSets.main.get().output.classesDirs.asFileTree.matching { include(coverageGatedClasses) }
    )
    violationRules {
        rule {
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.85".toBigDecimal()
            }
        }
    }
}

tasks.check {
    dependsOn(integrationTest, tasks.jacocoTestCoverageVerification)
    finalizedBy(tasks.jacocoTestReport)
}
