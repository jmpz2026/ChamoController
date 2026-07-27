import com.google.protobuf.gradle.id
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.protobuf)
}

// Modulo JVM puro a proposito: todo el protocolo (TLS, framing, protobuf, cripto)
// usa solo APIs estandar de Java, asi que se compila y se testea contra un servidor
// de TV falso sin emulador ni SDK de Android.
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }
    generateProtoTasks {
        all().configureEach {
            builtins {
                // javalite: runtime pequeno, pensado para Android.
                named("java") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    api(project(":protocol:api"))
    implementation(project(":core:common"))
    implementation(libs.protobuf.javalite)
    implementation(libs.okio)
    implementation(libs.bouncycastle.pkix)
    implementation(libs.bouncycastle.prov)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
