# ArgutusCore — house essentials plugin spec (Tyler-approved, 2026-11-25)

Paper plugin for the Argutus Gaming Minecraft server (Paper 26.3, Java 25,
ThinkPad, Docker). Built to the ArgutusRaces playbook: Maven in the
Temurin-25 Docker image on the ThinkPad, ALL tuning numbers in config.yml,
YAML persistence in the plugin data folder, per-UUID keys.

ArgutusCore is ONE jar architected in modules (one package per module,
`modules.<name>.enabled` toggles in config.yml) so later phases bolt on
without restructuring:

- **Phase 1 (this build, v1.0.0): Essentials module only.**
- Phase 2 (later): Jobs module (Vault payouts) — NOT in this build.
- Phase 3 (later): Skills module — NOT in this build.
- NO block logger. Tyler cut it deliberately (small player count; join logs
  + nightly backups are the grief trail). Do not add one.

## Essentials module (package com.argutus.core.essentials)

### Homes
- `/sethome [name]`, `/home [name]`, `/delhome [name]`, `/homes`
- Multiple named homes per player; no name = the default home `"home"`.
- Per-player home limit from config (`essentials.home-limit`, default 3).
  Re-setting an existing home never counts against the limit.
- Names are case-insensitive (stored lowercase), 1–16 chars of
  letters/digits/`_`/`-`.
- Persisted in `homes.yml`, saved on change and on disable.

### Teleport requests
- `/tpa <player>`, `/tpaccept`, `/tpdeny`, `/tpacancel`
- One pending outgoing request per player; a new request replaces the old.
- Requests expire after `essentials.tpa-timeout-seconds` (default 60).
  Accepting an expired request fails cleanly; requests are cleaned up on
  accept/deny/cancel/quit and lazily on access.
- Target sees who wants to teleport to them, with accept/deny instructions.

### Spawn
- `/spawn` — teleport to the plugin-stored spawn; falls back to the world
  spawn when none is set.
- `/setspawn` (admin) — store the sender's location as the spawn.
- Spawn persists in `warps.yml` alongside warps.

### Warps
- `/warp <name>`, `/warps`, `/setwarp <name>` (admin),
  `/delwarp <name>` (admin). Global, same name rules as homes.
  Persisted in `warps.yml`.

### /back
- Returns the player to the location they occupied before their last
  teleport (any teleport updates it, so /back toggles), and to their
  death location after respawning (death overwrites the stored point).
- Back locations persist per-UUID in `playerdata.yml`.

### Messaging
- `/msg <player> <message...>` (aliases /tell, /w), `/r <message...>`
  (alias /reply) replies to the last correspondent. Both directions update
  the correspondent pairing. Offline target = friendly error.

### AFK
- `/afk` toggles AFK: `[AFK]` prefix in the tab list name, optional
  broadcast on toggle (`essentials.afk.broadcast`, default true).
  Moving clears AFK. Runtime-only state (not persisted).

### Root command
- `/core help` — lists the module's commands. Works from console.

## Permissions (LuckPerms is live; nodes under argutuscore.*)
- Player commands default TRUE: argutuscore.home, argutuscore.tpa,
  argutuscore.spawn, argutuscore.warp, argutuscore.back, argutuscore.msg,
  argutuscore.afk, argutuscore.core
- Admin commands default OP: argutuscore.admin (setspawn, setwarp, delwarp)

## Config (config.yml)
- `modules.essentials.enabled` (default true)
- `essentials.home-limit` (default 3)
- `essentials.tpa-timeout-seconds` (default 60)
- `essentials.afk.broadcast` (default true)
Message strings live in code (same philosophy as ArgutusRaces);
every tuning number lives in config.

## Tests
JUnit 5 unit tests over the Bukkit-free logic: home-limit enforcement and
name handling (HomeBook/Names), TPA request lifecycle + expiry (TpaBook),
location record round-trip (LocationData).

## Deploy rules (standing, no exceptions)
- Restart ONLY into a verified-empty server: `rcon-cli list` in the same
  command chain immediately before `docker restart minecraft`; abort if
  anyone is online (jar waits, nobody gets kicked).
- Verify after boot: ArgutusCore enable line, "Done", plugins list shows
  ArgutusCore green with the existing 11, no SEVERE/stack traces from
  ArgutusCore, rcon smoke tests (/core help, /warps).

