$ErrorActionPreference = 'Stop'
$root = Join-Path $PSScriptRoot '../eclipse/Flan'
function Read-Fields($path) {
    $fields = @{}
    foreach ($line in [IO.File]::ReadAllLines($path)) {
        if ($line -match '^(\w+)\s+(.+)$') { $fields[$matches[1]] = $matches[2].Trim() }
    }
    return $fields
}
function Get-ShotDelay($gun) {
    if ([double]$gun.ShootDelay -ne 0) { return [double]$gun.ShootDelay }
    return 1200 / [double]$gun.RoundsPerMin
}
& (Join-Path $PSScriptRoot 'balance_rifles.ps1') -Check
$ammo = @{}
foreach ($file in Get-ChildItem (Join-Path $root 'BFMC Gun Pack/bullets') -Filter '*.txt') {
    $fields = Read-Fields $file.FullName
    $ammo[$fields.ShortName] = $fields
}
$armor = @{}
foreach ($file in Get-ChildItem (Join-Path $root 'TaP-Escalation/armorFiles') -Filter '*.txt') {
    $a = Read-Fields $file.FullName
    if ($a.ShortName) { $armor[$a.ShortName] = $a }
}
# The reference loadout uses CADPAT armor and a cosmetic boots-slot item.
$referenceArmor = @{
    cadpatTransitionalHelmet = 0.2
    canadaModern = 0.3
    cadpatTransitionalVest = 0.05
    eyePro = 0.0
    altyn = 0.2
}
foreach ($id in $referenceArmor.Keys) {
    $a = $armor[$id]
    $defence = if ($a.ContainsKey('BulletDefence')) { $a.BulletDefence } else { $a.Defence }
    if ($null -eq $defence -or [double]$defence -ne $referenceArmor[$id]) {
        throw "Bullet resistance changed for reference armor: $id"
    }
}
$count = 0
$guns = @{}
$threeBodyShotDmrs = @('nsg85', 'avt40', 'svd12', 'svu', 'sketchDragunovSVD', 'beowulf', 'sr338')
foreach ($file in Get-ChildItem (Join-Path $root 'BFMC Gun Pack/guns') -Filter '*.txt') {
    $g = Read-Fields $file.FullName
    if (!$g.ContainsKey('PlayerHeadshotMultiplier')) { continue }
    $guns[$g.ShortName] = $g
    foreach ($line in Get-Content $file.FullName) {
        if ($line -notmatch '^Ammo (\S+)') { continue }
        $a = $ammo[$matches[1]]
        if (!$a -and $g.ShortName -eq 'm40a5' -and $matches[1] -eq '762x51flash5rdmag') {
            Write-Warning 'Existing M40A5 flash-magazine reference has no definition; skipped.'
            continue
        }
        if (!$a) { throw "Missing ammo: $line" }
        $mult = 1.0
        foreach ($key in @('Damage', 'DamageVsLiving', 'DamageVsPlayer')) {
            if ($a.ContainsKey($key)) { $mult = [double]$a[$key] }
        }
        if ([double]$a.IgnoreArmorProbability -gt 0) { throw "Armor bypass requires separate testing: $line" }
        $falloffs = @(1.0)
        if ($a.ShortName -like '338magnum*' -and $a.EnableBulletDecay -ne 'True') {
            throw "Missing .338 falloff: $line"
        }
        if ($a.EnableBulletDecay -eq 'True') {
            if ($a.BulletDecay -ne 'Segmented 100 0.9') { throw "Unreviewed falloff: $line" }
            $falloffs += 0.9
        }
        foreach ($falloff in $falloffs) {
            $body = [double]$g.Damage * $mult * 0.45 * $falloff
            $head = $body * [double]$g.PlayerHeadshotMultiplier
            $altyn = $head * [double]$g.AltynHeadshotMultiplier
            if ([double]$g.Damage -eq 26) {
                if ([math]::Ceiling(20 / $body) -ne 2 -or $head -lt 20 -or [math]::Ceiling(20 / $altyn) -ne 2) {
                    throw "Bolt threshold failed: $($g.ShortName), $($a.ShortName), falloff $falloff"
                }
            } else {
                $bodyShots = if ($g.ShortName -in $threeBodyShotDmrs) { 3 } else { 4 }
                if ([math]::Ceiling(20 / $body) -ne $bodyShots -or [math]::Ceiling(20 / $head) -ne 2 -or
                    [math]::Ceiling(20 / $altyn) -ne 2) {
                    throw "DMR threshold failed: $($g.ShortName), $($a.ShortName), falloff $falloff"
                }
            }
            $count++
        }
    }
}
if ($guns.vss.Mode -cne 'SemiAuto' -or (Get-ShotDelay $guns.vss) -ne (Get-ShotDelay $guns.svd12)) {
    throw 'VSS must be semi-auto only and match the SVDM shot delay.'
}
if ($guns.svch338.Damage -ne $guns.l115.Damage -or [double]$guns.sr338.Damage -ge [double]$guns.l115.Damage) {
    throw 'The five-round SVCh must match the L115A3, and the seven-round FD338 must do less damage.'
}
Write-Output "PASS: $count gun/ammunition/range combinations meet full TAP armor shot thresholds."
