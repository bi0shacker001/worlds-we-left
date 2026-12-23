# RC8 implementation / synthetic public CI
This is the bounded RC8 native direct-writer source plus frozen portable reader
and core dependencies, not the exact private Firstlight plan. The public probe
substitutes its compile-time source, aggregate and donor fixture digests with
a generated synthetic source. All geometry is synthetic flat public seed 42,
two city chunks (empty and loot single chests), one shoreline and one apron,
with 166 synthetic guard chunks. It contains no private world save, seed,
donor, layout, generated plan, credentials or private binaries. The deployed
private candidate requires separately approved exact inputs and cold audit.
This workflow does not access them. No binaries/worlds/artifacts uploaded;
compilation and ephemeral test data remain on runner only.

CI uses exact Paper 1.21.1-133 launcher and patched server SHA256, ECJ 3.38.0
and Gson 2.10.1 pinned byte hashes and Java 21. Paperclip patch-only uses
official Paper distribution and its embedded pinned libraries/checksums.
If the legacy build is no longer served by Paper's official host, CI fails
rather than using a newer build or unverified mirror. See
https://docs.papermc.io/misc/downloads-service/ and
https://github.com/PaperMC/Paperclip for source distribution details.

Pure tests cover policy, regional candidate selection, receipt ledger and
portable bundle/typed chest reader. The native smoke exercises the same
bounded direct-writer implementation on Paper, checks actual FULL semantic
digests and journal COMMITTED checksums after clean stop. This is not the
independent cold block/biome/NBT re-read, reversed native order or open wild
feature guard. Neither private plan generation nor production runtime
qualification is claimed. Native smoke must fail closed on error.
All compilation/runtime verification happens on GitHub-hosted CI only.
