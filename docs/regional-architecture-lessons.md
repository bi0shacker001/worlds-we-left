# Generation and feature pipeline lessons (independent implementation)

Primary sources reviewed:
- Terra pack manifest, https://terra.polydev.org/config/documentation/configs/pack.yml.html
- Terra structure/distributor/locator example, https://terra.polydev.org/api/intro/adding-structure.html
- RTG architecture, https://github.com/whichonespink44/Realistic-Terrain-Generation/blob/main/docs/ARCHITECTURE.md
- TerraForged project site source, https://github.com/TerraForged/terraforged.github.io/blob/master/index.html
- TerraBlender registry API example, https://github.com/Glitchfiend/TerraBlender/blob/26.3/example/Forge/src/main/java/terrablender/example/TestMod.java (architecture reference only, not 1.21.1 binary compatibility)

Independent WWL decisions derived from these architectures:
1. **Ordered generation stages:** settle native seed density and contextual constraints, regional
   elevation/hydrology, city/shoreline/road reservations and final ground first. Then compute
   feature candidates, verify placement against final terrain and all reserved footprints, arbitrate
   overlaps, and only then materialize immutable chunk slices. Do not grade terrain after native
   decorations. Terra's generator/stage separation and RTG's coastal/water-before-vegetation
   recipe phases illustrate why this ordering matters.
2. **Separate distribution, location and block footprint:** use stable namespaced feature keys,
   deterministic per-feature source/seed, final-ground locator eligibility, complete typed
   placement result. The current donor cluster catalog is only a conservative inferred input,
   not exact registry placement provenance. Future native hook should emit registered footprint
   evidence and retain RNG consumption once through staged read-your-writes (not dry-run + reroll).
3. **Regional terrain and hydrology before decoration:** TerraForged's regional shaping, drainage
   and erosion reinforce the full-domain engineered shoreline/terrain solve, not per-path or
   per-chunk independent hill fixes. Pin the actual seed/native generator/world context.
4. **Registry-aware loader-neutral separation:** biome selection and surface/decorations are distinct
   responsibilities. Preserve native registered fluid/biome/structure identity, bind exact registry
   inputs and saved generation settings, expose explicit adapter interfaces instead of assuming
   mod compatibility. TerraBlender's region vs surface rule registration illustrates this division.
5. **Evidence and tests:** immutable final terrain map, stable order-independent feature arbitration,
   reserve untouched/deferred native features before candidate competition, whole cross-chunk
   footprint accepted or rejected, no writes for unknown/old/intentional structure policy. Native
   slice proof checks block/biome hashes before/after adjacent generation in both orders.
   Versioned plan/donor and config hashes are part of saved world behavior.

No upstream source code was copied or imported. No new runtime dependencies were added.
Paper's public decoration toggle is chunk-wide and a BlockPopulator executes after native
decorations; a true per-placement transaction needs a separately qualified native registry hook
(e.g. NeoForge/strict Paper-NMS adapter) with full staged side-effect coverage.
