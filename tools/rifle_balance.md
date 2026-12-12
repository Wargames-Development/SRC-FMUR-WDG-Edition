# Rifle balance

The BFMC Gun Pack uses the following base damage in HP. Armored shot counts
assume an unobstructed hit on a 20-HP player with 55% bullet resistance. The
reference TaP-Escalation loadout uses the CG634 Helmet (CADPAT MT), Canadian
CADPAT M65 Uniform, Personal Body Armor (CADPAT MT), and Eye Pros.

| Rifle or DMR caliber | Base damage | Torso shots | Headshots | Altyn headshots |
| --- | ---: | ---: | ---: | ---: |
| 9×39 (VSS) | 11.5 | 4 | 2 | 2 |
| 5.8×42 (QBU-88) | 12 | 4 | 2 | 2 |
| 7.62×39 (SKS) | 12.5 | 4 | 2 | 2 |
| 7.62×51 | 14 | 4 | 2 | 2 |
| 7.62×54R and 12.7×42 (.50 Beowulf) | 15 | 3 | 2 | 2 |
| .338 Magnum with seven rounds (FD338) | 18 | 3 | 2 | 2 |
| Bolt actions and DMRs below seven rounds (SVCh .338) | 26 | 2 | 1 | 2 |

The DMR cutoff uses the largest compatible magazine's `RoundsPerItem`. The
five-round SVCh .338 matches the L115A3 damage profile and cycles at 150 RPM.
The seven-round FD338 runs at 200 RPM. The imported SVD takes both five- and
ten-round magazines and uses its 7.62×54R damage with either size. Standard
and tracer .338 magazines all retain 90% damage beyond 100 blocks. The
armored shot counts in the table also hold after that reduction.

The VSS fires semi-automatic only at the SVDM's 400 RPM. The SKS, AVT-40, SVU-A
and .50 Beowulf cycle at 300 RPM. The AVT-40 and SVU-A keep their selectable
fire modes.

## Files and application

The content packs under `eclipse/Flan` are ignored by Git and are not bundled
in the mod JAR. The balance script manages 23 rifles and five .338 magazine
definitions in the extracted pack.

```powershell
./tools/balance_rifles.ps1
./tools/balance_rifles.ps1 -Check
./tools/test_rifle_balance.ps1
# For another extracted BFMC Gun Pack:
./tools/balance_rifles.ps1 -PackRoot 'C:/path/to/BFMC Gun Pack'
```

Apply the script to the client and server copies of BFMC Gun Pack, then
restart both. The definitions use the mod's existing headshot, armor and
range damage settings.

## Verification

On a dedicated server, check the VSS tooltip against the SVDM. Hold the trigger
and try the fire-mode key on a VSS that was previously set to full auto. Expect
one shot per press and a semi-auto tooltip. Verify the rates with bare rifles.

Disable natural regeneration and use a full-health survival target with
unenchanted TaP combat armor and no potion effects. Remove damage attachments
and allow hurt immunity to expire between hits. Compare the five-round SVCh,
seven-round FD338 and bolt-action L115A3 with regular and tracer magazines on
both sides of 100 blocks. Check the head and torso thresholds in the table and
repeat headshots with an Altyn. Try both magazine sizes on the imported SVD
and expect the same hit counts.

Pre-existing limitation: M40A5 references `762x51flash5rdmag`, which has no local
ammunition definition. This unavailable magazine is reported and skipped by
the calculation test; its reference was left unchanged.
