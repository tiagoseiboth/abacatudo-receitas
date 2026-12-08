[CmdletBinding()]
param(
    [string]$VersionName = "",
    [switch]$KeepCurrentVersion,
    [string[]]$Changelog = @(),
    [string]$CommitMessage = "",
    [switch]$SkipTests,
    [switch]$DryRun
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
Set-Location $repoRoot

function Write-Utf8NoBom {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][string]$Content
    )
    [System.IO.File]::WriteAllText($Path, $Content, $utf8NoBom)
}

function Invoke-External {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [Parameter(Mandatory = $true)][string[]]$Arguments,
        [switch]$IgnoreExitCode,
        [switch]$Quiet
    )
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $output = & $FilePath @Arguments 2>&1
        $exitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevEap
    }
    if (-not $Quiet -and $null -ne $output) {
        $output | ForEach-Object { Write-Host $_ }
    }
    if (-not $IgnoreExitCode -and $exitCode -ne 0) {
        $text = ($output | Out-String).Trim()
        throw "Comando falhou ($exitCode): $FilePath $($Arguments -join ' ')`n$text"
    }
    return [PSCustomObject]@{
        ExitCode = $exitCode
        Output   = ($output | Out-String)
    }
}

function Escape-JsonString {
    param([string]$Value)
    if ($null -eq $Value) { return "" }
    $sb = New-Object System.Text.StringBuilder
    foreach ($ch in $Value.ToCharArray()) {
        switch ([int]$ch) {
            34 { [void]$sb.Append('\"') }
            92 { [void]$sb.Append('\\') }
            8  { [void]$sb.Append('\b') }
            12 { [void]$sb.Append('\f') }
            10 { [void]$sb.Append('\n') }
            13 { [void]$sb.Append('\r') }
            9  { [void]$sb.Append('\t') }
            default {
                if ([int]$ch -lt 32) {
                    [void]$sb.AppendFormat('\u{0:x4}', [int]$ch)
                } else {
                    [void]$sb.Append($ch)
                }
            }
        }
    }
    return $sb.ToString()
}

if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    throw "Git não encontrado no PATH."
}
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    throw "GitHub CLI (gh) não encontrado no PATH."
}

$authCheck = Invoke-External -FilePath "gh" -Arguments @("auth", "status") -IgnoreExitCode -Quiet
if ($authCheck.ExitCode -ne 0) {
    throw "GitHub CLI não autenticado. Execute 'gh auth login'."
}

$branchRes = Invoke-External -FilePath "git" -Arguments @("symbolic-ref", "--short", "HEAD") -Quiet
$currentBranch = $branchRes.Output.Trim()
if ($currentBranch -ne "main") {
    throw "Este script deve ser executado na branch 'main' (branch atual: '$currentBranch')."
}

$localPropsPath = Join-Path $repoRoot "local.properties"
$keystorePath = Join-Path $repoRoot "keystore\abacatudo-release.jks"
if (-not (Test-Path $localPropsPath)) {
    throw "Arquivo local.properties não encontrado na raiz."
}
if (-not (Test-Path $keystorePath)) {
    throw "Keystore keystore\abacatudo-release.jks não encontrada."
}

$strayPy = Get-ChildItem -Path $repoRoot -Recurse -File -Filter "*.py" -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -notmatch '\\(\.gradle|\.kotlin|build|app\\build)\\' }
if ($strayPy) {
    $names = ($strayPy | Select-Object -ExpandProperty FullName) -join ", "
    throw "Arquivos .py encontrados no workspace (remova antes de publicar): $names"
}

$gradlePath = Join-Path $repoRoot "app\build.gradle.kts"
$originalGradleText = [System.IO.File]::ReadAllText($gradlePath, $utf8NoBom)

$vcMatch = [regex]::Match($originalGradleText, 'versionCode\s*=\s*(\d+)')
$vnMatch = [regex]::Match($originalGradleText, 'versionName\s*=\s*"([^"]+)"')
$ownerMatch = [regex]::Match($originalGradleText, 'buildConfigField\("String",\s*"GITHUB_REPO_OWNER",\s*"\\"([^"\\]+)\\""\)')
$repoMatch = [regex]::Match($originalGradleText, 'buildConfigField\("String",\s*"GITHUB_REPO_NAME",\s*"\\"([^"\\]+)\\""\)')

if (-not $vcMatch.Success -or -not $vnMatch.Success -or -not $ownerMatch.Success -or -not $repoMatch.Success) {
    throw "Não foi possível extrair versionCode, versionName, GITHUB_REPO_OWNER ou GITHUB_REPO_NAME de app\build.gradle.kts."
}

$currentVersionCode = [int]$vcMatch.Groups[1].Value
$currentVersionName = $vnMatch.Groups[1].Value
$repoOwner = $ownerMatch.Groups[1].Value
$repoName = $repoMatch.Groups[1].Value