## Phase 4 (v1.3.0): Feller module (package com.argutus.core.feller)

Tyler's order 2026-11-25 21:03: tree felling inside the base core,
replacing the third-party TreeFeller plugin. Amendments 21:05: the fell
is a deliberate cascade, and the ENTIRE tree counts in jobs/skills.

- Trigger: player breaks a log with an axe (config list) while not
  sneaking (sneak-disables, invertible). Permission argutuscore.feller,
  default true.
- Detection (TreeScan, Bukkit-free + unit-tested): flood-fill connected
  logs incl. diagonals up to feller.max-blocks (500). Tree test: leaves
  within feller.leaf-radius (2) of the upper half - cabins don't fell.
  Player-placed logs (jobs tracker) are excluded from the fill.
- Cascade (amendment): one log per feller.fell-delay-ticks (default 2,
  ~10 logs/sec; a 30-log tree falls over ~3 s). World process once
  started; drops collect at the base; leaves decay naturally. Axe takes
  durability per log through the standard item-damage path (Unbreaking
  applies); the fell stops before spending the axe's last point, if the
  tool is swapped/gone, or if the player logs off. Exhaustion per log
  (0.01, survival/adventure).
- Credit (amendment): the hand-broken log flows through the normal
  BlockBreakEvent handlers; EVERY cascade log is credited individually
  through JobsModule.earn (Woodcutting) and SkillsModule.awardXp
  (Woodcutting) plus the double-log perk roll - no faked events, no
  per-fell credit cap; only the standing limits apply (placed exclusion,
  daily cap, overflow, multiclass multiplier).

## Phase 5 (v1.7.0): Livestock (package com.argutus.core.livestock)

Tyler's order 2026-11-27 22:02: "add livestock to farming." Animal
husbandry joins the Farmer job and the Farming skill, mirroring the
crop side's patterns and discipline exactly - same earn path
(JobsModule.earn under Job.FARMER: multiclass multiplier, 1,000/day
cap, overflow to Farming XP), same base-XP path (SkillsModule.awardXp
under Skill.FARMING). Money requires Farmer membership (JobBook rule,
same as crops); base Farming XP does not (same as crops). No new
economy state: provenance lives on the animals themselves (below).

### Provenance law (the heart of it)

- Provenance is created ONLY at a player breeding: when a player feeds
  two animals into a successful breed (EntityBreedEvent with a player
  breeder), the offspring is tagged in its persistent data:
  `livestock_farmer` (byte), `livestock_breeder` (the breeding
  player's UUID), `livestock_raised_unpaid` (byte, babies only).
  The tag is the animal's papers; it survives restarts, chunk unloads
  and cross-server travel with the entity.
- Everything without the tag earns NOTHING - no money, no XP - for
  every livestock activity: animals from spawners, spawn eggs, shop
  purchases and wild spawns, exactly as player-placed blocks earn
  nothing on the crop side. A wild-caught adult NEVER gains provenance
  itself (strict reading); its value is as breeding stock - its
  player-bred offspring carry provenance, and so does their offspring
  chain when a player breeds them in turn.
- The breeding event is the feed receipt: vanilla consumes the diet
  item when an animal enters love mode, and the breed event only
  fires after both parents were fed, so a paid breeding always cost
  real feed. No separate feed ledger is kept or needed.

### Activities (rates in config `livestock.rates` / `livestock.xp`,
per activity per entity type; since v1.7.1 breed/raise/slaughter list farm stock explicitly with no DEFAULT row - see the v1.7.1 section)

- **Breed** - paid to the breeding player on EntityBreedEvent, keyed
  by the offspring's type. The offspring is tagged (above) in the
  same handler.
- **Raise** - a tagged baby carries `livestock_raised_unpaid`; when
  it reaches adulthood the credit goes to the BREEDER OF RECORD (the
  husbandry investment maturing - not to whoever happens to be
  nearby). Credited by a light periodic scan of loaded animals
  (`livestock.mature-check-seconds`), piggybacked whenever the animal
  is next handled in a paying interaction (bred as a parent, shorn,
  milked, slaughtered), or at the animal's death if it matured
  unobserved and the breeder is online then; if the breeder is
  offline in all those moments the credit lapses with the animal.
  Activity payouts otherwise go to the acting player, as everywhere
  else in jobs/skills.
