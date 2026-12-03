# Windows counterpart of ./mvnw: runs the Maven version pinned in .mvn/wrapper/maven-wrapper.properties.
# The distribution comes from the internal registry ($env:MAVEN_REGISTRY_URL, optional MAVEN_REGISTRY_USER and
# MAVEN_REGISTRY_PASSWORD) and is cached under ~\.m2\wrapper\eclanarena\. Needs a JDK 21 on PATH or JAVA_HOME.
$ErrorActionPreference = 'Stop'

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$props = @{}
Get-Content (Join-Path $here '.mvn\wrapper\maven-wrapper.properties') | ForEach-Object {
    if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*)$') { $props[$Matches[1]] = $Matches[2].Trim() }
}
$version = $props['mavenVersion']
if (-not $version) { throw 'mvnw: mavenVersion is missing from .mvn\wrapper\maven-wrapper.properties' }

$homeDir = Join-Path $HOME ".m2\wrapper\eclanarena\apache-maven-$version"
$mvn = Join-Path $homeDir 'bin\mvn.cmd'
if (-not (Test-Path $mvn)) {
    if (-not $env:MAVEN_REGISTRY_URL) { throw "mvnw: set MAVEN_REGISTRY_URL to the internal Maven registry to download Maven $version" }
    $base = $env:MAVEN_REGISTRY_URL.TrimEnd('/')
    $url = "$base/org/apache/maven/apache-maven/$version/apache-maven-$version-bin.zip"
    $work = Join-Path ([IO.Path]::GetTempPath()) ([Guid]::NewGuid())
    New-Item -ItemType Directory -Path $work | Out-Null
    try {
        $zip = Join-Path $work 'maven.zip'
        Write-Host "mvnw: downloading Maven $version from the internal registry"
        $params = @{ Uri = $url; OutFile = $zip; UseBasicParsing = $true }
        if ($env:MAVEN_REGISTRY_USER) {
            $pair = "$($env:MAVEN_REGISTRY_USER):$($env:MAVEN_REGISTRY_PASSWORD)"
            $params.Headers = @{ Authorization = 'Basic ' + [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($pair)) }
        }
        Invoke-WebRequest @params
        if ($props['sha512Zip']) {
            $actual = (Get-FileHash -Algorithm SHA512 $zip).Hash.ToLowerInvariant()
            if ($actual -ne $props['sha512Zip'].ToLowerInvariant()) { throw "mvnw: checksum mismatch for $url" }
        }
        Expand-Archive -Path $zip -DestinationPath (Join-Path $work 'x')
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $homeDir) | Out-Null
        if (Test-Path $homeDir) { Remove-Item -Recurse -Force $homeDir }
        Move-Item (Join-Path $work "x\apache-maven-$version") $homeDir
    } finally {
        Remove-Item -Recurse -Force $work -ErrorAction SilentlyContinue
    }
}

Push-Location $here
try {
    & $mvn @args
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
