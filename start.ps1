param(
    [ValidateRange(1,65535)][int]$DbPort = 3306,
    [ValidateRange(1,65535)][int]$BackendPort = 8080,
    [ValidateRange(1,65535)][int]$AiPort = 8081,
    [ValidateRange(1,65535)][int]$WebPort = 5173,
    [string]$DbUser = 'dfg_app',
    [switch]$Reconfigure,
    [switch]$ReconfigureAi,
    [string]$JavaHome,
    [string]$AiConfig,
    [string]$AiUrl = 'https://dashscope.aliyuncs.com/compatible-mode/v1',
    [string]$AiModel = 'qwen-plus',
    [switch]$NoBrowser
)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$java = Join-Path $root 'runtime\java\bin\java.exe'
if ($JavaHome) { $java = Join-Path $JavaHome 'bin\java.exe' }
elseif (!(Test-Path -LiteralPath $java) -and $env:JAVA_HOME) { $java = Join-Path $env:JAVA_HOME 'bin\java.exe' }
$aiJar = 'app\growth-ai-demo.jar'
$backendJar = 'app\growth-backend.jar'
$webRoot = Join-Path $root 'web'
if (!(Test-Path -LiteralPath (Join-Path $root $aiJar))) { $aiJar = 'ai-demo\target\growth-ai-demo-1.0.0.jar' }
if (!(Test-Path -LiteralPath (Join-Path $root $backendJar))) { $backendJar = 'backend\target\growth-backend-1.0.0.jar' }
if (!(Test-Path -LiteralPath (Join-Path $webRoot 'index.html'))) { $webRoot = Join-Path $root 'frontend\dist' }
foreach ($file in @((Join-Path $root $aiJar), (Join-Path $root $backendJar), (Join-Path $webRoot 'index.html'))) {
    if (!(Test-Path -LiteralPath $file)) { throw "缺少编译产物 $file。请完整解压部署包，或先在源码目录构建。" }
}
$node = (Get-Command node.exe -ErrorAction Stop).Source
$state = Join-Path $root 'local-data'
$logDir = Join-Path $state 'logs'
$credentialPath = Join-Path $state 'db-credential.xml'
$jwtPath = Join-Path $state 'jwt-secret.xml'
$aiKeyPath = Join-Path $state 'llm-credential.xml'
$children = [System.Collections.Generic.List[System.Diagnostics.Process]]::new()
$ports = @($DbPort, $BackendPort, $AiPort, $WebPort)
if (($ports | Sort-Object -Unique).Count -ne 4) { throw '数据库、后端、AI 和前端须使用不同端口。' }

function Test-Port([int]$Port) {
    $client = [Net.Sockets.TcpClient]::new()
    try {
        $task = $client.ConnectAsync('127.0.0.1', $Port)
        return ($task.Wait(500) -and $client.Connected)
    } catch { return $false } finally { $client.Dispose() }
}

function Start-ServiceProcess([string]$Name, [string]$File, [string[]]$Options) {
    $proc = Start-Process -FilePath $File -ArgumentList $Options -WorkingDirectory $root -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $logDir "$Name.log") -RedirectStandardError (Join-Path $logDir "$Name-error.log")
    $children.Add($proc)
    return $proc
}

