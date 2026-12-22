package com.amarthaloe.hunt;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class HuntStorage extends SavedData {

    public static class HuntProfile {
        public final Map<String, Integer> materials = new LinkedHashMap<>();
        public final Map<String, Integer> elementKills = new LinkedHashMap<>();
        public int totalHunts = 0;
        public int craftsDone = 0;
        public float biggestScale = 0.0f;

        public int getMaterial(HuntElement e, HuntElement.TrophyRarity r) {
            return materials.getOrDefault(HuntElement.materialKey(e, r), 0);
        }

        public void addMaterial(HuntElement e, HuntElement.TrophyRarity r, int amount) {
            String key = HuntElement.materialKey(e, r);
            int next = Math.max(0, materials.getOrDefault(key, 0) + amount);
            if (next == 0) materials.remove(key);
            else materials.put(key, next);
        }

        public boolean consumeMaterials(HuntElement e, int common, int uncommon, int rare, int relic) {
            if (getMaterial(e, HuntElement.TrophyRarity.COMMON) < common) return false;
            if (getMaterial(e, HuntElement.TrophyRarity.UNCOMMON) < uncommon) return false;
            if (getMaterial(e, HuntElement.TrophyRarity.RARE) < rare) return false;
            if (getMaterial(e, HuntElement.TrophyRarity.RELIC) < relic) return false;

            addMaterial(e, HuntElement.TrophyRarity.COMMON, -common);
            addMaterial(e, HuntElement.TrophyRarity.UNCOMMON, -uncommon);
            addMaterial(e, HuntElement.TrophyRarity.RARE, -rare);
            addMaterial(e, HuntElement.TrophyRarity.RELIC, -relic);
            return true;
        }

        public int getElementKills(HuntElement e) {
            return elementKills.getOrDefault(e.name(), 0);
        }

        public String getRankName() {
            if (totalHunts >= 100) return "§6§lЛегенда Охоты";
            if (totalHunts >= 50)  return "§cМастер-Охотник";
            if (totalHunts >= 20)  return "§bОпытный Охотник";
            if (totalHunts >= 5)   return "§aСледопыт";
            return "§7Новичок";
        }

        public String getCrownLabel() {
            if (biggestScale >= 1.22f) return "§6★ Золотая корона (" + String.format("%.2fx", biggestScale) + ")";
            if (biggestScale >= 1.15f) return "§f☆ Серебряная корона (" + String.format("%.2fx", biggestScale) + ")";
            if (biggestScale > 0.0f)   return "§7Нет короны (" + String.format("%.2fx", biggestScale) + ")";
            return "§8Нет данных";
        }

        public CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putInt("totalHunts", totalHunts);
            t.putInt("craftsDone", craftsDone);
            t.putFloat("biggestScale", biggestScale);

            CompoundTag matTag = new CompoundTag();
            for (String k : materials.keySet()) {
                matTag.putInt(k, materials.get(k));
            }
            t.put("materials", matTag);

            CompoundTag killTag = new CompoundTag();
            for (String k : elementKills.keySet()) {
                killTag.putInt(k, elementKills.get(k));
            }
            t.put("elementKills", killTag);
            return t;
        }

        public static HuntProfile fromTag(CompoundTag t) {
            HuntProfile p = new HuntProfile();
            p.totalHunts = t.getInt("totalHunts");
            p.craftsDone = t.getInt("craftsDone");
            p.biggestScale = t.getFloat("biggestScale");

            if (t.contains("materials")) {
                CompoundTag matTag = t.getCompound("materials");
                for (String k : matTag.getAllKeys()) {
                    p.materials.put(k, matTag.getInt(k));
                }
            }
            if (t.contains("elementKills")) {
                CompoundTag killTag = t.getCompound("elementKills");
                for (String k : killTag.getAllKeys()) {
                    p.elementKills.put(k, killTag.getInt(k));
                }
            }
            return p;
        }
    }

    private final Map<String, HuntProfile> profiles = new HashMap<>();

    public HuntProfile getProfile(UUID playerId) {
        return profiles.computeIfAbsent(playerId.toString(), k -> new HuntProfile());
    }

    public void markUpdated() {
        this.setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        CompoundTag all = new CompoundTag();
        for (String uuid : profiles.keySet()) {
            all.put(uuid, profiles.get(uuid).toTag());
        }
        tag.put("profiles", all);
        return tag;
    }

    public static HuntStorage load(CompoundTag tag, HolderLookup.Provider provider) {
        HuntStorage st = new HuntStorage();
        if (tag.contains("profiles")) {
            CompoundTag all = tag.getCompound("profiles");
            for (String uuid : all.getAllKeys()) {
                st.profiles.put(uuid, HuntProfile.fromTag(all.getCompound(uuid)));
            }
        }
        return st;
    }

    public static HuntStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(HuntStorage::new, HuntStorage::load),
                "amarthaloe_hunt_data"
        );
    }
}
