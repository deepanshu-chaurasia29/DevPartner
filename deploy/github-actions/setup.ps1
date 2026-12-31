# Run once from Windows. Only the installer and the two release scripts leave this PC.
param(
    [string] $Server,
    [string] $Key = 'C:\keys\devpartner.pem'
)
$ErrorActionPreference = 'Stop'
if (-not $Server) { $Server = Read-Host 'EC2 public IPv4' }
$ip = $null
if (-not [ipaddress]::TryParse($Server, [ref]$ip) -or $ip.AddressFamily -ne 'InterNetwork') {
    throw 'Enter the public IPv4 shown in EC2.'
}
if (-not (Test-Path -LiteralPath $Key -PathType Leaf)) { throw "SSH key missing at $Key" }

$remote = "ubuntu@$($ip.IPAddressToString)"
$files = @('setup-ec2.sh', 'install-oras.sh', 'release.sh') |
    ForEach-Object { (Get-Item -LiteralPath (Join-Path $PSScriptRoot $_)).FullName }

ssh -i $Key $remote 'mkdir -p -m 700 .devpartner-ci'
if ($LASTEXITCODE -ne 0) { throw 'SSH failed. Check your IP, key and SSH access.' }
scp -i $Key @files "${remote}:.devpartner-ci/"
if ($LASTEXITCODE -ne 0) { throw 'Upload failed. The installer did not run.' }
ssh -t -i $Key $remote 'cd .devpartner-ci && sed -i ''s/\r$//'' setup-ec2.sh install-oras.sh release.sh && sudo -H bash setup-ec2.sh'
if ($LASTEXITCODE -ne 0) { throw 'EC2 setup stopped. Resolve the error above before pushing.' }
Write-Host 'EC2 is ready. Push the updated workflow to main.'
