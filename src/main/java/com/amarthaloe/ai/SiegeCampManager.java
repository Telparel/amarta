package com.amarthaloe.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class SiegeCampManager {

    public record BlueprintBlock(BlockPos pos, BlockState state, boolean isSpawner) {}

    public static class CampInstance {
        public final BlockPos center;
        public final boolean underground;
        public int stage = 1; // 1: Лагерь/Землянка, 2: Крепость/Бункер, 3: Башня/Укрепбункер, 4: Цитадель
        public final Queue<BlueprintBlock> buildQueue = new ArrayDeque<>();
        public long lastUpgradeTick;

        public CampInstance(BlockPos center, boolean underground, long gameTime) {
            this.center = center.immutable();
            this.underground = underground;
            this.lastUpgradeTick = gameTime;
        }
    }

    private static final Map<ResourceKey<Level>, List<CampInstance>> CAMPS = new ConcurrentHashMap<>();

    public static void tick(net.minecraft.server.MinecraftServer server) {
        for (ServerLevel sl : server.getAllLevels()) {
            List<CampInstance> dimCamps = CAMPS.computeIfAbsent(sl.dimension(), k -> new ArrayList<>());

            // 1. Попытка основать новый лагерь/бункер (раз в ~10 сек)
            if (sl.getGameTime() % 200 == 0) {
                tryFoundNewCamp(sl, dimCamps);
            }

            // 2. Пошаговое строительство и апгрейд существующих лагерей (раз в 1.5 сек)
            if (sl.getGameTime() % 30 == 0) {
                tickExistingCamps(sl, dimCamps);
            }
        }
    }

    private static void tryFoundNewCamp(ServerLevel sl, List<CampInstance> dimCamps) {
        for (ServerPlayer sp : sl.players()) {
            if (sp.isCreative() || sp.isSpectator()) continue;

            // Ищем группы мобов в радиусе 25..70 блоков от игрока
            List<Monster> nearby = sl.getEntitiesOfClass(Monster.class, sp.getBoundingBox().inflate(70.0),
                    m -> AdaptiveAiEvents.isEligibleVanillaMob(m) && m.distanceTo(sp) > 22.0);
            if (nearby.size() < 4) continue;

            Monster leader = nearby.get(0);
            BlockPos candidate = leader.blockPosition();

            // Проверка: не ближе 50 блоков к точке спавна мира и точке возрождения любого игрока
            if (isTooCloseToSpawn(sl, candidate, 50.0)) continue;

            // Проверка: не ближе 50 блоков к любому существующему лагерю
            boolean nearOtherCamp = false;
            for (CampInstance c : dimCamps) {
                if (c.center.distSqr(candidate) < 50.0 * 50.0) {
                    nearOtherCamp = true;
                    break;
                }
            }
            if (nearOtherCamp) continue;

            // Проверяем, под землей моб или на поверхности
            boolean underground = !sl.canSeeSky(candidate.above());
            BlockPos basePos = underground
                    ? candidate
                    : new BlockPos(candidate.getX(), sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, candidate.getX(), candidate.getZ()), candidate.getZ());

            leader.getPersistentData().putBoolean(AdaptiveAiEvents.TAG_LEADER, true);
            if (!NemesisManager.isNemesis(leader)) {
                leader.setCustomName(net.minecraft.network.chat.Component.literal("§6⚑ Вожак отряда"));
                leader.setCustomNameVisible(true);
            }

            CampInstance camp = new CampInstance(basePos, underground, sl.getGameTime());
            enqueueStageBlueprint(sl, camp, 1);
            dimCamps.add(camp);
            break; // Не более 1 нового лагеря за тик проверки
        }
    }

    private static boolean isTooCloseToSpawn(ServerLevel sl, BlockPos pos, double minDist) {
        double minSq = minDist * minDist;
        if (sl.getSharedSpawnPos().distSqr(pos) < minSq) return true;
        for (ServerPlayer sp : sl.players()) {
            BlockPos home = sp.getRespawnPosition();
            if (home != null && sl.dimension().equals(sp.getRespawnDimension()) && home.distSqr(pos) < minSq) {
                return true;
            }
        }
        return false;
    }

    private static void tickExistingCamps(ServerLevel sl, List<CampInstance> dimCamps) {
        for (CampInstance camp : dimCamps) {
            if (!sl.isLoaded(camp.center)) continue;

            // Ищем живых монстров-строителей рядом с лагерем
            List<Monster> builders = sl.getEntitiesOfClass(Monster.class, new AABB(camp.center).inflate(20.0),
                    AdaptiveAiEvents::isEligibleVanillaMob);
            if (builders.isEmpty()) continue;

            // Если очередь пуста — проверяем, пора ли переходить на следующую стадию
            if (camp.buildQueue.isEmpty()) {
                if (camp.stage < 4 && builders.size() >= 3 && (sl.getGameTime() - camp.lastUpgradeTick) > 2400L) {
                    camp.stage++;
                    camp.lastUpgradeTick = sl.getGameTime();
                    enqueueStageBlueprint(sl, camp, camp.stage);
                }
                continue;
            }

            // Берем следующий блок и поручаем ближайшему мобу поставить его вручную
            BlueprintBlock next = camp.buildQueue.peek();
            Monster worker = builders.get(sl.random.nextInt(builders.size()));

            // Моб подходит к точке строительства, если далеко
            if (worker.blockPosition().distSqr(next.pos()) > 16.0) {
                worker.getNavigation().moveTo(next.pos().getX() + 0.5, next.pos().getY(), next.pos().getZ() + 0.5, 1.15);
            }

            // Вырубаем мешающее дерево (бревна/листву), если оно на месте блока
            BlockState current = sl.getBlockState(next.pos());
            if (current.is(BlockTags.LOGS) || current.is(BlockTags.LEAVES)) {
                worker.swing(InteractionHand.MAIN_HAND);
                sl.destroyBlock(next.pos(), false);
                return;
            }

            // Ставим блок по одному
            camp.buildQueue.poll();
            if (next.isSpawner()) {
                sl.setBlockAndUpdate(next.pos(), Blocks.SPAWNER.defaultBlockState());
                if (sl.getBlockEntity(next.pos()) instanceof SpawnerBlockEntity spawner) {
                    EntityType<?> type = sl.random.nextBoolean() ? EntityType.ZOMBIE : EntityType.SKELETON;
                    spawner.setEntityId(type, sl.random);
                }
                sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, next.pos().getX() + 0.5, next.pos().getY() + 1.0, next.pos().getZ() + 0.5, 15, 0.3, 0.3, 0.3, 0.03);
            } else if (current.isAir() || current.canBeReplaced() || (camp.underground && next.state().isAir())) {
                worker.swing(InteractionHand.MAIN_HAND);
                sl.setBlockAndUpdate(next.pos(), next.state());
                if (!next.state().isAir()) {
                    sl.playSound(null, next.pos(), SoundEvents.STONE_PLACE, SoundSource.HOSTILE, 0.6f, 0.9f);
                }
            }
        }
    }

    private static void enqueueStageBlueprint(ServerLevel sl, CampInstance camp, int stage) {
        BlockPos b = camp.center;
        if (camp.underground) {
            enqueueBunkerStage(camp, b, stage);
        } else {
            enqueueSurfaceStage(sl, camp, b, stage);
        }
    }

    // --- НАЗЕМНАЯ ПРОГРЕССИЯ: 1. Лагерь -> 2. Крепость -> 3. Башня -> 4. Цитадель ---
    private static void enqueueSurfaceStage(ServerLevel sl, CampInstance camp, BlockPos base, int stage) {
        if (stage == 1) {
            camp.buildQueue.add(new BlueprintBlock(base, Blocks.CAMPFIRE.defaultBlockState(), false));
            int[][] corners = {{2, 2}, {2, -2}, {-2, 2}, {-2, -2}};
            for (int[] c : corners) {
                BlockPos p = surfaceAt(sl, base.getX() + c[0], base.getZ() + c[1]);
                camp.buildQueue.add(new BlueprintBlock(p, Blocks.COBBLESTONE.defaultBlockState(), false));
                camp.buildQueue.add(new BlueprintBlock(p.above(), Blocks.OAK_FENCE.defaultBlockState(), false));
            }
        } else if (stage == 2) {
            // Крепость: каменные стены 5x5 с проходами
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.abs(dx) != 2 && Math.abs(dz) != 2) continue;
                    if (dx == 0 || dz == 0) continue;
                    BlockPos p = surfaceAt(sl, base.getX() + dx, base.getZ() + dz);
                    camp.buildQueue.add(new BlueprintBlock(p, Blocks.COBBLESTONE.defaultBlockState(), false));
                    camp.buildQueue.add(new BlueprintBlock(p.above(), Blocks.COBBLESTONE.defaultBlockState(), false));
                }
            }
        } else if (stage == 3) {
            // Башня: дозорная башня в углу + внешний периметр 7x7
            BlockPos towerBase = surfaceAt(sl, base.getX() + 3, base.getZ() + 3);
            for (int y = 0; y < 5; y++) {
                camp.buildQueue.add(new BlueprintBlock(towerBase.above(y), Blocks.STONE_BRICKS.defaultBlockState(), false));
                camp.buildQueue.add(new BlueprintBlock(towerBase.offset(-1, y, 0), Blocks.COBBLESTONE.defaultBlockState(), false));
                camp.buildQueue.add(new BlueprintBlock(towerBase.offset(0, y, -1), Blocks.COBBLESTONE.defaultBlockState(), false));
            }
            camp.buildQueue.add(new BlueprintBlock(towerBase.above(5), Blocks.TORCH.defaultBlockState(), false));
        } else if (stage == 4) {
            // Цитадель: усиленные стены 7x7 + Спавнер в центре
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (Math.abs(dx) != 3 && Math.abs(dz) != 3) continue;
                    if (Math.abs(dx) <= 1 && Math.abs(dz) == 3) continue;
                    if (Math.abs(dz) <= 1 && Math.abs(dx) == 3) continue;
                    BlockPos p = surfaceAt(sl, base.getX() + dx, base.getZ() + dz);
                    camp.buildQueue.add(new BlueprintBlock(p, Blocks.MOSSY_COBBLESTONE.defaultBlockState(), false));
                    camp.buildQueue.add(new BlueprintBlock(p.above(), Blocks.STONE_BRICKS.defaultBlockState(), false));
                    camp.buildQueue.add(new BlueprintBlock(p.above(2), Blocks.COBBLESTONE_WALL.defaultBlockState(), false));
                }
            }
            camp.buildQueue.add(new BlueprintBlock(base.offset(1, 0, 0), Blocks.SPAWNER.defaultBlockState(), true));
        }
    }

    // --- ПОДЗЕМНАЯ ПРОГРЕССИЯ: 1. Землянка -> 2. Бункер -> 3. Укреплённый бункер -> 4. Подземная цитадель ---
    private static void enqueueBunkerStage(CampInstance camp, BlockPos base, int stage) {
        if (stage == 1) {
            // Расчистка небольшой комнаты 3x3x3 и укрепление углов
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dy = 0; dy <= 2; dy++) {
                        camp.buildQueue.add(new BlueprintBlock(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), false));
                    }
                }
            }
            camp.buildQueue.add(new BlueprintBlock(base.offset(1, 0, 1), Blocks.COBBLESTONE.defaultBlockState(), false));
        } else if (stage == 2) {
            // Каменные стены бункера 5x5
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.abs(dx) != 2 && Math.abs(dz) != 2) continue;
                    if (dx == 0 || dz == 0) continue;
                    camp.buildQueue.add(new BlueprintBlock(base.offset(dx, 0, dz), Blocks.COBBLED_DEEPSLATE.defaultBlockState(), false));
                    camp.buildQueue.add(new BlueprintBlock(base.offset(dx, 1, dz), Blocks.COBBLED_DEEPSLATE.defaultBlockState(), false));
                }
            }
        } else if (stage == 3) {
            // Укрепление потолка и бойницы из железных решеток
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    camp.buildQueue.add(new BlueprintBlock(base.offset(dx, 3, dz), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), false));
                }
            }
            camp.buildQueue.add(new BlueprintBlock(base.offset(2, 1, 0), Blocks.IRON_BARS.defaultBlockState(), false));
            camp.buildQueue.add(new BlueprintBlock(base.offset(-2, 1, 0), Blocks.IRON_BARS.defaultBlockState(), false));
        } else if (stage == 4) {
            // Подземная цитадель: спавнер
            camp.buildQueue.add(new BlueprintBlock(base, Blocks.SPAWNER.defaultBlockState(), true));
        }
    }

    private static BlockPos surfaceAt(ServerLevel sl, int x, int z) {
        int y = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return new BlockPos(x, y, z);
    }
}
