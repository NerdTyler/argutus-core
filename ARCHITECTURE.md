# ArgutusCore — architecture map

One page for agents and humans: where things live, who calls what,
and where state sits. Behaviour and design rules live in SPEC.md
(and PHASE2-SPEC.md / PHASE3-SPEC.md); this file is only the map.

## Entry points

- `ArgutusCore` (plugin root) — `onEnable` builds the shared
  `PlayerFiles`, wires `/core`, then registers modules in a fixed
  order, each behind its own config toggle. A module that fails to
  enable logs a warning and the rest keep loading.
- Registration order matters and is deliberate: essentials → jobs →
  skills → feller → livestock → guide → market → annals →
  blueprints. Consumers register after the modules they consume.
- Every module implements `module/CoreModule` (`name`, `enable`,
  `disable`, `reload`, `menuCommand`, `helpLines`). Live modules
  are exposed via `ArgutusCore.modules()` — that list is the
  suite's front door (see Seams).

## Module map (package → responsibility → SPEC)

| Package | What it does | SPEC home |
|---|---|---|
| `essentials` | homes, warps, TPA, spawn, /back, messaging, AFK | SPEC "Essentials module" |
| `jobs` | six jobs, daily cap + overflow banking, placed-block anti-farm tracker | PHASE2-SPEC |
| `skills` | six passive skills, XP curve, perks; consumes jobs overflow | PHASE3-SPEC |
| `feller` | tree-felling cascade, credits through jobs + skills | SPEC Phase 4 |
| `livestock` | animal provenance, husbandry payouts (Farmer money + Farming XP) | SPEC Phase 5 |
| `guide` | the new-player guide book | SPEC v1.7.2 |
| `market` | front end on DivinityEconomy (`DeMarket`/`DePrices`), PlaceholderAPI bridge | SPEC v1.7.4 |
| `blueprint` | blueprint library, captures, approvals; served via `BlueprintHook` | README + SPEC |
| `annals` | append-only server chronicle; the suite's shared event log | SPEC (annals sections) |
| `module` | shared plumbing: `CoreModule`, `ModuleLookup`, `ChatPrompt`, `ConfirmArm`, `Format` | — |
| `storage` | `PlayerFiles` — per-player progression documents | — |

Pure logic (no Bukkit types, unit-tested) sits beside each module:
`JobBook`, `RateTable`, `PlacedTracker` (jobs); `SkillBook`,
`SkillMath`, `SkillRates` (skills); `*Math`/`*Rules` classes in the
other packages follow the same convention.

## Seams

**Inside the plugin** — consumers resolve producers lazily through
`ModuleLookup.find(plugin.modules(), …)` and cache on first success
(audit MED-12: never a one-shot enable-time scan).

- skills → jobs: registers `JobsModule.OverflowHandler` (post-cap
  overflow becomes live skill XP instead of banking); reads jobs'
  ONE `PlacedTracker` and spawner-born PDC key for its anti-farm
  guards — there is deliberately no second tracker.
- feller → jobs + skills: credits felled logs through both.
- livestock → jobs + skills: Farmer money and Farming XP.

**Cross-plugin, outbound (other Argutus plugins → Core)** — all
reflective by name, the house hook pattern; the proven consumer is
ArgutusCompanies' `CoreHook`:

- `ArgutusCore.modules()` → the module named `"jobs"` →
  `JobsModule.earnThroughDailyCounter(...)` — earning through the
  shared daily counter (membership gate, 100/70/45 multiplier, the
  one 1,000/day cap, overflow banking). Added v1.7.1 (audit A-1).
- `SkillsModule.awardXp(...)` — direct skill XP awards.
- `ArgutusCore.annals(type, text)` — every plugin records
  significant events into the append-only Annals.
- `blueprint.BlueprintHook.get()` — the blueprint service API.

**External, inbound** — Vault `Economy` (resolved lazily and
re-resolved until a provider registers; payouts defer, never drop),
DivinityEconomy (the market module's trading back end),
PlaceholderAPI (`market/PapiBridge`).

## Where state lives

- `players/<uuid>.yml` (via `PlayerFiles`) — the ONLY cross-server
  state: the `jobs` and `skills` sections. Loaded fresh on join,
  written only for players online on this server — that lifecycle,
  not locking, is what makes the shared directory safe.
- Per-server, never shared: `placed-blocks.yml` (jobs tracker),
  essentials' `homes.yml` / `warps.yml` / `playerdata.yml`,
  `annals.yml` (+ `annals/` exports), `blueprints/library.yml`,
  `guide-recipients.txt`.
- Retired monoliths `jobs.yml` / `skills.yml` are imported
  per-player on join when present, then never written again.
- In-memory only: module session state (menus, prompts, arms) —
  cleared on quit by design; nothing armed survives a relog.
