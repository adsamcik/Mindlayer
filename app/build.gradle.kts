import com.android.build.api.variant.HasUnitTestBuilder
import java.util.Properties
import java.util.Base64
import java.security.MessageDigest
import java.util.zip.ZipFile

plugins {
    id("mindlayer.android.application")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.compose)
}

// ── Release signing ───────────────────────────────────────────────────────────
// Direct Gradle builds can use keystore.properties or CI environment variables.
// Android Studio's Generate Signed App Bundle / APK wizard injects signing
// properties for that invocation, so it needs no project-local credentials.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val localReleaseKeystore = keystoreProperties.getProperty("storeFile")?.let(rootProject::file)
val hasLocalReleaseKeystore = localReleaseKeystore?.exists() == true
val ciKeystoreBase64 = providers.environmentVariable("ANDROID_KEYSTORE_BASE64").orNull?.takeIf { it.isNotBlank() }
val ciKeystorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val ciKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull?.takeIf { it.isNotBlank() }
val ciKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val ciReleaseKeystore = ciKeystoreBase64?.let { encoded ->
    layout.buildDirectory.file("generated/signing/ci-release.jks").get().asFile.also { file ->
        file.parentFile.mkdirs()
        file.writeBytes(Base64.getDecoder().decode(encoded))
    }
}
val hasCiReleaseKeystore =
    ciReleaseKeystore != null && ciKeystorePassword != null && ciKeyAlias != null && ciKeyPassword != null
val hasReleaseKeystore = hasLocalReleaseKeystore || hasCiReleaseKeystore
val hasInjectedReleaseSigning = listOf(
    "android.injected.signing.store.file",
    "android.injected.signing.store.password",
    "android.injected.signing.key.alias",
    "android.injected.signing.key.password",
).all { propertyName ->
    providers.gradleProperty(propertyName).orNull?.isNotBlank() == true
}
val allowUnsignedRelease = providers.gradleProperty("mindlayer.allowUnsignedRelease")
    .orNull
    ?.equals("true", ignoreCase = true) == true
val validateReleaseSigning = tasks.register("validateReleaseSigning") {
    group = "verification"
    description = "Requires signing credentials for Play-bound release packaging."
    inputs.property("hasReleaseSigning", hasReleaseKeystore || hasInjectedReleaseSigning)
    inputs.property("allowUnsignedRelease", allowUnsignedRelease)
    doLast {
        val signingConfigured = inputs.properties["hasReleaseSigning"] == true
        val unsignedAllowed = inputs.properties["allowUnsignedRelease"] == true
        if (!signingConfigured && !unsignedAllowed) {
            throw GradleException(
                "Release packaging requires Android Studio's Generate Signed App Bundle / APK flow, " +
                    "keystore.properties, or ANDROID_KEYSTORE_* credentials. " +
                    "For local bundle diagnostics only, pass -Pmindlayer.allowUnsignedRelease=true; " +
                    "never upload that unsigned AAB to Play.",
            )
        }
    }
}

// SHA precedence for every model digest the release guards + BuildConfig need:
//   1. explicit -P<name>Sha256 (CI / power-user override), else
//   2. the digest computed once from the local cache in the root build, else
//   3. "" (debug advisory; release guards below fail closed).
// See the "Release model provisioning" block in the root build.gradle.kts.
@Suppress("UNCHECKED_CAST")
val releaseModelShas: Map<String, String> =
    (rootProject.extra["mindlayerModelShas"] as? Map<String, String>).orEmpty()

fun resolveModelSha(propName: String, cacheFileName: String): String {
    val explicit = project.findProperty(propName)
        ?.toString()
        ?.trim()
        ?.lowercase()
        ?.takeIf { it.isNotEmpty() }
    val derived = releaseModelShas[cacheFileName]
    if (explicit != null && derived != null && explicit != derived) {
        throw GradleException(
            "-P$propName does not match the SHA-256 derived from '$cacheFileName' in the selected model cache.",
        )
    }
    return derived ?: explicit.orEmpty()
}

val modelSha256 = resolveModelSha("modelSha256", "gemma-4-E2B-it.litertlm")

val paddleOcrDetSha256 = resolveModelSha("paddleOcrDetSha256", "paddleocr-ppocrv5-mobile-det.tflite")
val paddleOcrRecSha256 = resolveModelSha("paddleOcrRecSha256", "paddleocr-ppocrv5-mobile-rec.tflite")
val paddleOcrClsSha256 = resolveModelSha("paddleOcrClsSha256", "paddleocr-ppocrv5-mobile-cls.tflite")
val paddleOcrDictSha256 = resolveModelSha("paddleOcrDictSha256", "paddleocr-ppocrv5-mobile-dict.txt")

val embeddingModelSha256 = resolveModelSha("embeddingModelSha256", "embedding-gemma-300m-v1.tflite")
val embeddingTokenizerSha256 = resolveModelSha("embeddingTokenizerSha256", "embedding-gemma-300m-v1.spm.model")

// Resolve the asset-pack integrity-manifest paths at configuration time so the
// validator doLast actions capture plain Strings (config-cache safe) instead of
// referencing rootProject at execution time.
val gemmaIntegrityManifestPath: String = rootProject.layout.projectDirectory
    .file("gemma_model/src/main/assets/model_integrity.json").asFile.absolutePath
val paddleIntegrityManifestPath: String = rootProject.layout.projectDirectory
    .file("paddleocr_model/src/main/assets/paddleocr_model_integrity.json").asFile.absolutePath
val embeddingIntegrityManifestPath: String = rootProject.layout.projectDirectory
    .file("gemma_embed_model/src/main/assets/embedding_model_integrity.json").asFile.absolutePath
