package dev.understudy.dues;

import static dev.understudy.dues.TaskGenerator.Twist.*;

import dev.understudy.data.Danger;
import dev.understudy.director.Director;
import dev.understudy.director.Stagecraft;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.stats.*;
import net.minecraft.tags.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Snapshot on assignment, never a per-tick terrain or recipe scan. Only read loaded chunks. */
final class DuesContext {
    private final Director director;
    private final ServerPlayer player;
    private final DuesData data;
    private final Map<String, TaskGenerator.Opportunity> options = new LinkedHashMap<>();
    private final Set<Block> stations = new HashSet<>();
    private ServerLevel level;
    private BlockPos origin;
    private boolean water, cave;
    private boolean newRecipe;
    private final Set<Long> sampled = new HashSet<>();

    static Collection<TaskGenerator.Opportunity> read(Director d, ServerPlayer p, boolean allowSocial) {
        DuesContext c = new DuesContext(d, p);
        if (p.level().dimension() == Level.NETHER
                && !c.data.of(p.getUUID()).portals.containsKey(Level.NETHER.identifier().toString())) return List.of();
        c.survey(p.level(), p.blockPosition());
        c.recipes();
        if (allowSocial) c.social();
        // A used portal is evidence of access. Only offer remote terrain we can still verify.
        var ledger = c.data.of(p.getUUID());
        for (ServerLevel other : d.server().getAllLevels()) {
            Long at = ledger.portals.get(other.dimension().identifier().toString());
            if (at != null && other != c.player.level() && other.hasChunkAt(BlockPos.of(at)))
                c.survey(other, BlockPos.of(at));
        }
        return c.options.values();
    }
    private DuesContext(Director d, ServerPlayer p) {
        director = d;
        player = p;
        data = d.data().dues;
    }
    private boolean has(Item item) {
        return player.getInventory().countItem(item) > 0;
    }
    static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }
    static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }
    static String id(EntityType<?> type) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
    }

    private void add(String action, String target, String label, BlockPos pos, int cap, double rate) {
        if (cap <= 0)
            return;
        EnumSet<TaskGenerator.Twist> twists = EnumSet.of(ANY, DARK, BARE, LIFE, FAST);
        boolean social = target.startsWith("friend/");
        if (!social)
            twists.addAll(EnumSet.of(ALONE, UNSEEN));
        if (level.dimension() == Level.OVERWORLD) {
            twists.addAll(EnumSet.of(NIGHT, AWAKE));
            if (level.isBrightOutside())
                twists.add(DAY);
            if (level.isRainingAt(pos))
                twists.add(RAIN);
        }
        if (cave && action.equals("mine") && !level.canSeeSky(pos))
            twists.add(BELOW);
        if (!social && level == player.level()
            && !player.level()
                .getEntitiesOfClass(dev.understudy.entity.UnderstudyEntity.class, player.getBoundingBox().inflate(32),
                    e -> e.isVisibleTo(player))
                .isEmpty())
            twists.add(WATCH);
        if (action.equals("collect")
            && player.getInventory().contains(dev.understudy.Mc::woodenTool))
            twists.add(WOOD);
        if (action.equals("survive") || social)
            twists = EnumSet.of(ANY, LIFE, DARK, FAST);
        double played = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 1200.0;
        Stat<?> stat = switch (action) {
            case "mine", "collect", "harvest" ->
                Stats.BLOCK_MINED.get(BuiltInRegistries.BLOCK.getValue(Identifier.parse(target)));
            case "craft", "cook", "smelt" ->
                Stats.ITEM_CRAFTED.get(BuiltInRegistries.ITEM.getValue(Identifier.parse(target)));
            case "kill" -> Stats.ENTITY_KILLED.get(BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(target)));
            default -> null;
        };
        rate = TaskGenerator.rate(rate, stat == null ? 0 : player.getStats().getValue(stat), played);
        String milestone = switch (action) {
            case "fish" -> "husbandry/fishy";
            case "tame" -> "husbandry/tame_an_animal";
            case "breed" -> "husbandry/breed_an_animal";
            case "trade" -> "adventure/trade";
            case "brew" -> "nether/brew_potion";
            case "enchant" -> "story/enchant_item";
            case "kill" -> "adventure/kill_a_mob";
            default -> "";
        };
        var adv = milestone.isEmpty()
            ? null
            : director.server().getAdvancements().get(Identifier.withDefaultNamespace(milestone));
        boolean fresh = newRecipe || adv != null && !player.getAdvancements().getOrStartProgress(adv).isDone();
        boolean combat = action.equals("kill") || action.equals("lure");
        boolean fitsStory = social && DebtRules.stage(data.of(player.getUUID()).debt) >= 2
            || combat && director.stage() == dev.understudy.data.Season.Stage.DANGEROUS;
        boolean shared = data.players.values().stream().anyMatch(l -> l.task != null && l.task.action().equals(action));
        int score = TaskGenerator.affinity(fresh, fitsStory, shared, player.getArmorValue(), combat);
        if (social) {
            var partner = data.players.get(UUID.fromString(target.substring("friend/".length())));
            if (partner != null && partner.presentAtDawn == data.dawn) score++;
            var online = director.server().getPlayerList().getPlayer(UUID.fromString(target.substring("friend/".length())));
            if (online != null && net.minecraft.util.Util.getMillis() - online.getLastActionTime() < 180_000) score++;
        }
        String dim = level.dimension().identifier().toString();
        options.putIfAbsent(action + target,
            new TaskGenerator.Opportunity(
                action, target, label, dim, pos.asLong(), Math.min(cap, 256), rate, score, twists));
    }
    private void survey(ServerLevel world, BlockPos center) {
        level = world;
        origin = center;
        water = false;
        cave = false;
        stations.clear();
        sampled.clear();
        Map<Block, Integer> counts = new HashMap<>();
        Map<Block, BlockPos> first = new HashMap<>();
        Map<String, BlockPos> biomes = new HashMap<>();
        for (int x = -192; x <= 192; x += 16)
            for (int z = -192; z <= 192; z += 16) {
                BlockPos column = center.offset(x, 0, z);
                if (x * x + z * z > 40000 || !world.hasChunkAt(column))
                    continue;
                int top = world.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
                BlockPos surface = new BlockPos(column.getX(), top, column.getZ());
                if (world.dimension() != Level.NETHER) {
                    sample(surface.below(), counts, first);
                    sample(surface.below(2), counts, first);
                    world.getBiome(surface).unwrapKey().ifPresent(
                        k -> biomes.putIfAbsent(k.identifier().toString(), surface));
                }
                for (int dy = -6; dy <= 6; dy++) sample(column.above(dy), counts, first);
            }
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-7, -4, -7), center.offset(7, 5, 7)))
            sample(pos, counts, first);
        for (var entry : counts.entrySet()) {
            Block block = entry.getKey();
            BlockPos at = first.get(block);
            BlockState state = level.getBlockState(at);
            boolean logs = state.is(BlockTags.LOGS);
            String action = logs ? "collect" : block instanceof CropBlock ? "harvest" : "mine";
            add(action, id(block),
                (logs                                ? "Chop"
                        : block instanceof CropBlock ? "Harvest"
                                                     : "Mine")
                    + " {n} × " + block.getName().getString(),
                at, entry.getValue(), logs ? 1.6 : 3);
        }
        for (var e : biomes.entrySet())
            if (e.getValue().distSqr(center) >= 48 * 48)
                add("explore", e.getKey(),
                    "Visit " + e.getKey().split(":")[1].replace('_', ' ') + " near " + coords(e.getValue()),
                    e.getValue(), 1, 1);
        for (int step : new int[] {-96, 96}) {
            BlockPos at = center.offset(step, 0, step);
            if (!world.hasChunkAt(at) || world.dimension() == Level.NETHER)
                continue;
            at = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
            if (!world.getFluidState(at.below()).isEmpty() || !world.getWorldBorder().isWithinBounds(at))
                continue;
            add("reach", "place/" + at.asLong(), "Reach the landmark at " + coords(at), at, 1, 1);
        }
        if (world.dimension() == Level.OVERWORLD)
            add("survive", "outdoors", "Spend {n} seconds outdoors at night", center, 600, 30);
        if (cave)
            add("survive", "underground", "Spend {n} seconds underground", center, 900, 40);
        if (water && has(Items.FISHING_ROD))
            add("fish", "fish", "Catch {n} fish with a rod", center, 36, 1.2);
        mobs();
        if (level.dimension() == Level.NETHER
            && level.structureManager()
                .getStructureWithPieceAt(center,
                    holder -> holder.is(net.minecraft.world.level.levelgen.structure.BuiltinStructures.FORTRESS))
                .isValid())
            add("reach", "fortress", "Return to the fortress at " + coords(center), center, 1, 1);
    }
    private void sample(BlockPos p, Map<Block, Integer> counts, Map<Block, BlockPos> first) {
        if (!level.hasChunkAt(p) || !sampled.add(p.asLong()))
            return;
        BlockState state = level.getBlockState(p);
        if (state.isAir()) {
            if (p.getY() < origin.getY() && !level.canSeeSky(p) && level.getBlockState(p.below()).isSolid())
                cave = true;
            return;
        }
        Block b = state.getBlock();
        stations.add(b);
        if (state.getFluidState().is(FluidTags.WATER))
            water = true;
        if (b instanceof CropBlock crop && !crop.isMaxAge(state))
            return;
        if (!(b instanceof CropBlock || state.is(BlockTags.LOGS) || state.is(BlockTags.SUBSTRATE_OVERWORLD)
                || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.MINEABLE_WITH_PICKAXE) && id(b).contains("ore")))
            return;
        if (state.requiresCorrectToolForDrops() && !player.getInventory().contains(s -> s.isCorrectToolForDrops(state)))
            return;
        if (!state.is(BlockTags.SUBSTRATE_OVERWORLD) && !state.is(BlockTags.LOGS) && !(b instanceof CropBlock)
            && Arrays.stream(Direction.values()).map(p::relative)
                .noneMatch(adjacent -> level.hasChunkAt(adjacent) && level.getBlockState(adjacent).isAir()))
            return;
        counts.merge(b, 1, Integer::sum);
        first.putIfAbsent(b, p.immutable());
    }
    private void mobs() {
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class, new AABB(origin).inflate(192),
            m -> m.isAlive() && !m.hasCustomName() && !(m instanceof TamableAnimal t && t.isTame()));
        Map<EntityType<?>, Integer> animals = new HashMap<>();
        for (Mob m : nearby) {
            String name = m.getType().getDescription().getString();
            if (m instanceof Animal || m instanceof Enemy)
                animals.merge(m.getType(), 1, Integer::sum);
            if (m instanceof Animal a && !a.isBaby()
                && player.getInventory().getNonEquipmentItems().stream().filter(a::isFood).mapToInt(ItemStack::getCount).sum() >= 2
                && nearby.stream().anyMatch(o -> o != m && o.getType() == m.getType() && !o.isBaby()))
                add("breed", id(m.getType()), "Breed a pair of " + name, m.blockPosition(), 1, 1);
            if (m instanceof Cat && (has(Items.COD) || has(Items.SALMON)) || m instanceof Wolf && has(Items.BONE))
                add("tame", id(m.getType()), "Tame a " + name, m.blockPosition(), 1, 1);
            if (m instanceof Sheep s && s.readyForShearing() && has(Items.SHEARS))
                add("shear", "sheep", "Shear a sheep", m.blockPosition(), 1, 1);
            if (m instanceof Cow && !m.isBaby() && has(Items.BUCKET))
                add("milk", "cow", "Milk a cow", m.blockPosition(), 1, 1);
            if (m instanceof net.minecraft.world.entity.animal.equine.AbstractHorse h && h.isSaddled())
                add("ride", id(m.getType()), "Ride a " + name + " for {n} seconds", m.blockPosition(), 600, 25);
            if (m instanceof Villager v
                && v.getOffers().stream().anyMatch(
                    o -> !o.isOutOfStock() && hasCost(o.getCostA()) && hasCost(o.getCostB())))
                add("trade", "villager", "Complete a trade with a villager", m.blockPosition(), 1, 1);
            if (m instanceof net.minecraft.world.entity.monster.piglin.Piglin && !m.isBaby() && has(Items.GOLD_INGOT))
                add("barter", "piglin", "Hand a gold ingot to an adult piglin", m.blockPosition(), 1, 1);
        }
        animals.forEach(
            (type, count)
                -> add("kill", id(type), "Defeat {n} × " + type.getDescription().getString(), origin, count, 0.4));
    }
    private boolean hasCost(ItemStack cost) {
        return cost.isEmpty() || player.getInventory().countItem(cost.getItem()) >= cost.getCount();
    }
    /** Whether the 2×2 grid in the inventory can make it (what 1.21.1 called canCraftInDimensions(2, 2)). */
    private static boolean fitsInventoryGrid(Recipe<?> r) {
        if (r instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped)
            return shaped.getWidth() <= 2 && shaped.getHeight() <= 2;
        return r.placementInfo().ingredients().size() <= 4;
    }
    private void recipes() {
        var bag = new net.minecraft.world.entity.player.StackedItemContents();
        player.getInventory().getNonEquipmentItems().forEach(bag::accountSimpleStack);
        boolean table = has(Items.CRAFTING_TABLE) || stations.contains(Blocks.CRAFTING_TABLE);
        boolean furnace = has(Items.FURNACE) || stations.contains(Blocks.FURNACE);
        boolean fuel = player.getInventory().contains(level.fuelValues()::isFuel);
        var displayContext = net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(level);
        for (var holder : level.recipeAccess().getRecipes()) {
            Recipe<?> r = holder.value();
            if (r.isSpecial() || r.placementInfo().isImpossibleToPlace() || r.placementInfo().ingredients().isEmpty()
                    || r.display().isEmpty())
                continue;
            boolean craft = r.getType() == RecipeType.CRAFTING;
            if (craft ? !table && !fitsInventoryGrid(r)
                      : r.getType() != RecipeType.SMELTING || !furnace || !fuel)
                continue;
            ItemStack out = r.display().getFirst().result().resolveForFirstStack(displayContext);
            if (out.isEmpty())
                continue;
            int available = bag.getBiggestCraftableStack(r, 64, null) * out.getCount();
            if (available == 0)
                continue;
            boolean food = out.has(DataComponents.FOOD);
            String action = craft ? "craft" : food ? "cook" : "smelt";
            var advancement = director.server().getAdvancements().get(Identifier.withDefaultNamespace("recipes/"
                + (r instanceof CraftingRecipe cr ? cr.category().getSerializedName() : "misc") + "/"
                + holder.id().identifier().getPath()));
            newRecipe = advancement != null && !player.getAdvancements().getOrStartProgress(advancement).isDone();
            add(action, id(out.getItem()),
                (craft         ? "Craft"
                        : food ? "Cook"
                               : "Smelt")
                    + " {n} × " + out.getHoverName().getString(),
                origin, available, 1);
            newRecipe = false;
        }
        if ((stations.contains(Blocks.ENCHANTING_TABLE) || has(Items.ENCHANTING_TABLE)) && has(Items.LAPIS_LAZULI)
            && player.experienceLevel >= 1 && player.getInventory().contains(ItemStack::isEnchantable))
            add("enchant", "enchant", "Enchant an item at a table", origin, 1, 1);
        if ((stations.contains(Blocks.BREWING_STAND) || has(Items.BREWING_STAND)) && has(Items.BLAZE_POWDER)) {
            var brewing = level.potionBrewing();
            for (ItemStack potion : player.getInventory().getNonEquipmentItems())
                for (ItemStack ingredient : player.getInventory().getNonEquipmentItems()) {
                    if (!potion.is(Items.POTION) || !brewing.hasMix(potion, ingredient))
                        continue;
                    var result = brewing.mix(ingredient, potion);
                    var contents = result.get(DataComponents.POTION_CONTENTS);
                    if (contents != null)
                        contents.potion()
                            .flatMap(h -> h.unwrapKey())
                            .ifPresent(k
                                -> add("brew", k.identifier().toString(), "Brew " + result.getHoverName().getString(),
                                    origin, 1, 1));
                }
        }
        if (has(Items.MAP))
            add("map", "map", "Start a fresh map and survey {n} different map squares", origin, 80, 4);
        if (stations.contains(Blocks.FARMLAND))
            for (ItemStack s : player.getInventory().getNonEquipmentItems())
                if (s.getItem() instanceof BlockItem b && b.getBlock() instanceof CropBlock)
                    add("plant", id(b.getBlock()), "Plant {n} × " + s.getHoverName().getString(), origin, s.getCount(),
                        1.2);
    }
    private void social() {
        for (ServerPlayer friend : level.players()) {
            var member = director.data().cast.get(friend.getUUID());
            if (friend == player || !Stagecraft.vulnerable(friend) || friend.hasDisconnected()
                || member == null || !member.isCast()
                || data.victims.getOrDefault(friend.getUUID(), -1L) == data.dawn
                || data.players.values().stream().anyMatch(
                    l -> l.task != null && l.task.target().equals("friend/" + friend.getUUID())))
                continue;
            String target = "friend/" + friend.getUUID(), name = friend.getGameProfile().name();
            for (var o : List.copyOf(options.values()))
                if (o.action().equals("reach")) {
                    BlockPos at = BlockPos.of(o.place());
                    add("follow", target, "Get " + name + " to follow you to " + coords(at), at, 1, 1);
                    add("trick", target, "Draw " + name + " to " + coords(at) + " and slip out of sight", at, 1, 1);
                    break;
                }
            var other = data.players.get(friend.getUUID());
            if (other != null && other.lastChestDim.equals(level.dimension().identifier().toString())) {
                BlockPos chest = BlockPos.of(other.lastChest);
                if (level.hasChunkAt(chest) && level.getBlockEntity(chest) instanceof net.minecraft.world.Container c
                    && !c.isEmpty())
                    add("steal", target, "Take an item unseen from " + name + "'s chest at " + coords(chest), chest, 1,
                        1);
            }
            if (director.danger() == Danger.HURTS
                && !level.getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(96)).isEmpty())
                add("lure", target, "Lead a mob to " + name + " and get them to two hearts", origin, 1, 1);
            if (data.betrayal && director.danger() == Danger.LETHAL) {
                if (!level.getEntitiesOfClass(Creeper.class, player.getBoundingBox().inflate(96)).isEmpty())
                    add("creeper", target, "Lead a creeper to " + name + " for the final blow", origin, 1, 1);
                if (water)
                    add("drown", target, "Lead " + name + " into water and get them drowned", origin, 1, 1);
            }
        }
    }
    static String coords(BlockPos p) {
        return p.getX() + ", " + p.getY() + ", " + p.getZ();
    }
}
