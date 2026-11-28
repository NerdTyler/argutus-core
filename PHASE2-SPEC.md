# ArgutusCore — Phase 2 Spec: Jobs Module

Status: DESIGN LOCKED by Tyler 2026-11-25 (four decisions ruled). Build starts after Phase 1 is verified live.
Module: `modules.jobs.enabled` in the ArgutusCore config. Pays through Vault → DivinityEconomy currency.
Design split (unchanged): Jobs = income at flat rates. Phase 3 Skills owns levels/progression.

## Jobs
Miner, Woodcutter, Digger, Farmer, Fisher, Hunter. (Builder is OUT — placing blocks for pay is too farmable.)

## Decision 1 — Anti-multiclass (Tyler: "people can't multiclass easy, a penalty for trying to do it all yourself")
- Players may join up to 3 jobs, but payout multiplier falls as they spread (config values):
  - 1 job joined → 100% of rates
  - 2 jobs → 70%
  - 3 jobs → 45%
- Job changes are sticky: leaving/joining has a cooldown (config, default 24h per change) so players can't rotate jobs per task to dodge the penalty. **SUPERSEDED 2026-11-28 — see the amendment below.**
- Intent: specialization + interdependence (kingdom members cover different jobs and trade).

## Amendment — job selection & swaps (Tyler 2026-11-28, supersedes the Decision-1 cooldown)

Verbatim ruling: "Allow jobs to be chosen all at once with a swap allowed once a day" + "Only 3 per person with reduced rate".

- The rolling 24h join/leave cooldown is RETIRED (config `jobs.change-cooldown-hours` is ignored from Core 1.7.3).
- INITIAL SELECTION: a player who has never committed a job set picks up to 3 jobs ALL AT ONCE (GUI multi-pick + Confirm, or free /jobs join/leave/swap), at no cost. The selection commits on explicit confirm or on the player's first earning action, whichever comes first, and committing never consumes the daily swap.
- ONE SWAP PER DAY after that: any post-initial membership change (swap one-for-one, add into an empty slot, or drop a job) consumes the player's one change for that day. The day boundary is Detroit midnight — the same boundary as the daily money cap — and the swap state lives in the shared per-player file, so the rule is global across both servers.
- UNCHANGED locked numbers: max 3 jobs per person; multipliers 100% / 70% / 45% by job count; daily money cap 1,000 with overflow to banked skill XP.

## Decision 2 — Daily cap with overflow reward (Tyler: cap yes, "start giving something else to incentivize longer play")
- Per-player daily money cap from jobs (config, default 1000/day).
- After the cap, job actions stop paying money and instead earn **overflow XP** toward the matching Phase 3 skill (mining actions → Mining, etc.).
- Until Phase 3 ships, overflow XP is BANKED in the player's ArgutusCore data (nothing lost; the skills module consumes the banked totals when it lands).
- /jobs shows: today's money earned vs cap, and banked overflow XP.

## Decision 3 — Anti-farm placed-block tracker (Tyler: yes)
- The module remembers blocks placed by players; breaking a player-placed block pays nothing.
- Scope note: anti-farming only. This is NOT a grief logger (Tyler cut that deliberately); no history/rollback features.

## Decision 4 — Spawners (Tyler: spawner mobs pay a tiny amount; spawner destruction worth more than keeping it)
- Spawner-born mob kills pay a small fraction of the natural rate (config, default 10%).
- Breaking a spawner pays a one-time bounty sized to beat farming decisively. **AMENDED by Tyler 2026-11-25 20:18 ("worth way more"): bounty 150 → 500** (at 0.075 per spawner-mob kill, ~6,700 farmed kills to equal one bounty).

## Amendment — crops in the anti-farm tracker (Tyler 2026-11-25 20:18: "add crops to the stuff")
- The placed-block tracker ALSO covers crop blocks placeable in harvestable form: MELON, PUMPKIN, SUGAR_CANE, BAMBOO, CACTUS, KELP — breaking a player-placed one pays nothing (closes the place-break produce loop).
- Seed-planted crops (wheat, carrots, potatoes, beetroots, nether wart, cocoa, sweet berry bush) stay OUT of the tracker: they can't be placed mature, growth + the maturity check is their guard, and tracking planted seeds would zero all legitimate Farmer income. Grown segments above a tracked cane/bamboo/cactus/kelp base are untracked and pay normally.
- Vanilla survival has no way to obtain/place a spawner, so every spawner break is a natural dungeon spawner — no placement exploit to guard.

## Starter rates (config; tuning pass after a week of play)
- Miner: stone 0.10, deepslate 0.15, coal ore 0.50, iron ore 1.00, gold ore 1.50, diamond ore 5.00, ancient debris 25.00
- Woodcutter: logs 0.25
- Digger: dirt/gravel/sand baseline ~0.05–0.10
- Farmer: mature crops ~0.40
- Fisher: fish 1.00–3.00 by rarity
- Hunter: hostile mobs 0.75 natural (spawner-born at the Decision-4 fraction)

## Commands
- /jobs — your jobs, today's earnings vs cap, banked overflow XP
- /jobs join <job> / /jobs leave <job> / /jobs swap <old> <new> / /jobs confirm / /jobs menu (subject to the 2026-11-28 selection + one-swap-per-day model, above)
- /jobs stats — per-job lifetime actions/earnings
- /core reload picks up jobs config (admin)

## Out of scope for Phase 2
Furnace/brewing payouts, job quests, Kingdoms territory bonus (possible Phase 2.5), job levels (Phase 3 territory).
