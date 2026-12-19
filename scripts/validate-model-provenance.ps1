<#
.SYNOPSIS
    Validates the checked-in model provenance ledger against runtime manifests.

.DESCRIPTION
    The default check verifies structure, unique artifact identity, SHA/size
    syntax, and exact agreement with the integrity manifests used by model
    delivery. It succeeds while explicitly marked provenance is incomplete.

    -RequireComplete is the deny-by-default release gate: it additionally
    requires releaseReady=true, verified source and licence evidence, plus
    either a matching immutable official publisher receipt for an unchanged
    binary or verified records of a conversion performed by Mindlayer.

    -BundlePath also verifies the seven delivered model files and the Apache
    licence and notice against the ledger and repository. Signing is checked
    separately with the documented Play upload certificate verification.
#>
[CmdletBinding()]
param(
    [string]$ManifestPath,
    [string]$BundlePath,
    [switch]$RequireComplete,
    [switch]$SelfTest
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ScriptDirectory = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepositoryRoot = (Resolve-Path (Join-Path $ScriptDirectory '..')).Path
if ([string]::IsNullOrWhiteSpace($ManifestPath)) {
    $ManifestPath = Join-Path $RepositoryRoot 'docs\models\model-artifact-provenance.json'
}

function Read-JsonFile {
    param([Parameter(Mandatory)][string]$Path)
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        throw "Required JSON file is missing: $Path"
    }
    return Get-Content -LiteralPath $Path -Raw | ConvertFrom-Json
}

function Assert-Property {
    param(
        [Parameter(Mandatory)][object]$Object,
        [Parameter(Mandatory)][string]$Name,
        [Parameter(Mandatory)][string]$Owner
    )
    if ($Name -notin $Object.PSObject.Properties.Name) {
        throw "$Owner is missing required property '$Name'."
    }
}

function Get-ArtifactMap {
    param([Parameter(Mandatory)][object[]]$Artifacts)
    $map = @{}
    foreach ($artifact in $Artifacts) {
        Assert-Property $artifact 'id' 'artifact'
        if ($map.ContainsKey($artifact.id)) {
            throw "Duplicate provenance artifact id '$($artifact.id)'."
        }
        $map[$artifact.id] = $artifact
    }
    return $map
}

function Assert-ArtifactPin {
    param(
        [Parameter(Mandatory)][hashtable]$Artifacts,
        [Parameter(Mandatory)][string]$Id,
        [Parameter(Mandatory)][string]$Filename,
        [Parameter(Mandatory)][string]$Sha256,
        [Nullable[long]]$ByteSize
    )
    if (-not $Artifacts.ContainsKey($Id)) {
        throw "Provenance artifact '$Id' is missing."
    }
    $artifact = $Artifacts[$Id]
    if ($artifact.filename -cne $Filename) {
        throw "Artifact '$Id' filename '$($artifact.filename)' does not match '$Filename'."
    }
    if ($artifact.sha256 -cne $Sha256) {
        throw "Artifact '$Id' SHA-256 does not match its delivery integrity manifest."
    }
    if ($null -ne $ByteSize -and [long]$artifact.byteSize -ne [long]$ByteSize) {
        throw "Artifact '$Id' byte size '$($artifact.byteSize)' does not match '$([long]$ByteSize)'."
    }
}

function Assert-EvidenceBlock {
    param(
        [Parameter(Mandatory)][object]$Block,
        [Parameter(Mandatory)][string]$Name,
        [Parameter(Mandatory)][string]$ArtifactId,
        [switch]$Complete
    )
    Assert-Property $Block 'status' "$ArtifactId.$Name"
    if ($Block.status -notin @('verified', 'unverified')) {
        throw "$ArtifactId.$Name.status must be 'verified' or 'unverified'."
    }
    if ($Complete -and $Block.status -ne 'verified') {
        throw "$ArtifactId.$Name is not verified."
    }
}

