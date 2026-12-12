param(
    [Parameter(Mandatory = $true)]
    [string]$SnapshotId,
    [string]$Region = "ap-southeast-1",
    [string]$Profile = "aionn"
)

$ErrorActionPreference = "Stop"
$env:AWS_PROFILE = $Profile

function Invoke-Aws {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Arguments)
    $output = & aws @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "aws $($Arguments -join ' ') failed with exit code $LASTEXITCODE"
    }
    return $output
}

$suffix = (Get-Date).ToUniversalTime().ToString("yyyyMMddHHmm")
$instanceId = "aionn-demo-reset-$suffix"

$db = Invoke-Aws rds describe-db-instances --db-instance-identifier aionn-staging-postgres --region $Region --output json | ConvertFrom-Json
$subnetGroup = $db.DBInstances[0].DBSubnetGroup.DBSubnetGroupName
$securityGroup = $db.DBInstances[0].VpcSecurityGroups[0].VpcSecurityGroupId

Write-Host "Restoring $SnapshotId into $instanceId ..."
Invoke-Aws rds restore-db-instance-from-db-snapshot `
    --db-instance-identifier $instanceId `
    --db-snapshot-identifier $SnapshotId `
    --db-instance-class db.t4g.micro `
    --db-subnet-group-name $subnetGroup `
    --vpc-security-group-ids $securityGroup `
    --no-publicly-accessible `
    --no-multi-az `
    --region $Region | Out-Null

Invoke-Aws rds wait db-instance-available --db-instance-identifier $instanceId --region $Region

$endpoint = Invoke-Aws rds describe-db-instances --db-instance-identifier $instanceId --region $Region --query "DBInstances[0].Endpoint.Address" --output text

Write-Host ""
Write-Host "Restored instance : $instanceId"
Write-Host "Endpoint          : $endpoint"
Write-Host ""
Write-Host "Next:"
Write-Host "  1. Set postgres_host_override = `"$endpoint`" in staging.tfvars"
Write-Host "  2. terraform apply -auto-approve -var-file staging.tfvars -target=aws_secretsmanager_secret_version.runtime"
Write-Host "  3. Restart aionn-backend through SSM"
Write-Host ""
Write-Host "After the demo:"
Write-Host "  - Remove postgres_host_override, apply the secret target and restart again"
Write-Host "  - aws rds delete-db-instance --db-instance-identifier $instanceId --skip-final-snapshot --region $Region"