val paddleAssetPaths = mapOf(
    "detection" to rootProject.layout.projectDirectory
        .file("paddleocr_model/src/main/assets/paddleocr-ppocrv5-mobile-det.tflite").asFile.absolutePath,
    "recognition" to rootProject.layout.projectDirectory
        .file("paddleocr_model/src/main/assets/paddleocr-ppocrv5-mobile-rec.tflite").asFile.absolutePath,
    "orientation" to rootProject.layout.projectDirectory
        .file("paddleocr_model/src/main/assets/paddleocr-ppocrv5-mobile-cls.tflite").asFile.absolutePath,
    "dictionary" to rootProject.layout.projectDirectory
        .file("paddleocr_model/src/main/assets/paddleocr-ppocrv5-mobile-dict.txt").asFile.absolutePath,
)
val embeddingAssetPaths = mapOf(
    "weights" to rootProject.layout.projectDirectory
        .file("gemma_embed_model/src/main/assets/embedding-gemma-300m-v1.tflite").asFile.absolutePath,
    "tokenizer" to rootProject.layout.projectDirectory
        .file("gemma_embed_model/src/main/assets/embedding-gemma-300m-v1.spm.model").asFile.absolutePath,
)
val releaseAssetAllowlists = mapOf(
    rootProject.layout.projectDirectory.dir("gemma_model/src/main/assets").asFile.absolutePath to setOf(
        ".gitkeep",
        "model_integrity.json",
        "gemma-4-E2B-it.litertlm.part1",
        "gemma_part_1_integrity.json",
    ),
    rootProject.layout.projectDirectory.dir("gemma_model_part_2/src/main/assets").asFile.absolutePath to setOf(
        ".gitkeep",
        "gemma-4-E2B-it.litertlm.part2",
        "gemma_part_2_integrity.json",
    ),
    rootProject.layout.projectDirectory.dir("gemma_embed_model/src/main/assets").asFile.absolutePath to setOf(
        ".gitkeep",
        "embedding_model_integrity.json",
        "embedding-gemma-300m-v1.tflite",
        "embedding-gemma-300m-v1.spm.model",
    ),
    rootProject.layout.projectDirectory.dir("paddleocr_model/src/main/assets").asFile.absolutePath to setOf(
        ".gitkeep",
        "paddleocr_model_integrity.json",
        "paddleocr-ppocrv5-mobile-det.tflite",
        "paddleocr-ppocrv5-mobile-rec.tflite",
        "paddleocr-ppocrv5-mobile-cls.tflite",
        "paddleocr-ppocrv5-mobile-dict.txt",
    ),
)
val expectedReleaseAssetPackNames = setOf(
    "gemma_model",
    "gemma_model_part_2",
    "gemma_embed_model",
    "paddleocr_model",
)
val releaseBundleFile = layout.buildDirectory.file("outputs/bundle/release/app-release.aab")

val validateReleaseAssetPackContents = tasks.register("validateReleaseAssetPackContents") {
    dependsOn(
        ":provisionGemmaFragments",
        ":gemma_embed_model:generateEmbeddingModelIntegrityManifest",
        ":gemma_embed_model:provisionReleaseModelAssets",
        ":paddleocr_model:generatePaddleOcrModelIntegrityManifest",
        ":paddleocr_model:provisionReleaseModelAssets",
    )
    group = "verification"
    description = "Rejects unexpected files from release asset-pack directories."
    inputs.property("assetDirectoryCount", releaseAssetAllowlists.size)
    releaseAssetAllowlists.entries.forEachIndexed { index, (directory, allowed) ->
        inputs.property("assetDirectory$index", directory)
        inputs.property("assetAllowlist$index", allowed.sorted().joinToString("|"))
    }
    doLast {
        val props = inputs.properties
        val count = props["assetDirectoryCount"] as Int
        repeat(count) { index ->
            val directory = File(props["assetDirectory$index"] as String)
            val allowed = (props["assetAllowlist$index"] as String)
                .split('|')
                .filter(String::isNotEmpty)
                .toSet()
            val actual = directory.walkTopDown()
                .filter(File::isFile)
                .map { file -> file.relativeTo(directory).invariantSeparatorsPath }
                .toSet()
            val unexpected = actual - allowed
            if (unexpected.isNotEmpty()) {
                throw GradleException(
                    "Unexpected release asset-pack payload in ${directory.path}: " +
                        unexpected.sorted().joinToString(),
                )
            }
        }
    }
}

val validateReleaseBundleAssetPackNames = tasks.register("validateReleaseBundleAssetPackNames") {
    group = "verification"
    description = "Verifies the release AAB's on-demand packs and model license files."
    inputs.file(releaseBundleFile)
    inputs.property("expectedAssetPackNames", expectedReleaseAssetPackNames.sorted().joinToString("|"))
    inputs.property(
        "modelLicenseFiles",
        listOf("Apache-2.0.txt", "Gemma-Terms-of-Use.txt", "Gemma-Prohibited-Use-Policy.txt", "NOTICE.txt"),
    )
    // The check runs entirely from `inputs` (captured above at configuration time) instead of
    // closing over top-level script properties/functions directly: referencing a `.gradle.kts`
    // script's own top-level `val`/`fun` from inside a `doLast` captures an unserializable
    // reference to the script object itself, which the configuration cache rejects (see
    // https://docs.gradle.org/current/userguide/configuration_cache_requirements.html#config_cache:requirements:disallowed_types).
    doLast {
        val bundle = inputs.files.singleFile
        if (!bundle.isFile) {
            throw GradleException("Release bundle is missing: ${bundle.path}")
        }
        val expected = (inputs.properties["expectedAssetPackNames"] as String)
            .split('|')
            .filter(String::isNotEmpty)
            .toSortedSet()
        val manifestEntry = Regex("^[^/]+/manifest/AndroidManifest\\.xml$")
        val actual = ZipFile(bundle).use { zip ->
            val missingLicenses = (inputs.properties["modelLicenseFiles"] as List<*>)
                .filter { (zip.getEntry("base/assets/model-licenses/$it")?.size ?: 0L) <= 0L }
            if (missingLicenses.isNotEmpty()) {
                throw GradleException("Release AAB is missing model license files: ${missingLicenses.joinToString()}.")
            }
            zip.entries().asSequence()
                .map { it.name }
                .filter(manifestEntry::matches)
                .map { it.substringBefore('/') }
                .filterNot { it == "base" }
                .toSortedSet()
        }
        if (actual != expected) {
            throw GradleException(
                "Release AAB asset-pack names differ from the stable Play contract. " +
                    "Expected ${expected.sorted()}, got ${actual.sorted()}.",
            )
        }
    }
}