if ($KeepCurrentVersion) {
    $targetVersionCode = $currentVersionCode
    $targetVersionName = $currentVersionName
} else {
    $targetVersionCode = $currentVersionCode + 1
    if ([string]::IsNullOrWhiteSpace($VersionName)) {
        $parts = $currentVersionName.Split('.')
        if ($parts.Length -eq 3 -and ($parts[2] -as [int]) -ne $null) {
            $patch = [int]$parts[2] + 1
            $targetVersionName = "$($parts[0]).$($parts[1]).$patch"
        } else {
            $targetVersionName = "$currentVersionName.$targetVersionCode"
        }
    } else {
        $targetVersionName = $VersionName.Trim().TrimStart('v')
    }
}

$tagName = "v$targetVersionName"

$localTagCheck = Invoke-External -FilePath "git" -Arguments @("tag", "--list", $tagName) -Quiet
if (-not [string]::IsNullOrWhiteSpace($localTagCheck.Output)) {
    throw "A tag local '$tagName' já existe."
}

$remoteCheck = Invoke-External -FilePath "git" -Arguments @("remote", "get-url", "origin") -IgnoreExitCode -Quiet
if ($remoteCheck.ExitCode -ne 0) {
    throw "Remote 'origin' não configurado."
}

$remoteTagCheck = Invoke-External -FilePath "git" -Arguments @("ls-remote", "--tags", "origin", "refs/tags/$tagName") -IgnoreExitCode -Quiet
if ($remoteTagCheck.ExitCode -eq 0 -and -not [string]::IsNullOrWhiteSpace($remoteTagCheck.Output)) {
    throw "A tag remota '$tagName' já existe em origin."
}

$ghReleaseCheck = Invoke-External -FilePath "gh" -Arguments @("release", "view", $tagName, "--repo", "$repoOwner/$repoName") -IgnoreExitCode -Quiet
if ($ghReleaseCheck.ExitCode -eq 0) {
    throw "O release '$tagName' já existe no GitHub ($repoOwner/$repoName)."
}

$cleanChangelog = New-Object System.Collections.Generic.List[string]
foreach ($item in $Changelog) {
    if (-not [string]::IsNullOrWhiteSpace($item)) {
        $cleanChangelog.Add($item.Trim())
    }
}
if ($cleanChangelog.Count -eq 0) {
    $cleanChangelog.Add("Atualização do aplicativo Abacatudo Receitas ($tagName)")
}

$finalCommitMessage = if (-not [string]::IsNullOrWhiteSpace($CommitMessage)) {
    $CommitMessage.Trim()
} else {
    "chore(release): $tagName (build $targetVersionCode)"
}

if ($DryRun) {
    Write-Host "[DryRun] Repo: $repoOwner/$repoName"
    Write-Host "[DryRun] Versão atual: v$currentVersionName (build $currentVersionCode)"
    Write-Host "[DryRun] Versão alvo : v$targetVersionName (build $targetVersionCode) | Tag: $tagName"
    Write-Host "[DryRun] SkipTests   : $SkipTests"
    Write-Host "[DryRun] Commit      : $finalCommitMessage"
    Write-Host "[DryRun] Changelog   : $($cleanChangelog -join ' | ')"
    exit 0
}

