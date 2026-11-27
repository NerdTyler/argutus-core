# ArgutusCore — Phase 3 Spec: Skills Module

Status: DESIGN LOCKED by Tyler 2026-11-25 (four decisions ruled). Build starts after Phase 2 (Jobs) is verified live.
Module: `modules.skills.enabled`. Six skills, 1:1 with the Phase 2 job activities and the banked overflow buckets:
**Mining, Woodcutting, Excavation, Farming, Fishing, Combat.**

## Decision 1 — XP sources (Tyler: base + overflow bonus; "don't punish people for not playing until they get past the money part")
- Every relevant action earns base skill XP from the first swing — casual and short-session players progress normally.
- After the Phase 2 daily money cap, job actions earn overflow XP at a BONUS rate (default 3x base) instead of money.
- The cap is never a gate on skill progress; it only switches the reward type and speeds it up.
- Banked overflow from Phase 2 becomes starting skill XP when this module first enables (nothing banked is lost).

## Decision 2 — Passives only (Tyler: "no active things, that's what the race stuff is for")
- No active abilities, no cooldown buttons. Active powers are ArgutusRaces' domain; skills are the always-on engine underneath.
- Payoffs (all percentages in config):
  - Mining: double-drop chance on ores, scales with level
  - Woodcutting: double-log chance (TreeFeller owns felling — no overlap)
  - Excavation: bonus treasure chance from dirt/gravel/sand
  - Farming: double-yield chance on mature crops
  - Fishing: double-catch chance
  - Combat: damage bonus vs mobs, scales with level

## Decision 3 — Combat scope (Tyler: mobs only, fighters get absolutely minor PvP smoothing; fighter-job/pits call delegated to Gord)
- Combat damage bonus applies vs MOBS only. No damage/health/speed scaling in PvP.
- Fighter PvP presence is limited to tiny defensive smoothing stats that only fix weird/counterintuitive edges — default: knockback resistance scaling to at most +10% at the perk cap. Nothing that wins a fight by spreadsheet.
- GORD'S BALANCE CALL (delegated by Tyler): NO separate Fighter job in the Jobs module — it would double-pay kills alongside Hunter and break the anti-multiclass math. The Combat SKILL is the fighter path. **Fighting pits live in the faction plugin** (the government/land build), where sanctioned pit fights, wagers, and war rules belong — not in Jobs/Skills.

## Decision 4 — Curve (Tyler: yes, "kinda like Diablo IV")
- Levels are uncapped and keep counting; the XP curve steepens as you climb (early levels fast, later levels earned).
- PERK POWER caps at level 50 (paragon-style): past 50, levels are standing/prestige only, so a new player is never permanently out-powered by a grinder.

## Guards
- Phase 2's placed-block tracker does double duty: player-placed blocks grant no skill XP.
- Spawner-born mobs grant reduced Combat XP (mirrors their reduced Jobs pay).
- /skills overview, /skill <name> detail, level-up notice (config-gated sound).

## Out of scope
Active abilities (Decision 2), party/kingdom shared XP, PvP damage scaling (Decision 3), fighting pits (faction plugin's territory, Decision 3).
