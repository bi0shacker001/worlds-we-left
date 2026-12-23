package com.oniimediaworks.firstlightworld;
import com.google.gson.*;

public record LifecyclePolicy(boolean enabled,String mode,boolean protectedCity,
                              boolean preservePlayerInventory,Integer rolloverSeconds,int rulesVersion) {
    public LifecyclePolicy {
        CycleMode.parse(mode);
        if(rulesVersion!=1||rolloverSeconds!=null&&rolloverSeconds<=0)
            throw new IllegalArgumentException("unsupported lifecycle policy");
    }
    public static LifecyclePolicy parse(JsonObject rules) {
        JsonObject a=rules.getAsJsonObject("lifecycle");
        if(a==null)throw new IllegalArgumentException("explicit lifecycle policy required");
        return new LifecyclePolicy(a.get("enabled").getAsBoolean(),a.get("mode").getAsString(),
            a.get("protected_city").getAsBoolean(),a.get("preserve_player_inventory").getAsBoolean(),
            a.get("rollover_seconds").isJsonNull()?null:a.get("rollover_seconds").getAsBigDecimal().intValueExact(),
            a.get("rules_version").getAsBigDecimal().intValueExact());
    }
    public boolean randomIncludes(long seed,long salt,long chunkKey,int percent){
        if(percent<0||percent>100)throw new IllegalArgumentException("percent outside 0..100");
        return CycleMode.parse(mode).includes(seed,salt,chunkKey,percent);
    }
    /** The separately implemented platform adapter owns destructive scheduling/reset semantics. */
    public interface Adapter {
        boolean supports(LifecyclePolicy policy);
        void bind(WorldManifest manifest,java.util.UUID worldUid);
    }
    public void requirePaperSafe(){
        if(enabled)throw new IllegalArgumentException("Cycles lifecycle activated in manifest, but unsupported in this Paper build; use an explicitly qualified NeoForge adapter");
    }
}
