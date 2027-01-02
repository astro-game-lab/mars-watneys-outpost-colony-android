## 1.2.0 RC3 — Building costs and public spectator consistency

- Align building cost illustrations and names on one centerline, leave an eight-unit gap and remove redundant VP/action labels under the item names. Resource quantities and canonical order remain unchanged.
- Remove prose from the cost-card footer. Keep relevant rules in the right-hand Mission instructions, including Occupation's immediately resolved development cards and Discovery's Exchange License exception, without repeating existing rules.
- The native app remains read-only and renders no private player countdown.
- Increment versionCode to 16; preserve the package and signing identity.

## 1.2.0 RC2 — Discovery feedback

- Canonical Power, Materials, Oxygen, Food, Water resource icon order in Discovery building costs, with unchanged upstream recipes.
- Guide placement and camera bounds stay fixed when the Space Pirate, Rovers or cargo move. Mission progress maintains the exact 42-unit terrain gutter; the parked Pirate remains reachable by panning; cargo and transit markers adapt inward to stay clear of fixed guide cards.
- Public map inspection retains its existing five-second reading interval independently of incoming bot/live events; each new tap restarts the interval. No exchange-for-Credits player action is introduced to the read-only spectator.
- Increment versionCode to 15; preserve the package and signing identity.

## 1.2.0 RC1 — Discovery spectator candidate

- Add native read-only support for Colony 1.7.0's seven Discovery scenarios, 3–6 players: mobile Rover chits, collision-aware cargo, Depots, revealed mission facilities, research benefits, Mission Control markers, owner-coloured Space Pirate, mission progress lanes and public mission VP breakdown.
- Preserve the existing 146 legacy configurations, fixed camera/overlay behavior, QR authorization, private invitation, remote navigation and touch/pan/zoom controls. No player hand, hidden fog, or player action controls.
- Match the approved source artwork byte-for-byte; qualification requires exact upstream public fixtures and independent Android TV, tablet, and phone checks. Increment versionCode to 14, keep package and signing identity.

## 1.1.0 — Prosperity

- Owner accepted RC7 on January 1, 2027. The stable version includes all RC1–RC7 changes below and retains the same package ID and signing identity for in-place upgrades.
- Support the ten Prosperity scenarios in Colony 1.6.0, including all 3–6-player configurations, with native read-only spectating and the v5 public state projection.
- Include the approved board art, Carrier origin chevrons and upright chits, consistent guide cards, pluralized public counts, and fixed top-panel overlays that preserve the map camera.
- Retain private invitation and public game discovery, secure QR authorization, native TV remote and phone/tablet touch navigation, and spectator-only privacy boundaries.

## 1.1.0 RC7

- Synchronize with Colony 1.6.0 RC7.
- Keep the board viewport, zoom, and pan position fixed when the top menu, player information, confirmations or game events appear and disappear. The turn row remains permanent; transient controls share the top map overlay and game events continue arriving behind interactive panels.
- Verify both zoom levels and actual remote/touch interaction in the native panel-layout regression.

## 1.1.0 RC6

- Synchronize with Colony 1.6.0 RC6: show exactly three fixed, subtle shaftless Carrier-origin chevrons inside each Logistics Hub, including both hubs on larger maps. The markings indicate the actual public origin edges, remain visible after use and do not affect game rules.
- Add native renderer geometry and bitmap regression coverage for all 36 origin markers across the eight Trade Routes and Territorial Trade board configurations.

## 1.1.0 RC5

- Synchronize with Colony 1.6.0 RC5. Public player information, event notices, map inspection, lobby counts and guide costs use singular labels for one and plural labels for zero or multiple. Count-invariant abbreviations and commodity names remain unchanged.
- Add JVM and native Compose regression coverage for zero, one and multiple counts in the actual spectator player panel.
- Keep the Carrier's circular board chit artwork upright at every edge orientation, matching other circular chits and the web UI.

## 1.1.0 RC4

- Synchronize public resource and commodity guide illustrations with Colony 1.6.0 RC4's approved card palette and inner artwork clearance, retaining the existing compact guide dimensions.
- Player holding stacks and card-selection interactions are web-player features. Android remains a public spectator only, with no private holdings or game actions; add explicit protocol regression coverage.

## 1.1.0 RC3

- Match the web fixed-orange Road and Bridge guide artwork and singular/plural Marauder inspection and capture messages.

## 1.1.0 RC2

- Align with Colony 1.6.0 RC2: Occupation, Survey Site hexes, balanced art, small Freight facility chits, inspection feedback, outline Hauler icon and guide spacing.

# 1.1.0-rc.1 — Prosperity spectator

- Support all ten Colony 1.6.0 Prosperity scenarios for three through six players, including Canyon layers, Bridge markers, Survey Sites, Carriers, invasion Guardians, Haulers, and public scenario assets.
- Validate the v5 public spectator contract without receiving hidden hands or private actions. Retain earlier game profiles.
- Extend fixture qualification to 146 scenario and seat configurations.
- Candidate pending native CI and physical-device acceptance.

# 1.0.0 — Native Android spectator

- Owner accepted RC3 on December 31, 2026, following testing on Google TV. Includes all RC1–RC3 features and refinements below.
- Stable release supports Colony 1.5.2 public VP totals and matching spectator information.

# 1.0.0-rc.3 — Physical TV acceptance refinements

- Match Colony 1.5.2’s public VP totals and show acquired VP-card counts in player details across all game types. Older server snapshots remain compatible.
- Exit Pan mode automatically on game completion; show a modal result dialog, focus Leave game on TV, and prevent map navigation while it is open.

# 1.0.0-rc.2 — TV presentation refinements

- Use a web-style icon menu, padded close icon, and enlarged TV title without changing player-box dimensions.

# 1.0.0-rc.1 — Native Android spectator candidate

- QR-only pairing with Colony 1.5.1, encrypted 30-day authorized device identity and rotating access credentials.
- Native landscape Google TV and phone/tablet spectator client; public and invited private game list, invitation pager, read-only board, player information, public development tracks, live events and dice.
- Original Colony artwork, exact public geometry and deterministic Marauder route; two zoom levels and TV remote Pan mode.
- QA includes upstream public fixture matrix, Kotlin network contract and real isolated Workers integration, Android lint and native emulator tests. Release candidate qualification and owner physical acceptance remain separate gates.

# Changelog

## Unreleased

- Native Kotlin/Compose build and Android device qualification scaffold.
