param(
    [switch]$ServerOnly,
    [string]$DefaultServerUrl = "",
    [switch]$SkipBundledServer
)

$ErrorActionPreference = 'Stop'
$desktop = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$serverProject = Join-Path $desktop '..\SyncServer\Planner.SyncServer.csproj'
$release = Join-Path $desktop 'release'
$serverOutput = Join-Path $release 'sync-server'
$serverExe = Join-Path $serverOutput 'Planner.SyncServer.exe'

if ($DefaultServerUrl) {
    $parsedUri = $null
    if (-not [System.Uri]::TryCreate($DefaultServerUrl.Trim(), [System.UriKind]::Absolute, [ref]$parsedUri) -or
        $parsedUri.AbsolutePath -ne '/' -or $parsedUri.Query -or $parsedUri.Fragment -or $parsedUri.UserInfo -or
        ($parsedUri.Scheme -ne 'https' -and -not ($parsedUri.Scheme -eq 'http' -and $parsedUri.IsLoopback))) {
        throw "Invalid -DefaultServerUrl. Provide an HTTPS origin (e.g. https://planner.example.com) or loopback HTTP origin."
    }
    $DefaultServerUrl = $parsedUri.GetLeftPart([System.UriPartial]::Authority)
}

if (-not $SkipBundledServer) {
    $serverBuild = Join-Path $desktop '..\SyncServer\bin\windows-distribution'
    dotnet publish $serverProject -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -p:DebugType=None -o $serverBuild
    if ($LASTEXITCODE -ne 0) { throw 'SyncServer publish failed.' }
    New-Item -ItemType Directory -Force -Path $serverOutput | Out-Null
    Copy-Item -LiteralPath (Join-Path $serverBuild 'Planner.SyncServer.exe') -Destination $serverExe -Force
    if ($ServerOnly) { return }
} elseif ($ServerOnly) {
    throw '-ServerOnly cannot be combined with -SkipBundledServer.'
}

Push-Location -LiteralPath $desktop
try {
    npm.cmd run build
    if ($LASTEXITCODE -ne 0) { throw 'DesktopElectron build failed.' }
}
finally { Pop-Location }

$electron = Join-Path $desktop 'node_modules\electron\dist'
if (-not (Test-Path -LiteralPath (Join-Path $electron 'electron.exe') -PathType Leaf)) {
    throw 'Install the DesktopElectron npm dependencies before publishing.'
}

$staging = Join-Path $release ('staging-' + [Guid]::NewGuid().ToString('N'))
try {
    New-Item -ItemType Directory -Path $staging | Out-Null
    Get-ChildItem -LiteralPath $electron | Copy-Item -Destination $staging -Recurse
    Rename-Item -LiteralPath (Join-Path $staging 'electron.exe') -NewName 'Planner.exe'
    $appDirectory = Join-Path $staging 'resources\app'
    New-Item -ItemType Directory -Path $appDirectory | Out-Null
    foreach ($item in @('package.json', 'dist', 'dist-electron')) {
        Copy-Item -LiteralPath (Join-Path $desktop $item) -Destination $appDirectory -Recurse
    }
    if ($DefaultServerUrl) {
        $configJson = @{ defaultBaseUrl = $DefaultServerUrl } | ConvertTo-Json -Compress
        Set-Content -LiteralPath (Join-Path $appDirectory 'planner-config.json') -Value $configJson -Encoding UTF8
    }
    $archive = Join-Path $staging 'resources\app.asar'
    node (Join-Path $desktop 'scripts\secure-package.mjs') $appDirectory $archive (Join-Path $staging 'Planner.exe')
    if ($LASTEXITCODE -ne 0) { throw 'ASAR packaging or Electron fuse configuration failed.' }
    $resolvedApp = (Resolve-Path -LiteralPath $appDirectory).Path
    $resolvedResources = (Resolve-Path -LiteralPath (Join-Path $staging 'resources')).Path
    if ([System.IO.Path]::GetDirectoryName($resolvedApp) -ne $resolvedResources -or [System.IO.Path]::GetFileName($resolvedApp) -ne 'app') {
        throw 'Unexpected app staging directory.'
    }
    Remove-Item -LiteralPath $resolvedApp -Recurse -Force
    if (-not $SkipBundledServer) {
        $companionDirectory = Join-Path $staging 'resources\sync-server'
        New-Item -ItemType Directory -Path $companionDirectory | Out-Null
        Copy-Item -LiteralPath $serverExe -Destination $companionDirectory
    }
    Compress-Archive -Path (Join-Path $staging '*') -DestinationPath (Join-Path $release 'Planner-win-x64.zip') -Force
}
finally {
    if (Test-Path -LiteralPath $staging) {
        $resolvedStaging = (Resolve-Path -LiteralPath $staging).Path
        $resolvedRelease = (Resolve-Path -LiteralPath $release).Path
        if ([System.IO.Path]::GetDirectoryName($resolvedStaging) -eq $resolvedRelease -and
            [System.IO.Path]::GetFileName($resolvedStaging) -match '^staging-[0-9a-f]{32}$') {
            Remove-Item -LiteralPath $resolvedStaging -Recurse -Force
        }
    }
}