$gradleModified = $false
$notesTempFile = $null
try {
    if (-not $KeepCurrentVersion) {
        $updatedGradleText = [regex]::Replace(
            $originalGradleText,
            '(versionCode\s*=\s*)\d+',
            "`${1}$targetVersionCode",
            1
        )
        $updatedGradleText = [regex]::Replace(
            $updatedGradleText,
            '(versionName\s*=\s*")[^"]+(")',
            "`${1}$targetVersionName`${2}",
            1
        )
        Write-Utf8NoBom -Path $gradlePath -Content $updatedGradleText
        $gradleModified = $true
        Write-Host "Versão atualizada em app/build.gradle.kts: $targetVersionName (build $targetVersionCode)"
    }

    $gradlewPath = Join-Path $repoRoot "gradlew.bat"
    if (-not $SkipTests) {
        Write-Host "Executando testDebugUnitTest..."
        [void](Invoke-External -FilePath $gradlewPath -Arguments @("testDebugUnitTest", "--no-daemon"))
    }

    Write-Host "Executando assembleRelease..."
    [void](Invoke-External -FilePath $gradlewPath -Arguments @("assembleRelease", "--no-daemon"))

    $rawApkPath = Join-Path $repoRoot "app\build\outputs\apk\release\app-release.apk"
    if (-not (Test-Path $rawApkPath)) {
        throw "APK de release não encontrado em $rawApkPath."
    }

    $sdkRoot = if (-not [string]::IsNullOrWhiteSpace($env:ANDROID_HOME)) { $env:ANDROID_HOME } else { "E:\Android\Sdk" }
    $apksignerPath = Join-Path $sdkRoot "build-tools\37.0.0\apksigner.bat"
    if (-not (Test-Path $apksignerPath)) {
        throw "apksigner.bat não encontrado em $apksignerPath."
    }

    Write-Host "Verificando assinatura do APK..."
    $sigRes = Invoke-External -FilePath $apksignerPath -Arguments @("verify", "--print-certs", $rawApkPath) -Quiet
    if ($sigRes.Output -match "Android Debug") {
        throw "APK assinado com certificado de debug! Abortando."
    }
    if ($sigRes.Output -notmatch "CN=Abacatudo Receitas") {
        throw "Assinatura esperada (CN=Abacatudo Receitas) não encontrada no APK.`n$($sigRes.Output)"
    }

    $apkHash = (Get-FileHash -Path $rawApkPath -Algorithm SHA256).Hash.ToLowerInvariant()
    $apkSizeBytes = (Get-Item -Path $rawApkPath).Length
    $apkAssetName = "abacatudo-receitas-$tagName.apk"
    $namedApkPath = Join-Path $repoRoot "app\build\outputs\apk\release\$apkAssetName"
    Copy-Item -Path $rawApkPath -Destination $namedApkPath -Force

    $publishedAt = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ")
    $apkUrl = "https://github.com/$repoOwner/$repoName/releases/download/$tagName/$apkAssetName"
    $releaseUrl = "https://github.com/$repoOwner/$repoName/releases/tag/$tagName"

    $changelogJsonItems = ($cleanChangelog | ForEach-Object { "    `"$(Escape-JsonString $_)`"" }) -join ",`n"
    $updateJsonContent = @"
{
  "versionCode": $targetVersionCode,
  "versionName": "$(Escape-JsonString $targetVersionName)",
  "tag": "$(Escape-JsonString $tagName)",
  "publishedAt": "$(Escape-JsonString $publishedAt)",
  "apkUrl": "$(Escape-JsonString $apkUrl)",
  "apkSizeBytes": $apkSizeBytes,
  "apkSha256": "$apkHash",
  "releaseUrl": "$(Escape-JsonString $releaseUrl)",
  "changelog": [
$changelogJsonItems
  ]
}
"@
    $updateJsonPath = Join-Path $repoRoot "update.json"
    Write-Utf8NoBom -Path $updateJsonPath -Content ($updateJsonContent + "`n")
    Write-Host "Manifesto update.json gerado ($apkSizeBytes bytes, sha256=$apkHash)."

    [void](Invoke-External -FilePath "git" -Arguments @("add", "-A") -Quiet)
    $stagedRes = Invoke-External -FilePath "git" -Arguments @("diff", "--cached", "--name-only") -Quiet
    $stagedFiles = @($stagedRes.Output -split "`r?`n" | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })

    $forbiddenPattern = '(?i)(^|/)local\.properties$|(^|/)keystore/|\.(jks|keystore|p12|pem|apk|aab|py)$|(^|/)(app/build|\.gradle|\.kotlin)/'
    $violations = @($stagedFiles | Where-Object { $_ -match $forbiddenPattern })
    if ($violations.Count -gt 0) {
        [void](Invoke-External -FilePath "git" -Arguments @("reset") -IgnoreExitCode -Quiet)
        throw "Arquivos proibidos detectados no stage do Git: $($violations -join ', ')"
    }

    if ($stagedFiles.Count -gt 0) {
        Write-Host "Criando commit ($($stagedFiles.Count) arquivo(s))..."
        [void](Invoke-External -FilePath "git" -Arguments @("commit", "-m", $finalCommitMessage))
    }

    Write-Host "Criando tag '$tagName' e enviando para origin/main..."
    [void](Invoke-External -FilePath "git" -Arguments @("tag", "-a", $tagName, "-m", "Release $tagName"))
    [void](Invoke-External -FilePath "git" -Arguments @("push", "-u", "origin", "main"))
    [void](Invoke-External -FilePath "git" -Arguments @("push", "origin", $tagName))

    $notesTempFile = Join-Path $env:TEMP ("abacatudo_release_notes_" + [guid]::NewGuid().ToString("N") + ".md")
    $notesLines = New-Object System.Collections.Generic.List[string]
    $notesLines.Add("## Novidades da $tagName (build $targetVersionCode)")
    $notesLines.Add("")
    foreach ($entry in $cleanChangelog) {
        $notesLines.Add("- $entry")
    }
    $notesLines.Add("")
    $notesLines.Add("### Verificação")
    $notesLines.Add("- **Arquivo:** ``$apkAssetName``")
    $notesLines.Add("- **Tamanho:** $apkSizeBytes bytes")
    $notesLines.Add("- **SHA-256:** ``$apkHash``")
    Write-Utf8NoBom -Path $notesTempFile -Content ($notesLines -join "`n")

    Write-Host "Publicando GitHub Release '$tagName'..."
    [void](Invoke-External -FilePath "gh" -Arguments @(
        "release", "create", $tagName,
        $namedApkPath,
        $updateJsonPath,
        "--repo", "$repoOwner/$repoName",
        "--title", "Abacatudo Receitas $tagName",
        "--notes-file", $notesTempFile
    ))

    Write-Host "Release $tagName publicado com sucesso em $releaseUrl"
} catch {
    if ($gradleModified) {
        Write-Utf8NoBom -Path $gradlePath -Content $originalGradleText
        Write-Warning "app/build.gradle.kts restaurado para o estado original após falha."
    }
    throw
} finally {
    if ($notesTempFile -and (Test-Path $notesTempFile)) {
        Remove-Item -Path $notesTempFile -Force -ErrorAction SilentlyContinue
    }
}
