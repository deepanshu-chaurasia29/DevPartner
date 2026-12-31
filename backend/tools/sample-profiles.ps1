# Run the sample loader separately so it never becomes an application endpoint or startup hook.
param([ValidateSet('preview','add','verify','hide')][string]$Action = 'preview')
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    $jar = Get-Item -LiteralPath 'target/devpartner-api-0.1.0.jar'
    $build = (Get-FileHash -LiteralPath $jar.FullName).Hash.Substring(0,12)
    $out = New-Item -ItemType Directory -Force -Path "target/matching-samples/$build"
    Push-Location $out.FullName
    try {
        if (!(Test-Path -LiteralPath '.ready')) {
            & jar.exe xf $jar.FullName BOOT-INF/classes BOOT-INF/lib
            if ($LASTEXITCODE) { throw 'Cannot read the local API build.' }
            New-Item -ItemType File -Path '.ready' | Out-Null
        }
    } finally { Pop-Location }
    $cp = "$($out.FullName);$($out.FullName)/BOOT-INF/classes;$($out.FullName)/BOOT-INF/lib/*"
    & javac.exe -proc:none -encoding UTF-8 -cp $cp -d $out.FullName tools/MatchingSamples.java
    if ($LASTEXITCODE) { throw 'Could not compile the local sample loader.' }
    & java.exe -cp $cp dev.devpartner.MatchingSamples $Action
    if ($LASTEXITCODE) { throw 'Sample operation failed.' }
} finally { Pop-Location }
