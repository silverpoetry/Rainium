# Windows-only entry point. Quoted PATH entries break AGP's forked JVM library path.
$ErrorActionPreference = 'Stop'
$originalPath = $env:Path
try {
    $parts = $originalPath.Split([IO.Path]::PathSeparator)
    $env:Path = ($parts | ForEach-Object { $_.Trim().Trim('"') }) -join [IO.Path]::PathSeparator
    & (Join-Path $PSScriptRoot '../gradlew.bat') -p (Split-Path $PSScriptRoot) @args
    $code = $LASTEXITCODE
} finally {
    $env:Path = $originalPath
}
exit $code
