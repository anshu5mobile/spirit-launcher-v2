# Optimization audit (phase 0: inspection only, no code adopted yet)

Date: 2026-12-26. Source repos were shallow-cloned and read; nothing was built or benchmarked.
Spirit Launcher itself was not changed by this document. All "gain" statements below are the
upstream authors' claims or my reading of the code, NOT measurements.

## Source repositories

| Repo | License | Targets | Side | What it does |
|---|---|---|---|---|
| Veserae/Render-Optimizer | MIT | MC 1.21.11, Fabric | client | 44 mixin files: frustum/entity distance culling, entity LOD, particle limits, chunk-rebuild batching, dynamic render distance, "VBO batching", "occlusion culling" |
| durozzzz/SmartEntityOptimizer | MIT | 1.21.11 / 26.1.2 / 26.2 | client | Scores entities (distance, view, crosshair, density) and updates low-priority entity *render states* less often; skips distant shadows/layers/nametags. Does not touch AI or hitboxes |
| chymyaa/entity-tick-optimizer | MIT | 1.21.11 | server logic | Skips goal/target selectors and navigation for mobs far from players (activation ranges) |
| SpaceWalkerRS/alternate-current | MIT | MC 26.4 (new naming) | server logic | Non-locational redstone dust algorithm, fewer block/shape updates |
| Luke100000/ImmersiveOptimization | **GPL-3.0** | 1.20.1 Forge (+Fabric module) | server logic | Distance-based reduced tick rate, spread of entity updates across ticks |

## Findings that change the plan

1. **Server-side mods do nothing on multiplayer servers.** Entity Tick Optimizer, Alternate Current and
   Immersive Optimization run in the (integrated) server. They only help in singleplayer/LAN worlds. On a
   real server the server owner must install them. Only the client-side render work (Render-Optimizer,
   SmartEntityOptimizer) can help when the user's phone joins a server, e.g. in entity-heavy PvP spots.
2. **Version mismatch.** Alternate Current is on a newer version line than 1.21.11, Immersive is 1.20.1
   Forge. Mixins target obfuscation-specific names, so they cannot simply be reused for 1.21.11.
   Render-Optimizer, SmartEntityOptimizer and Entity Tick Optimizer have 1.21.11 builds.
3. **License.** MIT code can be adapted with copyright + license text kept (THIRD_PARTY_LICENSES.md).
   Immersive Optimization is GPL-3.0: do not copy; at most reimplement the *idea* (distance-scaled tick
   rate) independently. Spirit Client is All-Rights-Reserved, so nothing GPL goes there either.
4. **Correctness risk.** The task forbids hiding entities, changing mechanics or breaking multiplayer.
   Entity Tick Optimizer skips AI completely beyond a range (mobs freeze; farms/mob behaviour change).
   Render-Optimizer's entity distance and LOD culling hides entities (players, items) by design. Both
   conflict with the rule, so they can only ship as opt-in, off by default, and never for players,
   projectiles, bosses or dropped items.
5. **Android reality.** Android Minecraft is usually GPU/driver- and memory-bound (GL translation layer),
   not mob-AI bound. The first things that matter are Spirit's own render/runtime settings (already
   present: performance profile, render distance, simulation distance, lean-heap flags default OFF).
   Whether any ported mixin gives a visible gain on a 4 GB phone is unknown until measured on a device.

## Proposed implementation plan (one change at a time)

A. Client-only Fabric component `spirit-optimizer`, shipped hidden like `spirit-nametag` (Fabric
   instances only, version 1.21.11 first), with a JSON config and the user-visible profiles:
   - Balanced: nothing hides entities; only SmartEntityOptimizer-style *update-frequency* reduction for far,
     low-priority, non-player entities, plus particle cap.
   - Performance: adds distant shadow/nametag/layer skipping and chunk rebuild batching.
   - Extreme: opt-in entity distance culling with an exclude list (players, items, projectiles).
   Each optimization has its own toggle in the launcher UI; defaults never hide players/items.
B. Reimplement (not copy) a small subset of ideas first: particle cap, far shadow skip, throttled render-state
   update. Attribution for MIT-derived pieces goes to THIRD_PARTY_LICENSES.md.
C. Singleplayer-only option: distance-scaled tick rate for far non-player mobs. Redstone (Alternate Current)
   deferred: large, correctness-sensitive, only helps in singleplayer.
D. Launcher-side: startup profiling first (no data yet), then caches/IO. No changes without a measured hotspot.
E. Evidence: CI must build the component; FPS/frame-time comparison needs the user's phone
   (F3 or the in-game Spirit FPS counter, same world, before/after). I will not publish numbers I did not get.

## Not done / unknown

- No benchmark exists yet for launcher startup, RAM, CPU or in-game FPS.
- No mixin from these repos was compiled against Spirit's target.
- Other Minecraft versions (1.12.2 Vanilla, Forge) cannot take the Fabric component.
