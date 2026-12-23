# Firstlight iteration 04 exact integrated preview

Source-only snapshot. RC1 and RC2 are **not runtime ready**. Neither a generated map nor a donor profile, actual runtime world, player record, server jar, generated manifest, nor credential is committed.

RC1 integrated dry artifact provenance hashes (not a claim that it has been installed):
- source final city layout SHA256 63116a9b760a754164e7d84ac7634dfb7d45634e35f41230a2d4aadc4d821f98
- authoritative shared grade SHA256 621b09129f42d96a029b336d0fac48ff01eee11c339b93943322f733bf081987
- merged fresh-test scratch manifest 502bea957bfe8264823d83ed3faa4e0a5259f1c2349788e325bbba8065bd232e
- merged native operations 84e7c41117655d67fc5330af34b63fead8b46d51a414fc8f9511d82d3182d043

Known-state block replay: 82/82 actual exterior entrance paths into cellar stairs and all complete above-ground storeys, zero clearance/descent-headroom conflicts, five public underground access endpoints, exact welcome spawn, all 48 deep rooms, 58/58 resident home bed/spawn/local job positions accessible after furnishing, two wells. Actual loader collision, inventory and villager POI/navigation behavior require designated runtime fixture acceptance. Geometric proof does not certify runtime AI. Merger checks final block-state inventory match.

Merged plan: 966 chunks; operations by stage 130,316 surface, 129,613 underground, 529 aperture; highest per-chunk total operation volume 14,207 (<65,536). 414 explicit planned typed block entities (195 chests with vanilla loot references, 128 barrels, 6 hoppers, 60 furnaces, 15 lecterns, 8 smokers, 2 blast furnaces), 72 guard tower furnishings, 12 approved market barrels, 1,988 guarded merlon changes; no arbitrary NBT, no world/player mutation. Villager lifecycle is planned-only and not enabled.

The 04 native adapter to qualify newly typed inventories and palette is not yet in this source snapshot. The stable 03 accelerated adapter is included (prior benchmark 1 vs 4 worker: 34.83s vs 19.07s, same native 64 chunks + 144 halo, no permanent force loads). Pure ExteriorAudit and VoxelBoundaryConditioner test sources are included from their independently tested revisions; the native 3D cave conditioning proof is pending, the auditor remains read-only/disabled by default. Feature-generation experiments that are still evolving are not included. RC2 wider courtyard roof variation was independently surface-audited but intentionally not merged into RC1.

## Reproduce on explicit approved inputs

Supply the previously frozen base layout and base manifest and actual donor profile; no host-specific default. All generated results stay in an ignored output directory:

```sh
python3 planners/city/iteration04_preview.py --profile <donor-profile.json> --base-layout <approved-02e-city-layout.json> --base-manifest <prior-manifest.json> --central-plaza --downward-reservations <previous-reservation-preview.json> --out outputs/04-rc1
python3 planners/underground/terrain_underground.py --layout outputs/04-rc1/city-layout.json --grade-field outputs/04-rc1/grade-field.json --stair-overrides planners/underground/iteration04-stair-overrides.json --out outputs/under04
python3 planners/underground/terrain_utility_fitout.py --layout outputs/04-rc1/city-layout.json --grade-field outputs/04-rc1/grade-field.json --stair-overrides planners/underground/iteration04-stair-overrides.json --out outputs/under04/utility-fitout.json
python3 planners/underground/audit_combined_vertical.py --layout outputs/04-rc1/city-layout.json --grade-field outputs/04-rc1/grade-field.json --surface-ops outputs/04-rc1/city-operations.json --underground outputs/under04/underground-operations.json --downward-plan outputs/under04/plan.json --utility outputs/under04/utility-fitout.json --village-plan <final-typed-village-fitout.json> > outputs/under04/combined-audit.json
python3 planners/underground/merge_iteration04.py --surface-dir outputs/04-rc1 --under-dir outputs/under04 --village <final-typed-village-fitout.json> --audit outputs/under04/combined-audit.json --tower <tower-fitout.json> --crenellation <guarded-merlon-overlay.json> --out outputs/04-integrated-scratch
```

The first reservation preview must precede above-ground placement. If the final plaza moves, regenerate exact downward reservations and verify the final layout/grade hashes. If any exact block/physical proof or digest fails the merge refuses output. The final scratch manifest does not authorize deployment; runtime fixtures/builds require the designated infrastructure.
