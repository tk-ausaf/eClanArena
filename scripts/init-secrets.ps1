# Creates .\secrets with random values for the JWT key, MinIO password and initial super admin password,
# and empty placeholders for optional integrations. Existing files are left alone.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$dir = Join-Path $root 'secrets'
New-Item -ItemType Directory -Force -Path $dir | Out-Null

function New-RandomValue {
    $bytes = New-Object byte[] 48
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    ([Convert]::ToBase64String($bytes) -replace '[/+=]', '').Substring(0, 48)
}

function New-SecretFile([string]$name, [string]$value) {
    $path = Join-Path $dir $name
    if (-not (Test-Path $path)) {
        [System.IO.File]::WriteAllText($path, $value)
        Write-Host "created secrets/$name"
    }
}

New-SecretFile 'jwt_secret' (New-RandomValue)
New-SecretFile 'jwt_previous_secrets' ''
New-SecretFile 'minio_password' (New-RandomValue)
New-SecretFile 'google_client_secret' ''
New-SecretFile 'smtp_password' ''
New-SecretFile 'super_admin_password' (New-RandomValue)
Write-Host 'Done. The initial super admin password is in secrets/super_admin_password.'
Write-Host 'Put real values in google_client_secret and smtp_password if you use them.'
