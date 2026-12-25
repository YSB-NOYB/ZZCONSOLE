// ZZCONSOLE 构建口径（与 ZZCORE-NEXT 同工具链：JDK 25 + gradle 9.3，纯 Java 库线）：
//   - 依赖 ../ZZCORE-NEXT 的 jar（外部类路径接线，同 JVM 直接 API，不声明任何 mod 依赖）
//   - fat jar：mainClass 进 manifest，java -jar zzconsole-*.jar 直接跑
//   - 交付名 zzconsole，产物 build/libs/zzconsole-<ver>.jar
plugins {
    application
}

group = "com.hbmzz"
version = "0.1.0+mc26.3"

repositories {
    mavenCentral()
}

dependencies {
    // zzcore-next 真 jar 接线（冻结线 4ee7e67 的 26.3 移植，外部库非 mod）
    implementation(files("../ZZCORE-NEXT/build/libs/zzcore-next-0.1.0+mc26.3.jar"))
}

application {
    mainClass.set("com.hbmzz.zzconsole.ZzConsoleMain")
}

base {
    archivesName = "zzconsole"
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

// fat jar：把依赖（zzcore-next jar）打进同一个 jar，单命令可跑
tasks.jar {
    manifest {
        attributes["Main-Class"] = "com.hbmzz.zzconsole.ZzConsoleMain"
    }
    val runtimeJars = configurations.runtimeClasspath.get()
        .filter { it.name.endsWith(".jar") }
    from(runtimeJars.map { zipTree(it) })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}