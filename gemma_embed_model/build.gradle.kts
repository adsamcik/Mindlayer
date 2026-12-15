import java.nio.file.Files

plugins {
    id("mindlayer.assetpack")
}

val modelFileName = "embeddinggemma-2-text-270m.litertlm"
val modelCachePath = (rootProject.extra["mindlayerModelCachePath"] as? String).orEmpty()
val releaseTaskRequested = gradle.startParameter.taskNames.any {
    it.contains("Release") && !it.contains("UnitTest")
}

val provisionReleaseModelAssets = tasks.register("provisionReleaseModelAssets") {
    group = "build"
    description = "Stages the pinned EmbeddingGemma 2 container for the on-demand pack."
    inputs.property("modelFileName", modelFileName)
    inputs.property("modelCachePath", modelCachePath)
    inputs.property("required", releaseTaskRequested)
    inputs.property("assetsDir", layout.projectDirectory.dir("src/main/assets").asFile.absolutePath)
    inputs.property(
        "legacyBackupDir",
        rootProject.layout.projectDirectory.dir(".models/legacy-embedding-assets").asFile.absolutePath,
    )

    doLast {
        val props = inputs.properties
        if (props["required"] != true) return@doLast
        val assetsDir = File(props["assetsDir"] as String)
        val fileName = props["modelFileName"] as String
        val target = assetsDir.resolve(fileName)
        val cachePath = props["modelCachePath"] as String
        val source = cachePath.takeIf(String::isNotEmpty)?.let { File(it, fileName) }
        if (source?.isFile == true && source.canonicalFile != target.canonicalFile) {
            source.copyTo(target, overwrite = true)
        }
        if (!target.isFile || target.length() == 0L) {
            throw GradleException("The on-demand pack needs '$fileName' in MINDLAYER_MODEL_CACHE or -Pmindlayer.modelCache.")
        }

        // Old releases staged these files in the same folder. Preserve any
        // locally staged copies outside the asset pack so they cannot ship.
        val legacy = listOf("embedding-gemma-300m-v1.tflite", "embedding-gemma-300m-v1.spm.model")
            .map(assetsDir::resolve)
            .filter(File::isFile)
        if (legacy.isNotEmpty()) {
            val backupDir = File(props["legacyBackupDir"] as String).apply { mkdirs() }
            val backup = Files.createTempDirectory(backupDir.toPath(), "v1-")
            legacy.forEach { Files.move(it.toPath(), backup.resolve(it.name)) }
            logger.lifecycle("Preserved locally staged EmbeddingGemma 1 files in $backup.")
        }
    }
}

tasks.configureEach {
    if ((name == "preBuild" || name == "assemble" || name == "assembleDebug" || name.contains("Release")) &&
        name != "provisionReleaseModelAssets"
    ) {
        dependsOn(provisionReleaseModelAssets)
    }
}

tasks.register("assembleDebug") {
    group = "build"
    description = "Alias for assemble so CI gates can target debug-like asset-pack builds."
    dependsOn("assemble")
}
