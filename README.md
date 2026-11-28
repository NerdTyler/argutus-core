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
- **Guide** — the new-player guide as an in-game written book. Every
  player receives exactly one copy on a join until they have theirs
  (`guide.give-on-first-join`), tracked persistently in
  `guide-recipients.txt` in the plugin data folder (one UUID per line) —
  so existing players get theirs on their next join too, and nobody is
  handed a second tracked copy. `/guide` stays unlimited and on demand
  (no permission needed) and never touches the record.
  The text lives in `guide-pages.txt` in the plugin data folder — it is
  copied there from the bundled resource on first enable and always loaded
  from the data folder, so it can be edited live and applied with
  `/core reload` or a restart (the bundled resource is the fallback if the
  data-folder file is missing or empty). `guide.enabled: false` turns the
  whole module off.
- **Blueprints** — `/core blueprint` is the blueprint service: a library
  of saved building designs with region capture, sharing levels,
  checksum-sealed export/import, faction approvals for NPC builders,
  and author royalties. See "Blueprints" below. `blueprints.enabled:
  false` turns the whole module off.
- **Livestock** — animal husbandry for the Farmer job (Phase 5): breeding,
  raising, shearing, milking, egg collection and slaughter pay Farmer
  money and Farming XP, but ONLY on animals a player bred — the
  offspring of a player breeding is tagged with provenance (persistent
  entity data: provenance flag, breeder of record, unpaid raising
  credit), and wild, spawner, spawn-egg and shop animals earn nothing,
  the crop side's placed-block rule applied to animals. `/livestock`
  opens the herd panel (GUI) with text twins (`status`, `rates`,
  `rules`). `modules.livestock.enabled: false` turns the module off.
- **Market** — `/market` opens a chest GUI over DivinityEconomy's market:
  a Sell view of what you are carrying (click sells a stack, shift-click
  sells all of it, plus a Sell Everything button) and a paginated Buy
  view of everything the market trades. See "Market GUI" below for how
  it integrates. `market.enabled: false` turns the module off.

Since 1.4.0, progression (skills + jobs) is stored per player in
`players/<uuid>.yml`, loaded fresh on join and saved on quit — the folder is
shared between the hybrid and vanilla servers, so progression follows the
player across both. World-bound data (placed-block tracker, homes, warps,
/back) stays per-server.

## Market GUI

DivinityEconomy has no `/market` command and no GUI — its market is
text commands only (`/search`, `/buy`, `/sell`, `/sellall`) — and it
exposes no Java API for that market: its documented integrations are
Vault (which DE itself consumes as its economy provider) and
PlaceholderAPI placeholders. The market module therefore integrates
the way DE itself works:

- **Transactions** — every GUI click dispatches DE's own command as
  the player (`/sell <item> <amount>`, `/buy <item> <amount>`,
  `/sellall`). DE keeps sole ownership of pricing, stock, inflation
  and permissions (`de.market.*`, granted to all players by default),
  and DE's chat messages confirm what each transaction actually did.
  The GUI never moves money or items itself, so it cannot fork the
  economy away from DE's market state.
- **Prices are live, read through PlaceholderAPI** (since 1.5.1).
  DE publishes its values as placeholders
  (`%de_raw_material_SValue_<material>_<amount>%` for sell,
  `%de_raw_material_BValue_...%` for buy, plus formatted
  `%de_material_...%` twins). When the PlaceholderAPI plugin is
  installed, each menu render resolves those placeholders once for the
  viewing player — the Sell view prices only what the player carries,
  the Buy view only the visible page — and items show the unit price
  and the totals a click would trade at, with a footer noting the
  prices are live as of opening the menu. The raw placeholders feed
  the arithmetic; DE's formatted string is used for display only when
  no raw value resolves. A placeholder that does not resolve (echoed
  text, blank, non-numeric) simply means "no price shown" for that
  item — never a guessed number.
- **Fallbacks keep 1.5.0's honesty.** Without PlaceholderAPI, or with
  `market.show-prices: false`, no prices are shown at all: every item
  is labelled "price is set by the market at sale" and DE's chat
  output confirms the real amount, exactly as in 1.5.0. Transactions
  are identical either way — the placeholders are read-only, and all
  trading still runs through DE's own commands.