val validateReleaseModelSha256 = tasks.register("validateReleaseModelSha256") {
    dependsOn(":provisionGemmaFragments")
    group = "verification"
    description = "Fails release builds unless the Gemma model SHA-256 (from -PmodelSha256 or the local cache) matches model_integrity.json."
    inputs.property("modelSha256", modelSha256)
    inputs.property("manifestPath", gemmaIntegrityManifestPath)
    doLast {
        val props = inputs.properties
        val sha = props["modelSha256"] as String
        val sha256Re = Regex("^[0-9a-f]{64}$")
        if (!sha256Re.matches(sha)) {
            throw GradleException(
                "Release builds need a Gemma model SHA-256. Set MINDLAYER_MODEL_CACHE (or " +
                    "-Pmindlayer.modelCache=<dir>) so it can be derived from the cached " +
                    "gemma-4-E2B-it.litertlm, or pass -PmodelSha256=<64 lowercase hex>.",
            )
        }
        val manifest = File(props["manifestPath"] as String)
        if (!manifest.isFile) {
            throw GradleException("Release builds require ${manifest.path}.")
        }
        val manifestSha = Regex(""""sha256"\s*:\s*"([0-9a-f]{64})"""")
            .find(manifest.readText())
            ?.groupValues
            ?.get(1)
            ?: throw GradleException("model_integrity.json must contain a 64-character lowercase sha256 value.")
        if (manifestSha != sha) {
            throw GradleException(
                "BuildConfig.MODEL_SHA256 does not match model_integrity.json sha256.",
            )
        }
    }
}

// v0.8 OCR (PR B): mirror the Gemma release SHA guard for the four
// PaddleOCR PP-OCRv5 mobile artifacts. The :paddleocr_model module's own
// generatePaddleOcrModelIntegrityManifest task already fails release
// builds if any -PpaddleOcr*Sha256 is missing/malformed; this validator
// adds the same defense-in-depth cross-check on the :app side, ensuring
// the manifest file on disk matches the four properties passed in.
val validateReleasePaddleOcrSha256 = tasks.register("validateReleasePaddleOcrSha256") {
    dependsOn(
        ":paddleocr_model:generatePaddleOcrModelIntegrityManifest",
        ":paddleocr_model:provisionReleaseModelAssets",
    )
    group = "verification"
    description = "Fails release builds unless the four PaddleOCR SHA-256 digests (from -PpaddleOcr*Sha256 or the local cache) match the manifest."
    inputs.property("detSha256", paddleOcrDetSha256)
    inputs.property("recSha256", paddleOcrRecSha256)
    inputs.property("clsSha256", paddleOcrClsSha256)
    inputs.property("dictSha256", paddleOcrDictSha256)
    inputs.property("manifestPath", paddleIntegrityManifestPath)
    paddleAssetPaths.forEach { (role, path) -> inputs.property("${role}AssetPath", path) }
    doLast {
        val props = inputs.properties
        val sha256Re = Regex("^[0-9a-f]{64}$")
        val detSha = props["detSha256"] as String
        val recSha = props["recSha256"] as String
        val clsSha = props["clsSha256"] as String
        val dictSha = props["dictSha256"] as String
        val missing = buildList {
            if (!sha256Re.matches(detSha)) add("detection")
            if (!sha256Re.matches(recSha)) add("recognition")
            if (!sha256Re.matches(clsSha)) add("orientation")
            if (!sha256Re.matches(dictSha)) add("dictionary")
        }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Release builds need PaddleOCR SHA-256 digests for: ${missing.joinToString(", ")}. " +
                    "Set MINDLAYER_MODEL_CACHE (or -Pmindlayer.modelCache=<dir>) so they can be " +
                    "derived from the cached PP-OCRv5 files, or pass the matching -PpaddleOcr*Sha256.",
            )
        }
        val manifest = File(props["manifestPath"] as String)
        if (!manifest.isFile) {
            throw GradleException(
                "Release builds require paddleocr_model/src/main/assets/paddleocr_model_integrity.json.",
            )
        }
        val byRole = Regex(
            """"filename"\s*:\s*"([^"]+)"\s*,\s*"sha256"\s*:\s*"([0-9a-f]{64})"\s*,\s*"role"\s*:\s*"([^"]+)"""",
        )
            .findAll(manifest.readText())
            .associate { match -> match.groupValues[3] to match.groupValues[2] }

        fun assertRole(role: String, expected: String) {
            val actual = byRole[role]
                ?: throw GradleException(
                    "paddleocr_model_integrity.json missing entry for role '$role'.",
                )
            if (actual != expected.lowercase()) {
                throw GradleException(
                    "paddleocr_model_integrity.json sha256 for '$role' does not match the expected digest.",
                )
            }
            val asset = File(props["${role}AssetPath"] as String)
            if (!asset.isFile) {
                throw GradleException("Staged PaddleOCR asset is missing for role '$role'.")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            asset.inputStream().buffered().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            val stagedSha = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            if (stagedSha != expected.lowercase()) {
                throw GradleException(
                    "Staged PaddleOCR asset for '$role' does not match its selected SHA-256 pin.",
                )
            }
        }
        assertRole("detection", detSha)
        assertRole("recognition", recSha)
        assertRole("orientation", clsSha)
        assertRole("dictionary", dictSha)
    }
}

// Phase D #1 (release-validation): mirror the Gemma + PaddleOCR release
// SHA guards for the two EmbeddingGemma on-demand asset-pack artifacts. The
// :gemma_embed_model module's own generateEmbeddingModelIntegrityManifest
// task already fails release builds if either -PembeddingModelSha256 or
// -PembeddingTokenizerSha256 is missing/malformed; this validator adds
// the same defense-in-depth cross-check on the :app side, ensuring the
// manifest file on disk matches the properties passed in. Without this
// cross-check, a buggy CI script could silently regenerate the manifest
// with zero hashes while still passing the per-module guard.
val validateReleaseEmbeddingSha256 = tasks.register("validateReleaseEmbeddingSha256") {
    dependsOn(
        ":gemma_embed_model:generateEmbeddingModelIntegrityManifest",
        ":gemma_embed_model:provisionReleaseModelAssets",
    )
    group = "verification"
    description = "Fails release builds unless the EmbeddingGemma weights + tokenizer SHA-256 (from -Pembedding*Sha256 or the local cache) match embedding_model_integrity.json."
    inputs.property("modelSha256", embeddingModelSha256)
    inputs.property("tokenizerSha256", embeddingTokenizerSha256)
    inputs.property("manifestPath", embeddingIntegrityManifestPath)
    embeddingAssetPaths.forEach { (role, path) -> inputs.property("${role}AssetPath", path) }
    doLast {
        val props = inputs.properties
        val sha256Re = Regex("^[0-9a-f]{64}$")
        val modelSha = props["modelSha256"] as String
        val tokenizerSha = props["tokenizerSha256"] as String
        val missing = buildList {
            if (!sha256Re.matches(modelSha)) add("weights")
            if (!sha256Re.matches(tokenizerSha)) add("tokenizer")
        }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Release builds need EmbeddingGemma SHA-256 digests for: ${missing.joinToString(", ")}. " +
                    "Set MINDLAYER_MODEL_CACHE (or -Pmindlayer.modelCache=<dir>) so they can be " +
                    "derived from the cached files, or pass -PembeddingModelSha256 / -PembeddingTokenizerSha256.",
            )
        }
        val manifest = File(props["manifestPath"] as String)
        if (!manifest.isFile) {
            throw GradleException(
                "Release builds require gemma_embed_model/src/main/assets/embedding_model_integrity.json.",
            )
        }
        val byRole = Regex(
            """"filename"\s*:\s*"([^"]+)"\s*,\s*"sha256"\s*:\s*"([0-9a-f]{64})"\s*,\s*"role"\s*:\s*"([^"]+)"""",
        )
            .findAll(manifest.readText())
            .associate { match -> match.groupValues[3] to match.groupValues[2] }

        fun assertRole(role: String, expected: String) {
            val actual = byRole[role]
                ?: throw GradleException(
                    "embedding_model_integrity.json missing entry for role '$role'.",
                )
            if (actual != expected.lowercase()) {
                throw GradleException(
                    "embedding_model_integrity.json sha256 for '$role' does not match the expected digest.",
                )
            }
            val asset = File(props["${role}AssetPath"] as String)
            if (!asset.isFile) {
                throw GradleException("Staged EmbeddingGemma asset is missing for role '$role'.")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            asset.inputStream().buffered().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            val stagedSha = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            if (stagedSha != expected.lowercase()) {
                throw GradleException(
                    "Staged EmbeddingGemma asset for '$role' does not match its selected SHA-256 pin.",
                )
            }
        }
        assertRole("weights", modelSha)
        assertRole("tokenizer", tokenizerSha)
    }
}

