import groovy.json.JsonSlurper

extension {
    name = "extensions/extension.mpe"
}

// Traceability: every build carries the commit it was made from, that commit's
// date (not the wall clock, so two builds of one commit stay identical) and the
// Instagram builds it was checked against (compatibility.json, the one list).
fun git(vararg args: String): String = try {
    providers.exec {
        commandLine("git", *args)
        workingDir = rootDir
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} catch (e: Exception) {
    ""
}

val gitCommit = git("rev-parse", "--short=12", "HEAD").ifEmpty { "unknown" }
val gitDirty = git("status", "--porcelain", "--untracked-files=no").isNotEmpty()
val gitDate = git("log", "-1", "--format=%cI").ifEmpty { "unknown" }

// Instagram builds of compatibility.json with the given statuses, comma-separated.
@Suppress("UNCHECKED_CAST")
fun instagramWithStatus(vararg statuses: String): String = try {
    val json = JsonSlurper().parse(rootDir.resolve("compatibility.json")) as Map<String, Any?>
    (json["tested"] as List<Map<String, Any?>>)
        .filter { it["status"] in statuses }
        .mapNotNull { it["instagram"] as? String }
        .joinToString(",")
} catch (e: Exception) {
    ""
}

val testedInstagram = instagramWithStatus("ok", "partial")
val partialInstagram = instagramWithStatus("partial")

android {
    namespace = "com.feurstagram.extension"
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        buildConfigField("String", "GIT_COMMIT", "\"$gitCommit${if (gitDirty) "-dirty" else ""}\"")
        buildConfigField("String", "COMMIT_DATE", "\"$gitDate\"")
        buildConfigField("String", "TESTED_INSTAGRAM", "\"$testedInstagram\"")
        buildConfigField("String", "PARTIAL_INSTAGRAM", "\"$partialInstagram\"")
    }
}

// Same sources, same archive: no file timestamps, a stable entry order.
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
