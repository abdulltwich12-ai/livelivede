plugins {
  kotlin("jvm") version "1.9.24"
  kotlin("plugin.serialization") version "1.9.24"
  application
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
  }
}

tasks.withType<JavaCompile>().configureEach {
  options.release.set(17)
}

application {
  mainClass.set("com.liveminimal.server.ServerMainKt")
}

dependencies {
  implementation("io.ktor:ktor-server-core-jvm:2.3.12")
  implementation("io.ktor:ktor-server-netty-jvm:2.3.12")
  implementation("io.ktor:ktor-server-websockets-jvm:2.3.12")
  implementation("io.ktor:ktor-websockets-jvm:2.3.12")
  implementation("io.ktor:ktor-server-content-negotiation-jvm:2.3.12")
  implementation("io.ktor:ktor-serialization-kotlinx-json-jvm:2.3.12")

  implementation("ch.qos.logback:logback-classic:1.5.6")
  implementation("com.zaxxer:HikariCP:5.1.0")
  implementation("org.postgresql:postgresql:42.7.4")
}