function Assert-PublisherReceipt {
    param([Parameter(Mandatory)][object]$Artifact)

    $repositories = @{
        'chat-gemma-4-e2b-runtime' = 'litert-community/gemma-4-E2B-it-litert-lm'
        'embedding-weights' = 'litert-community/embeddinggemma-2-text-270m-litert-lm'
    }
    if (-not $repositories.ContainsKey($Artifact.id) -or
        'derivedFrom' -in $Artifact.PSObject.Properties.Name) {
        throw "Artifact '$($Artifact.id)' is not an unchanged approved publisher binary."
    }
    $owner = "$($Artifact.id).source"
    foreach ($property in @('revision', 'uri', 'publisherReceipt')) {
        Assert-Property $Artifact.source $property $owner
    }
    $revision = $Artifact.source.revision
    $repository = $repositories[$Artifact.id]
    if ($revision -cnotmatch '^[0-9a-f]{40}$' -or
        $Artifact.source.uri -cne "https://huggingface.co/$repository/blob/$revision/$($Artifact.filename)") {
        throw "$owner must identify the exact immutable publisher artifact."
    }
    $receipt = $Artifact.source.publisherReceipt
    foreach ($property in @('uri', 'sha256', 'byteSize', 'license')) {
        Assert-Property $receipt $property "$owner.publisherReceipt"
    }
    if ($receipt.uri -cne "https://huggingface.co/api/models/$repository/revision/${revision}?blobs=true" -or
        $receipt.sha256 -cne $Artifact.sha256 -or
        [long]$receipt.byteSize -ne [long]$Artifact.byteSize -or
        $receipt.license -cne $Artifact.license.spdx) {
        throw "$owner.publisherReceipt does not match the pinned artifact and licence."
    }
}

