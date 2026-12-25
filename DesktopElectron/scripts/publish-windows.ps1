param([switch]$ServerOnly)

$ErrorActionPreference = 'Stop'
$desktop = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$serverProject = Join-Path $desktop '..\SyncServer\Planner.SyncServer.csproj'
$release = Join-Path $desktop 'release'
$serverOutput = Join-Path $release 'sync-server'

$serverBuild = Join-Path $desktop '..\SyncServer\bin\windows-distribution'
dotnet publish $serverProject -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -p:DebugType=None -o $serverBuild
if ($LASTEXITCODE -ne 0) { throw 'SyncServer publish failed.' }
$serverExe = Join-Path $serverOutput 'Planner.SyncServer.exe'
New-Item -ItemType Directory -Force -Path $serverOutput | Out-Null
Copy-Item -LiteralPath (Join-Path $serverBuild 'Planner.SyncServer.exe') -Destination $serverExe -Force
if ($ServerOnly) { return }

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
    $companionDirectory = Join-Path $staging 'resources\sync-server'
    New-Item -ItemType Directory -Path $appDirectory, $companionDirectory | Out-Null
    foreach ($item in @('package.json', 'dist', 'dist-electron')) {
        Copy-Item -LiteralPath (Join-Path $desktop $item) -Destination $appDirectory -Recurse
    }
    Copy-Item -LiteralPath $serverExe -Destination $companionDirectory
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
