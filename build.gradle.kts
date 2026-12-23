val logbackVersion = "1.6.10"
val ktorVersion = "3.6.3"
val flywayVersion = "13.15.0"
val hikariVersion = "7.1.0"
val logstashEncoderVersion = "9.0"
val postgresVersion = "42.7.15"
val tokenValidationVersion = "7.1.10"
val jacksonVersion = "2.23.1"
val assertkVersion = "0.28.1"
val kafkaClientsVersion = "4.4.0"
val mockkVersion = "1.14.13"
val kafkaAvroSerializerVersion = "8.3.2"
val shedlockVersion = "7.12.0"
val pitestVersion = "1.15.0"
val mockOAuth2ServerVersion = "8.1.0"
val avroVersion = "1.12.2"
val testcontainersVersion = "2.0.5"
val rapidsAndRiversVersion = "2026120808331796715208"
val jvmVersion = 25


plugins {
    application
    kotlin("jvm") version "2.5.0"
    id("io.github.ben-manes.versions") version "0.67.0"
    id("com.github.davidmc24.gradle.plugin.avro") version "1.9.1"
    id("info.solidsoft.pitest") version "1.19.0"
    idea
}

pitest {
    targetClasses = setOf("no.nav.statistikkapi.*")
    targetTests = setOf("no.nav.statistikkapi.*")
    useClasspathFile = true
}

kotlin {
    jvmToolchain(jvmVersion)
}
java { // Nødvendig fordi Avro genererer Java kildekode
    toolchain.languageVersion.set(JavaLanguageVersion.of(jvmVersion))
}

application {
    mainClass.set("no.nav.statistikkapi.ApplicationKt")
}

kotlin.sourceSets["main"].kotlin.srcDirs("src")
kotlin.sourceSets["test"].kotlin.srcDirs("test")
sourceSets["main"].resources.srcDirs("resources")
sourceSets["test"].resources.srcDirs("testresources")

repositories {
    mavenCentral()
    maven("https://jcenter.bintray.com/")
    maven("https://packages.confluent.io/maven/")
    maven("https://jitpack.io")

    // Fiks poison pill
    maven("https://github-package-registry-mirror.gc.nav.no/cached/maven-release")
}

dependencies {
    // BOMs
    implementation(platform("io.ktor:ktor-bom:$ktorVersion"))
    testImplementation(platform("org.testcontainers:testcontainers-bom:$testcontainersVersion"))

    implementation("ch.qos.logback:logback-classic:$logbackVersion")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:$jacksonVersion")
    implementation("com.github.navikt.rapids-and-rivers:rapids-and-rivers:$rapidsAndRiversVersion")
    implementation("com.zaxxer:HikariCP:$hikariVersion")
    implementation("io.confluent:kafka-avro-serializer:$kafkaAvroSerializerVersion") {
        exclude(group = "org.apache.kafka", module = "kafka-clients")
    }
    implementation("io.ktor:ktor-client-apache")
    implementation("io.ktor:ktor-client-content-negotiation")
    implementation("io.ktor:ktor-client-core")
    implementation("io.ktor:ktor-client-jackson")
    implementation("io.ktor:ktor-serialization-jackson")
    implementation("io.ktor:ktor-server-auth-jvm")
    implementation("io.ktor:ktor-server-call-logging")
    implementation("io.ktor:ktor-server-content-negotiation")
    implementation("io.ktor:ktor-server-metrics-micrometer")
    implementation("io.ktor:ktor-server-netty")
    implementation(kotlin("reflect"))
    implementation(kotlin("stdlib-jdk8"))
    implementation("net.javacrumbs.shedlock:shedlock-core:$shedlockVersion")
    implementation("net.javacrumbs.shedlock:shedlock-provider-jdbc:$shedlockVersion")
    implementation("net.logstash.logback:logstash-logback-encoder:$logstashEncoderVersion")
    implementation("no.nav.security:token-validation-ktor-v3:$tokenValidationVersion")
    implementation("org.apache.avro:avro:$avroVersion")
    implementation("org.apache.kafka:kafka-clients:$kafkaClientsVersion")
    implementation("org.flywaydb:flyway-core:$flywayVersion")
    implementation("org.flywaydb:flyway-database-postgresql:$flywayVersion")
    implementation("org.postgresql:postgresql:$postgresVersion")
    runtimeOnly("io.ktor:ktor-client-auth")

    testImplementation("com.willowtreeapps.assertk:assertk-jvm:$assertkVersion")
    testImplementation("com.github.navikt.rapids-and-rivers:rapids-and-rivers-test:$rapidsAndRiversVersion")
    testImplementation("info.solidsoft.gradle.pitest:gradle-pitest-plugin:$pitestVersion")
    testImplementation("io.ktor:ktor-client-mock")
    testImplementation("io.ktor:ktor-client-apache5")
    testImplementation("io.ktor:ktor-server-cio")
    testImplementation("io.ktor:ktor-server-test-host") {
        exclude(group = "org.eclipse.jetty")
    }
    testImplementation("io.mockk:mockk:$mockkVersion")
    testImplementation(kotlin("test"))
    testImplementation("no.nav.security:mock-oauth2-server:$mockOAuth2ServerVersion")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers")
}
