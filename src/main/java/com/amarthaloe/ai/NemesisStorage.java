package com.amarthaloe.ai;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public class NemesisStorage extends SavedData {

    public static class NemesisRecord {
        public String id = UUID.randomUUID().toString().substring(0, 8);
        public String entityTypeId = "minecraft:zombie";
        public String name = "Мрачный Охотник";
        public String targetPlayerUuid = "";
        public int level = 1;
        public final Set<String> traits = new LinkedHashSet<>();
        public CompoundTag gearTag = new CompoundTag();
        public long nextAmbushTick = 0;

        public CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            t.putString("id", id);
            t.putString("type", entityTypeId);
            t.putString("name", name);
            t.putString("target", targetPlayerUuid);
            t.putInt("level", level);
            t.putString("traits", String.join(",", traits));
            t.put("gear", gearTag.copy());
            t.putLong("ambushTick", nextAmbushTick);
            return t;
        }

        public static NemesisRecord fromTag(CompoundTag t) {
            NemesisRecord r = new NemesisRecord();
            r.id = t.getString("id");
            r.entityTypeId = t.getString("type");
            r.name = t.getString("name");
            r.targetPlayerUuid = t.getString("target");
            r.level = Math.max(1, t.getInt("level"));
            String tr = t.getString("traits");
            if (!tr.isEmpty()) r.traits.addAll(Arrays.asList(tr.split(",")));
            if (t.contains("gear")) r.gearTag = t.getCompound("gear").copy();
            r.nextAmbushTick = t.getLong("ambushTick");
            return r;
        }
    }

    private final Map<String, NemesisRecord> lurkingNemeses = new LinkedHashMap<>();

    public void saveLurking(NemesisRecord rec) {
        lurkingNemeses.put(rec.id, rec);
        this.setDirty();
    }

    public NemesisRecord popReadyAmbush(String playerUuid, long currentGameTime) {
        for (Iterator> it = lurkingNemeses.entrySet().iterator(); it.hasNext(); ) {
            NemesisRecord rec = it.next().getValue();
            if (rec.targetPlayerUuid.equals(playerUuid) && currentGameTime >= rec.nextAmbushTick) {
                it.remove();
                this.setDirty();
                return rec;
            }
        }
        return null;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (NemesisRecord rec : lurkingNemeses.values()) {
            list.add(rec.toTag());
        }
        tag.put("nemeses", list);
        return tag;
    }

    public static NemesisStorage load(CompoundTag tag, HolderLookup.Provider provider) {
        NemesisStorage st = new NemesisStorage();
        if (tag.contains("nemeses", Tag.TAG_LIST)) {
            ListTag list = tag.getList("nemeses", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                NemesisRecord rec = NemesisRecord.fromTag(list.getCompound(i));
                st.lurkingNemeses.put(rec.id, rec);
            }
        }
        return st;
    }

    public static NemesisStorage get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(NemesisStorage::new, NemesisStorage::load),
                "amarthaloe_nemesis_data"
        );
    }
}
