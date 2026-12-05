param(
    [Parameter(Mandatory)][string]$Server,
    [Parameter(Mandatory)][string]$Model,
    [Parameter(Mandatory)][string]$AndroidRaw,
    [Parameter(Mandatory)][string]$Output,
    [int]$Port = 18097
)
$ErrorActionPreference = 'Stop'
$referenceHash = 'bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517'
if ((Get-FileHash -LiteralPath $Model).Hash -ne $referenceHash) { throw 'Wrong GGUF artifact' }
$baseline = Get-Content -LiteralPath $AndroidRaw -Raw | ConvertFrom-Json
$ack = $baseline.runs[0]
$recall = $baseline.runs[1]
$bengali = $baseline.runs | Where-Object { $_.prompt -match '[\u0980-\u09FF]' } | Select-Object -First 1
if (!$bengali -or $recall.prompt -ne 'What is my favorite color?') { throw 'Unexpected Android fixture' }
$cases = @(
    @{name='indigo'; android=$recall; messages=@(
        @{role='user';content=$ack.prompt},
        @{role='assistant';content=$ack.output},
        @{role='user';content=$recall.prompt}
    )},
    @{name='bengali-science'; android=$bengali; messages=@(@{role='user';content=$bengali.prompt})}
)
$base = "http://127.0.0.1:$Port"
$arguments = @('-m', ('"' + (Resolve-Path -LiteralPath $Model).Path + '"'), '--host', '127.0.0.1',
    '--port', "$Port", '-c', '2048', '-t', '2', '-tb', '2', '-np', '1', '-ngl', '0',
    '-b', '128', '-ub', '128', '--fit', 'off', '--reasoning', 'off')
$proc = Start-Process -FilePath $Server -ArgumentList $arguments -WindowStyle Hidden -PassThru
try {
    $ready = $false
    for ($attempt = 0; $attempt -lt 40; $attempt++) {
        if ($proc.HasExited) { throw 'Reference server exited during initialization' }
        try { $ready = (Invoke-RestMethod "$base/health" -TimeoutSec 1).status -eq 'ok' } catch {}
        if ($ready) { break }
        Start-Sleep -Milliseconds 500
    }
    if (!$ready) { throw 'Reference server did not become healthy' }
    $results = foreach ($case in $cases) {
        $request = @{messages=$case.messages; temperature=0; max_tokens=64; cache_prompt=$false;
            top_k=20; top_p=1; presence_penalty=2; stream=$false}
        $response = Invoke-RestMethod "$base/v1/chat/completions" -Method Post -ContentType 'application/json; charset=utf-8' -Body (ConvertTo-Json -InputObject $request -Depth 8 -Compress) -TimeoutSec 180
        [ordered]@{name=$case.name; request=$request; android=$case.android;
            reference=$response.choices[0]; usage=$response.usage}
    }
    [ordered]@{runtime='8e23278c7c36f4429fb237467d50e2935a91e655'; modelSha256=$referenceHash; cases=@($results)} |
        ConvertTo-Json -Depth 12 | Set-Content -LiteralPath $Output -Encoding utf8
} finally {
    if (!$proc.HasExited) { Stop-Process -Id $proc.Id }
}
