param(
    [Parameter(Mandatory, Position=0)]
    [ValidateSet('tools', 'install-frontend', 'ai', 'backend', 'frontend')]
    [string]$Service,
    [ValidateRange(1,65535)][int]$DbPort = 3306,
    [ValidateRange(1,65535)][int]$BackendPort = 8080,
    [ValidateRange(1,65535)][int]$AiPort = 8081,
    [ValidateRange(1,65535)][int]$WebPort = 5173,
    [string]$DbUser = 'dfg_app'
)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$runtime = Join-Path $root 'runtime'

if ($Service -in @('tools', 'ai', 'backend')) {
    $env:JAVA_HOME = Join-Path $runtime 'jdk'
    $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
    $maven = Join-Path $runtime 'maven\bin\mvn.cmd'
    if (!(Test-Path -LiteralPath $java) -or !(Test-Path -LiteralPath $maven)) {
        throw '未找到开发包中的 JDK 或 Maven，请完整解压 Windows 开发包。'
    }
    $mavenRepo = Join-Path $runtime 'maven-repository'
}

Push-Location -LiteralPath $root
try {
    switch ($Service) {
        'tools' {
            & $java -version
            & (Join-Path $env:JAVA_HOME 'bin\javac.exe') -version
            & $maven -version
            & node.exe --version
            & npm.cmd --version
        }
        'install-frontend' {
            Set-Location -LiteralPath (Join-Path $root 'frontend')
            & npm.cmd ci --cache (Join-Path $runtime 'npm-cache') --prefer-offline --no-audit --no-fund
        }
        'ai' {
            $env:DFG_AI_MODE = 'live'
            $config = Join-Path $root 'doc\ai.txt'
            if (!(Test-Path -LiteralPath $config -PathType Leaf)) {
                throw '缺少 doc\ai.txt。请按 Windows 部署说明配置百炼模型。'
            }
            $env:DFG_AI_CONFIG_FILE = $config
            $env:DFG_AI_PORT = [string]$AiPort
            & $maven "-Dmaven.repo.local=$mavenRepo" -f ai-demo/pom.xml spring-boot:run
        }
        'backend' {
            $password = Read-Host "输入 MySQL 应用账号 $DbUser 的密码" -AsSecureString
            if ($password.Length -eq 0) { throw '数据库密码不能为空。' }
            $env:DFG_DB_USER = $DbUser
            $env:DFG_DB_URL = "jdbc:mysql://127.0.0.1:$DbPort/dragon_fruit_growth?connectionTimeZone=UTC&characterEncoding=UTF-8"
            $env:DFG_DB_PASSWORD = [Net.NetworkCredential]::new('', $password).Password
            $env:DFG_HTTP_PORT = [string]$BackendPort
            $env:DFG_AI_BASE_URL = "http://127.0.0.1:$AiPort"
            $env:DFG_AI_READ_TIMEOUT = '15000'
            $env:DFG_ASSISTANT_AI_READ_TIMEOUT = '15000'
            $env:DFG_ASSISTANT_LIVE = 'true'
            $env:DFG_AVATAR_DIR = Join-Path $root 'local-data\avatars'
            try {
                & $maven "-Dmaven.repo.local=$mavenRepo" -f backend/pom.xml spring-boot:run
            } finally {
                Remove-Item Env:DFG_DB_PASSWORD -ErrorAction SilentlyContinue
            }
        }
        'frontend' {
            Set-Location -LiteralPath (Join-Path $root 'frontend')
            if (!(Test-Path -LiteralPath 'node_modules/vite/bin/vite.js' -PathType Leaf)) {
                throw '请在项目根目录先运行 dev.cmd install-frontend。'
            }
            $env:DFG_FRONTEND_API = "http://127.0.0.1:$BackendPort"
            & npm.cmd run dev -- --port $WebPort --strictPort
        }
    }
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
