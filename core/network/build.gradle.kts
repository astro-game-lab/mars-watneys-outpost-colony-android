plugins { `java-library`; alias(libs.plugins.kotlin.jvm) }
kotlin { jvmToolchain(21); compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies { testImplementation(libs.junit) }
dependencies { api(project(":core:protocol")); api(libs.coroutines.core); implementation(libs.okhttp); testImplementation(libs.coroutines.test); testImplementation(libs.okhttp.mockwebserver) }