- **The catalogue** — the Buy view (and the Sell view's filter) uses
  the material names read from DE's own `materials.yml` in its data
  folder, discovered at enable and on `/core reload`. That read is
  best-effort: if it yields nothing, the Buy view is omitted and the
  Sell view shows everything carried — DE still refuses whatever it
  does not trade, so the GUI can never trade outside DE's market.
- **Build note** — PlaceholderAPI is compiled against the real
  2.12.3 jar in each tree's `lib/` folder (system scope in the pom;
  the jar is a build input and, like every `*.jar` here, is not
  committed). Only `PapiBridge` imports its API, and it is loaded
  solely when the PlaceholderAPI plugin is present at runtime.

## Blueprints

The blueprint service (since 1.6.0) keeps a library of building designs
that players capture from the world and other plugins (NPC builders)
consume under Tyler's permission rule.

- **Registry** — a blueprint is an id, name, author (player name/UUID,
  or `stock`), a building type (`GENERIC` when untyped), a block map of
  `dx,dy,dz,MATERIAL` entries relative to the design's minimum corner,
  functional points (`name -> dx,dy,dz`), and a sharing level
  (`PRIVATE` / `FACTION` / `PUBLIC`). Palette, bill of materials and
  footprint are derived from the block map, never stored separately.
  The store is `blueprints/library.yml` in the plugin data folder (the
  house YAML idiom), and three stock designs (a GENERIC cottage, a
  SCHOOL schoolhouse, a JAIL) are seeded on first run. Every blueprint
  carries a SHA-256 checksum over a canonical serialization that
  includes its authorship — editing the design *or* the author breaks
  the seal.
- **Capture** — `/core blueprint mark a` and `mark b` set two corners,
  `point <name>` marks functional points (e.g. `cells`), and
  `capture <type> <name>` scans the box (air skipped; caps in
  `blueprints.max-size` / `blueprints.max-blocks`, default 32³ /
  20,000). A typed capture missing its type's required points —
  PRISON/JAIL need `cells` + `guard-post`, SCHOOL needs `classroom`,
  TEMPLE needs `altar`, GENERIC needs nothing — is downgraded to
  GENERIC with a note; a capture never fails for that.
- **Sharing & access** — the author always has access; stock is public;
  a redeemed blueprint item grants access; beyond that the sharing
  level rules (PUBLIC everyone, FACTION faction members, PRIVATE no
  one else). Change it with `share <name> <private|faction|public>`.
- **Approvals (Tyler's permission rule)** — NPC builders may build a
  design only when it is stock, or the faction holds an approval whose
  checksum matches the design's *current* checksum, or the faction's
  category policy for the type is ON and the design is not PRIVATE; a
  category policy of OFF vetoes everything. Editing a design after
  approval makes the approval stale (back to pending) until it is
  re-approved. Revocation removes eligibility for future builds only —
  eligibility is evaluated at build start, so builds in progress are
  unaffected. Approvals live in the store keyed
  faction → blueprint → {scope `ONE_BUILD`|`LIBRARY`|`CATEGORY`, by,
  when, checksum}, next to per-faction category policies and an
  append-only approval ledger. In this version approvals are managed
  by **chat commands** (`approve <faction> <name> [once|library]`,
  `category <faction> <type> <on|off>`, `revoke <faction> <name>`),
  gated by the `argutuscore.blueprint.approve` permission as the
  stand-in for the faction role gate — there is no approval GUI. The
  pure role predicate is `ApprovalBook.canApprove(leader, regent,
  buildAuthorityRole)` for API callers.
- **Export / import** — `export <name>` writes
  `blueprints/exports/<code>.json` (8-character share code from the
  id + checksum) in the format `{format:1, ...fields..., checksum}`;
  `import <code>` reads it back, and `importfile <filename>` imports
  any file dropped into `blueprints/imports/`. Import verifies the
  authorship seal first — a mismatch is rejected with "authorship
  seal broken" — then re-validates the type requirements (a failure
  imports as GENERIC with a note, exactly like capture).
- **Blueprint items** — `item <name>` gives a PAPER item named
  "Blueprint: <name>" with a `blueprint-id: <id>` lore line.
  Right-clicking it redeems the design into the clicker's library
  access (a per-player redeemed set in the store; idempotent).
