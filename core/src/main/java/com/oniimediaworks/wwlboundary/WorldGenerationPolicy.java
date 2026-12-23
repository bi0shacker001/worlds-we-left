package com.oniimediaworks.wwlboundary;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Loader-neutral policy decisions; no registry loading, execution, or world writes. */
public final class WorldGenerationPolicy {
    private WorldGenerationPolicy() {}
    public enum Stage {
        TERRAIN, BIOME_ASSIGNMENT, CARVERS, ORES, STRUCTURES, VEGETATION,
        OTHER_FEATURES, ENTITY_SPAWNER
    }
    public enum Mode { DENY, REGIONAL_PLAN, CERTIFIED_NATIVE }
    public enum Presence { OPTIONAL, REQUIRED }
    public enum Verdict { DENIED, ABSENT_OPTIONAL, REGIONAL_PLAN, CERTIFIED_NATIVE, BLOCKED }
    /** Registry entries must be classified by adapter, not by namespace guesses. */
    public record Key(Stage stage, String registry, String id) {
        public Key {
            Objects.requireNonNull(stage);
            resource(registry); resource(id);
        }
        public String namespace() { return id.substring(0, id.indexOf(':')); }
    }
    /** selector: exact ID or namespace:*; exact ID deliberately overrides a namespace decision. */
    public record Rule(Stage stage, String registry, String selector, Mode mode, Presence presence) {
        public Rule {
            Objects.requireNonNull(stage); Objects.requireNonNull(mode); Objects.requireNonNull(presence);
            resource(registry);
            if (selector != null && selector.endsWith(":*"))
                namespace(selector.substring(0, selector.length()-2));
            else resource(selector);
            if (mode == Mode.DENY && presence == Presence.REQUIRED)
                throw new IllegalArgumentException("DENY cannot require presence");
        }
        boolean exact() { return !selector.endsWith(":*"); }
        boolean matches(Key key) {
            return stage == key.stage && registry.equals(key.registry)
                && (exact() ? selector.equals(key.id) : selector.equals(key.namespace()+":*"));
        }
    }
    public record Dimension(String world, String dimension, List<Rule> rules) {
        public Dimension {
            resource(world); resource(dimension);
            rules = List.copyOf(rules);
            Set<String> seen = new HashSet<>();
            for (Rule r : rules)
                if (!seen.add(r.stage+"|"+r.registry+"|"+r.selector))
                    throw new IllegalArgumentException("duplicate/conflicting rule: "+r);
        }
    }
    public record Config(int schemaVersion, List<Dimension> dimensions) {
        public Config {
            if (schemaVersion != 1) throw new IllegalArgumentException("schema version");
            dimensions = List.copyOf(dimensions);
            Set<String> seen = new HashSet<>();
            for (Dimension d : dimensions)
                if (!seen.add(d.world+"|"+d.dimension))
                    throw new IllegalArgumentException("duplicate world/dimension scope");
        }
    }
    /** A loader-specific, exact versioned certificate, not a mod-presence boolean.
     * Any allowed placement must have complete effect coverage and immutable ownership guard.
     * Terrain stages also require pre-structure deterministic virtual sampling. */
    public record Capability(Key key, String implementation, String evidenceDigest,
                             Set<Mode> modes, boolean wholeEffectGuard,
                             boolean deterministicPlanning, boolean terrainBeforeStructure) {
        public Capability {
            Objects.requireNonNull(key); resource(implementation); digest(evidenceDigest);
            modes = Set.copyOf(modes);
            if (modes.contains(Mode.DENY)) throw new IllegalArgumentException("deny capability");
        }
        boolean permits(Mode mode) {
            return modes.contains(mode) && wholeEffectGuard && deterministicPlanning
                && terrainBeforeStructure;
        }
    }
    /** Pin actual adapter registry snapshot; callbacks cannot prove their own capability. */
    public record RegistrySnapshot(String adapter, String version, String digest, Set<Key> present,
                                   Map<Key, Capability> capabilities) {
        public RegistrySnapshot {
            resource(adapter); Objects.requireNonNull(version);
            if (version.isBlank()) throw new IllegalArgumentException("version");
            WorldGenerationPolicy.digest(digest);
            present = Set.copyOf(present); capabilities = Map.copyOf(capabilities);
            for (var e: capabilities.entrySet())
                if (!present.contains(e.getKey()) || !e.getKey().equals(e.getValue().key))
                    throw new IllegalArgumentException("certificate not tied to present exact registry ID");
        }
    }
    public record Decision(Verdict verdict, String reason, Rule matched, Capability certificate) {}
    public record Validation(String policyDigest, String registryDigest, Map<Key,Decision> decisions,
                             List<String> blockers) {
        public Validation {
            decisions = Map.copyOf(decisions); blockers = List.copyOf(blockers);
        }
        public boolean ready() { return blockers.isEmpty(); }
    }
    private static Optional<Dimension> scope(Config config, String world, String dimension) {
        resource(world); resource(dimension);
        return config.dimensions.stream().filter(d -> d.world.equals(world) && d.dimension.equals(dimension)).findFirst();
    }
    private static Rule matching(Dimension scope, Key key) {
        return scope.rules.stream().filter(r -> r.matches(key))
            .max(Comparator.comparing(Rule::exact)).orElse(null);
    }
    public static Decision decide(Config config, String world, String dimension, Key key,
                                  RegistrySnapshot registry) {
        var scope = scope(config, world, dimension);
        if (scope.isEmpty()) return new Decision(Verdict.DENIED,"unconfigured-world-dimension",null,null);
        Rule rule = matching(scope.get(), key);
        if (rule == null) return new Decision(Verdict.DENIED,"default-deny",null,null);
        if (rule.mode == Mode.DENY) return new Decision(Verdict.DENIED,"explicit-exclusion",rule,null);
        if (!registry.present.contains(key))
            return new Decision(rule.presence == Presence.REQUIRED ? Verdict.BLOCKED : Verdict.ABSENT_OPTIONAL,
                rule.presence == Presence.REQUIRED ? "required-registry-id-absent" : "optional-registry-id-absent",
                rule,null);
        Capability capability = registry.capabilities.get(key);
        if (capability == null || !capability.permits(rule.mode))
            return new Decision(Verdict.BLOCKED,"allowed-but-uncertified-adapter-effect-guard-or-planning",rule,capability);
        return new Decision(rule.mode == Mode.REGIONAL_PLAN ? Verdict.REGIONAL_PLAN : Verdict.CERTIFIED_NATIVE,
            "qualified-policy-and-adapter",rule,capability);
    }
    /** Validate against one immutable scope. Missing optional exact/namespace selectors do not block.
     * A broad required selector demands at least one effectively enabled matching ID, not simply
     * a mod being installed. Present denied entries are diagnostic only. */
    public static Validation validate(Config config, String world, String dimension,
                                      RegistrySnapshot registry) {
        Map<Key,Decision> decisions = new HashMap<>();
        List<String> blockers = new ArrayList<>();
        var scope = scope(config,world,dimension);
        if (scope.isEmpty()) blockers.add("unconfigured-world-dimension:"+world+"/"+dimension);
        for (Key key : registry.present) {
            Decision d = decide(config,world,dimension,key,registry);
            decisions.put(key,d);
            if (d.verdict == Verdict.BLOCKED) blockers.add(keyText(key)+":"+d.reason);
        }
        if (scope.isPresent()) for (Rule rule: scope.get().rules) {
            if (rule.mode == Mode.DENY) continue;
            if (rule.exact()) {
                Key key = new Key(rule.stage,rule.registry,rule.selector);
                if (!registry.present.contains(key)) {
                    Decision d = decide(config,world,dimension,key,registry);
                    decisions.put(key,d);
                    if (d.verdict == Verdict.BLOCKED) blockers.add(keyText(key)+":"+d.reason);
                }
            } else if (rule.presence == Presence.REQUIRED && registry.present.stream().noneMatch(k ->
                    rule.matches(k) && rule.equals(matching(scope.get(),k)))) {
                blockers.add(rule.stage+"|"+rule.registry+"|"+rule.selector+":required-effective-namespace-empty");
            }
        }
        Collections.sort(blockers);
        return new Validation(policyDigest(config),registry.digest,decisions,blockers);
    }
    /** A declaration is pinned separately from the actual registry/certification snapshot. */
    public static String policyDigest(Config config) {
        List<String> lines = new ArrayList<>();
        lines.add("wwl-world-policy-v"+config.schemaVersion);
        for (Dimension dim : config.dimensions) {
            lines.add("scope|"+dim.world+"|"+dim.dimension);
            for (Rule r : dim.rules)
                lines.add("rule|"+dim.world+"|"+dim.dimension+"|"+r.stage+"|"+r.registry+"|"+
                    r.selector+"|"+r.mode+"|"+r.presence);
        }
        Collections.sort(lines);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(String.join("\n",lines).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    private static String keyText(Key k) { return k.stage+"|"+k.registry+"|"+k.id; }
    private static void namespace(String value) {
        if (value==null || !value.matches("[a-z0-9_.-]+")) throw new IllegalArgumentException("namespace: "+value);
    }
    private static void resource(String value) {
        if (value==null || !value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("resource: "+value);
    }
    private static void digest(String value) {
        if (value==null || !value.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("digest");
    }
}