// ── F-079: LiteRT-LM AAR ABI inspection ──────────────────────────────────────
// Replaces the audit's "32-bit ABI silent failure" speculation with a hard
// build-time check: unpack the resolved LiteRT-LM AAR, enumerate the native
// libraries it ships under jni/<abi>/, and fail the build if any required
// ABI is missing.
//
// Update expectedLibraryAbis / allowedMissingLibraryAbis intentionally
// whenever the LiteRT-LM coordinate in libs.versions.toml is bumped — cross-
// reference the upstream release notes for the new ABI matrix:
//   https://github.com/google-ai-edge/LiteRT-LM/releases
//
// As of 0.10.0 the AAR ships arm64-v8a + x86_64 only; armeabi-v7a (32-bit
// ARM) has been dropped upstream. The Gemma 4 E2B weights cannot fit on a
// 32-bit address space anyway, so the gap is acceptable, but allow-listing
// it here means a *future* regression that drops arm64-v8a or x86_64 would
// be loud, not silent.

val expectedLibraryAbis: Set<String> = setOf(
    "arm64-v8a",     // mandatory — shipping ABI for all real devices
    "armeabi-v7a",   // historic 32-bit ARM (currently allow-listed missing)
    "x86_64",        // mandatory — CI emulator runs on x86_64
)

val allowedMissingLibraryAbis: Set<String> = setOf(
    "armeabi-v7a",   // intentionally absent in LiteRT-LM 0.10.0 — see comment above
)

val litertlmAarInspection: Configuration = configurations.create("litertlmAarInspection") {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    description = "Resolves the raw LiteRT-LM AAR for build-time ABI inspection (F-079)."
}

run {
    val dep = libs.litertlm.android.get()
    val coords = "${dep.module.group}:${dep.module.name}:${dep.versionConstraint.requiredVersion}@aar"
    dependencies.add(litertlmAarInspection.name, coords)
}

val validateLitertlmAbis = tasks.register("validateLitertlmAbis") {
    group = "verification"
    description = "Fails the build if the LiteRT-LM AAR no longer ships a required native ABI (F-079)."

    val aarFiles: FileCollection = litertlmAarInspection
    inputs.files(aarFiles)
        .withPropertyName("litertlmAar")
        .withPathSensitivity(PathSensitivity.RELATIVE)

    val expectedAbis = expectedLibraryAbis
    val allowedMissingAbis = allowedMissingLibraryAbis
    val markerFile = layout.buildDirectory.file("litertlm-abi-check/abis.txt")
    outputs.file(markerFile)

    doLast {
        val resolved = aarFiles.files
        val aar = resolved.singleOrNull {
            it.name.startsWith("litertlm-android") && it.name.endsWith(".aar")
        } ?: throw GradleException(
            "validateLitertlmAbis: expected exactly one LiteRT-LM AAR on the inspection " +
                "configuration; got ${resolved.map { it.name }}",
        )

        val abiEntryRegex = Regex("^jni/([^/]+)/lib[^/]+\\.so$")
        val present = sortedSetOf<String>()
        val nativeLibsByAbi = sortedMapOf<String, MutableList<String>>()
        ZipFile(aar).use { zip ->
            zip.entries().asSequence().forEach { entry ->
                val match = abiEntryRegex.matchEntire(entry.name) ?: return@forEach
                val abi = match.groupValues[1]
                present.add(abi)
                nativeLibsByAbi.getOrPut(abi) { mutableListOf() }.add(
                    entry.name.substringAfterLast('/'),
                )
            }
        }

        val missing = (expectedAbis - present).toSortedSet()
        val missingAndAllowed = (missing intersect allowedMissingAbis).toSortedSet()
        val missingAndUnallowed = (missing - allowedMissingAbis).toSortedSet()
        val unexpectedExtras = (present - expectedAbis).toSortedSet()

        logger.lifecycle("validateLitertlmAbis: ${aar.name}")
        logger.lifecycle("  present ABIs       : $present")
        nativeLibsByAbi.forEach { (abi, libs) ->
            logger.info("    $abi -> ${libs.sorted()}")
        }
        logger.lifecycle("  expected ABIs      : ${expectedAbis.toSortedSet()}")
        if (missingAndAllowed.isNotEmpty()) {
            logger.lifecycle("  allow-listed missing: $missingAndAllowed")
        }
        if (unexpectedExtras.isNotEmpty()) {
            logger.lifecycle(
                "  extra ABIs (consider adding to expectedLibraryAbis): $unexpectedExtras",
            )
        }

        if (missingAndUnallowed.isNotEmpty()) {
            throw GradleException(
                buildString {
                    appendLine(
                        "LiteRT-LM AAR is missing required ABIs: $missingAndUnallowed",
                    )
                    appendLine("  AAR file        : ${aar.absolutePath}")
                    appendLine("  Present ABIs    : $present")
                    appendLine("  Expected ABIs   : ${expectedAbis.toSortedSet()}")
                    appendLine("  Allowed missing : ${allowedMissingAbis.toSortedSet()}")
                    appendLine()
                    appendLine(
                        "Either upgrade LiteRT-LM, drop the ABI from expectedLibraryAbis,",
                    )
                    append(
                        "or add it to allowedMissingLibraryAbis with a documented rationale.",
                    )
                },
            )
        }

        markerFile.get().asFile.apply { parentFile.mkdirs() }.writeText(
            buildString {
                appendLine("aar=${aar.name}")
                appendLine("present=${present.joinToString(",")}")
                appendLine("expected=${expectedAbis.toSortedSet().joinToString(",")}")
                appendLine("allowedMissing=${allowedMissingAbis.toSortedSet().joinToString(",")}")
            },
        )
    }
}

val litertAarInspection: Configuration = configurations.create("litertAarInspection") {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    description = "Resolves the raw base LiteRT AAR for build-time ABI inspection."
}

run {
    val dep = libs.litert.get()
    val coords = "${dep.module.group}:${dep.module.name}:${dep.versionConstraint.requiredVersion}@aar"
    dependencies.add(litertAarInspection.name, coords)
}

