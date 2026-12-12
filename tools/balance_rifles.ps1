param(
    [string]$PackRoot = (Join-Path $PSScriptRoot '../eclipse/Flan/BFMC Gun Pack'),
    [switch]$Check
)

$ErrorActionPreference = 'Stop'
# Keep heavy anti-materiel rifles on their separate balance settings.
$bolts = @('cslr4', 'fyjs', 'mosin', 'jng90', 'sv98', 'l115', 'm24sws', 'm40a5')
$dmrDamage = @{
    vss = '11.5'                                                   # 9x39
    qbu88 = '12'                                                   # 5.8x42
    sks = '12.5'                                                   # 7.62x39
    m110a2 = '14'; m39emr = '14'; mk11mod0 = '14'; mk20ssr = '14'   # 7.62x51
    nsg85 = '15'; avt40 = '15'; svd12 = '15'; svu = '15'            # 7.62x54R
    sketchDragunovSVD = '15'
    beowulf = '15'                                                 # 12.7x42
    sr338 = '18'; svch338 = '18'                                   # .338 Magnum
}
$targets = $bolts + @($dmrDamage.Keys)
$seen = @{}
# Latin-1 round-trips the pack's mixed encodings without touching unrelated bytes.
$encoding = [Text.Encoding]::GetEncoding(28591)

function Get-BalanceChange($file, [string]$original, $values, [switch]$KeepLongRangeLast) {
    $updated = $original
    $newline = if ($original.Contains("`r`n")) { "`r`n" } else { "`n" }
    $longRange = if ($KeepLongRangeLast) {
        [regex]::Match($original, '(?ms)^// Wargames long range BEGIN\r?\n.*?^// Wargames long range END(?:\r?\n|$)')
    }
    if ($longRange.Success) {
        $updated = $updated.Remove($longRange.Index, $longRange.Length)
    }
    foreach ($key in $values.Keys) {
        $pattern = '(?m)^' + $key + '[ \t]+[^\r\n]*'
        $count = [regex]::Matches($updated, $pattern).Count
        if ($count -gt 1) { throw "Duplicate $key in $($file.Name)" }
        if ($null -eq $values[$key]) {
            $updated = [regex]::Replace($updated, $pattern + '(?:\r?\n|$)', '')
        } elseif ($count -eq 1) {
            $line = $key + ' ' + $values[$key]
            $updated = [regex]::Replace($updated, $pattern, $line)
        } else {
            if (!$updated.EndsWith("`n")) { $updated += $newline }
            $updated += $key + ' ' + $values[$key] + $newline
        }
    }
    if ($longRange.Success) {
        if (!$updated.EndsWith("`n")) { $updated += $newline }
        $updated += $longRange.Value
    }
    if ($original -cne $updated) {
        [pscustomobject]@{ Path = $file.FullName; Text = $updated }
    }
}

$magnumAmmo = @('338magnum5rdmag', '338magnum5rdmagTracer', '338magnum5rdmagGreenTracer',
                '338magnum7rdmag', '338magnum7rdmagTracer')
$capacity = @{}
$changes = @(
    foreach ($file in Get-ChildItem -LiteralPath (Join-Path $PackRoot 'bullets') -Filter '*.txt') {
        $original = $encoding.GetString([IO.File]::ReadAllBytes($file.FullName))
        $id = [regex]::Match($original, '(?m)^ShortName[ \t]+(\S+)').Groups[1].Value
        if (!$id) { continue }
        $rounds = [regex]::Match($original, '(?m)^RoundsPerItem[ \t]+(\S+)')
        $capacity[$id] = if ($rounds.Success) { $rounds.Groups[1].Value } else { '1' }

        if ($magnumAmmo -contains $id) {
            Get-BalanceChange $file $original ([ordered]@{
                EnableBulletDecay = 'True'
                BulletDecay = 'Segmented 100 0.9'
            }) -KeepLongRangeLast
        }
    }
    foreach ($id in $magnumAmmo) {
        if (!$capacity.ContainsKey($id)) { throw "Missing .338 ammunition: $id" }
    }
    foreach ($file in Get-ChildItem -LiteralPath (Join-Path $PackRoot 'guns') -Filter '*.txt') {
        $original = $encoding.GetString([IO.File]::ReadAllBytes($file.FullName))
        $id = [regex]::Match($original, '(?m)^ShortName[ \t]+(\S+)').Groups[1].Value
        if ($targets -notcontains $id) { continue }
        if ($seen.ContainsKey($id)) { throw "Duplicate gun: $id" }
        $seen[$id] = $true
        if ([regex]::Matches($original, '(?m)^Damage[ \t]+\S+').Count -ne 1) {
            throw "Expected one Damage field in $($file.Name)"
        }

        $useBoltDamage = $bolts -contains $id
        if (!$useBoltDamage) {
            $maxCapacity = 0
            foreach ($match in [regex]::Matches($original, '(?m)^Ammo[ \t]+(\S+)')) {
                $ammoId = $match.Groups[1].Value
                if (!$capacity.ContainsKey($ammoId)) { throw "Missing ammunition for ${id}: $ammoId" }
                $rounds = [int]$capacity[$ammoId]
                if ($rounds -lt 1) { throw "Invalid magazine capacity: $ammoId" }
                $maxCapacity = [Math]::Max($maxCapacity, $rounds)
            }
            if ($maxCapacity -eq 0) { throw "No ammunition listed for $id" }
            # A rifle that accepts a larger magazine keeps its DMR damage with any magazine.
            $useBoltDamage = $maxCapacity -lt 7
        }
        $values = [ordered]@{
            Damage = $(if ($useBoltDamage) { '26' } else { $dmrDamage[$id] })
            PlayerHeadshotMultiplier = $(if ($id -eq 'beowulf' -and !$useBoltDamage) { '1.8' } else { '2' })
            AltynHeadshotMultiplier = $(if ($useBoltDamage) { '0.5' } else { '1' })
        }
        switch ($id) {
            'vss' {
                $values.Mode = 'SemiAuto'
                $values.ShootDelay = $null
                $values.RoundsPerMin = '400'
                $values.RPM = $null
            }
            { $_ -in @('avt40', 'sks', 'svu') } { $values.ShootDelay = '4' }
            'beowulf' { $values.RoundsPerMin = '300' }
        }
        Get-BalanceChange $file $original $values
    }
)
# Validate the entire selection before writing anything.
foreach ($id in $targets) {
    if (!$seen.ContainsKey($id)) { throw "Missing gun: $id" }
}
if ($Check) {
    if ($changes.Count -gt 0) { throw "$($changes.Count) definitions need balancing. Run without -Check." }
    Write-Output "PASS: $($targets.Count) rifles and $($magnumAmmo.Count) .338 magazines match the balance settings."
} else {
    foreach ($change in $changes) {
        [IO.File]::WriteAllBytes($change.Path, $encoding.GetBytes($change.Text))
        Write-Output "Updated $($change.Path)"
    }
    Write-Output "Balanced $($targets.Count) rifles and $($magnumAmmo.Count) .338 magazines. $($changes.Count) files changed."
}
