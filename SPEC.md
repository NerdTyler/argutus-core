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
