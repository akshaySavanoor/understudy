package dev.understudy.dues;

import static dev.understudy.dues.Consequences.Trigger;
import static dev.understudy.dues.DuesData.Ledger;

import dev.understudy.data.*;
import dev.understudy.director.*;
import dev.understudy.entity.UnderstudyEntity;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.server.network.Filterable;
import net.minecraft.stats.*;
import net.minecraft.tags.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

public final class Dues {
    private final Director d;
    private final DuesData data;
    private final LostProperty property;
    private final Consequences effects;
    private final Random rng = new Random();
    private final Map<UUID, ServerBossEvent> bars = new HashMap<>();
    /** What each brewing stand really brewed, and for whom. Not saved: a restart forgets unclaimed brews. */
    private final BrewLedger brews = new BrewLedger();

    public Dues(Director director) {
        d = director;
        data = d.data().dues;
        property = new LostProperty(d);
        effects = new Consequences(d, property);
    }
    private boolean enabled() {
        return data.enabled && d.data().enabled;
    }
    private void dirty() {
        d.data().setDirty();
    }
    private static void tell(ServerPlayer p, String text) {
        p.sendSystemMessage(Component.literal("Dues · " + text));
    }
    static ItemStack book(String title, String text) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,
            new WrittenBookContent(Filterable.passThrough(title), "The Understudy", 0,
                List.of(Filterable.passThrough(Component.literal(text))), true));
        return book;
    }
    private String status(Ledger l) {
        String task = l.task == null
            ? "No open task"
            : l.task.note() + " " + l.progress + "/" + l.task.amount() + (l.late ? " (late)" : "");
        return task + " · " + DebtRules.STAGES[DebtRules.stage(l.debt)] + " · Debt " + (int) l.debt + "/"
            + DebtRules.CAP;
    }
    public String read(ServerPlayer p, boolean open) {
        Ledger l = data.players.get(p.getUUID());
        String text = l == null ? "No open task · Calm · Debt 0/" + DebtRules.CAP : status(l);
        if (l != null && !l.chestDim.isEmpty())
            text += "\nLost property: " + property.hint(p, l);
        if (open)
            Books.open(p, book("Torn note", text));
        return text;
    }
    public String setting(boolean betrayal, boolean value) {
        if (betrayal)
            data.betrayal = value;
        else
            data.enabled = value;
        for (ServerPlayer p : d.server().getPlayerList().getPlayers()) {
            Ledger l = data.players.get(p.getUUID());
            if (l != null) {
                if (!enabled()) {
                    removeBar(p);
                    property.dismiss(p.getUUID());
                }
                if (l.task != null && !permitted(l.task))
                    withdraw(p, l);
                if (!betrayal && (l.task != null || l.debt > 0))
                    tell(p, value ? "Your account is active again." : "Your account is paused.");
                p.serverLevel().updateSleepingPlayerList();
            }
        }
        dirty();
        return (betrayal ? "Betrayal" : "Dues") + (value ? " on." : " off.");
    }
    private boolean permitted(TaskGenerator.Task task) {
        return switch (task.action()) {
            case "creeper", "drown" -> data.betrayal&& d.danger() == Danger.LETHAL;
            case "lure" -> d.danger() == Danger.HURTS;
            default -> true;
        };
    }
    private void withdraw(ServerPlayer p, Ledger l) {
        l.task = null;
        l.progress = 0;
        dirty();
        tell(p, "The note was withdrawn. There is no penalty.");
        bar(p, l);
    }
    public String issue(ServerPlayer p, boolean reroll) {
        if (!enabled())
            return "Dues are switched off.";
        if (d.stage() == Season.Stage.REHEARSAL)
            return "Dues begin in Performing.";
        if (!Stagecraft.vulnerable(p))
            return "Dues need a survival player.";
        Ledger l = data.of(p.getUUID());
        boolean freeSwap = reroll && updatePartner(p, l) == null && l.task != null && l.task.social()
                && SocialNote.freeSwap(l.partnerOfflineSince, System.currentTimeMillis());
        if (reroll && (l.task == null || l.rerolled && !freeSwap))
            return "No reroll available.";
        if (!reroll && l.task != null)
            return "There is already an open task.";
        var options = DuesContext.read(d, p, !freeSwap);
        var drawn = TaskGenerator.draw(options, l.memory, data.dawn, rng);
        if (drawn.isEmpty())
            return "No fresh feasible task today.";
        var task = drawn.get();
        l.task = task;
        l.memory.remember(task, data.dawn);
        l.rerolled = reroll;
        l.progress = 0;
        l.taskStartedAt = d.server().overworld().getGameTime();
        l.slept = false;
        l.mapId = -1;
        l.squares.clear();
        l.ledFriend = false;
        l.luredMob = "";
        l.ledUntil = 0;
        l.partnerOfflineSince = 0;
        l.freeSwapOffered = false;
        if (!reroll) {
            l.issued = data.dawn;
            l.minuteTicks = 0;
            l.late = false;
        }
        if (task.target().startsWith("friend/"))
            data.victims.put(UUID.fromString(task.target().substring(7)), data.dawn);
        dirty();
        bar(p, l);
        Books.open(p,
            book("Torn note",
                task.note() + "\n\n" + task.dimension().replace("minecraft:", "") + " · Finish by dawn for full credit."
                    + (!reroll ? " One reroll." : "")));
        tell(p, "A torn note arrived. " + task.note());
        p.serverLevel().updateSleepingPlayerList();
        return "A private task was issued.";
    }
    private void adjust(Ledger l, double points) {
        l.debt = DebtRules.change(l.debt, points, d.data().intensity.dreadRate);
        dirty();
    }
    private void dawn(ServerPlayer p, Ledger l) {
        if (l.task != null && l.task.twist() == TaskGenerator.Twist.AWAKE && !l.slept && l.progress >= l.task.amount())
            pay(p, l);
        l.slept = false;
        boolean builder = l.samples > 0 && l.buildSamples * 2 > l.samples;
        l.samples = 0;
        l.buildSamples = 0;
        if (l.task != null) {
            SocialNote.Dawn social = SocialNote.Dawn.NORMAL;
            if (l.task.social()) {
                ServerPlayer partner = updatePartner(p, l);
                social = SocialNote.dawn(l.late, partner != null, reachable(p, l, partner));
                if (social == SocialNote.Dawn.CUT) {
                    l.task = null;
                    l.progress = 0;
                    freeDay(p, l);
                    tell(p, "The scene was cut. Your partner never came on.");
                    return;
                }
                data.victims.put(partnerId(l.task), data.dawn);
            }
            if (!l.late) {
                l.late = true;
                if (social == SocialNote.Dawn.NORMAL) adjust(l, DebtRules.missed(l.progress, l.task.amount()));
                tell(p, (social == SocialNote.Dawn.NORMAL ? "Dawn. Your progress counted. " : "Dawn. No charge while your partner is unavailable. ")
                        + "Finish this note today for half credit. " + status(l));
                l.run = Math.min(-1, l.run - 1);
                p.serverLevel().updateSleepingPlayerList();
                dirty();
                return;
            }
            l.streak = 0;
            l.task = null;
            tell(p, "Your late note has expired.");
        }
        if (DebtRules.offer(l.run, builder, rng.nextDouble()) && issue(p, false).equals("A private task was issued.")) {
            l.run = Math.max(1, l.run + 1);
        } else {
            freeDay(p, l);
        }
        p.serverLevel().updateSleepingPlayerList();
        dirty();
    }
    private void freeDay(ServerPlayer p, Ledger l) {
        l.run = Math.min(-1, l.run - 1);
        if (l.debt > 0) {
            adjust(l, -DebtRules.FREE);
            tell(p, "A free day. " + status(l));
        }
        dirty();
    }

    private static UUID partnerId(TaskGenerator.Task task) {
        return UUID.fromString(task.target().substring("friend/".length()));
    }

    private ServerPlayer updatePartner(ServerPlayer p, Ledger l) {
        if (l.task == null || !l.task.social()) return null;
        var partner = d.server().getPlayerList().getPlayer(partnerId(l.task));
        if (partner != null && partner.hasDisconnected()) partner = null;
        long now = System.currentTimeMillis();
        long since = SocialNote.offlineSince(l.partnerOfflineSince, partner != null, now);
        if (since != l.partnerOfflineSince) {
            l.partnerOfflineSince = since;
            l.freeSwapOffered = false;
            dirty();
        }
        if (!l.freeSwapOffered && SocialNote.freeSwap(since, now)) {
            l.freeSwapOffered = true;
            tell(p, "Your partner is away. /understudy dues reroll will give you a solo note for free.");
            dirty();
        }
        return partner;
    }

    private static boolean reachable(ServerPlayer p, Ledger l, ServerPlayer partner) {
        if (partner == null || !Stagecraft.vulnerable(partner)) return false;
        var dimension = partner.level().dimension();
        return p.level() == partner.level() || dimension == Level.OVERWORLD
                || l.portals.containsKey(dimension.location().toString());
    }

    public void tick(long ticks) {
        effects.tick();
        if (ticks % 20 != 0)
            return;
        long worldDay = Math.floorDiv(d.server().overworld().getDayTime(), 24000);
        boolean dawn = DebtRules.newDawn(data.lastWorldDay, worldDay);
        if (data.lastWorldDay == Long.MIN_VALUE || dawn) {
            data.lastWorldDay = worldDay;
            if (dawn && enabled()) {
                data.dawn++;
                data.victims.entrySet().removeIf(e -> e.getValue() < data.dawn);
                for (ServerPlayer p : d.server().getPlayerList().getPlayers()) {
                    if (Stagecraft.vulnerable(p)) data.of(p.getUUID()).presentAtDawn = data.dawn;
                }
            }
            dirty();
        }
        if (dawn && enabled() && !d.unmaskingActive())
            data.players.forEach((id, ledger) -> {
                if (d.server().getPlayerList().getPlayer(id) == null && !ledger.chestDim.isEmpty())
                    property.relocateOffline(id, ledger);
            });
        boolean active = enabled() && d.stage() != Season.Stage.REHEARSAL;
        for (ServerPlayer p : d.server().getPlayerList().getPlayers()) {
            if (!active || !Stagecraft.vulnerable(p)) {
                removeBar(p);
                property.dismiss(p.getUUID());
                continue;
            }
            Ledger l = data.of(p.getUUID());
            if (l.task != null && !permitted(l.task))
                withdraw(p, l);
            l.samples++;
            if (l.building)
                l.buildSamples++;
            l.building = false;
            if (l.clueDue && p.isAlive() && !l.chestDim.isEmpty()) {
                property.clue(p, l);
                tell(p, "Your lost-property clue is here.");
                l.clueDue = false;
                dirty();
            }
            if (dawn)
                dawn(p, l);
            if (l.task != null && p.isAlive()) {
                if (!l.task.social() || reachable(p, l, updatePartner(p, l))) l.minuteTicks += 20;
                if (l.minuteTicks >= 1200) {
                    l.minuteTicks -= 1200;
                    adjust(l, d.server().overworld().isNight() ? DebtRules.NIGHT : DebtRules.DAY);
                }
                observe(p, l);
            }
            if (!d.unmaskingActive() && p.isAlive()) {
                property.check(p, l, dawn);
                property.walk(p);
                boolean cave = Stagecraft.underground(p);
                if (cave && !l.inCave)
                    trigger(p, Trigger.CAVE);
                if (p.isSwimming() && !l.swimming)
                    trigger(p, Trigger.SWIM);
                l.inCave = cave;
                l.swimming = p.isSwimming();
                if (ticks % 200 == 0 && d.server().overworld().isNight())
                    trigger(p, Trigger.NIGHT);
            } else
                property.dismiss(p.getUUID());
            bar(p, l);
        }
    }
    private void bar(ServerPlayer p, Ledger l) {
        if (!enabled() || l.task == null && l.debt == 0) {
            removeBar(p);
            return;
        }
        ServerBossEvent bar = bars.computeIfAbsent(p.getUUID(),
            id
            -> new ServerBossEvent(
                Component.empty(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS));
        bar.setName(Component.literal(status(l)));
        bar.setProgress((float) (l.debt / DebtRules.CAP));
        bar.addPlayer(p);
    }
    private void removeBar(ServerPlayer p) {
        var bar = bars.remove(p.getUUID());
        if (bar != null)
            bar.removeAllPlayers();
    }
    /** Where their lost property is right now, or null. */
    public GlobalPos lostPropertyChest(UUID id) {
        Ledger l = data.players.get(id);
        if (l == null || l.chestDim.isEmpty()) return null;
        return GlobalPos.of(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(l.chestDim)), BlockPos.of(l.chest));
    }
    /** Danger is off: undo Dues' lava and magma where it's still there. */
    public int revertPlaced() { return effects.revertPlaced(); }
    public void joined(ServerPlayer p) { rememberPartnerPresence(p, true); }

    private void rememberPartnerPresence(ServerPlayer p, boolean online) {
        String target = "friend/" + p.getUUID();
        long now = System.currentTimeMillis();
        for (Ledger ledger : data.players.values()) {
            if (ledger.task != null && target.equals(ledger.task.target())) {
                ledger.partnerOfflineSince = SocialNote.offlineSince(ledger.partnerOfflineSince, online, now);
                ledger.freeSwapOffered = false;
                dirty();
            }
        }
    }

    public void left(ServerPlayer p) {
        rememberPartnerPresence(p, false);
        removeBar(p);
        property.dismiss(p.getUUID());
    }
    public void forget(ServerPlayer p) {
        left(p);
        var l = data.players.remove(p.getUUID());
        if (l != null && !l.chestDim.isEmpty()) {
            l.exactClue = true;
            property.clue(p, l);
        }
        data.victims.remove(p.getUUID());
        String target = "friend/" + p.getUUID();
        for (var e : data.players.entrySet()) {
            Ledger other = e.getValue();
            other.memory.targets.remove(target);
            other.memory.exact.removeIf(key -> key.contains("|" + target + "|"));
            if (other.task != null && target.equals(other.task.target())) {
                other.task = null;
                other.progress = 0;
                var holder = d.server().getPlayerList().getPlayer(e.getKey());
                if (holder != null)
                    tell(holder, "Your social note was withdrawn.");
            }
        }
        dirty();
        p.serverLevel().updateSleepingPlayerList();
    }
    private void trigger(ServerPlayer p, Trigger t) {
        effects.fire(p, t, p.blockPosition(), p.getMainHandItem());
    }
    private boolean fits(ServerPlayer p, TaskGenerator.Task t) {
        if (!p.level().dimension().location().toString().equals(t.dimension()) || !permitted(t))
            return false;
        return switch (t.twist()) {
            case AWAKE -> !data.of(p.getUUID()).slept&& p.level().isNight();
            case NIGHT -> p.level().isNight();
            case BARE -> p.getArmorValue() == 0;
            case ALONE -> Stagecraft.alone(p);
            case WOOD -> p.getMainHandItem().getItem() instanceof TieredItem i&& i.getTier() == Tiers.WOOD;
            case UNSEEN -> !seen(p);
            case RAIN -> p.level().isRainingAt(p.blockPosition());
            case DAY -> p.level().isDay();
            case BELOW -> Stagecraft.underground(p);
            case WATCH ->
                !p.serverLevel()
                     .getEntitiesOfClass(UnderstudyEntity.class, p.getBoundingBox().inflate(32), e -> e.isVisibleTo(p))
                     .isEmpty();
            default -> true;
        };
    }
    private static boolean seen(ServerPlayer p) {
        return p.serverLevel().players().stream().anyMatch(o
            -> o != p && !o.isSpectator() && o.distanceTo(p) < 48 && o.hasLineOfSight(p)
                && o.getViewVector(1).dot(p.position().subtract(o.position()).normalize()) > 0.45);
    }
    public void animal(ServerPlayer p, String action, Entity e) {
        event(p, action, DuesContext.id(e.getType()), 1);
    }
    /** A stand finished brewing; {@code brewers} were within 8 blocks of it. */
    public void standBrewed(ServerLevel level, BlockPos pos, List<UUID> brewers, List<String> potions) {
        brews.brewed(BrewLedger.key(level.dimension().location().toString(), pos.asLong()),
            d.server().overworld().getGameTime(), brewers, potions);
    }
    /** A potion came out of a stand's output slot. Counts only if that stand brewed it for them after the task began. */
    public void potionTaken(ServerPlayer p, BlockPos stand, String potion) {
        long brewedAt = brews.take(BrewLedger.key(p.level().dimension().location().toString(), stand.asLong()),
            p.getUUID(), potion);
        Ledger l = data.players.get(p.getUUID());
        if (brewedAt >= 0 && l != null && brewedAt >= l.taskStartedAt)
            event(p, "brew", potion, 1);
    }
    public void event(ServerPlayer p, String action, String target, int amount) {
        Ledger l = data.players.get(p.getUUID());
        if (!enabled() || !Stagecraft.vulnerable(p) || l == null || l.task == null || amount <= 0 || !l.task.action().equals(action)
            || !l.task.target().equals(target) || !fits(p, l.task))
            return;
        l.progress = Math.min(l.task.amount(), l.progress + amount);
        if (l.progress >= l.task.amount() && l.task.twist() != TaskGenerator.Twist.AWAKE)
            pay(p, l);
        bar(p, l);
        dirty();
    }
    private void pay(ServerPlayer p, Ledger l) {
        l.task = null;
        l.streak++;
        adjust(l, l.late ? -DebtRules.LATE : -DebtRules.PAID);
        if (l.streak == 3) {
            adjust(l, -DebtRules.STREAK);
            l.streak = 0;
            tell(p, "Three notes paid. Extra debt cleared.");
        }
        tell(p, (l.late ? "Late task paid. " : "Task paid. ") + status(l));
        if (!l.chestDim.isEmpty()) {
            l.exactClue = true;
            property.clue(p, l);
        }
        p.serverLevel().updateSleepingPlayerList();
        bar(p, l);
        dirty();
    }
    private void resetTwist(ServerPlayer p, TaskGenerator.Twist twist) {
        Ledger l = data.players.get(p.getUUID());
        if (enabled() && l != null && l.task != null && l.task.twist() == twist) {
            l.progress = 0;
            l.squares.clear();
            l.ledFriend = false;
            if (twist == TaskGenerator.Twist.AWAKE)
                l.slept = true;
            tell(p, "The note noticed. Progress on this attempt reset.");
            dirty();
            bar(p, l);
        }
    }
    public void stat(ServerPlayer p, Stat<?> stat, int n) {
        if (!enabled())
            return;
        Ledger l = data.players.get(p.getUUID());
        if (l == null)
            return;
        if (stat.getType() == Stats.BLOCK_MINED)
            effects.fire(p, Trigger.MINE, p.blockPosition(), p.getMainHandItem());
        if (stat.getType() == Stats.CUSTOM && stat.getValue().equals(Stats.OPEN_CHEST))
            trigger(p, Trigger.CHEST);
        if (l.task == null)
            return;
        String action = l.task.action();
        if (stat.getType() == Stats.BLOCK_MINED && Set.of("collect", "mine").contains(action))
            event(p, action, DuesContext.id((Block) stat.getValue()), n);
        if (stat.getType() == Stats.ITEM_CRAFTED && Set.of("craft", "smelt", "cook").contains(action))
            event(p, action, DuesContext.id((Item) stat.getValue()), n);
        if (stat.getType() == Stats.ENTITY_KILLED)
            event(p, "kill", DuesContext.id((EntityType<?>) stat.getValue()), n);
        if (stat.getType() == Stats.CUSTOM) {
            Object value = stat.getValue();
            if (value.equals(Stats.SLEEP_IN_BED))
                resetTwist(p, TaskGenerator.Twist.AWAKE);
            if (value.equals(Stats.FISH_CAUGHT))
                event(p, "fish", "fish", n);
            if (value.equals(Stats.TRADED_WITH_VILLAGER))
                event(p, "trade", "villager", n);
            if (value.equals(Stats.ENCHANT_ITEM))
                event(p, "enchant", "enchant", n);
        }
    }
    private void observe(ServerPlayer p, Ledger l) {
        var t = l.task;
        if (t.twist() == TaskGenerator.Twist.AWAKE && l.slept || !fits(p, t))
            return;
        String a = t.action();
        BlockPos at = BlockPos.of(t.place());
        boolean match = switch (a) {
            case "survive" ->
                t.target().equals("outdoors") ? p.level().isNight() && p.level().canSeeSky(p.blockPosition())
                                              : Stagecraft.underground(p);
            case "reach" -> at.closerThan(p.blockPosition(), 5);
            case "explore" ->
                at.closerThan(p.blockPosition(), 16)
                    && p.level()
                           .getBiome(p.blockPosition())
                           .is(net.minecraft.resources.ResourceKey.create(
                               net.minecraft.core.registries.Registries.BIOME,
                               net.minecraft.resources.ResourceLocation.parse(t.target())));
            case "ride" -> p.getVehicle() != null&& DuesContext.id(p.getVehicle().getType()).equals(t.target());
            case "map" -> surveyMap(p, l);
            default -> false;
        };
        if (t.target().startsWith("friend/")) {
            var friend = d.server().getPlayerList().getPlayer(UUID.fromString(t.target().substring(7)));
            if (friend != null && !friend.hasDisconnected() && Stagecraft.vulnerable(friend) && friend.level() == p.level()) {
                if (friend.distanceTo(p) < 12 && !at.closerThan(friend.blockPosition(), 12))
                    l.ledFriend = true;
                if (friend.distanceTo(p) < 32) {
                    if (a.equals("drown") && friend.isInWater() && p.isInWater() && friend.distanceTo(p) < 8)
                        l.ledUntil = p.level().getGameTime() + 200;
                    if (a.equals("creeper") || a.equals("lure")) {
                        var following =
                            p.serverLevel().getEntitiesOfClass(Monster.class, p.getBoundingBox().inflate(16),
                                mob -> mob.getTarget() == p && (!a.equals("creeper") || mob instanceof Creeper));
                        if (!following.isEmpty()) {
                            l.luredMob = following.getFirst().getStringUUID();
                            l.ledUntil = p.level().getGameTime() + 300;
                        }
                    }
                }
                if (l.ledFriend && at.closerThan(friend.blockPosition(), 6)) {
                    if (a.equals("follow"))
                        match = p.distanceTo(friend) < 12;
                    if (a.equals("trick"))
                        match = p.distanceTo(friend) < 32 && !friend.hasLineOfSight(p);
                }
            }
        }
        if (match)
            event(p, a, t.target(), 1);
    }
    private boolean surveyMap(ServerPlayer p, Ledger l) {
        for (ItemStack s : p.getHandSlots()) {
            var id = s.get(DataComponents.MAP_ID);
            if (id == null || id.id() != l.mapId)
                continue;
            var map = MapItem.getSavedData(s, p.level());
            if (map != null && Math.abs(p.getX() - map.centerX) < 64 && Math.abs(p.getZ() - map.centerZ) < 64)
                return l.squares.add(BlockPos.asLong(p.getBlockX(), 0, p.getBlockZ()));
        }
        return false;
    }
    public void newMap(ServerPlayer p, ItemStack s) {
        Ledger l = data.players.get(p.getUUID());
        var id = s.get(DataComponents.MAP_ID);
        if (l != null && l.task != null && l.task.action().equals("map") && id != null) {
            l.mapId = id.id();
            dirty();
        }
    }
    public boolean exempt(ServerPlayer p) {
        Ledger l = data.players.get(p.getUUID());
        return !p.isSleeping() && l != null
            && (l.bed || enabled() && l.task != null && l.task.twist() == TaskGenerator.Twist.AWAKE && !l.slept);
    }
    public boolean sleep(ServerPlayer p, BlockPos head) {
        if (!enabled() || !Stagecraft.vulnerable(p) || !p.level().isNight() || !head.closerThan(p.blockPosition(), 4))
            return false;
        var l = data.players.get(p.getUUID());
        if (l == null)
            return false;
        if (!l.bed)
            effects.fire(p, Trigger.BED, head, ItemStack.EMPTY);
        if (l.bed)
            tell(p, "Your bed is in lost property. The others can sleep.");
        return l.bed;
    }
    public void placed(ServerPlayer p, Block b, BlockPos at) {
        if (!enabled() || !Stagecraft.vulnerable(p))
            return;
        Ledger l = data.of(p.getUUID());
        l.building = true;
        if (b instanceof ChestBlock) {
            l.lastChest = at.asLong();
            l.lastChestDim = p.level().dimension().location().toString();
        }
        if (b instanceof TorchBlock)
            resetTwist(p, TaskGenerator.Twist.DARK);
        if (b instanceof CropBlock)
            event(p, "plant", DuesContext.id(b), 1);
        effects.fire(p, Trigger.PLACE, at, p.getMainHandItem());
    }
    public void consumed(ServerPlayer p, ItemStack stack) {
        if (!enabled())
            return;
        if (!stack.has(DataComponents.FOOD))
            effects.fire(p, Trigger.DRINK, p.blockPosition(), stack);
    }
    public net.minecraft.world.food.FoodProperties food(
        ServerPlayer p, ItemStack stack, net.minecraft.world.food.FoodProperties original) {
        resetTwist(p, TaskGenerator.Twist.FAST);
        if (!effects.fire(p, Trigger.FOOD, p.blockPosition(), stack) || !effects.canHurt(p))
            return original;
        var replacement =
            (stack.is(ItemTags.FISHES) ? Items.PUFFERFISH : Items.ROTTEN_FLESH).components().get(DataComponents.FOOD);
        // Consequences already applied the bounded status effect. Preserve the original container.
        return new net.minecraft.world.food.FoodProperties(replacement.nutrition(), replacement.saturation(),
            original.canAlwaysEat(), original.eatSeconds(), original.usingConvertsTo(), List.of());
    }
    public boolean bucket(ServerPlayer p, BlockPos at) {
        return effects.fire(p, Trigger.BUCKET, at, ItemStack.EMPTY);
    }
    public void changedWorld(ServerPlayer p) {
        property.dismiss(p.getUUID());
        if (!enabled() || !Stagecraft.vulnerable(p))
            return;
        var l = data.of(p.getUUID());
        var dim = p.level().dimension();
        if (p.portalProcess != null
            && (dim == Level.NETHER && p.portalProcess.isSamePortal((Portal) Blocks.NETHER_PORTAL)
                || dim == Level.END && p.portalProcess.isSamePortal((Portal) Blocks.END_PORTAL))) {
            l.portals.put(dim.location().toString(), p.blockPosition().asLong());
            dirty();
        }
        if (p.portalProcess != null)
            trigger(p, Trigger.PORTAL);
    }
    public void chestTaken(ServerPlayer p, Container chest) {
        Ledger l = data.players.get(p.getUUID());
        if (l != null && l.task != null && l.task.action().equals("steal") && !seen(p)
                && updatePartner(p, l) != null) {
            var pos = BlockPos.of(l.task.place());
            if (!p.level().dimension().location().toString().equals(l.task.dimension()) || !p.level().isLoaded(pos)) return;
            var actual = p.level().getBlockEntity(pos);
            if (actual == chest
                || chest instanceof CompoundContainer pair && actual instanceof Container c && pair.contains(c))
                event(p, "steal", l.task.target(), 1);
        }
    }
    public void stopEncounters() {
        effects.clear();
        for (ServerPlayer p : d.server().getPlayerList().getPlayers()) {
            property.dismiss(p.getUUID());
            if (!enabled()) removeBar(p);
        }
    }
    public boolean allowPursuitDamage(LivingEntity entity, DamageSource source, float amount) {
        return effects.pursuit.allow(entity, source, amount);
    }
    public boolean socialDamage(ServerPlayer victim, DamageSource source, float amount) {
        if (!enabled() || d.unmaskingActive() || !Stagecraft.vulnerable(victim))
            return true;
        for (ServerPlayer p : victim.serverLevel().players()) {
            Ledger l = data.players.get(p.getUUID());
            if (!Stagecraft.vulnerable(p) || l == null || l.task == null || !l.task.target().equals("friend/" + victim.getUUID())
                || l.ledUntil < p.level().getGameTime() || p.distanceTo(victim) > 32 || !fits(p, l.task))
                continue;
            if (l.task.action().equals("lure") && source.getEntity() instanceof Mob mob
                && mob.getStringUUID().equals(l.luredMob) && victim.getHealth() - amount <= 4) {
                victim.setHealth(Math.min(4, victim.getHealth()));
                mob.setTarget(null);
                mob.getNavigation().stop();
                victim.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, 100, 4));
                tell(victim, "Something pulled you clear. You have a moment to get away.");
                event(p, "lure", l.task.target(), 1);
                return false;
            }
        }
        return true;
    }
    public void death(ServerPlayer victim, DamageSource source) {
        if (!enabled() || victim.isCreative() || victim.isSpectator() || d.unmaskingActive())
            return;
        Ledger l = data.players.get(victim.getUUID());
        if (l != null) {
            resetTwist(victim, TaskGenerator.Twist.LIFE);
            if (l.costumePending && l.debt > 0 && !d.unmaskingActive()) {
                property.take(victim, l, false, true);
                l.costumePending = false;
                dirty();
            }
        }
        for (ServerPlayer p : victim.serverLevel().players()) {
            var ledger = data.players.get(p.getUUID());
            if (ledger == null || ledger.task == null || ledger.ledUntil < p.level().getGameTime()
                || victim.distanceTo(p) > 32)
                continue;
            if (source.getEntity() instanceof Creeper creeper && creeper.getStringUUID().equals(ledger.luredMob))
                event(p, "creeper", "friend/" + victim.getUUID(), 1);
            if (source.is(DamageTypes.DROWN))
                event(p, "drown", "friend/" + victim.getUUID(), 1);
        }
    }
    public boolean costumeHit(UnderstudyEntity actor, float damage, boolean light) {
        return property.hit(actor, damage, light);
    }
}