function Wait-ServiceProcess($Process, [int]$Port, [string]$Name) {
    for ($attempt = 0; $attempt -lt 120; $attempt++) {
        if ($Process.HasExited) { throw "$Name 启动失败。请查看 local-data\logs\$Name.log 和 local-data\logs\$Name-error.log。" }
        if (Test-Port $Port) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "$Name 启动超时。请查看 local-data\logs\$Name.log。"
}

if (!(Test-Path -LiteralPath $java)) { throw '未找到包内 Java，请完整解压部署包。' }
if (!(Test-Port $DbPort)) { throw "无法连接本机 MySQL 端口 $DbPort。请先启动 MySQL，并导入数据库。" }
foreach ($port in @($BackendPort, $AiPort, $WebPort)) {
    if (Test-Port $port) { throw "本机端口 $port 已被占用，可通过 -BackendPort、-AiPort 或 -WebPort 调整。" }
}

New-Item -ItemType Directory -Force -Path $state, $logDir, (Join-Path $state 'avatars') | Out-Null
if ($Reconfigure -or !(Test-Path -LiteralPath $credentialPath)) {
    $password = Read-Host "输入 MySQL 用户 $DbUser 的密码" -AsSecureString
    if ($password.Length -eq 0) { throw 'MySQL 应用账号的密码不能为空。' }
    [PSCredential]::new($DbUser, $password) | Export-Clixml -LiteralPath $credentialPath
}
try { $dbCredential = Import-Clixml -LiteralPath $credentialPath }
catch { throw '当前 Windows 用户无法读取数据库配置。请运行 start.cmd -Reconfigure。' }
if (!(Test-Path -LiteralPath $jwtPath)) {
    $bytes = New-Object byte[] 48
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force | Export-Clixml -LiteralPath $jwtPath
}
try { $jwt = Import-Clixml -LiteralPath $jwtPath }
catch {
    if (!$Reconfigure) { throw '当前 Windows 用户无法读取会话配置。请运行 start.cmd -Reconfigure。' }
    $bytes = New-Object byte[] 48
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $jwt = ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force
    $jwt | Export-Clixml -LiteralPath $jwtPath
}
if ($AiConfig) {
    $AiConfig = (Resolve-Path -LiteralPath $AiConfig).Path
} elseif (!$ReconfigureAi -and !(Test-Path -LiteralPath $aiKeyPath)) {
    $existing = Join-Path $root 'doc\ai.txt'
    if (Test-Path -LiteralPath $existing -PathType Leaf) { $AiConfig = $existing }
}
if (!$AiConfig -and ($ReconfigureAi -or !(Test-Path -LiteralPath $aiKeyPath))) {
    $key = Read-Host '输入阿里云百炼 API Key' -AsSecureString
    if ($key.Length -eq 0) { throw '真实模型需要阿里云百炼 API Key。' }
    @{Key=$key; Url=$AiUrl; Model=$AiModel} | Export-Clixml -LiteralPath $aiKeyPath
}
try {
    $env:DFG_AI_MODE = 'live'
    $env:DFG_AI_PORT = [string]$AiPort
    $env:DFG_AI_MODEL = $AiModel
    if ($AiConfig) {
        $env:DFG_AI_CONFIG_FILE = $AiConfig
        Remove-Item Env:DFG_LLM_API_KEY -ErrorAction SilentlyContinue
    } else {
        try { $llm = Import-Clixml -LiteralPath $aiKeyPath }
        catch { throw '当前用户无法读取模型密钥。请运行 start.cmd -ReconfigureAi。' }
        $env:DFG_LLM_API_KEY = [Net.NetworkCredential]::new('', $llm.Key).Password
        $env:DFG_LLM_API_URL = $llm.Url
        $env:DFG_AI_MODEL = $llm.Model
        Remove-Item Env:DFG_AI_CONFIG_FILE -ErrorAction SilentlyContinue
    }
    try {
        $ai = Start-ServiceProcess 'ai' $java @('-Dfile.encoding=UTF-8', '-jar', $aiJar)
    } finally {
        Remove-Item Env:DFG_LLM_API_KEY -ErrorAction SilentlyContinue
    }
    Wait-ServiceProcess $ai $AiPort 'ai'

    $env:DFG_HTTP_PORT = [string]$BackendPort
    $env:DFG_DB_URL = "jdbc:mysql://127.0.0.1:$DbPort/dragon_fruit_growth?connectionTimeZone=UTC&characterEncoding=UTF-8"
    $env:DFG_DB_USER = $dbCredential.UserName
    $env:DFG_DB_PASSWORD = $dbCredential.GetNetworkCredential().Password
    $env:DFG_JWT_SECRET = [Net.NetworkCredential]::new('', $jwt).Password
    $env:DFG_AVATAR_DIR = Join-Path $state 'avatars'
    $env:DFG_AI_BASE_URL = "http://127.0.0.1:$AiPort"
    $env:DFG_AI_READ_TIMEOUT = '15000'
    $env:DFG_ASSISTANT_AI_READ_TIMEOUT = '15000'
    $env:DFG_ASSISTANT_LIVE = 'true'
    try {
        $backend = Start-ServiceProcess 'backend' $java @('-Dfile.encoding=UTF-8', '-jar', $backendJar)
    } finally {
        Remove-Item Env:DFG_DB_PASSWORD, Env:DFG_JWT_SECRET -ErrorAction SilentlyContinue
    }
    Wait-ServiceProcess $backend $BackendPort 'backend'

    $env:DFG_WEB_PORT = [string]$WebPort
    $env:DFG_WEB_ROOT = $webRoot
    $web = Start-ServiceProcess 'web' $node @('scripts\server.mjs')
    Wait-ServiceProcess $web $WebPort 'web'
    $url = "http://127.0.0.1:$WebPort/"
    $ProgressPreference = 'SilentlyContinue'
    $check = Invoke-WebRequest -UseBasicParsing -Uri $url -TimeoutSec 5
    if ($check.StatusCode -ne 200) { throw '前端检测失败。请查看 local-data\logs\web-error.log。' }
    Write-Host "项目已启动。浏览器打开 $url"
    Write-Host '请保持此窗口打开。按 Ctrl+C 停止项目。'
    if (!$NoBrowser) { Start-Process $url }
    while ($true) {
        foreach ($proc in $children) {
            if ($proc.HasExited) { throw '有项目进程退出。请查看 local-data\logs 文件夹。' }
        }
        Start-Sleep -Seconds 1
    }
} finally {
    for ($i = $children.Count - 1; $i -ge 0; $i--) {
        if (!$children[$i].HasExited) { Stop-Process -InputObject $children[$i] -ErrorAction SilentlyContinue }
    }
}

