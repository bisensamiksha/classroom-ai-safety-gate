import java.util.Properties

plugins {
	kotlin("jvm") version "2.4.21"
	kotlin("plugin.spring") version "2.4.21"
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
	kotlin("plugin.jpa") version "2.4.21"
}

group = "com.classroomgate"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.flywaydb:flyway-database-postgresql")
	implementation("org.jetbrains.kotlin:kotlin-reflect")
	implementation("tools.jackson.module:jackson-module-kotlin")
	developmentOnly("org.springframework.boot:spring-boot-docker-compose")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
	compilerOptions {
		freeCompilerArgs.addAll("-Xjsr305=strict", "-Xemit-jvm-type-annotations")
	}
}

tasks.withType<Test> {
	useJUnitPlatform()
}

// The tests always use the stub classifier, so they never call OpenAI, even with a key in the environment or in
// .env (the app reads .env too). The eval task below picks its classifier on its own.
tasks.named<Test>("test") {
	environment("CLASSIFIER", "stub")
}

tasks.register<Test>("eval") {
	description = "Runs the labelled safety-gate cases and prints the score per category."
	group = "verification"
	testClassesDirs = sourceSets["test"].output.classesDirs
	classpath = sourceSets["test"].runtimeClasspath
	useJUnitPlatform()
	filter { includeTestsMatching("com.classroomgate.eval.EvalTest") }
	outputs.upToDateWhen { false }
	// CLASSIFIER and OPENAI_API_KEY come from the process environment, else from .env (read as properties, like the
	// app's spring.config.import). Nothing here prints a value: the key must never reach the build output.
	val dotEnv = Properties()
	rootProject.file(".env").takeIf { it.isFile }?.reader()?.use { dotEnv.load(it) }
	fun envOrDotEnv(name: String): String? =
		System.getenv(name)?.takeIf { it.isNotBlank() } ?: dotEnv.getProperty(name)?.trim()?.takeIf { it.isNotBlank() }
	environment("CLASSIFIER", envOrDotEnv("CLASSIFIER") ?: "")
	envOrDotEnv("OPENAI_API_KEY")?.let { environment("OPENAI_API_KEY", it) }
	// The local judge (local-judge-D5): off unless JUDGE=ollama; CI never sets it.
	listOf("JUDGE", "JUDGE_MODEL", "JUDGE_OLLAMA_URL", "JUDGE_TIMEOUT_MS").forEach { name -> envOrDotEnv(name)?.let { environment(name, it) } }
	testLogging {
		showStandardStreams = true
		events("failed")
	}
}