function Test-ProvenanceManifest {
    param(
        [Parameter(Mandatory)][object]$Document,
        [switch]$Complete
    )

    Assert-Property $document 'schemaVersion' 'manifest'
    Assert-Property $document 'releaseReady' 'manifest'
    Assert-Property $document 'artifacts' 'manifest'
    if ([int]$document.schemaVersion -ne 1) {
        throw "Unsupported model provenance schemaVersion '$($document.schemaVersion)'."
    }
    if ($Complete -and -not [bool]$document.releaseReady) {
        throw 'Model provenance release gate is not ready.'
    }

    $artifacts = Get-ArtifactMap @($document.artifacts)
    foreach ($artifact in $artifacts.Values) {
        foreach ($property in @('filename', 'byteSize', 'sha256', 'source', 'conversion', 'license')) {
            Assert-Property $artifact $property "artifact '$($artifact.id)'"
        }
        if ($artifact.sha256 -cnotmatch '^[0-9a-f]{64}$') {
            throw "Artifact '$($artifact.id)' SHA-256 must be 64 lowercase hexadecimal characters."
        }
        if ([long]$artifact.byteSize -le 0) {
            throw "Artifact '$($artifact.id)' byteSize must be positive."
        }
        Assert-EvidenceBlock $artifact.source 'source' $artifact.id -Complete:$Complete
        Assert-EvidenceBlock $artifact.conversion 'conversion' $artifact.id
        Assert-EvidenceBlock $artifact.license 'license' $artifact.id -Complete:$Complete
        if ($Complete) {
            foreach ($property in @('spdx', 'redistributionEvidence')) {
                Assert-Property $artifact.license $property "$($artifact.id).license"
            }
            if ($artifact.license.spdx -cne 'Apache-2.0' -or
                [string]::IsNullOrWhiteSpace($artifact.license.redistributionEvidence)) {
                throw "$($artifact.id).license must record the reviewed Apache-2.0 redistribution evidence."
            }
            if ('publisherReceipt' -in $artifact.source.PSObject.Properties.Name) {
                Assert-PublisherReceipt $artifact
            } else {
                Assert-EvidenceBlock $artifact.conversion 'conversion' $artifact.id -Complete
                foreach ($property in @('toolchain', 'command', 'quantization', 'calibration')) {
                    Assert-Property $artifact.conversion $property "$($artifact.id).conversion"
                    if ([string]::IsNullOrWhiteSpace(($artifact.conversion.$property -join ' '))) {
                        throw "$($artifact.id).conversion.$property must record the local conversion evidence."
                    }
                }
            }
        }
    }

    $chat = Read-JsonFile (Join-Path $RepositoryRoot 'gemma_model\src\main\assets\model_integrity.json')
    $part1 = Read-JsonFile (Join-Path $RepositoryRoot 'gemma_model\src\main\assets\gemma_part_1_integrity.json')
    $part2 = Read-JsonFile (Join-Path $RepositoryRoot 'gemma_model_part_2\src\main\assets\gemma_part_2_integrity.json')
    $embedding = Read-JsonFile (Join-Path $RepositoryRoot 'gemma_embed_model\src\main\assets\embedding_model_integrity.json')
    $ocr = Read-JsonFile (Join-Path $RepositoryRoot 'paddleocr_model\src\main\assets\paddleocr_model_integrity.json')

    Assert-ArtifactPin $artifacts 'chat-gemma-4-e2b-runtime' $chat.modelFile $chat.sha256 2588147712
    Assert-ArtifactPin $artifacts 'chat-gemma-4-e2b-part1' $part1.fragmentFile $part1.fragmentSha256 ([long]$part1.fragmentByteSize)
    Assert-ArtifactPin $artifacts 'chat-gemma-4-e2b-part2' $part2.fragmentFile $part2.fragmentSha256 ([long]$part2.fragmentByteSize)
    if (@($embedding.models).Count -ne 1 -or $embedding.models[0].role -ne 'weights') {
        throw 'The embedding pack must pin one self-contained model.'
    }
    Assert-ArtifactPin $artifacts 'embedding-weights' $embedding.models[0].filename $embedding.models[0].sha256 ([long]$embedding.models[0].sizeBytes)
    Assert-ArtifactPin $artifacts 'ocr-detection' $ocr.models[0].filename $ocr.models[0].sha256 4765560
    Assert-ArtifactPin $artifacts 'ocr-recognition' $ocr.models[1].filename $ocr.models[1].sha256 16528048
    Assert-ArtifactPin $artifacts 'ocr-orientation' $ocr.models[2].filename $ocr.models[2].sha256 994632
    Assert-ArtifactPin $artifacts 'ocr-dictionary' $ocr.models[3].filename $ocr.models[3].sha256 74014

    return [pscustomobject][ordered]@{
        artifactCount = $artifacts.Count
        releaseReady = [bool]$document.releaseReady
        completenessRequired = [bool]$Complete
    }
}

function Assert-BundlePayloads {
    param(
        [Parameter(Mandatory)][string]$Path,
        [Parameter(Mandatory)][object]$Document
    )
    $packByArtifact = @{
        'chat-gemma-4-e2b-part1' = 'gemma_model'
        'chat-gemma-4-e2b-part2' = 'gemma_model_part_2'
        'embedding-weights' = 'gemma_embed_model'
        'ocr-detection' = 'paddleocr_model'
        'ocr-recognition' = 'paddleocr_model'
        'ocr-orientation' = 'paddleocr_model'
        'ocr-dictionary' = 'paddleocr_model'
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $bundle = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Path).Path)
    try {
        $artifacts = Get-ArtifactMap @($Document.artifacts)
        foreach ($id in $packByArtifact.Keys) {
            $artifact = $artifacts[$id]
            $entryName = "$($packByArtifact[$id])/assets/$($artifact.filename)"
            $entry = $bundle.GetEntry($entryName)
            if ($null -eq $entry -or $entry.Length -ne [long]$artifact.byteSize) {
                throw "Bundle model '$entryName' is missing or has the wrong byte size."
            }
            $stream = $entry.Open()
            try {
                $hash = (Get-FileHash -InputStream $stream -Algorithm SHA256).Hash.ToLowerInvariant()
            } finally {
                $stream.Dispose()
            }
            if ($hash -cne $artifact.sha256) {
                throw "Bundle model '$entryName' does not match the recorded SHA-256."
            }
        }
        foreach ($filename in @('Apache-2.0.txt', 'NOTICE.txt')) {
            $source = Join-Path $RepositoryRoot "app\src\release\assets\model-licenses\$filename"
            $expected = (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash
            $entry = $bundle.GetEntry("base/assets/model-licenses/$filename")
            if ($null -eq $entry) {
                throw "Bundle model licence file '$filename' is missing."
            }
            $stream = $entry.Open()
            try {
                $actual = (Get-FileHash -InputStream $stream -Algorithm SHA256).Hash
            } finally {
                $stream.Dispose()
            }
            if ($actual -cne $expected) {
                throw "Bundle model licence file '$filename' differs from the repository."
            }
        }
    } finally {
        $bundle.Dispose()
    }
    Write-Host "Bundle payloads verified: $($packByArtifact.Count) model files and 2 licence files."
}

