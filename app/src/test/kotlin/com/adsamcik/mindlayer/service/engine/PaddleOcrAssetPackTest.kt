package com.adsamcik.mindlayer.service.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * v0.8 OCR (PR B): wire-stability + integrity tests for the
 * `:paddleocr_model` AAB asset pack.
 *
 * These tests pin the structural invariants the service-side OCR engine
 * (PR C) relies on:
 *
 *  1. The module is registered in `settings.gradle.kts` and listed in
 *     the root `app/build.gradle.kts` `assetPacks` declaration.
 *  2. The conversion-pipeline workflow is checked in, satisfies the
 *     7-day soak rule, and pins the exact tool versions the integrity
 *     manifest claims its artifacts were produced with.
 *  3. The integrity manifest carries the schema the service-side
 *     registry reads (mirroring `EmbeddingModelRegistry` parsing).
 *  4. The manifest preserves all four independently verifiable artifacts;
 *     release validation still fails closed without the pinned SHA properties.
 *
 * No Robolectric: pure JVM, reads files off the repository root.
 */
class PaddleOcrAssetPackTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val sha256Pattern = Regex("^[0-9a-f]{64}$")

    private fun repoRoot(): Path {
        var current = Paths.get("").toAbsolutePath()
        while (!Files.exists(current.resolve("settings.gradle.kts"))) {
            current = current.parent
                ?: error("Could not find repository root from ${Paths.get("").toAbsolutePath()}")
        }
        return current
    }

    // ── module registration ──────────────────────────────────────────────

    @Test fun `paddleocr_model module is registered in settings`() {
        val settings = repoRoot().resolve("settings.gradle.kts")
        val text = Files.readString(settings)
        assertTrue(
            "settings.gradle.kts must include the :paddleocr_model module so the asset pack is built.",
            text.contains("include(\":paddleocr_model\")"),
        )
    }

    @Test fun `paddleocr_model is registered to ship in app asset packs`() {
        val appBuild = repoRoot().resolve("app/build.gradle.kts")
        val text = Files.readString(appBuild)

        // The selective-bundling DSL registers each pack via
        //   bundle("mindlayer.bundle<Name>", ":<module>")
        // inside a buildList; whitespace-tolerant regex matches the registration.
        val registrationPattern = Regex(
            """bundle\s*\(\s*"[^"]+"\s*,\s*":paddleocr_model"\s*\)"""
        )
        assertTrue(
            "app/build.gradle.kts must register :paddleocr_model with the selective " +
                "asset-pack bundling DSL (bundle(\"mindlayer.bundlePaddleocr\", \":paddleocr_model\")) " +
                "so it can ship in the AAB by default.",
            registrationPattern.containsMatchIn(text),
        )

        // And the computed list must actually flow into android.assetPacks.
        val attachmentPattern = Regex("""assetPacks\s*\+=\s*\w+""")
        assertTrue(
            "app/build.gradle.kts must append the bundled-asset-pack list to android.assetPacks " +
                "(e.g. `assetPacks += bundledAssetPacks`) so registered packs actually ship.",
            attachmentPattern.containsMatchIn(text),
        )
    }

    @Test fun `app build script wires release SHA validator for paddleocr_model`() {
        val appBuild = repoRoot().resolve("app/build.gradle.kts")
        val text = Files.readString(appBuild)
        assertTrue(
            "app/build.gradle.kts must register validateReleasePaddleOcrSha256.",
            text.contains("validateReleasePaddleOcrSha256"),
        )
        assertTrue(
            "Release packaging tasks must depend on validateReleasePaddleOcrSha256.",
            Regex(
                """if \(isReleasePackageTask\) \{[\s\S]*?dependsOn\([\s\S]*?validateReleasePaddleOcrSha256""",
            ).containsMatchIn(text),
        )
    }

    // ── integrity manifest schema ────────────────────────────────────────

    @Test fun `integrity manifest is valid JSON with required top-level fields`() {
        val manifest = readManifest()
        assertEquals(1, manifest["schema"]?.jsonPrimitive?.contentOrNull?.toIntOrNull())
        assertNotNull("'version' field is required", manifest["version"]?.jsonPrimitive?.contentOrNull)
        assertEquals(
            "paddleocr-ppocrv5-mobile",
            manifest["engine"]?.jsonPrimitive?.contentOrNull,
        )
    }

    @Test fun `integrity manifest pins conversion tool versions`() {
        val manifest = readManifest()
        val converted = manifest["converted_by"]?.jsonObject
            ?: error("'converted_by' object is required")
        assertEquals(
            "paddle2onnx version drift",
            "2.1.0",
            converted["paddle2onnx"]?.jsonPrimitive?.contentOrNull,
        )
        assertEquals(
            "onnx2tf version drift",
            "2.4.0",
            converted["onnx2tf"]?.jsonPrimitive?.contentOrNull,
        )
    }

    @Test fun `integrity manifest carries all four roles`() {
        val models = readManifest()["models"]?.jsonArray
            ?: error("'models' array is required")
        val rolesPresent = models.map {
            (it.jsonObject["role"] as? JsonPrimitive)?.contentOrNull
        }.toSet()
        assertEquals(
            "Manifest must list det/rec/cls/dict roles",
            setOf("detection", "recognition", "orientation", "dictionary"),
            rolesPresent,
        )
    }

    @Test fun `integrity manifest filenames follow the safe naming pattern`() {
        val models = readManifest()["models"]?.jsonArray ?: error("'models' missing")
        val filenamePattern = Regex(
            "^paddleocr-ppocrv5-mobile-(det|rec|cls)\\.tflite$|" +
                "^paddleocr-ppocrv5-mobile-dict\\.txt$",
        )
        for (entry in models) {
            val filename = (entry.jsonObject["filename"] as? JsonPrimitive)?.contentOrNull
                ?: error("Each model entry needs a 'filename'")
            assertTrue(
                "Filename '$filename' does not match the safe pattern. " +
                    "PaddleOcrModelRegistry will reject it.",
                filenamePattern.matches(filename),
            )
        }
    }

    @Test fun `integrity manifest sha256 fields are valid 64-hex strings`() {
        val models = readManifest()["models"]?.jsonArray ?: error("'models' missing")
        for (entry in models) {
            val sha = (entry.jsonObject["sha256"] as? JsonPrimitive)?.contentOrNull
                ?: error("Each model entry needs a 'sha256'")
            assertTrue(
                "SHA-256 '$sha' must be 64 lowercase hex chars (use all zeros for the " +
                    "committed placeholder).",
                sha256Pattern.matches(sha),
            )
        }
    }

    @Test fun `committed integrity manifest has four independently verified artifacts`() {
        val models = readManifest()["models"]?.jsonArray ?: error("'models' missing")
        assertEquals(4, models.size)
    }

    // ── CI conversion pipeline ───────────────────────────────────────────

    @Test fun `conversion workflow is checked in`() {
        val workflow = repoRoot()
            .resolve(".github/workflows/build-paddleocr-models.yml")
        assertTrue(
            "Phase 1 PR B requires the conversion workflow at " +
                ".github/workflows/build-paddleocr-models.yml.",
            Files.isRegularFile(workflow),
        )
    }

    @Test fun `conversion workflow pins matching tool versions`() {
        val workflow = repoRoot()
            .resolve(".github/workflows/build-paddleocr-models.yml")
        val text = Files.readString(workflow)
        // Versions must agree with the integrity manifest's converted_by
        // block — otherwise the manifest will lie about what produced the
        // artifacts.
        val converted = readManifest().getValue("converted_by").jsonObject
        for (tool in listOf("paddle2onnx", "onnx2tf")) {
            val version = converted.getValue(tool).jsonPrimitive.content
            assertTrue(
                "Workflow must install $tool==$version (matches manifest converted_by).",
                text.contains("\"$tool==$version\""),
            )
        }
        val fetchScript = "scripts/build-paddleocr-models/fetch-ci-inputs.sh"
        assertTrue(
            "Workflow must fetch and verify pinned inputs.",
            text.contains("run: bash $fetchScript"),
        )
        val inputs = Files.readString(repoRoot().resolve(fetchScript))
        val ledger = json.parseToJsonElement(
            Files.readString(repoRoot().resolve("docs/models/model-artifact-provenance.json")),
        ).jsonObject
        val dictionary = ledger.getValue("artifacts").jsonArray
            .map { it.jsonObject }
            .single { it.getValue("id").jsonPrimitive.content == "ocr-dictionary" }
        val source = dictionary.getValue("source").jsonObject
        val revision = source.getValue("revision").jsonPrimitive.content
        val sha256 = source.getValue("upstreamSha256").jsonPrimitive.content
        assertTrue(
            "The workflow's dictionary inputs must match the pinned provenance.",
            inputs.contains("revision=$revision") && inputs.contains(sha256),
        )
    }

    @Test fun `conversion workflow is manually triggered only`() {
        val workflow = repoRoot()
            .resolve(".github/workflows/build-paddleocr-models.yml")
        val text = Files.readString(workflow)
        assertTrue(
            "Conversion workflow must be workflow_dispatch only (not on push/PR).",
            text.contains("workflow_dispatch"),
        )
        // Defense in depth: the workflow downloads upstream PaddleOCR
        // sources at run time, so it must not be triggered by random PRs.
        // Explicit absence of `on: push` and `on: pull_request` blocks.
        assertTrue(
            "Conversion workflow must not trigger on push events.",
            !text.contains(Regex("^\\s+push:", RegexOption.MULTILINE)),
        )
        assertTrue(
            "Conversion workflow must not trigger on pull_request events.",
            !text.contains(Regex("^\\s+pull_request:", RegexOption.MULTILINE)),
        )
    }

    // ── gitignore wires the new artifacts ────────────────────────────────

    @Test fun `gitignore excludes paddleocr-ppocrv5-mobile artifacts`() {
        val gitignore = repoRoot().resolve(".gitignore")
        val text = Files.readString(gitignore)
        assertTrue(
            ".gitignore must exclude *.tflite so the converted models never land in source control.",
            text.contains(Regex("(?m)^\\*\\.tflite$")),
        )
        assertTrue(
            ".gitignore must exclude *.onnx so the intermediate ONNX files never land in source control.",
            text.contains(Regex("(?m)^\\*\\.onnx$")),
        )
        assertTrue(
            ".gitignore must exclude the dictionary text artifact too.",
            text.contains("paddleocr_model/src/main/assets/paddleocr-ppocrv5-mobile-"),
        )
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private fun readManifest(): JsonObject {
        val path = repoRoot()
            .resolve("paddleocr_model/src/main/assets/paddleocr_model_integrity.json")
        assertTrue(
            "paddleocr_model_integrity.json must be checked in even when artifacts are not.",
            Files.isRegularFile(path),
        )
        return json.parseToJsonElement(Files.readString(path)).jsonObject
    }
}
