// ZZCONSOLE — zzcore-next 的纯 Java 控制台前端（总监 2026-12-25：写个 exe 直接接上 zzcore 玩）
// 交付物是 fat jar（java -jar 即"exe"），零 Minecraft、零 Forge，只依赖 zzcore-next jar。
rootProject.name = "zzconsole"

pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}