- **Royalties** — when an NPC build starts, the author is due
  `buildCost × blueprints.royalty-rate` (default 0.05), rounded to
  cents; stock designs earn nothing. **The service ships the math
  only** — moving the money is the builder's job, via the hook below.

### BlueprintHook API

Other plugins reach the service reflectively through
`com.argutus.core.blueprint.BlueprintHook` (the house pattern):
`BlueprintHook.get()` returns the live hook once ArgutusCore has
enabled, then —

- `blueprintById(String id)` → the `Blueprint`, or null.
- `billOf(String id)` → `Map<String,Integer>` bill of materials
  (empty for an unknown id).
- `isEligibleForNpcBuild(String factionKey, String blueprintId)` →
  Tyler's permission rule, evaluated at build start.
- `royaltyDue(String blueprintId, double buildCost)` → the author's
  royalty at the configured rate (0 for stock/unknown).
- `recordApproval(String factionKey, String blueprintId, String scope,
  String by)` → records an approval at the design's current checksum;
  scope is `"once"`, `"library"` or `"category"`. Role gating is the
  caller's job (`ApprovalBook.canApprove`).

All hook methods are null-safe: unknown ids yield null / empty /
ineligible / zero, never an exception.

## Versions

- **1.7.0** — Paper 26.3 build (`plugin/`); adds the livestock module
  (`/livestock`: provenance-tagged animal husbandry for the Farmer job —
  breeding, raising, shearing, milking, eggs and slaughter; wild,
  spawner, spawn-egg and shop animals earn nothing).
- **1.7.0-hybrid1** — hybrid 1.21.1 build (`plugin-hybrid-1.21.1/`);
  same livestock module for the Youer server.
- **1.6.0** — Paper 26.3 build (`plugin/`); adds the blueprint service
  (`/core blueprint`: registry, capture, sharing, export/import,
  faction approvals, royalties) and a Blueprints guide page (29 pages).
- **1.6.0-hybrid1** — hybrid 1.21.1 build (`plugin-hybrid-1.21.1/`);
  same blueprint service for the Youer server.
- **1.5.1** — Paper 26.3 build (`plugin/`); the market GUI shows
  DivinityEconomy's live prices through PlaceholderAPI (a new
  softdepend; `market.show-prices` toggles it), and the guide book
  gains a Controls page (18 pages).
- **1.5.1-hybrid1** — hybrid 1.21.1 build (`plugin-hybrid-1.21.1/`);
  same live prices and guide page for the Youer server.
- **1.5.0** — Paper 26.3 build (`plugin/`); adds the market module
  (`/market` chest GUI over DivinityEconomy, on top of 1.4.2).
- **1.5.0-hybrid1** — hybrid 1.21.1 build (`plugin-hybrid-1.21.1/`);
  same market module for the Youer server.
- **1.4.2** — Paper 26.3 build (`plugin/`); the guide book now reaches
  every player once (tracked in `guide-recipients.txt`), not just
  brand-new joiners.
- **1.4.2-hybrid1** — hybrid 1.21.1 build (`plugin-hybrid-1.21.1/`), for
  the Youer (NeoForge + Bukkit) server; same guide delivery change, on
  top of ModdedCrops job support and the guide book module from 1.4.1.

## Building

Maven. JDK 25 for the Paper build, JDK 21 for the hybrid build:

```sh
cd plugin && mvn package                # Paper 26.3
cd plugin-hybrid-1.21.1 && mvn package  # hybrid 1.21.1
```

Design history lives in `SPEC.md`, `PHASE2-SPEC.md` and `PHASE3-SPEC.md`.


## INTERFACE LAW (Tyler 2026-11-27 — standing rule, all plugins in the stack)

Every player-facing function ships TWICE: (1) a GUI path in the
relevant hub/panel — the primary surface: buttons, lists, confirms,
progress displays — and (2) a TEXT COMMAND with FULL functional
parity: anything doable in the GUI is doable by command and vice
versa, never a stub, never read-only. Commands follow the house
pattern (hub command + subcommands, tab completion, help output).
Admin/RCON surfaces keep the house pattern (console status/override
commands) IN ADDITION, not instead. Controller parity rides on the
GUI side. Every release report carries an interface-parity line per
plugin; an exception is named explicitly as parity debt with the
release that closes it — silence is not a waiver.
