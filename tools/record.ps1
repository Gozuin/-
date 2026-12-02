# 少女庭园自动化脚本 —— 教程录制工具
# 原理：使用 adb shell screenrecord（走 SurfaceFlinger），
#       不占用 MediaProjection，因此脚本运行期间可以同时录屏。
#
# 用法：
#   .\record.ps1                默认录制 180 秒
#   .\record.ps1 -Seconds 300   录制 5 分钟（自动分段）
#   .\record.ps1 -Stop          提前停止（另开一个窗口执行）

param(
    [int]$Seconds = 180,
    [int]$BitRate = 12000000,
    [string]$OutDir = "D:\AI\录像",
    [switch]$Stop
)

$adb = "D:\android-sdk\platform-tools\adb.exe"
$SEG = 180   # screenrecord 单段上限

function Get-Device {
    $out = & $adb devices 2>&1
    $line = $out | Where-Object { $_ -match "^\S+\s+device$" } | Select-Object -First 1
    if (-not $line) { throw "没有已连接且已授权的设备" }
    return ($line -split "\s+")[0]
}

if ($Stop) {
    Write-Host "[停止] 正在结束录制..." -ForegroundColor Yellow
    & $adb shell "pkill -INT screenrecord" 2>&1 | Out-Null
    Write-Host "[停止] 已发送停止信号，设备会写出当前片段" -ForegroundColor Yellow
    exit 0
}

$dev = Get-Device
Write-Host "[设备] $dev" -ForegroundColor Cyan

if (-not (Test-Path $OutDir)) { New-Item -ItemType Directory -Force -Path $OutDir | Out-Null }

$stamp = Get-Date -Format "yyyyMMdd_HHmmss"
$segs = [math]::Ceiling($Seconds / $SEG)

Write-Host "[计划] 总时长 $Seconds 秒，分 $segs 段录制" -ForegroundColor Cyan
Write-Host "[提示] 录制期间可以正常开启脚本，两者互不干扰" -ForegroundColor Green
Write-Host "[提示] 要提前结束：另开窗口执行  .\record.ps1 -Stop" -ForegroundColor Gray
Write-Host ""

$files = @()
for ($i = 1; $i -le $segs; $i++) {
    $remain = $Seconds - (($i - 1) * $SEG)
    $dur = [math]::Min($SEG, $remain)
    $remote = "/sdcard/_rec_${stamp}_$i.mp4"

    Write-Host "[第 $i/$segs 段] 录制 $dur 秒 ..." -ForegroundColor Yellow
    & $adb shell "screenrecord --time-limit $dur --bit-rate $BitRate --output-format mp4 $remote" 2>&1 | Out-Null

    $exists = & $adb shell "ls $remote 2>/dev/null" 2>&1
    if ($exists -and $exists -notmatch "No such file") {
        $files += $remote
        Write-Host "  完成: $remote" -ForegroundColor Green
    } else {
        Write-Host "  该段未生成（可能被 -Stop 中断）" -ForegroundColor DarkYellow
    }
}

if ($files.Count -eq 0) {
    Write-Host "[结果] 没有录到任何片段" -ForegroundColor Red
    exit 1
}

Write-Host ""
Write-Host "[导出] 拉取到本机 ..." -ForegroundColor Cyan
$localFiles = @()
foreach ($f in $files) {
    $name = (Split-Path $f -Leaf)
    $local = Join-Path $OutDir $name
    & $adb pull $f $local 2>&1 | Out-Null
    if (Test-Path $local) {
        $sz = [math]::Round((Get-Item $local).Length / 1MB, 2)
        Write-Host "  $name  ($sz MB)" -ForegroundColor Green
        $localFiles += $local
    }
}

& $adb shell "rm -f /sdcard/_rec_*.mp4" 2>&1 | Out-Null

Write-Host ""
Write-Host "================ 完成 ================" -ForegroundColor Cyan
Write-Host "输出目录: $OutDir" -ForegroundColor Cyan
foreach ($lf in $localFiles) { Write-Host "  $(Split-Path $lf -Leaf)" }

if ($localFiles.Count -gt 1) {
    Write-Host ""
    Write-Host "共 $($localFiles.Count) 段，需要合并成一个文件：" -ForegroundColor Yellow
    $listPath = Join-Path $OutDir "concat.txt"
    $lines = $localFiles | ForEach-Object { "file '" + ($_ -replace '\\','/') + "'" }
    [System.IO.File]::WriteAllLines($listPath, $lines)
    Write-Host "  已生成合并清单: $listPath" -ForegroundColor Gray
    Write-Host "  装好 ffmpeg 后执行:" -ForegroundColor Gray
    Write-Host "    ffmpeg -f concat -safe 0 -i `"$listPath`" -c copy `"$OutDir\完整录像.mp4`"" -ForegroundColor Gray
}
