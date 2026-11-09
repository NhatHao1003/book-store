param(
    [string]$BaseUrl = 'http://localhost:8080',
    [string]$KeywordBaseUrl = '',
    [string]$OutputFile = "$PSScriptRoot/../target/semantic-evaluation.csv"
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http
$client = New-Object System.Net.Http.HttpClient
$client.Timeout = [TimeSpan]::FromSeconds(30)

function Read-Search([string]$ServerUrl, [string]$QueryText) {
    $encoded = [Uri]::EscapeDataString($QueryText)
    $url = "$ServerUrl/api/books?q=$encoded&sort=relevance&size=5"
    $timer = [Diagnostics.Stopwatch]::StartNew()
    # HttpClient đọc JSON đúng UTF-8, kể cả Windows PowerShell 5.1.
    $json = $client.GetStringAsync($url).GetAwaiter().GetResult() | ConvertFrom-Json
    [PSCustomObject]@{ Json = $json; Milliseconds = $timer.ElapsedMilliseconds }
}

try {
    $questions = Import-Csv -Encoding UTF8 "$PSScriptRoot/../src/test/resources/search-questions.csv"
    $rows = foreach ($question in $questions) {
        $expected = @($question.expectedIds -split '\|' | Where-Object { $_ })
        $result = Read-Search $BaseUrl $question.query
        if ($result.Json.search.mode -ne 'hybrid' -or $result.Json.search.status -ne 'READY') {
            throw 'Semantic search is not READY. Wait for indexing and check backend configuration.'
        }
        $ids = @($result.Json.items | ForEach-Object { [string]$_.id })
        $keywordHit = ''
        if ($KeywordBaseUrl) {
            $keyword = Read-Search $KeywordBaseUrl $question.query
            if ($keyword.Json.search.mode -ne 'keyword') {
                throw 'KeywordBaseUrl must point to a backend with semantic search disabled.'
            }
            $keywordIds = @($keyword.Json.items | ForEach-Object { [string]$_.id })
            $keywordHit = @($keywordIds | Where-Object { $expected -contains $_ }).Count -gt 0
        }
        [PSCustomObject]@{
            Query = $question.query
            Type = $question.type
            ExpectedIds = $question.expectedIds
            Top5Ids = $ids -join '|'
            HitAt5 = @($ids | Where-Object { $expected -contains $_ }).Count -gt 0
            KeywordHitAt5 = $keywordHit
            TotalItems = $result.Json.totalItems
            Milliseconds = $result.Milliseconds
        }
    }
    $parent = Split-Path -Parent $OutputFile
    if ($parent) { New-Item -ItemType Directory -Force -Path $parent | Out-Null }
    $rows | Export-Csv -Encoding UTF8 -NoTypeInformation -Path $OutputFile
    $positive = @($rows | Where-Object { $_.ExpectedIds })
    $times = @($rows.Milliseconds | Sort-Object)
    [PSCustomObject]@{
        Questions = $rows.Count
        PositiveQuestions = $positive.Count
        HybridHitAt5 = @($positive | Where-Object HitAt5).Count
        KeywordHitAt5 = if ($KeywordBaseUrl) { @($positive | Where-Object KeywordHitAt5).Count } else { 'not measured' }
        P50Milliseconds = $times[[int][Math]::Floor(($times.Count - 1) * 0.50)]
        P95Milliseconds = $times[[int][Math]::Ceiling(($times.Count - 1) * 0.95)]
        NegativeQuestionsReturningResults = @($rows | Where-Object { -not $_.ExpectedIds -and $_.TotalItems -gt 0 }).Count
        OutputFile = $OutputFile
    }
} finally {
    $client.Dispose()
}
