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

## v1.7.5: Interface-parity fix pass (2026-11-29)

Every finding from the 2026-11-29 interface-parity audit
(`~/workspace/parity-audit-20261129.md`, Core evidence in
`~/workspace/parity-audit-parts/core.md`): 6 SMALL + 5 LARGE, all
fixed in this pass by Tyler's order ("Fix them all"); both variants
(1.7.5 / 1.7.5-hybrid1). No locked number moved: the multiclass
multipliers (100% / 70% / 45%), the 1,000/day cap and the banked-XP
overflow rules are byte-identical, and no money, XP or permission
rule changed anywhere below — every fix is a surface, a gate or a
query made identical across legs.

- **Essentials GUI (LARGE).** New `/essentials` opens a menu covering
  all 15 functions (homes, sethome/delhome, tpa/tpaccept/tpdeny/
  tpacancel, spawn, warps, back, msg/reply, afk) over the same books
  the text commands use; every button dispatches the module's own
  text command as the player, so rules, gates and messages are the
  text leg's by construction. Free-text inputs (home names, message
  bodies) go through the new shared `module/ChatPrompt` chat capture.
  `TpaBook` gains a pure `outgoing()` accessor so the hub renders the
  requester's own pending state (the book previously exposed only
  the target's view).
- **Jobs GUI unified on the TEXT membership rule (LARGE).** The GUI
  Confirm used to replace the whole job set for one swap charge
  (`JobBook.selectJobs`); the text commands charge per change (join /
  leave / swap, one change per day, free until the initial selection
  is locked in). **Named choice: the text per-change rule wins** —
  it is the finer-grained documented behavior. The GUI now applies
  exactly the differences the player made, through the same
  join/leave/swap calls (classified by the new pure
  `JobBook.classifyChange`); an edit touching more than one job is
  refused in red rather than silently repriced. `selectJobs` is
  retained for API compatibility but no longer called by the GUI.
- **Jobs status + stats GUI leg (SMALL).** The jobs menu gains a
  status view carrying the same lines bare `/jobs` prints (jobs +
  multiplier, today/cap/pending, banked XP, swap state) and the
  per-job lifetime figures `/jobs stats` prints, read through the
  same accessors.
- **Skills menu (LARGE).** `/skills menu` opens the overview (six
  skills, level + XP into/to-next — the same figures bare `/skills`
  prints) and a per-skill detail view printing the same lines
  `/skill <name>` prints, read through `SkillsModule.progressOf` /
  `perkChance` / combat bonus accessors. Read-only.
- **Blueprints GUI (LARGE).** `/core blueprint menu` (and
  `/blueprints menu`) give all 11 subcommands a GUI leg over the
  same books: mark A/B, point, capture (type picker + name prompt),
  library browse, detail, share, approve (faction prompt → design →
  once/library), category policy, revoke, export (code shown for
  copying), import by code, import from the imports folder, and
  item minting. Text inputs go through `ChatPrompt`; the sharing
  view applies the text leg's author gate verbatim.
- **Blueprint privacy gate (LARGE).** `BlueprintRules.canAccess` was
  called nowhere; PRIVATE designs were listable, readable,
  exportable and mintable by anyone. It is now wired into list,
  info/read, export, item minting and tab completion on Core's own
  surfaces. **Named conservative default (Tyler's, named in
  advance): PRIVATE means owner-only.** Core has no
  faction-membership feed, so FACTION sharing resolves against an
  empty member set on Core's own surfaces — the author and players
  holding a redeemed design item keep access; NPC-build eligibility
  (the ApprovalBook gate, already enforced) is unchanged. A design
  the sender cannot open answers exactly like a nonexistent one:
  no existence leak.
- **Blueprint tab completion (SMALL).** Completion no longer
  returns `List.of()` past the subcommand names: every argument
  position offers its real candidates (points, capture types,
  accessible design ids, known factions, share levels, approval
  scopes, category on/off, import codes and file names), gathered
  live and computed by a pure, tested `complete(...)` helper.
- **Market sell GUI pagination (SMALL).** The Sell view silently
  truncated at 45 lines with no way past them; it now pages exactly
  like the Buy view (prev/next, "Page X of Y" on the sell-all
  button), reusing the tested `MarketMath` paging helpers.