val validateLitertAbis = tasks.register("validateLitertAbis") {
    group = "verification"
    description = "Fails the build if the base LiteRT AAR no longer ships a required native ABI."

    val aarFiles: FileCollection = litertAarInspection
    inputs.files(aarFiles)
        .withPropertyName("litertAar")
        .withPathSensitivity(PathSensitivity.RELATIVE)

    val expectedAbis = expectedLibraryAbis
    val allowedMissingAbis = allowedMissingLibraryAbis
    val markerFile = layout.buildDirectory.file("litert-abi-check/abis.txt")
    outputs.file(markerFile)

    doLast {
        val resolved = aarFiles.files
        val aar = resolved.singleOrNull {
            it.name.startsWith("litert-") && it.name.endsWith(".aar")
        } ?: throw GradleException(
            "validateLitertAbis: expected exactly one base LiteRT AAR on the inspection " +
                "configuration; got ${resolved.map { it.name }}",
        )

        val abiEntryRegex = Regex("^jni/([^/]+)/lib[^/]+\\.so$")
        val present = sortedSetOf<String>()
        val nativeLibsByAbi = sortedMapOf<String, MutableList<String>>()
        ZipFile(aar).use { zip ->
            zip.entries().asSequence().forEach { entry ->
                val match = abiEntryRegex.matchEntire(entry.name) ?: return@forEach
                val abi = match.groupValues[1]
                present.add(abi)
                nativeLibsByAbi.getOrPut(abi) { mutableListOf() }.add(
                    entry.name.substringAfterLast('/'),
                )
            }
        }

        if (present.isEmpty()) {
            logger.lifecycle("validateLitertAbis: ${aar.name} has no native libraries")
            markerFile.get().asFile.apply { parentFile.mkdirs() }.writeText("aar=${aar.name}\npresent=\n")
            return@doLast
        }

        val missing = (expectedAbis - present).toSortedSet()
        val missingAndAllowed = (missing intersect allowedMissingAbis).toSortedSet()
        val missingAndUnallowed = (missing - allowedMissingAbis).toSortedSet()
        val unexpectedExtras = (present - expectedAbis).toSortedSet()

        logger.lifecycle("validateLitertAbis: ${aar.name}")
        logger.lifecycle("  present ABIs       : $present")
        nativeLibsByAbi.forEach { (abi, libs) ->
            logger.info("    $abi -> ${libs.sorted()}")
        }
        logger.lifecycle("  expected ABIs      : ${expectedAbis.toSortedSet()}")
        if (missingAndAllowed.isNotEmpty()) {
            logger.lifecycle("  allow-listed missing: $missingAndAllowed")
        }
        if (unexpectedExtras.isNotEmpty()) {
            logger.lifecycle(
                "  extra ABIs (consider adding to expectedLibraryAbis): $unexpectedExtras",
            )
        }

        if (missingAndUnallowed.isNotEmpty()) {
            throw GradleException(
                buildString {
                    appendLine("Base LiteRT AAR is missing required ABIs: $missingAndUnallowed")
                    appendLine("  AAR file        : ${aar.absolutePath}")
                    appendLine("  Present ABIs    : $present")
                    appendLine("  Expected ABIs   : ${expectedAbis.toSortedSet()}")
                    append("  Allowed missing : ${allowedMissingAbis.toSortedSet()}")
                },
            )
        }

        markerFile.get().asFile.apply { parentFile.mkdirs() }.writeText(
            buildString {
                appendLine("aar=${aar.name}")
                appendLine("present=${present.joinToString(",")}")
                appendLine("expected=${expectedAbis.toSortedSet().joinToString(",")}")
                appendLine("allowedMissing=${allowedMissingAbis.toSortedSet().joinToString(",")}")
            },
        )
    }
}

// ── Fail-closed check: litertlm-android / litert same-named native lib collision ──
// See docs/architecture/LITERT_COEXISTENCE.md. litertlm-android 0.13.1 and litert
// 2.1.5 used to both bundle libLiteRt.so / libLiteRtClGlAccelerator.so under the
// same SONAME but from different, mismatched builds -- `pickFirsts` silently
// resolved the packaging conflict but non-deterministically kept the WRONG copy
// for a long time before that was caught. litertlm 0.14.0 removed both files,
// and 0.16.1 still bundles neither, so there is currently no collision and `pickFirsts` has been
// removed from the packaging block below. This task re-checks that on every
// build so a future dependency bump that reintroduces the collision fails loud
// and early -- with an actionable message -- instead of resolving silently again.
val validateNoLiteRtNativeLibCollision = tasks.register("validateNoLiteRtNativeLibCollision") {
    group = "verification"
    description = "Fails the build if litertlm-android and litert bundle a same-named " +
        "native library again (see docs/architecture/LITERT_COEXISTENCE.md)."

    val litertlmAarFiles: FileCollection = litertlmAarInspection
    val litertAarFiles: FileCollection = litertAarInspection
    inputs.files(litertlmAarFiles)
        .withPropertyName("litertlmAar")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(litertAarFiles)
        .withPropertyName("litertAar")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    val markerFile = layout.buildDirectory.file("litert-collision-check/result.txt")
    outputs.file(markerFile)

    doLast {
        fun nativeLibNames(aar: File): Set<String> {
            val names = sortedSetOf<String>()
            val entryRegex = Regex("^jni/[^/]+/(lib[^/]+\\.so)$")
            ZipFile(aar).use { zip ->
                zip.entries().asSequence().forEach { entry ->
                    entryRegex.matchEntire(entry.name)?.let { names.add(it.groupValues[1]) }
                }
            }
            return names
        }

        val litertlmAar = litertlmAarFiles.files.singleOrNull {
            it.name.startsWith("litertlm-android") && it.name.endsWith(".aar")
        } ?: throw GradleException(
            "validateNoLiteRtNativeLibCollision: expected exactly one LiteRT-LM AAR; got " +
                litertlmAarFiles.files.map { it.name },
        )
        val litertAar = litertAarFiles.files.singleOrNull {
            it.name.startsWith("litert-") && it.name.endsWith(".aar")
        } ?: throw GradleException(
            "validateNoLiteRtNativeLibCollision: expected exactly one base LiteRT AAR; got " +
                litertAarFiles.files.map { it.name },
        )

        val litertlmLibs = nativeLibNames(litertlmAar)
        val litertLibs = nativeLibNames(litertAar)
        val collisions = (litertlmLibs intersect litertLibs).toSortedSet()

        logger.lifecycle("validateNoLiteRtNativeLibCollision: litertlm-android ships $litertlmLibs")
        logger.lifecycle("validateNoLiteRtNativeLibCollision: litert ships $litertLibs")

        if (collisions.isNotEmpty()) {
            throw GradleException(
                buildString {
                    appendLine(
                        "litertlm-android and litert both bundle the same native " +
                            "librar${if (collisions.size == 1) "y" else "ies"}: $collisions",
                    )
                    appendLine(
                        "AAR-vs-AAR packaging resolution order is not guaranteed and has " +
                            "silently kept the WRONG copy before -- see " +
                            "docs/architecture/LITERT_COEXISTENCE.md. Resolve this deliberately: " +
                            "commit a verified app/src/main/jniLibs/<abi>/ override of the " +
                            "known-correct copy (checked via APK inspection, not assumption), " +
                            "reinstate a jniLibs { pickFirsts } rule pointed at it, and update " +
                            "this task's expectations once the collision is intentionally handled.",
                    )
                    append(
                        "Do not silently re-add pickFirsts alone -- that is what caused the " +
                            "original incident this check exists to prevent.",
                    )
                },
            )
        }

        markerFile.get().asFile.apply { parentFile.mkdirs() }.writeText(
            buildString {
                appendLine("litertlmLibs=${litertlmLibs.joinToString(",")}")
                appendLine("litertLibs=${litertLibs.joinToString(",")}")
                appendLine("collisions=none")
            },
        )
    }
}