$document = Read-JsonFile $ManifestPath
$result = Test-ProvenanceManifest -Document $document -Complete:$RequireComplete
$hasBundle = -not [string]::IsNullOrWhiteSpace($BundlePath)
if ($hasBundle) {
    Assert-BundlePayloads -Path $BundlePath -Document $document
}

if ($SelfTest -and $result.releaseReady) {
    if ($result.artifactCount -ne 8) {
        throw "Self-test expected 8 artifacts but found $($result.artifactCount)."
    }
    Test-ProvenanceManifest -Document $document -Complete | Out-Null
    $cases = @(
        @{ label = 'unverified publisher source'; edit = { param($m) $m['embedding-weights'].source.status = 'unverified' } },
        @{ label = 'missing publisher receipt'; edit = { param($m) $m['embedding-weights'].source.PSObject.Properties.Remove('publisherReceipt') } },
        @{ label = 'changed publisher digest'; edit = { param($m) $m['embedding-weights'].source.publisherReceipt.sha256 = '0' * 64 } },
        @{ label = 'changed publisher byte size'; edit = { param($m) $m['embedding-weights'].source.publisherReceipt.byteSize = 1 } },
        @{ label = 'changed publisher licence'; edit = { param($m) $m['embedding-weights'].source.publisherReceipt.license = 'unknown' } },
        @{ label = 'mutable publisher revision'; edit = { param($m) $m['embedding-weights'].source.revision = 'main' } },
        @{ label = 'unverified model licence'; edit = { param($m) $m['chat-gemma-4-e2b-runtime'].license.status = 'unverified' } },
        @{ label = 'unverified local conversion'; edit = { param($m) $m['ocr-detection'].conversion.status = 'unverified' } },
        @{ label = 'missing local conversion command'; edit = { param($m) $m['ocr-orientation'].conversion.command = $null } },
        @{ label = 'publisher receipt on derived fragment'; edit = {
            param($m)
            $m['chat-gemma-4-e2b-part1'].source | Add-Member -NotePropertyName publisherReceipt -NotePropertyValue $m['chat-gemma-4-e2b-runtime'].source.publisherReceipt
        } }
    )
    foreach ($case in $cases) {
        $candidate = Read-JsonFile $ManifestPath
        $candidateArtifacts = Get-ArtifactMap @($candidate.artifacts)
        & $case.edit $candidateArtifacts
        try {
            Test-ProvenanceManifest -Document $candidate -Complete | Out-Null
        } catch {
            continue
        }
        throw "Self-test failed: accepted $($case.label)."
    }
} elseif ($SelfTest) {
    $strictRejected = $false
    try {
        Test-ProvenanceManifest -Document $document -Complete | Out-Null
    } catch {
        $strictRejected = $true
    }
    if (-not $strictRejected) {
        throw 'Self-test expected the intentionally incomplete manifest to fail the strict gate.'
    }
}

Write-Host (
    "Model provenance valid: {0} artifacts; releaseReady={1}; requireComplete={2}" -f
        $result.artifactCount,
        $result.releaseReady,
        $result.completenessRequired
)