- **Guide tab completer (SMALL).** `/guide` registered no
  TabCompleter while every other command in the plugin has one;
  `GuideCommands` now implements `TabCompleter` (empty — /guide
  takes no arguments) and the module registers it.
- **Annals export gate + completer (SMALL).** `/annals export`
  carried NO permission check while `correct` required
  `argutuscore.admin` — the stricter leg wins: export now requires
  the same node. The completer follows the `/core` pattern:
  prefix-filtered, with the admin surfaces (export, correct)
  offered only to admins, computed by a pure tested helper.
- **Annals read-vs-book unified (SMALL).** Chat printed
  `store.recent(12)` across all volumes while the bound book held
  only the current volume. **Unified on the recent-entries query**
  (`store.recent(12)`, `AnnalsCommands.LATEST_COUNT`): the book now
  binds the same latest twelve with the same line format.

Tests: +10 per variant (JobBookTest +2 classifyChange, TpaBookTest
+1 outgoing, AnnalsTest +2 completions/recent, BlueprintCommandsTest
+4 completion positions, GuideCommandsTest +1 completer contract) —
224 vanilla / 228 hybrid, all green.

## v1.7.6: Interface-parity mop-up (2026-11-29)

The three residuals the parity RE-AUDIT
(`~/workspace/parity-reaudit-20261129.md`, Core evidence in
`~/workspace/parity-reaudit-parts/core.md`) left open after the
1.7.5 pass: 1 residual (INV-#1) + 2 new findings (NEW-1, NEW-2),
all fixed here; both variants (1.7.6 / 1.7.6-hybrid1). No locked
number moved and no rule changed — surfaces and input shapes made
identical across legs, the stricter leg winning throughout.

- **/core menu hub (INV-#1).** `/core help` was the one aggregate
  surface with no GUI leg: no central hub existed. New `/core menu`
  opens the hub (`CoreMenus` + `CoreHolder`): one row per LIVE
  module, rendered from the same `plugin.modules()` list help
  aggregates, each row's lore being the module's own `helpLines()`
  — so hub and help read one module list and cannot diverge.
  Modules with a GUI leg are buttons dispatching the module's own
  opener command as the player (the performCommand pattern, so
  gates and messages are the text leg's by construction); modules
  without one (feller, guide, annals) render as plain info tiles.
  The opener is a new `CoreModule.menuCommand()` contract (default
  null = no GUI leg): essentials → `essentials`, jobs →
  `jobs menu`, skills → `skills menu`, market → `market`,
  livestock → `livestock`, blueprints → `core blueprint menu`.
  Clicks resolve the module against the live list at click time.
  `/core help` names the hub to players; `menu` joins the usage
  line and tab completion.
- **/essentials tab completer (NEW-1).** The 1.7.5 fix build's own
  new opener was registered executor-only — the same gap V8 fixed
  for /guide. The inline lambda is now a named `EssentialsOpener`
  implementing `TabCompleter` (empty — /essentials takes no
  arguments), registered for both executor and completer, the
  GuideCommands pattern.
- **Blueprint GUI prompt token rule (NEW-2).** The blueprint GUI
  passed whole chat-prompt answers to the module, so it could mint
  point names, capture types/names and approval faction keys
  containing spaces — shapes the text leg, which reads single
  command tokens, can never produce or address. **Unified on the
  text-tokenisable shape (the stricter leg): the text leg is NOT
  loosened.** New pure `BlueprintRules.tokenProblem` names why a
  value is not a usable token (empty / contains spaces); every
  affected prompt site (point, capture type, capture name, and
  the approve/category/revoke faction keys, plus the category
  type) validates through `BlueprintMenus.requireToken` and
  refuses with the reason before acting.

Tests: +5 per variant (CoreMenusTest +2 hub projection/defaults,
EssentialsOpenerTest +1 completer contract, BlueprintRulesTest +2
token rule) — 229 vanilla / 233 hybrid, all green.

## v1.7.7: Pre-deploy parity fixes (2026-11-29)

The two items the PRE-DEPLOY parity audit
(`~/workspace/parity-predeploy-20261129.md`, Core evidence in
`~/workspace/parity-predeploy-parts/core.md`) found in the final
1.7.6 code: 1 NEW (PD-CORE-1) + 1 RESIDUAL (PD-CORE-2), both
SMALL, both fixed here; both variants (1.7.7 / 1.7.7-hybrid1).
No locked number moved (multiclass 100/70/45, the 1,000/day cap,
banked-XP rules untouched) and no gate changed — completion now
mirrors the handlers' reach, and the last executor-only command
gained its completer.

- **Blueprint approve/revoke completion reach (PD-CORE-1).** The
  approve and revoke handlers resolve ANY design by name
  (`store().find`), gated only by the approve permission — the
  deliberate, permission-gated exception to the access filter,
  matching the GUI approve picker, which lists `store().all()`.
  But tab completion drew every position from the sender-accessible
  set, so an approver could never be offered another author's
  PRIVATE design — precisely the designs faction approval exists
  for. `CompletionData` now carries a second, unfiltered id list
  (`approvableIds`, every design in the store), used ONLY at the
  approve design position and as the revoke fallback when the
  named faction has no approvals on record. Read positions
  (info/share/export/item) still offer the accessible set only:
  the 1.7.5 PRIVATE = owner-only privacy rule is unchanged on
  every read/list/export/mint surface — this is approver reach
  only, exactly as the audit scoped it.
- **/market tab completer (PD-CORE-2).** `/market` was the last
  command in the plugin registered executor-only. `MarketCommands`
  now implements `TabCompleter` (empty — /market takes no
  arguments) and `MarketModule` registers it for both executor and
  completer, the GuideCommands/EssentialsOpener pattern.

Tests: +2 per variant (BlueprintCommandsTest +1 approver-reach /
read-position privacy pin, MarketCommandsTest +1 completer
contract) — 231 vanilla / 235 hybrid, all green.

## v1.7.8: Full-audit parity fixes (2026-11-29)

The three items the FULL interface-parity audit
(`~/workspace/parity-fullaudit-20261129.md`, Core evidence in
`~/workspace/parity-fullaudit-parts/core.md`) found in the final
1.7.7 code: 3 SMALL (FA-CORE-1/2/3), implicating 8 surfaces, all
fixed here; both variants (1.7.8 / 1.7.8-hybrid1). No locked
number moved and no gate weakened — the admin surfaces gained
their missing second leg, with every new GUI action dispatching
the text command itself so the existing gates bind at execution.

- **Livestock Herd farmer datum (FA-CORE-1).** The text status
  printed a viewer-conditioned not-a-Farmer warning the GUI Herd
  view never carried. The datum is now ONE computation and ONE
  string: `LivestockModule.isFarmer` judges the viewer, and
  `LivestockText.NOT_FARMER_LINE` is the line both legs render —
  the text status prints it as before, and the Herd view's info
  tile carries it in its lore for a non-Farmer viewer.
- **Admin GUI legs (FA-CORE-2).** Six admin actions had no GUI
  leg. The Essentials hub gains an Admin section (rendered for
  argutuscore.admin holders only): Set spawn here, Set a warp
  here (chat prompt, pre-validated with the text handler's own
  name rule and refusal), and Delete a warp (the warps view in
  delete mode, toggle rendered for admins only) — each click
  dispatches /setspawn, /setwarp or /delwarp, whose plugin.yml
  argutuscore.admin node the command dispatch checks at
  execution. The /core hub gains a Reload tile (admins only,
  mirroring the completer) dispatching /core reload, whose
  handler re-checks the permission. The Annals gains its panel
  (`/annals gui`, also the module's hub opener): the Latest view
  renders the shared recent(12) read, and its admin buttons
  dispatch /annals export and the /annals correct flow (entry
  picker over the full store, paginated, then a chat prompt for
  the note) — the store stays append-only on both legs.
- **Annals completion + usage (FA-CORE-3).** `correct`'s arg 2
  now completes the store's entry ids (admins only — the handler
  accepts any id, so the completer mirrors that reach for the
  only senders who may use it), and a `correct` call with fewer
  than 3 args refuses with a usage line instead of falling
  through to the read listing. Arg-1 completions also offer the
  new "gui" surface to everyone.

Tests: +3 per variant (AnnalsTest correct-completion pins +
updated arg-1 contract, CoreMenusTest reload-tile gate,
LivestockTextTest shared-datum pin) — 234 vanilla / 238 hybrid,
all green.

## v1.7.9: GUI-flow fix pass (2026-11-29)

Every finding of the GUI-flow audit
(`~/workspace/gui-flow-audit-20261129.md`, Core evidence in
`~/workspace/gui-flow-parts/core.md`) for this plugin: 0 LARGE +
10 SMALL (S1-S10), all fixed here; both variants
(1.7.9 / 1.7.9-hybrid1). No locked number moved, no gate weakened -
the pass is about whether a player can walk the menus sensibly:
confirms where a click is forever, no silent state loss, no
prompt dead ends, and a way home.

- **Jobs lock-in arm (S1).** "Lock in this set" - the plugin's one
  irreversible player action - no longer fires on a single click.
  The first click arms the button (it re-renders as "Click again
  to LOCK IN" with the consequence in the lore), the second locks
  in; toggling any pick disarms. The arm is the new shared pure
  `module/ConfirmArm`.
- **Jobs close warning (S2).** NAMED CHOICE: warn-and-discard.
  Closing the panel with un-applied picks now tells the player in
  chat that the edits were NOT applied and have been discarded.
  Preservation was rejected: a stored draft could resurrect a
  stale edit against a since-changed set, while the harm in the
  finding is the false belief that the edit applied - the warning
  kills exactly that. Closes after a successful Confirm/lock-in
  never warn (picks and live set agree - the pinned
  `JobsMenus.picksDiffer` test).
- **Jobs Confirm consistency (S3).** Confirm never closes the
  panel now, in either phase: it applies and re-renders, including
  the "No changes" case. The button's exit behaviour no longer
  flips with invisible state.
- **ChatPrompt hardening (S4, S5).** Expiry answers the callback
  with null, exactly like "cancel", so the caller's flow reopens
  its menu, and the expiry message says so ("back to the menu") -
  no more dead end in chat. And the claim on a player is global
  across the per-module instances: a static claim map arbitrates,
  a new ask anywhere displaces another instance's pending prompt
  (dropped, never fired, with a notice to the player), and only
  the claiming instance's chat handler may consume the answer -
  one typed line can never fire two modules' callbacks. Prompts
  remain in-memory only and drop on quit, so nothing stays armed
  across a relog.
- **Destructive-click confirms (S6).** Essentials delete mode is
  a two-click arm per entry: the first click on a home/warp arms
  it (the row re-renders "Click AGAIN to DELETE"), the second
  deletes; any other action disarms. Blueprint Revoke gains the
  interstitial its siblings had: the list click opens a
  REVOKE_CONFIRM screen naming the design, faction and scope,
  and only its REVOKE button fires. Market "Sell EVERYTHING" and
  shift-click sell-all of a line are ConfirmArm two-clicks (the
  button/line re-renders armed), matching the plugin's other
  confirm flows.
- **Blueprint Capture precondition (S7).** The hub's Capture
  button checks both corners (and same-world) BEFORE the two chat
  questions and refuses in place with the remedy - no more typing
  two answers to learn the marks were missing.
- **Blueprint approval context (S8).** The Scope screen's Back
  returns to the approve-mode library it was picked from, and a
  completed approval returns there too, for the same faction -
  approving a second design no longer means re-clicking Approve
  and re-typing the faction key. Category stays on its screen
  after applying, re-rendered with the new policy.
- **Route home (S9).** Every module menu (Jobs, Essentials,
  Skills, Livestock, Market, Annals, Blueprints) carries an
  "ArgutusCore hub" button (COMPASS, slot 52) that dispatches
  `core menu` as the player. The hub is a home base, not just a
  launcher.
- **Honesty nits (S10).** The Essentials hub re-renders in place
  when TPA state changes under it: EssentialsCommands refreshes
  the other party's open hub on request/accept/deny/cancel, so an
  incoming request appears without a reopen. The Livestock Herd
  grid's truncation is pointed at on the info tile ("+N more
  species than the grid can show", the pinned
  `LivestockMenus.hiddenSpecies` count). Core hub information
  tiles (Feller, Guide) answer a click with a feedback line
  instead of silence. The Annals latest-12 reach is signposted
  on the panel for non-admins ("About this view"); NAMED: the
  reach itself is unchanged - it is identical on the text leg,
  a product limit rather than a GUI-only gap, and widening it is
  a product call, not a flow fix.

Tests: +16 per variant (ConfirmArmTest 3, ChatPromptClaimTest 5,
JobsMenusFlowTest 5, LivestockMenusFlowTest 3) - 250 vanilla /
254 hybrid, all green.

## v1.7.10: GUI-flow tail fix (2026-11-29)

The one NEW finding the GUI-flow re-audit raised against this
plugin (NEW-1), fixed on Tyler's ruling (A) - fix the tail, then
ship. Both variants (1.7.10 / 1.7.10-hybrid1).

- **Jobs lock-in arm: the words are now true.** The armed button's
  lore and the arming message always promised "do anything else
  to back out", but only toggling a pick disarmed - the Status and
  Picks view switches and the Confirm button never touched the
  arm, so a player could arm, detour, return, and execute on a
  click they believed only re-armed. The Jobs click handler now
  runs the Essentials delete arm's preamble: every dispatched
  action except the lock-in button itself disarms first, judged by
  the pinned pure test `JobsMenus.disarmsLockIn`. Every disarming
  path re-renders or closes, so the rendered button state and the
  arm can no longer disagree. NAMED: no expiry was added to the
  arm - none of Core's other ConfirmArm users (Essentials delete,
  Market sell-all) has one, and with every other action disarming,
  the arm can only execute on an immediate second click of the
  same button, which is the intended gesture. NAMED: clicks on
  non-button display tiles (the info tile, status stat rows)
  perform no action and neither arm nor disarm - "anything else"
  means every other button, and a no-action click also triggers
  no re-render, so disarming there would leave the button
  rendered armed while disarmed: the inverse dishonesty.

Tests: +3 per variant (JobsMenusFlowTest: the lock-in button
itself never disarms, every other panel action disarms, the
status-detour sequence drops the arm) - 253 vanilla / 257 hybrid,
all green.

## v1.7.11: GUI-flow tail micro-fix (2026-11-29)

Targeted verification of 1.7.10 returned PARTIAL on one reachable
residual in the same NEW-1 item; fixed before the tail ships.
Both variants (1.7.11 / 1.7.11-hybrid1).

- **The max-jobs refusal now re-renders.** The 1.7.10 entry above
  claims every disarming path re-renders or closes; one path did
  not. Inside `JobsMenus.togglePick`, the max-jobs refusal branch
  disarmed the lock-in arm (its own disarm, on top of the click
  handler's preamble) and returned without rendering, so with the
  default maxJobs of 3 a player could arm lock-in at 3 picks,
  click a 4th job button, and be left looking at the armed
  "Click again to LOCK IN" button over a dropped arm - rendered
  state and arm state disagreeing for exactly one click. The
  failure direction was safe (the next lock-in click only
  re-armed; an unintended lock-in was impossible), but the claim
  is now true without exception: the branch renders the panel
  before returning, like every other path in the method. Nothing
  else about the branch changed - same message, same disarm
  order, same refusal semantics.

Tests: +1 per variant (JobsMenusFlowTest source-wiring pin:
togglePick is Bukkit-coupled, so the pin asserts the refusal
branch renders before it returns) - 254 vanilla / 258 hybrid,
all green.

## v1.7.12: shipped-code audit fix (2026-11-29)

The post-ship full audit of the flow train (both lenses, fresh
readers) returned exactly one Core finding, N1 (SMALL); fixed
here. Both variants (1.7.12 / 1.7.12-hybrid1).

- **The sethome prompt validates its answer.** The hub's "Set a
  home here" prompt used to dispatch the raw chat answer, and
  the text handler reads only the first token - "my home"
  silently became a home named "my". The prompt now decides
  through the pure `EssentialsMenus.setHomeCommand`: the answer
  is normalized and must satisfy the shared Names rule as a
  whole, or it is refused in the prompt with the reason ("Home
  names are 1-16 characters: letters, digits, _ or -." - the
  text handler's own INVALID_NAME wording), and the menu
  reopens. The sibling setwarp prompt is the pattern; sethome
  was the one free-text name prompt in the plugin without the
  check. 'default' still means the bare command, as the prompt
  text promises - now case-insensitively and ignoring padding
  (a padded " default " previously fell through and minted a
  home literally named "default"). A blank answer is refused
  with the reason rather than silently meaning the default
  home; 'default' is the explicit route.
- **The text leg refuses extra tokens (NAMED CHOICE).** Bare
  `/sethome my home` truncated identically before, so the legs
  agreed on the stored result; after this fix they agree on
  the treatment instead: `EssentialsCommands.setHome` refuses
  `args.length > 1` with the same name-rule message and sets
  nothing. The read commands (`/home`, `/delhome`) keep their
  first-token behaviour - out of the finding's scope.

Tests: +4 per variant (new EssentialsMenusFlowTest: a
multi-word answer is refused not truncated, a valid name
dispatches normalized, 'default' means the bare command,
blank/overlong/illegal answers are refused) - 258 vanilla /
262 hybrid, all green.

## v1.7.13: Code-quality pass (2026-11-29)

Behaviour-preserving throughout: no design number, surface,
config key, or persisted key moved. Both variants
(1.7.13 / 1.7.13-hybrid1).

- **One home for display formatting.** `trimNumber` existed in
  four identical copies (JobsModule, SkillsModule,
  LivestockMenus, LivestockCommands) and `capitalize` in four
  more (ArgutusCore, CoreCommands, JobsCommands, JobsMenus).
  All eight bodies were verified identical, then moved to the
  new `module.Format`; every call site routes there. New
  FormatTest pins both helpers directly.
- **`JobBook.selectJobs` retention re-verified.** A
  workspace-wide grep (all *.java, plus all file types across
  the twelve sibling repos) finds no production caller - only
  the definition and JobBookTest. Kept deliberately: public
  API on a reflectively consumed module, its tests pin the
  superseded whole-set rule as documentation, and removal
  would breach the suite's test-count floor. The reasoning is
  recorded in the method's javadoc.
- **Hot paths measured, not guessed.** Microbenchmarks on the
  pure paths (this VM, best of 5): SkillMath.progress 109 ns
  at level 50 and 611 ns at level 200; JobBook.earn 141 ns;
  the RateTable lookup trio on a miss 207 ns; tracker key
  construction 8 ns; the save path's tracker double-copy
  ~1.4 ms at 5,000 entries on a 30 s timer, beside the YAML
  write of the same data. All far below Bukkit event overhead,
  so no arithmetic was touched - a closed-form XP curve, for
  instance, would change floating-point accumulation order
  for sub-microsecond gain. The numbers are the record; the
  code is unchanged.
- **ARCHITECTURE.md added** at the repo root: entry points,
  module map (package → SPEC section), the seam inventory
  (ModuleLookup wiring inside; earnThroughDailyCounter /
  awardXp / annals / BlueprintHook across plugins), and the
  state map (what is cross-server, what is per-server, what
  is memory-only).

Tests: +3 per variant (new FormatTest) - 261 vanilla /
265 hybrid, all green.

## v1.7.14: C-1 seam — skills snapshot for ArgutusMmo Ch.1 (2026-12-01)

Additive only, read-only, behaviour-preserving throughout: no
existing method signature, config key, persisted key, command,
or behaviour moved. Both variants (1.7.14 / 1.7.14-hybrid1).

- **The C-1 seam (MMO-DESIGN §7.2, row C-1).** One new public
  method on the skills module, in the house cross-plugin style
  of `JobsModule.earnThroughDailyCounter`: external plugins
  reach it reflectively via `ArgutusCore#modules()` -> the
  module whose `name()` is `"skills"` ->
  `SkillsModule.skillSnapshot(UUID)`. It returns a
  `SkillSnapshot` - an immutable record of primitives holding
  the player's six skill levels (Mining, Woodcutting,
  Excavation, Farming, Fishing, Combat) plus the Combat perk
  values (damage bonus vs mobs and PvP knockback-resistance
  smoothing, exactly as `combatDamageBonus` /
  `combatKnockbackBonus` compute them, perk-cap law intact).
  The snapshot is a copy taken at call time: the record is
  immutable, its `levels()` view is an unmodifiable per-call
  map keyed by skill id, and later XP gains never move an
  already-taken snapshot - there is no mutation path back
  into Core state.
- **Null-safe defaults.** An unknown or fresh player (or a
  null id) yields the default snapshot - every skill at its
  starting level (levels start at 1 in this system) and the
  Combat perks at their starting-level values - never null,
  never an exception.
- **Settled skills law untouched.** The seam only reads the
  existing `progressOf` family of accessors; skills remain
  passives-only (Phase 3 Decision 2), Combat remains
  mobs-only damage with capped PvP smoothing (Decision 3),
  and perk power still caps at level 50 (Decision 4).

Tests: +4 per variant (new SkillSnapshotTest: actual
levels/perks, default snapshot for unknown/fresh/null,
copy/immutability, reflective resolution shape) - 265 vanilla
/ 269 hybrid, all green.