android {
    namespace = "com.adsamcik.mindlayer.service"
    compileOptions.isCoreLibraryDesugaringEnabled = true
    // compileSdk 37 / minSdk 26 / targetSdk 37 are set by the
    // mindlayer.android.application convention (build-logic). Compose BOM
    // requires compileSdk 37 via AAR metadata; minSdk is intentionally 26.
    // targetSdk 37 (Android 17 / API 37) was audited against the API-37
    // behaviour changes: no native System.load() DCL (only loadLibrary of
    // bundled libs), no MessageQueue reflection, no orientation lock, no
    // INTERNET/local-network/SMS/contacts/WebView/background-audio surfaces.
    // The dashboard activities are fully resizable, so the large-screen
    // orientation/resizability restrictions are no-ops here.

    defaultConfig {
        applicationId = "com.adsamcik.mindlayer"
        // Derived from the root build's publishVersion so :app never
        // drifts from the SDK's own published version again — see
        // "Product/contract version synchronization" in the root
        // build.gradle.kts and docs/architecture/AIDL_STABILITY.md.
        versionCode = rootProject.extra["productVersionCode"] as Int
        versionName = rootProject.extra["publishVersion"] as String
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Only bundle resources for the locales we actually ship.
        // Expand this list when translations are added.
        @Suppress("UnstableApiUsage") // AGP's localeFilters is still @Incubating
        androidResources {
            localeFilters += listOf("en")
        }

        // F-002: hex-encoded SHA-256 of the bundled model file. When
        // non-empty, the engine refuses to load any .litertlm whose hash
        // does not match. Populate from CI (or `-PmodelSha256=…`) once the
        // model becomes part of the artifact pipeline; an empty string
        // keeps verification advisory (logged warning only) so debug
        // builds work without the manifest.
        buildConfigField("String", "MODEL_SHA256", "\"${modelSha256.lowercase()}\"")
        buildConfigField("String", "EMBEDDING_MODEL_SHA256", "\"${embeddingModelSha256.lowercase()}\"")
        buildConfigField("String", "EMBEDDING_TOKENIZER_SHA256", "\"${embeddingTokenizerSha256.lowercase()}\"")
        buildConfigField("String", "PADDLE_OCR_DET_SHA256", "\"${paddleOcrDetSha256.lowercase()}\"")
        buildConfigField("String", "PADDLE_OCR_REC_SHA256", "\"${paddleOcrRecSha256.lowercase()}\"")
        buildConfigField("String", "PADDLE_OCR_CLS_SHA256", "\"${paddleOcrClsSha256.lowercase()}\"")
        buildConfigField("String", "PADDLE_OCR_DICT_SHA256", "\"${paddleOcrDictSha256.lowercase()}\"")
    }

    signingConfigs {
        create("knownCertsOwner") {
            storeFile = rootProject.file("app/keystores/knowncerts-owner.jks")
            storePassword = "knowncertstest"
            keyAlias = "knowncerts-owner"
            keyPassword = "knowncertstest"
        }
        if (hasReleaseKeystore) {
            create("release") {
                if (hasLocalReleaseKeystore) {
                    storeFile = localReleaseKeystore
                    storePassword = keystoreProperties.getProperty("storePassword")
                    keyAlias = keystoreProperties.getProperty("keyAlias")
                    keyPassword = keystoreProperties.getProperty("keyPassword")
                } else {
                    storeFile = checkNotNull(ciReleaseKeystore)
                    storePassword = checkNotNull(ciKeystorePassword)
                    keyAlias = checkNotNull(ciKeyAlias)
                    keyPassword = checkNotNull(ciKeyPassword)
                }
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
            // F-071 escape hatch: developer override that re-enables the
            // pre-flight memory warn-and-proceed in debug builds when the
            // workstation itself is under memory pressure during local
            // testing. Pass `-Pmindlayer.allowLowMem=true` to any Gradle
            // invocation to flip it on. Release builds always hard-fail
            // (see the release block below) — this is *only* a developer
            // affordance.
            val allowLowMem = (project.findProperty("mindlayer.allowLowMem")?.toString() ?: "false")
                .equals("true", ignoreCase = true)
            buildConfigField("boolean", "ALLOW_LOW_MEM", allowLowMem.toString())
            signingConfig = signingConfigs.getByName("knownCertsOwner")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
            // F-071: release builds NEVER tolerate low-memory engine init.
            // SIGABRT during model load is worse than a typed error, and
            // production users are not in a position to "free some RAM and
            // try again" without diagnostic surface.
            buildConfigField("boolean", "ALLOW_LOW_MEM", "false")
        }
    }

    buildFeatures {
        // AIDL interfaces + parcelables are defined and compiled ONLY in :sdk;
        // :app consumes the generated Binder classes (IMindlayerService.Stub,
        // IClientCallback, parcelables) via implementation(project(":sdk")). The
        // app must NOT compile its own copy, or R8 fails the release build with
        // "Type ... is defined multiple times" (the same class would be present
        // in both the app's javac output and the :sdk runtime jar).
        compose = true
        buildConfig = true
    }

    // Selective on-demand Asset Pack bundling for dev iteration.
    // Defaults preserve current release/CI behavior (all packs are available).
    // Override per-pack to build a small code-only APK and sideload models via
    // `tools/dev-models/push-models.ps1` (see `docs/models/DEV_MODELS.md`). Sideloaded
    // files are read from `/data/local/tmp/` by the runtime registries on
    // debuggable builds only.
    val bundledAssetPacks = buildList {
        fun bundle(prop: String, pack: String) {
            val enabled = providers.gradleProperty(prop)
                .map { it.toBoolean() }
                .getOrElse(true)
            if (enabled) add(pack)
        }
        bundle("mindlayer.bundleGemma", ":gemma_model")
        bundle("mindlayer.bundleGemma", ":gemma_model_part_2")
        bundle("mindlayer.bundleEmbeddings", ":gemma_embed_model")
        bundle("mindlayer.bundlePaddleocr", ":paddleocr_model")
    }
    assetPacks += bundledAssetPacks

    sourceSets {
        getByName("androidTest") {
            val paddleOcrAssetsDir = rootProject.file("paddleocr_model/src/main/assets")
            val requiredPaddleOcrAssets = listOf(
                "paddleocr_model_integrity.json",
                "paddleocr-ppocrv5-mobile-det.tflite",
                "paddleocr-ppocrv5-mobile-rec.tflite",
                "paddleocr-ppocrv5-mobile-dict.txt",
            )
            val hasRequiredPaddleOcrAssets = requiredPaddleOcrAssets.all { name ->
                paddleOcrAssetsDir.resolve(name).let { it.isFile && it.length() > 0L }
            }
            if (hasRequiredPaddleOcrAssets) {
                // Mirror the on-demand asset pack into the test APK so the
                // production coexistence smoke can exercise real assets on CI
                // when the SHA-gated bundle is provisioned. The orientation
                // classifier is optional; detection, recognition, dictionary,
                // and the manifest are required before we append this source.
                assets.directories.add(paddleOcrAssetsDir.absolutePath)
            }
        }
    }

    packaging {
        // Resource excludes (duplicate META-INF license files) and Java 17
        // source/target levels are applied by the mindlayer.android.application
        // convention.
        //
        // No jniLibs { pickFirsts } rule here on purpose: litertlm 0.16.1 no
        // longer bundles libLiteRt*.so at all, so litert:2.2.0 is the sole
        // provider and there's no AAR-vs-AAR collision to silence. If a future
        // dependency bump reintroduces one, AGP's native packaging merge fails
        // loudly on its own (duplicate same-path entries with no merge rule),
        // and validateNoLiteRtNativeLibCollision (below) fails earlier still,
        // with an actionable message. Do not blanket-readd pickFirsts -- that
        // silently kept the WRONG copy for a long time before this was caught.
        // See docs/architecture/LITERT_COEXISTENCE.md.
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        // Treat these as build-breaking on release.
        warningsAsErrors = false
        abortOnError = true
        checkReleaseBuilds = true
        // Play Store-critical checks that must not regress.
        // NOTE: InlinedApi is intentionally NOT fatal — inlined integer
        // constants (e.g. PowerManager.THERMAL_STATUS_NONE) are always safe
        // when used as a fallback behind a proper SDK_INT check.
        fatal += setOf("NewApi", "MissingTranslation")
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { variantBuilder ->
        (variantBuilder as HasUnitTestBuilder).enableUnitTest = true
    }
}

val releaseRuntimeComponents = providers.provider {
    configurations.getByName("releaseRuntimeClasspath")
        .incoming
        .resolutionResult
        .allComponents
        .mapNotNull { component ->
            component.moduleVersion?.let { module ->
                "${module.group}:${module.name}:${module.version}"
            }
        }
        .sorted()
}

// LiteRT 2.2.0's `litert` and `litert-api` AARs have byte-identical manifests
// with the same package/namespace (upstream #8474). AGP's namespace uniqueness
// switch is global, so `android.uniquePackageNames=false` would otherwise hide
// unrelated future collisions too. Re-scan every external runtime AAR and
// allow exactly this known, content-identical pair; fail closed on everything
// else until Google fixes the published metadata and the workaround is removed.
val releaseRuntimeAars: FileCollection = files(
    providers.provider {
        configurations.getByName("releaseRuntimeClasspath")
            .incoming
            .artifactView {
                isLenient = true
                componentFilter { id ->
                    id is org.gradle.api.artifacts.component.ModuleComponentIdentifier
                }
                attributes.attribute(
                    org.gradle.api.attributes.Attribute.of("artifactType", String::class.java),
                    "aar",
                )
            }
            .files
    },
)

val validateAndroidAarNamespaces = tasks.register("validateAndroidAarNamespaces") {
    group = "verification"
    description = "Rejects duplicate external AAR namespaces except LiteRT 2.2.0's known identical pair."

    val aarFiles = releaseRuntimeAars
    inputs.files(aarFiles)
        .withPropertyName("releaseRuntimeAars")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    val liteRtVersion = libs.versions.litert.get()
    inputs.property("liteRtVersion", liteRtVersion)
    val markerFile = layout.buildDirectory.file("android-aar-namespace-check/result.txt")
    outputs.file(markerFile)

    doLast {
        val resolvedAars = aarFiles.files.filter { it.extension == "aar" }
        val manifests = resolvedAars.mapNotNull { aar ->
            val manifestBytes = ZipFile(aar).use { zip ->
                zip.getEntry("AndroidManifest.xml")?.let { entry ->
                    zip.getInputStream(entry).use { it.readBytes() }
                }
            } ?: return@mapNotNull null
            val manifest = manifestBytes.toString(Charsets.UTF_8)
            val namespace = Regex("""\bpackage\s*=\s*["']([^"']+)["']""")
                .find(manifest)
                ?.groupValues
                ?.get(1)
                ?: return@mapNotNull null
            Triple(namespace, aar.name, manifestBytes)
        }
        val duplicateNamespaces = manifests
            .groupBy { it.first }
            .filterValues { entries -> entries.size > 1 }
        val expectedVersion = inputs.properties["liteRtVersion"] as String
        val expectedLiteRtAars = setOf(
            "litert-$expectedVersion.aar",
            "litert-api-$expectedVersion.aar",
        )

        duplicateNamespaces.forEach { (namespace, entries) ->
            val names = entries.map { it.second }.toSet()
            val manifestsAreIdentical = entries
                .drop(1)
                .all { it.third.contentEquals(entries.first().third) }
            if (
                namespace != "com.google.ai.edge.litert" ||
                names != expectedLiteRtAars ||
                !manifestsAreIdentical
            ) {
                throw GradleException(
                    "Duplicate Android AAR namespace '$namespace' is not the exact allow-listed " +
                        "LiteRT pair: files=${names.sorted()}, manifestsIdentical=$manifestsAreIdentical. " +
                        "Do not rely on android.uniquePackageNames=false for unreviewed collisions.",
                )
            }
        }

        val liteRtEntries = manifests.filter { it.first == "com.google.ai.edge.litert" }
        if (liteRtEntries.map { it.second }.toSet() != expectedLiteRtAars) {
            throw GradleException(
                "Expected the LiteRT namespace workaround to cover exactly $expectedLiteRtAars; got " +
                    liteRtEntries.map { it.second }.sorted(),
            )
        }

        markerFile.get().asFile.apply { parentFile.mkdirs() }.writeText(
            buildString {
                appendLine("scannedAars=${resolvedAars.size}")
                appendLine("duplicateNamespace=com.google.ai.edge.litert")
                appendLine("allowedFiles=${expectedLiteRtAars.sorted().joinToString(",")}")
                appendLine("manifestsIdentical=true")
            },
        )
    }
}

val validateNoAiDeliveryDependency = tasks.register("validateNoAiDeliveryDependency") {
    group = "verification"
    description = "Rejects the beta Play AI Delivery client from the release runtime classpath."
    inputs.property("releaseRuntimeComponents", releaseRuntimeComponents)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val components = inputs.properties["releaseRuntimeComponents"] as List<String>
        if (components.isEmpty()) {
            throw GradleException("Could not resolve releaseRuntimeClasspath for dependency validation.")
        }
        val forbidden = components.filter {
            it.startsWith("com.google.android.play:ai-delivery:")
        }
        if (forbidden.isNotEmpty()) {
            throw GradleException(
                "Release runtime contains prohibited Play AI Delivery artifacts: " +
                    forbidden.joinToString(),
            )
        }
    }
}

tasks.configureEach {
    val releaseArtifactTasks = setOf(
        "assembleRelease",
        "bundleRelease",
        "packageRelease",
        "packageReleaseBundle",
        "signReleaseBundle",
        "packageReleaseUniversalApk",
    )
    val isReleasePackageTask = !name.contains("UnitTest") &&
        name in releaseArtifactTasks
    if (isReleasePackageTask) {
        dependsOn(
            validateReleaseSigning,
            validateReleaseAssetPackContents,
            validateReleaseModelSha256,
            validateReleasePaddleOcrSha256,
            validateReleaseEmbeddingSha256,
            validateNoAiDeliveryDependency,
        )
    }
    if (name == "bundleRelease") {
        // Runs after (not dependsOn, which would run before) because it inspects the AAB
        // bundleRelease just produced. See validateReleaseBundleAssetPackNames' own doLast for
        // why the check itself can't live directly in this doLast.
        finalizedBy(validateReleaseBundleAssetPackNames)
    }
    // F-079: every public APK/AAB packaging task must see the ABI validator.
    // assembleDebug + assembleRelease + bundleRelease are the lifecycle tasks
    // CI invokes; the validator's <200 ms warm cost makes blanket wiring safe.
    if (name == "assembleDebug" || name == "assembleRelease" || name == "bundleRelease") {
        dependsOn(
            validateLitertlmAbis,
            validateLitertAbis,
            validateNoLiteRtNativeLibCollision,
            validateAndroidAarNamespaces,
        )
    }

    // The release Asset Pack staging tasks read each pack module's
    // src/main/assets directly. By AGP's default ordering the per-module model
    // provisioning + integrity-manifest tasks would otherwise run AFTER staging,
    // so the cache-derived model bytes and freshly-pinned SHAs would not make it
    // into THIS build's AAB/APK. Force both to complete before staging.
    val stagesReleaseAssetPacks =
        name == "assetPackReleasePreBundleTask" ||
        name == "processReleaseAssetPackManifests" ||
        name == "packageReleaseAssetPackManifest" ||
        name == "assetPackReleaseAssemble"
    if (stagesReleaseAssetPacks) {
        dependsOn(
            ":validateNoFullGemmaInAssetPacks",
            ":gemma_embed_model:provisionReleaseModelAssets",
            ":gemma_embed_model:generateEmbeddingModelIntegrityManifest",
            ":paddleocr_model:provisionReleaseModelAssets",
            ":paddleocr_model:generatePaddleOcrModelIntegrityManifest",
        )
    }
}

kotlin {
    compilerOptions {
        // jvmTarget is set by the mindlayer.android.application convention.
        freeCompilerArgs.addAll(
            // NOTE: only `ExperimentalMaterial3ExpressiveApi` actually exists in Material3;
            // a plain `Material3ExpressiveApi` marker was never a real annotation and only
            // produced an "unresolved opt-in marker" warning on every compile.
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
        )
    }
}

tasks.withType<Test> {
    // Tests inherit the Gradle JVM (Java 21 from the CI setup-java step) to
    // avoid Gradle's toolchain resolver auto-provisioning Temurin 21.0.10,
    // which has a deterministic SIGSEGV in G1SATBMarkQueueSet::filter under
    // Robolectric's classloading pattern.
    //
    // The same SIGSEGV reproduces on JBR-21.0.9 with the default -Xmx512m
    // gradle worker heap; switching to ParallelGC and bumping the heap
    // sidesteps the G1 marking bug. Both flags are safe across Temurin /
    // JBR / Microsoft / Azul.
    maxHeapSize = "2g"
    jvmArgs(
        "-XX:+UseParallelGC",
        "-XX:-UseG1GC",
    )
    if (name == "testReleaseUnitTest") {
        // The release-variant CI step exists to catch release-only source-set
        // compile errors (it implicitly runs :app:compileRelease*Kotlin). The
        // rest of the :app unit suite is Robolectric-heavy and not release-
        // clean, so we scope the release run to one fast, pure-JVM smoke test.
        // Replaces DebugAllowlistSeederReleaseAbsenceTest (subject deleted in
        // the v0.10 consent migration). See ConsentReleaseSmokeTest.
        filter.includeTestsMatching("com.adsamcik.mindlayer.service.security.ConsentReleaseSmokeTest")
        filter.includeTestsMatching("com.adsamcik.mindlayer.service.security.DebugAutoAcceptReleaseAbsenceTest")
        filter.includeTestsMatching("com.adsamcik.mindlayer.service.engine.mock.MockEnginesReleaseAbsenceTest")
    }
}

dependencies {
    lintChecks(project(":lint-checks"))

    // Managed-only capture: native dumps can retain prompt/media memory. Mindlayer
    // uses redacted exception frames and structured metadata instead of raw dumps.
    implementation("io.github.tracebox:tracebox:0.1.0-alpha.7-mindlayer.1") {
        version { strictly("0.1.0-alpha.7-mindlayer.1") }
    }
    implementation("io.github.tracebox:tracebox-ui-compose:0.1.0-alpha.7")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    implementation(project(":shared"))
    implementation(project(":sdk"))
    implementation(libs.litertlm.android)
    implementation(libs.litert) {
        exclude(group = "com.google.android.play", module = "ai-delivery")
    }
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    debugImplementation(libs.compose.ui.tooling)

    // F-029: biometric gate for sensitive Approve / Revoke actions.
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.biometric.compose)

    // Room (for logging database)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.sqlcipher.android)
    ksp(libs.room.compiler)

    // ZXing core (pure-JVM barcode decoder) — used by
    // BarcodeAnchorDetector to inject GTIN / QR / Code-128 anchors
    // into the OCR evidence package. Pure JVM => unit-testable.
    implementation(libs.zxing.core)
    implementation(libs.play.asset.delivery)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.turbine)
    testImplementation(libs.room.testing)

    // project(":sdk") is intentionally NOT redeclared here: AGP's androidTest
    // variant automatically inherits the tested app's `implementation`
    // classpath (see implementation(project(":sdk")) above), so redeclaring
    // it under androidTestImplementation is a no-op duplicate.
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.mockk.android)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)

    // OCR engine benchmark — Tesseract4Android. ANDROIDTEST ONLY. Never
    // shipped in :app or :sdk. The benchmark is `OcrEngineBenchmarkInstrumentedTest`
    // and exists to compare PaddleOCR vs Tesseract on a fixture image set.
    // Pulled from JitPack via a content-scoped repository declaration in
    // `settings.gradle.kts` (Apache 2.0).
    androidTestImplementation(libs.tesseract4android)
}
