# ArgutusCore

House essentials + progression plugin for the Argutus Gaming Minecraft servers.
One jar, modular design (`modules.<name>.enabled` toggles in `config.yml`, all
tuning numbers in config — no recompiles to rebalance):

- **Essentials** — homes, warps, /back and server basics.
- **Jobs** — players hold up to 3 jobs; multiclass payouts pay 100% / 70% / 45%
  by slot, with a 1,000-per-day money cap that flips overflow into banked
  skill XP. Includes a placed-block tracker so job actions only pay on
  natural blocks.
- **Skills** — lifetime XP per skill with levels derived from XP; passive
  perks only.

Since 1.4.0, progression (skills + jobs) is stored per player in
`players/<uuid>.yml`, loaded fresh on join and saved on quit — the folder is
shared between the hybrid and vanilla servers, so progression follows the
player across both. World-bound data (placed-block tracker, homes, warps,
/back) stays per-server.

## Versions

- **1.4.0** — Paper 26.3 build (`plugin/`)
- **1.4.0-hybrid1** — hybrid 1.21.1 build (`plugin-hybrid-1.21.1/`), for the
  Youer (NeoForge + Bukkit) server; adds ModdedCrops job support.

## Building

Maven. JDK 25 for the Paper build, JDK 21 for the hybrid build:

```sh
cd plugin && mvn package                # Paper 26.3
cd plugin-hybrid-1.21.1 && mvn package  # hybrid 1.21.1
```

Design history lives in `SPEC.md`, `PHASE2-SPEC.md` and `PHASE3-SPEC.md`.
