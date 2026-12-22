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
        public final Map<String, Integer> comboKills = new LinkedHashMap<>();
        public int totalHunts = 0;
        public int craftsDone = 0;
        public float biggestScale = 0.0f;

        public int getMaterial(HuntSpecies s, HuntElement e, HuntElement.TrophyRarity r) {
            return materials.getOrDefault(HuntElement.materialKey(s, e, r), 0);
        }

        public void addMaterial(HuntSpecies s, HuntElement e, HuntElement.TrophyRarity r, int amount) {
            String key = HuntElement.materialKey(s, e, r);
            int next = Math.max(0, materials.getOrDefault(key, 0) + amount);
            if (next == 0) materials.remove(key);
            else materials.put(key, next);
        }

        public boolean consumeMaterials(HuntSpecies s, HuntElement e, int common, int uncommon, int rare, int relic) {
            if (getMaterial(s, e, HuntElement.TrophyRarity.COMMON) < common) return false;
            if (getMaterial(s, e, HuntElement.TrophyRarity.UNCOMMON) < uncommon) return false;
            if (getMaterial(s, e, HuntElement.TrophyRarity.RARE) < rare) return false;
            if (getMaterial(s, e, HuntElement.TrophyRarity.RELIC) < relic) return false;

            addMaterial(s, e, HuntElement.TrophyRarity.COMMON, -common);
            addMaterial(s, e, HuntElement.TrophyRarity.UNCOMMON, -uncommon);
            addMaterial(s, e, HuntElement.TrophyRarity.RARE, -rare);
            addMaterial(s, e, HuntElement.TrophyRarity.RELIC, -relic);
            return true;
        }

        public void addKill(HuntSpecies s, HuntElement e) {
            String key = HuntElement.comboKey(s, e);
            comboKills.put(key, comboKills.getOrDefault(key, 0) + 1);
            totalHunts++;
        }

        public int getComboKills(HuntSpecies s, HuntElement e) {
            return comboKills.getOrDefault(HuntElement.comboKey(s, e), 0);
        }

        public int getSpeciesKills(HuntSpecies s) {
            int sum = 0;
            for (HuntElement e : HuntElement.values()) {
                sum += getComboKills(s, e);
            }
            return sum;
        }

        public int getElementKills(HuntElement e) {
            int sum = 0;
            for (HuntSpecies s : HuntSpecies.values()) {
                sum += getComboKills(s, e);
            }
            return sum;
        }

        public String getRankName() {
            if (totalHunts >= 150) return "§6§lЛегенда Охоты";
            if (totalHunts >= 75)  return "§cМастер-Охотник";
            if (totalHunts >= 30)  return "§bОпытный Охотник";
            if (totalHunts >= 10)  return "§aСледопыт";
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
            for (String k : comboKills.keySet()) {
                killTag.putInt(k, comboKills.get(k));
            }
            t.put("comboKills", killTag);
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
            if (t.contains("comboKills")) {
                CompoundTag killTag = t.getCompound("comboKills");
                for (String k : killTag.getAllKeys()) {
                    p.comboKills.put(k, killTag.getInt(k));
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
