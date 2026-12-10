Set-Location "C:\Users\Hp\.android-studio\AIBrowser - Copy"
Write-Host "Auto-push chalu hai. Code likhte raho, badlav apne aap GitHub par jayenge..." -ForegroundColor Green

while ($true) {
    Start-Sleep -Seconds 25
    $status = git status --porcelain
    if ($status) {
        $time = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
        Write-Host "[$time] Naya badlav mila, GitHub par bhej rahe hain..." -ForegroundColor Yellow
        git add .
        git commit -m "Auto update $time"
        git push
        Write-Host "[$time] Push poora ho gaya." -ForegroundColor Cyan
    }
}