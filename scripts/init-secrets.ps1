# Creates .\secrets with random values for the JWT key and MinIO password, and empty placeholders for the
# optional ones. Existing files are left alone. Values are written without a trailing newline.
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
New-SecretFile 'super_admin_password' ''
Write-Host 'Done. Put real values in google_client_secret, smtp_password and super_admin_password if you use them.'
