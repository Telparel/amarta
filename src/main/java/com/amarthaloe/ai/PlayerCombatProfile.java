package com.amarthaloe.ai;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerCombatProfile {

    public static class Stats {
        public float meleeScore = 1.0f;
        public float rangedScore = 0.0f;
        public float fireScore = 0.0f;
        public float shieldBlocks = 0.0f;
        public long lastCombatMs = 0;

        public boolean prefersRanged() {
            return rangedScore > meleeScore * 1.2f;
        }

        public boolean prefersMelee() {
            return meleeScore >= rangedScore;
        }

        public String getDominantTrait() {
            if (fireScore > 3.0f && fireScore >= meleeScore * 0.4f) return "FIRE_PROOF";
            if (rangedScore > meleeScore) return "ARROW_PROOF";
            return "THORNS_MELEE";
        }

        public void decay() {
            long now = System.currentTimeMillis();
            if (now - lastCombatMs > 180_000) {
                meleeScore *= 0.85f;
                rangedScore *= 0.85f;
                fireScore *= 0.85f;
                shieldBlocks *= 0.85f;
                lastCombatMs = now;
            }
        }
    }

    private static final Map<UUID, Stats> PROFILES = new ConcurrentHashMap<>();

    public static Stats get(UUID playerId) {
        Stats st = PROFILES.computeIfAbsent(playerId, k -> new Stats());
        st.decay();
        return st;
    }

    public static void recordHit(UUID playerId, boolean isProjectile, boolean isFire, float damage) {
        Stats st = get(playerId);
        st.lastCombatMs = System.currentTimeMillis();
        float weight = Math.max(1.0f, damage * 0.25f);
        if (isProjectile) st.rangedScore += weight;
        else st.meleeScore += weight;
        if (isFire) st.fireScore += weight;
    }

    public static void recordShieldBlock(UUID playerId) {
        Stats st = get(playerId);
        st.lastCombatMs = System.currentTimeMillis();
        st.shieldBlocks += 1.0f;
    }
}