- **Shear** - PlayerShearEntityEvent, sheep only, tagged adults and
  juveniles alike (wool is wool). A per-animal cooldown
  (`livestock.shear-cooldown-seconds`) backs up wool regrowth as the
  natural gate.
- **Milk** - right-click with a bucket on a tagged adult cow,
  mooshroom or goat. Vanilla milking has NO built-in cooldown, so a
  per-animal cooldown (`livestock.milk-cooldown-seconds`) is the
  anti-farm gate; without it one cow is a money printer.
- **Eggs** - a tagged chicken's laid egg is tagged on the item entity
  (`livestock_egg`) when it drops; the player who picks it up is paid
  the collection rate. If a platform build ever stops firing the
  drop event for egg-laying, eggs simply never pay - fail-closed,
  never fail-open.
- **Slaughter** - EntityDeathEvent, tagged ADULT killed by a player.
  Babies pay nothing: a newborn is worth nothing, a raised adult is
  the product. An unpaid raise credit settles first (above).

Cooldowns are in-memory per animal (they are anti-spam gates, not
economy state; a restart resetting them is harmless). Vanilla drops,
meat, leather and the Farming double-yield perk are untouched - the
perk stays a block/fishing mechanic, livestock drops are vanilla's.

### Surfaces (Interface Law)

- GUI: `/livestock` opens the livestock panel (chest GUI, house
  holder pattern): Herd view (your tagged animals among loaded
  entities, per species, adults/young), Rates view (the activity
  rate table), Rules view (the provenance law in short form).
- Text parity: `/livestock status` prints the Herd view,
  `/livestock rates` the Rates view, `/livestock rules` the Rules
  view; `/livestock gui` opens the panel. Tab completion throughout.
  Console gets the text views' usage/error behaviour, as with /jobs.
- Admin/RCON: `/core reload` refreshes livestock config (module
  reload), enable log reports the toggle - the same thin admin
  surface jobs and skills ship. No livestock-specific admin command.
- Permission: argutuscore.livestock, default true.

## v1.7.1: Balance-audit fix pass (2026-11-27)

Three fixes from the whole-economy balance audit; no player-facing
surface changed (no new commands, menus or messages - Interface-Law
parity is trivially unchanged).

- **Eggs priced per egg taken (audit B-2.1).** `LivestockListener`
  egg pickup now credits `max(0, stackAmount - event.getRemaining())`
  times the per-egg rate, for money and XP alike
  (`LivestockRates.payout`, `LivestockModule.credit(..., times)`).
  A merged stack of 16 picked up whole pays 16x; a partial pickup pays
  only the eggs taken; the remaining-based math floors at 0. The
  architecture is unchanged: the tag still lives on the item ENTITY,
  hoppers still pay nothing, and a collected egg still can never be
  re-dropped for repeat pay (fail-closed edges preserved).
- **Explicit farm-stock rate rows (audit B-4.2).** In the bundled
  config, `livestock.rates` and `livestock.xp` breed/raise/slaughter
  no longer carry DEFAULT rows; the intended stock (cow, mooshroom,
  pig, sheep, goat, chicken, rabbit, horse, donkey, camel) is listed
  explicitly at exactly its 1.7.0 values. Species with no row resolve
  to 0, so zero-feed-cost species - bees (flowers), turtles
  (seagrass), pandas (bamboo), foxes, wolves, cats, axolotls... -
  pay nothing across breed/raise/slaughter, money or XP. Milk keeps
  its DEFAULT (its handler only ever fires for cow/mooshroom/goat);
  shear and eggs were already single-species rows.
- **Cross-plugin daily-counter API (supports audit A-1 in
  ArgutusCompanies).** `JobsModule.earnThroughDailyCounter(Player,
  Job, double amount, String actionKey)` - plus a String job-id
  overload (`Job#id()` values) for reflective callers that cannot
  load the enum - earns through the shared Jobs daily counter with
  the full standing discipline: joined-job membership gate, the
  multiclass multiplier (1.0 / 0.7 / 0.45), the ONE shared 1,000/day
  cap across all jobs and all callers, and post-cap overflow to the
  job's banked skill XP (converted live by the skills module when
  active). It returns the money actually paid (post-multiplier,
  capped at the day's remaining room; 0 for non-members, bad input,
  or a full cap - overflow still banks in the cap case). External
  plugins reach it reflectively via `ArgutusCore#modules()` -> the
  module named "jobs" -> this method, the house hook pattern. The
  locked numbers are applied by the API, never moved.

