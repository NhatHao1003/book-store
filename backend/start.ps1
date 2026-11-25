param([switch]$Test)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$mavenCommand = Get-Command mvn.cmd -ErrorAction SilentlyContinue
$mavenPath = if ($mavenCommand) { $mavenCommand.Source } else { $null }
if (-not $mavenPath) {
    $ideaMaven = Get-ChildItem -Path "$env:ProgramFiles/JetBrains/*/plugins/maven/lib/maven3/bin/mvn.cmd" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($ideaMaven) { $mavenPath = $ideaMaven.FullName }
}
if (-not $mavenPath) { throw 'Install Maven 3.6.3+ or use the Maven runner in IntelliJ IDEA.' }
if ($Test) {
    & $mavenPath clean test
} else {
    # Không chạy class lỗi/cũ do IDE còn để trong target/classes.
    & $mavenPath clean spring-boot:run
}
exit $LASTEXITCODE
