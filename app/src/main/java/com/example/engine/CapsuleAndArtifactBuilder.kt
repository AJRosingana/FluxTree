package com.example.engine

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Generates DD-14 / DD-15 compliant artifacts:
 * - Universal Pointer Stubs (.shortcut.json + .shortcut.html) for Android /mnt/shared FUSE & ext4
 * - Atomic Repo Capsule files (REPO_CAPSULE.json + README_CAPSULE.md + unfold_repo.sh)
 * - Copy-Only Provenance Ledgers (README_PROVENANCE.md + copy_ledger.jsonl)
 * - Route 1 (AI Studio Architect Loop) & Route 3 (AGY CLI /mnt/shared) Handoff Kit
 */
object CapsuleAndArtifactBuilder {

    private fun isoNow(ms: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(ms))
    }

    fun buildPointerStubJson(row: RestructurePlanRow): String {
        val json = JSONObject().apply {
            put("schema", "dd15.pointer_stub.v1")
            put("createdAtUtc", isoNow())
            put("sourceMutations", 0)
            put("originalName", row.sourceName)
            put("originalRelativePath", row.sourceRelativePath)
            put("originalSourceUriOrPath", row.sourceUriOrPath)
            put("sizeBytes", row.sizeBytes)
            put("sizeHuman", formatBytes(row.sizeBytes))
            put("mimeType", row.mimeType)
            put("lastModifiedUtc", isoNow(row.lastModifiedMs))
            put("sha256", row.sha256)
            put("fluxCutoffBytes", row.fluxCutoffBytes)
            put("fluxReason", row.reason)
            put("unfoldRecipe", JSONObject().apply {
                put("androidApp", "Tap [Unfold] in FluxTree Vault to materialize verified full bytes")
                put("agyCliCommand", "pixxl-sdcard unfold \"${row.destinationRelativePath}\" --verify-sha256")
            })
        }
        return json.toString(2)
    }

    fun buildPointerStubHtml(row: RestructurePlanRow): String {
        val safeName = escapeHtml(row.sourceName)
        val safeSrc = escapeHtml(row.sourceUriOrPath)
        val safeReason = escapeHtml(row.reason)
        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>FluxTree Pointer Stub — $safeName</title>
<style>
  body { background:#0B0F14; color:#E2E8F0; font-family:system-ui,-apple-system,sans-serif; padding:24px; max-width:720px; margin:0 auto; }
  .card { background:#131A22; border:1px solid #263342; border-radius:14px; padding:20px; }
  .badge { display:inline-block; background:#0F293A; color:#38BDF8; padding:4px 10px; border-radius:999px; font-size:12px; font-weight:700; }
  code, pre { background:#090D12; color:#22D3EE; padding:10px 12px; border-radius:8px; display:block; overflow-x:auto; font-size:13px; }
  dt { color:#94A3B8; font-size:12px; margin-top:12px; text-transform:uppercase; letter-spacing:0.06em; }
  dd { margin:4px 0 0 0; word-break:break-all; }
</style>
</head>
<body>
  <div class="card">
    <span class="badge">DD-15 UNIVERSAL POINTER STUB · COPY-ONLY (0 MUTATIONS)</span>
    <h2>$safeName</h2>
    <p>$safeReason</p>
    <dl>
      <dt>Original Source</dt><dd>$safeSrc</dd>
      <dt>Size</dt><dd>${formatBytes(row.sizeBytes)} (${row.sizeBytes} bytes)</dd>
      <dt>SHA-256 Checksum</dt><dd>${row.sha256}</dd>
      <dt>AGY CLI Unfold Command (/mnt/shared)</dt>
      <dd><pre>pixxl-sdcard unfold "${escapeHtml(row.destinationRelativePath)}" --verify-sha256</pre></dd>
    </dl>
  </div>
</body>
</html>
        """.trimIndent()
    }

    fun buildRepoCapsuleJson(row: RestructurePlanRow): String {
        val json = JSONObject().apply {
            put("schema", "dd15.atomic_repo_capsule.v1")
            put("createdAtUtc", isoNow())
            put("sourceMutations", 0)
            put("repoName", row.sourceName)
            put("sourceRelativePath", row.sourceRelativePath)
            put("sourceUriOrPath", row.sourceUriOrPath)
            put("destinationCapsulePath", row.destinationRelativePath)
            put("markersDetected", JSONArray(row.repoMarkers))
            put("totalFilesEncapsulated", row.repoFileCount)
            put("totalSourceBytes", row.sizeBytes)
            put("entrypoints", JSONArray(row.repoEntrypoints))
            put("unfoldModes", JSONArray(listOf("clone", "worktree", "copy")))
        }
        return json.toString(2)
    }

    fun buildRepoCapsuleReadme(row: RestructurePlanRow): String {
        val markers = row.repoMarkers.joinToString(", ").ifBlank { "atomic-project" }
        val entrypoints = if (row.repoEntrypoints.isEmpty()) "- (inspect source tree)" else {
            row.repoEntrypoints.joinToString("\n") { "- `$it`" }
        }
        return """
# Atomic Repo Capsule — `${row.sourceName}`

- **Capsule Schema**: `dd15.atomic_repo_capsule.v1`
- **Source Path / URI**: `${row.sourceUriOrPath}`
- **Relative Source**: `${row.sourceRelativePath}`
- **Detected Atomic Markers**: `$markers`
- **Encapsulated Footprint**: `${row.repoFileCount}` files (${formatBytes(row.sizeBytes)})
- **Source Mutations**: `0` (Original repository untouched in place)

## Key Entrypoints
$entrypoints

## Unfold in Pixel 9 Pro XL Debian Terminal (AGY CLI)
```bash
# Clean local git clone (excludes .gradle / node_modules bloat)
bash unfold_repo.sh --mode clone

# Or attach as a linked git worktree
bash unfold_repo.sh --mode worktree

# Or perform a verified copy-only materialization
bash unfold_repo.sh --mode copy
```
        """.trimIndent()
    }

    fun buildUnfoldRepoScript(row: RestructurePlanRow): String {
        val safeName = AdaptiveFluxEngine.sanitizeFuseSegment(row.sourceName)
        return """
#!/usr/bin/env bash
# DD-15 Atomic Repo Capsule Unfold Script — generated by FluxTree (T0 Deterministic)
# Source Mutations: 0 (Read-only from origin; materializes into ./unfolded_$safeName)
set -euo pipefail

MODE="clone"
SRC_PATH="${row.sourceUriOrPath}"
DEST_DIR="./unfolded_$safeName"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --mode) MODE="${'$'}2"; shift 2 ;;
    --src) SRC_PATH="${'$'}2"; shift 2 ;;
    --dest) DEST_DIR="${'$'}2"; shift 2 ;;
    *) echo "Unknown flag: $1"; exit 1 ;;
  esac
done

echo "[FluxTree] Unfolding atomic repo '$safeName' via mode=${'$'}MODE ..."
if [[ ! -e "${'$'}SRC_PATH" ]]; then
  echo "[FluxTree] Source path '${'$'}SRC_PATH' not directly mounted in POSIX shell."
  echo "[FluxTree] Pass --src /mnt/shared/${row.sourceRelativePath} inside Pixel Debian Terminal."
  exit 1
fi

case "${'$'}MODE" in
  clone)
    git clone --local "${'$'}SRC_PATH" "${'$'}DEST_DIR"
    ;;
  worktree)
    git -C "${'$'}SRC_PATH" worktree add "${'$'}DEST_DIR" HEAD
    ;;
  copy)
    mkdir -p "${'$'}DEST_DIR"
    rsync -a --exclude='.gradle' --exclude='node_modules' --exclude='build' --exclude='__pycache__' "${'$'}SRC_PATH/" "${'$'}DEST_DIR/"
    ;;
  *)
    echo "Unsupported --mode '${'$'}MODE'. Use clone | worktree | copy."
    exit 1
    ;;