## v1.7.2: Guide book rewrite (2026-11-28)

Content-only release. The bundled `guide-pages.txt` (both variants,
identical) is rewritten from the Argutus Wiki — the wiki is the source
of truth — and now documents the stack exactly as deployed after the
balance-audit fix pass: the 11 governments with their current tax
rules, the 10 base races plus the Vampire overlay (accidental
transmission at 0.02/feeding over a rolling 7-day window, the 30-day
temple blessing, the provisional cure with its 30-day pilgrimage
confirmation and the 4x7-day relapse ladder, Cursed Treant and Blood
Demon), livestock provenance, the treasury-funded exchange with
partial fills, banking (0.40 reserve, 3d grace / 7d penalty default
ladder, no imprisonment for debt), the pool-model stock market
(net-close pricing, max-close squeeze-outs, pledgor-first escrow,
garnishment on investment income), the Faction Director (mandates,
caps, reserve floor, the NEVER list), the seven Great Projects under
the zero-blocks law, trial by combat, the expansion five, the claim
viewer, and traditions + command presence live. The book now runs to
exactly 100 pages — the written-book maximum — with every page inside
the 255-character limit, proven by the bundled-guide guard test. No
code, command or menu changed: /guide and the /core help surface serve
the same page list as before. NOTE for deploy: GuideModule always
prefers the data-folder `guide-pages.txt` when one exists there, so
deploying this release must also replace (or remove) that file in each
server's ArgutusCore data folder, or the servers will keep handing out
the old text.

## v1.7.4: Audit fix pass — lazy module seams + market self-heal (2026-11-28)

Two findings from the 2026-11-28 codebase audit
(`~/workspace/argutus-audit-2026-11-28.md`); both variants
(1.7.4 / 1.7.4-hybrid1). No locked number moved: the multiclass
multipliers (100% / 70% / 45%), the 1,000/day cap and the banked-XP
overflow rules are byte-identical, and the audit-verified per-player
storage lifecycle and the Jobs drain-pending-before-deposit settle
discipline are untouched.

- **MED-12 — internal module seams are no longer enable-time
  one-shot scans.** The seams Skills→Jobs, Feller→Jobs/Skills and
  Livestock→Jobs/Skills now resolve lazily through the new
  `module/ModuleLookup` finder: a per-call lookup until it succeeds
  (only a successful find is cached), so a sibling module that
  enables late is picked up on first use — Skills wires its overflow
  handler into Jobs at the moment Jobs is first found, restoring
  overflow routing AND the placed-block anti-farm guard
  (`isPlayerPlaced`) that a missed scan used to kill for the whole
  session. Same shape fixed at the root: `JobsModule`'s own Vault
  lookup is no longer one-shot at enable. Vault present but no
  economy provider registered yet used to make `JobsModule.enable()`
  return false (which is what starved every seam above); the module
  now enables in deferred mode and `economy()` re-resolves the
  provider on every payout path until one registers. While deferred,
  earnings accumulate as pending in the book and `settlePlayer`
  resolves the provider BEFORE draining, so nothing is drained or
  lost without a live provider; with a provider, the verified
  drain → deposit → restore-on-failure order is unchanged.
- **MED-13 — MarketModule discovery self-heals.** `discover()` no
  longer runs only at enable/reload: while the cached state is
  incomplete (DivinityEconomy absent, no tradeables read, or
  PlaceholderAPI absent) the `dePresent()` / `tradeables()` /
  `pricesEnabled()` accessors re-run discovery, gated by the new
  pure `market/Rediscovery` rule to at most one attempt per 5
  seconds. A market whose DE data becomes ready after Core enables
  now opens its Buy view on the next /market open instead of staying
  disabled until /core reload. Display/front-end only — DE's own
  trading is untouched, exactly as before.

Tests: +7 per variant (ModuleLookupTest 3, RediscoveryTest 4) —
214 vanilla / 218 hybrid, all green.