esac
echo "[FluxTree] Done -> ${'$'}DEST_DIR (sourceMutations=0)"
        """.trimIndent()
    }

    fun buildRestructurePlanJson(
        rows: List<RestructurePlanRow>,
        summary: StagingValidationSummary,
        telemetry: StorageTelemetry,
        config: FluxThresholdConfig,
        sourceRootLabel: String,
        destRootLabel: String
    ): String {
        val root = JSONObject().apply {
            put("schema", "dd15.restructure_plan.v1")
            put("generatedAtUtc", isoNow())
            put("engineTier", "T0_DETERMINISTIC_ZERO_LLM")
            put("stage", summary.stage.label)
            put("sourceMutations", 0)
            put("sourceRoot", sourceRootLabel)
            put("destinationRoot", destRootLabel)
            put("telemetry", JSONObject().apply {
                put("totalBytes", telemetry.totalBytes)
                put("freeBytes", telemetry.freeBytes)
                put("usedPercent", telemetry.usedPercent)
                put("fluxProfile", config.profile.name)
                put("storageCeilingPercent", config.storageCeilingPercent)
            })
            put("validation", JSONObject().apply {
                put("totalRows", summary.totalRows)
                put("approvedRows", summary.approvedRows)
                put("collisionCount", summary.collisionCount)
                put("exceedsStorageCeiling", summary.exceedsStorageCeiling)
                put("bytesSaved", summary.bytesSaved)
            })
            val rowArray = JSONArray()
            rows.forEach { r ->
                rowArray.put(JSONObject().apply {
                    put("id", r.id)
                    put("sourceRelativePath", r.sourceRelativePath)
                    put("destinationRelativePath", r.destinationRelativePath)
                    put("targetBucket", r.targetBucket)
                    put("action", r.action.name)
                    put("approved", r.approved)
                    put("collisionDetected", r.collisionDetected)
                    put("sizeBytes", r.sizeBytes)
                    put("estimatedWrittenBytes", r.estimatedWrittenBytes)
                    put("fluxCutoffBytes", r.fluxCutoffBytes)
                    put("sha256", r.sha256)
                    put("isAtomicRepo", r.isAtomicRepo)
                    put("reason", r.reason)
                })
            }
            put("rows", rowArray)
        }
        return root.toString(2)
    }

    fun buildDirectoryTriageMarkdown(
        directories: List<DirectoryTriageItem>,
        sourceLabel: String
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# Stage 0 Directory Triage (`DIRECTORY_TRIAGE.md`)")
        sb.appendLine("- **Source**: `$sourceLabel`")
        sb.appendLine("- **Generated**: `${isoNow()}` · Engine: `T0 Deterministic (0% LLM)`")
        sb.appendLine()
        sb.appendLine("| Scrub? | Score | Tier | Directory | Files | Size | Target Bucket |")
        sb.appendLine("| :---: | :---: | :--- | :--- | ---: | ---: | :--- |")
        directories.forEach { d ->
            val check = if (d.scrubSelected) "[x]" else "[ ]"
            sb.appendLine("| $check | ${d.priorityScore} | ${d.tier.label} | `${d.relativePath.ifBlank { d.name }}` | ${d.totalFileCount} | ${formatBytes(d.totalBytes)} | `${d.recommendedBucket}` |")
        }
        return sb.toString()
    }

    fun buildRediscoveryMarkdown(
        modernThemes: List<String>,
        gems: List<RediscoveryGem>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# Variant 4 Rediscovery Scout (`REDISCOVERY.md`)")
        sb.appendLine("- **Modern Themes (<45d)**: ${modernThemes.joinToString(", ").ifBlank { "(none)" }}")
        sb.appendLine("- **Deduplicated Dormant Gems (>=90d)**: ${gems.size}")
        sb.appendLine()
        sb.appendLine("| Include | Score | Age | File | Project Bundle | Hidden Dupes |")
        sb.appendLine("| :---: | :---: | ---: | :--- | :--- | ---: |")
        gems.forEach { g ->
            val check = if (g.selectedForBundle) "[x]" else "[ ]"
            sb.appendLine("| $check | ${g.score} | ${g.ageDays}d | `${g.fileName}` | `${g.targetProjectBucket}` | ${g.duplicateHiddenCount} |")
        }
        return sb.toString()
    }

    fun buildAiStudioArchitectPrompt(
        triageMd: String,
        rediscoveryMd: String,
        telemetry: StorageTelemetry
    ): String {
        return """
# Route 1 — Google AI Studio Optional Architect System Prompt (DD-15)
You are reviewing a compact deterministic T0 storage index exported from FluxTree on a Pixel 9 Pro XL (${formatBytes(telemetry.freeBytes)} free / ${formatBytes(telemetry.totalBytes)} total).
Rules:
1. COPY-ONLY invariant: never propose `mv`, `rm`, `unlink`, or destructive deletes (`sourceMutations = 0`).
2. Keep Atomic Repos (`ATOMIC_REPO_CAPSULE`) intact as `.repo_capsule/` bundles.
3. Suggest improved project bucket names or cross-project groupings for ambiguous `07_General_Workspace` folders only, returning strict `dd15.restructure_plan.v1` JSON.

---
$triageMd

---
$rediscoveryMd
        """.trimIndent()
    }

    fun buildProvenanceMarkdown(report: MaterializeReport): String {
        val sb = StringBuilder()
        sb.appendLine("# Copy-Only Provenance Ledger (`README_PROVENANCE.md`)")
        sb.appendLine("- **Run ID**: `${report.runId}`")
        sb.appendLine("- **Mode**: `${if (report.isDryRun) "DRY_RUN" else "LIVE_COPY_ONLY"}`")
        sb.appendLine("- **Destination**: `${report.destinationRootLabel}`")
        sb.appendLine("- **Source Mutations**: `${report.sourceMutationsCount}` (Strictly Zero)")
        sb.appendLine("- **Summary**: Full Copies=${report.totalCopied} · Pointer Stubs=${report.totalStubsCreated} · Repo Capsules=${report.totalCapsulesCreated} · SHA-256 Verified=${report.totalVerifiedOk}")
        sb.appendLine("- **Footprint**: Written ${formatBytes(report.bytesWritten)} · Saved ${formatBytes(report.bytesSaved)}")
        sb.appendLine()
        sb.appendLine("| Action | Source | Destination | SHA-256 (12) | Verified |")
        sb.appendLine("| :--- | :--- | :--- | :--- | :---: |")
        report.entries.forEach { e ->
            val ok = if (e.verifiedOk) "PASS" else "PENDING"
            sb.appendLine("| ${e.action.label} | `${e.sourceRelativePath}` | `${e.destRelativePath}` | `${e.expectedSha256.take(12)}` | $ok |")
        }
        return sb.toString()
    }

    fun buildProvenanceJsonl(entries: List<ProvenanceEntry>): String {
        return entries.joinToString("\n") { e ->
            JSONObject().apply {
                put("runId", e.runId)
                put("timestampUtc", isoNow(e.timestampMs))
                put("sourceMutations", 0)
                put("action", e.action.name)
                put("source", e.sourceRelativePath)
                put("destination", e.destRelativePath)
                put("expectedSha256", e.expectedSha256)
                put("verifiedSha256", e.verifiedSha256)
                put("verifiedOk", e.verifiedOk)
                put("originalSizeBytes", e.originalSizeBytes)
                put("writtenSizeBytes", e.writtenSizeBytes)
                put("unfolded", e.isUnfolded)
            }.toString()
        }
    }

    fun buildAgyCliCommands(destRootName: String): String {
        val safeDest = AdaptiveFluxEngine.sanitizeFuseSegment(destRootName)
        return """
# Route 3 — Pixel 9 Pro XL Debian Terminal (AGY CLI on /mnt/shared)
wakelock on
cd /mnt/shared
pixxl-sdcard scout --local-dir /mnt/shared --max-depth 2
pixxl-sdcard rediscover --manifest sdcard_manifest.json --dedup-sha256
pixxl-sdcard stage --plan restructure_plan.json --flux-adaptive --ceiling-pct 85
pixxl-sdcard copy --plan restructure_plan.json --dest "/mnt/shared/$safeDest" --execute
        """.trimIndent()
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }
}
