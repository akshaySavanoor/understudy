package dev.understudy.data;

import dev.understudy.speech.ChatLines;
import dev.understudy.speech.HeardRecord;
import dev.understudy.speech.LineRole;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Everything the Understudy has learned about one player. Lives only in the world save. */
public class CastMember {
    public static final int MAX_LINES = 400;
    public static final int MAX_CELLS_PER_DIMENSION = 300;
    public static final int MAX_BUILD_SITES = 24;
    public static final int MAX_CALL_LINES = 30;
    public static final int MAX_TEMPLATE_LEDGER = 200;

    public final UUID id;
    public String name;
    public boolean consentAsked;
    public boolean chatConsent;
    public boolean habitsConsent;
    public boolean voiceConsent;
    /** "/understudy consent voice self": their clips are only ever played back to themselves. */
    public boolean voiceSelfOnly;
    @Nullable public String skinValue;
    @Nullable public String skinSignature;
    public long samples;
    /** Ticks this player has spent on the world. Nothing can hurt them before the intensity's minimum. */
    public long playTicks;
    /** The round in which they last found their "rehearsal notes" (0 = never). */
    public int notesRound;
    public final List<String> lines = new ArrayList<>();
    /**
     * Lines that actually made a friend walk over (learned by watching, never by understanding the words),
     * so lures sound like this player in any language. Only kept with chat consent.
     */
    public final List<String> callLines = new ArrayList<>();
    /**
     * Role and heard ledger per distinct line text (in {@link #lines} or {@link #callLines}). Lines without an entry
     * (older saves) count as GENERAL and unheard.
     */
    public final Map<String, HeardRecord> lineLedger = new HashMap<>();
    /** Template lines already sent ("alex come here"), and to whom, so templates never repeat either. */
    public final Map<String, Set<UUID>> templatePlays = new LinkedHashMap<>();
    /** dimension id -> cell key -> {x, y, z, visits} */
    public final Map<String, Map<Long, int[]>> cells = new HashMap<>();
    public final Map<String, Integer> palette = new HashMap<>();
    public final Deque<BuildSite> buildSites = new ArrayDeque<>();

    public record BuildSite(String dimension, BlockPos pos) {}

    public CastMember(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public boolean isCast() {
        return habitsConsent;
    }

    /** Wipes everything learned. Consent answers are kept so the player isn't asked again. */
    public void forgetLearned() {
        skinValue = null;
        skinSignature = null;
        samples = 0;
        lines.clear();
        callLines.clear();
        lineLedger.clear();
        templatePlays.clear();
        cells.clear();
        palette.clear();
        buildSites.clear();
    }

    public void addLine(String line) {
        lines.add(line);
        while (lines.size() > MAX_LINES) dropUnused(lines.remove(0));
    }

    /**
     * A line with what was happening when it was said.
     * @param heard everyone who could read it (everyone online then)
     */
    public void addLine(String line, LineRole role, Collection<UUID> heard) {
        HeardRecord r = lineLedger.computeIfAbsent(line, k -> new HeardRecord(role));
        // The same words in a more telling moment keep the more telling role. A proven call stays a call.
        if (r.role == LineRole.GENERAL) r.role = role;
        r.heard.addAll(heard);
        addLine(line);
    }

    /** @return true if the line was new */
    public boolean addCallLine(String line) {
        if (callLines.contains(line)) return false;
        callLines.add(line);
        lineLedger.computeIfAbsent(line, k -> new HeardRecord(LineRole.CALL)).role = LineRole.CALL;
        while (callLines.size() > MAX_CALL_LINES) dropUnused(callLines.remove(0));
        return true;
    }

    private void dropUnused(String line) {
        if (!lines.contains(line) && !callLines.contains(line)) lineLedger.remove(line);
    }

    /** Every distinct line it could say as this member, with its ledger (created for older lines). */
    public List<ChatLines.Line> chatLines() {
        Set<String> texts = new LinkedHashSet<>(lines);
        texts.addAll(callLines);
        List<ChatLines.Line> out = new ArrayList<>(texts.size());
        for (String t : texts) {
            HeardRecord r = lineLedger.computeIfAbsent(t, k -> new HeardRecord(LineRole.GENERAL));
            if (callLines.contains(t)) r.role = LineRole.CALL;
            out.add(new ChatLines.Line(t, r));
        }
        return out;
    }

    /** Records that {@code listeners} were sent this (a learned line, or a template if it isn't one). */
    public void markPlayed(String text, Collection<UUID> listeners) {
        if (lines.contains(text) || callLines.contains(text)) {
            lineLedger.computeIfAbsent(text, k -> new HeardRecord(callLines.contains(text) ? LineRole.CALL : LineRole.GENERAL))
                    .played.addAll(listeners);
            return;
        }
        templatePlays.computeIfAbsent(text, k -> new HashSet<>()).addAll(listeners);
        while (templatePlays.size() > MAX_TEMPLATE_LEDGER) templatePlays.remove(templatePlays.keySet().iterator().next());
    }

    public boolean templatePlayedTo(String text, UUID listener) {
        Set<UUID> to = templatePlays.get(text);
        return to != null && to.contains(listener);
    }

    public void addSample(String dimension, BlockPos pos) {
        samples++;
        Map<Long, int[]> dim = cells.computeIfAbsent(dimension, d -> new HashMap<>());
        long key = ((long) (pos.getX() >> 2) << 32) | ((pos.getZ() >> 2) & 0xffffffffL);
        int[] cell = dim.get(key);
        if (cell != null) {
            cell[0] = pos.getX();
            cell[1] = pos.getY();
            cell[2] = pos.getZ();
            cell[3]++;
            return;
        }
        if (dim.size() >= MAX_CELLS_PER_DIMENSION) {
            Long weakest = null;
            int weakestVisits = Integer.MAX_VALUE;
            for (Map.Entry<Long, int[]> e : dim.entrySet()) {
                if (e.getValue()[3] < weakestVisits) {
                    weakestVisits = e.getValue()[3];
                    weakest = e.getKey();
                }
            }
            if (weakest != null) dim.remove(weakest);
        }
        dim.put(key, new int[]{pos.getX(), pos.getY(), pos.getZ(), 1});
    }

    public void addPlacement(String blockId, String dimension, BlockPos pos) {
        palette.merge(blockId, 1, Integer::sum);
        for (BuildSite site : buildSites) {
            if (site.dimension().equals(dimension) && site.pos().distManhattan(pos) < 8) return;
        }
        buildSites.addFirst(new BuildSite(dimension, pos.immutable()));
        while (buildSites.size() > MAX_BUILD_SITES) buildSites.removeLast();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name);
        tag.putBoolean("asked", consentAsked);
        tag.putBoolean("chat", chatConsent);
        tag.putBoolean("habits", habitsConsent);
        tag.putBoolean("voice", voiceConsent);
        tag.putBoolean("voiceSelf", voiceSelfOnly);
        if (skinValue != null) tag.putString("skin", skinValue);
        if (skinSignature != null) tag.putString("skinSig", skinSignature);
        tag.putLong("samples", samples);
        tag.putLong("playTicks", playTicks);
        tag.putInt("notesRound", notesRound);

        ListTag lineTags = new ListTag();
        for (String l : lines) lineTags.add(StringTag.valueOf(l));
        tag.put("lines", lineTags);
        ListTag callTags = new ListTag();
        for (String l : callLines) callTags.add(StringTag.valueOf(l));
        tag.put("calls", callTags);
        // Roles and heard ledger sit next to the plain "lines" list, so older versions still read the lines.
        ListTag ledgerTags = new ListTag();
        lineLedger.forEach((text, r) -> {
            if (!lines.contains(text) && !callLines.contains(text)) return;
            CompoundTag lt = new CompoundTag();
            lt.putString("t", text);
            lt.putString("r", r.role.name());
            lt.put("h", ids(r.heard));
            lt.put("p", ids(r.played));
            ledgerTags.add(lt);
        });
        tag.put("lineLedger", ledgerTags);
        ListTag templateTags = new ListTag();
        templatePlays.forEach((text, to) -> {
            CompoundTag tt = new CompoundTag();
            tt.putString("t", text);
            tt.put("p", ids(to));
            templateTags.add(tt);
        });
        tag.put("templatePlays", templateTags);

        ListTag cellTags = new ListTag();
        cells.forEach((dim, map) -> map.values().forEach(c -> {
            CompoundTag ct = new CompoundTag();
            ct.putString("d", dim);
            ct.putIntArray("c", c);
            cellTags.add(ct);
        }));
        tag.put("cells", cellTags);

        CompoundTag paletteTag = new CompoundTag();
        palette.forEach(paletteTag::putInt);
        tag.put("palette", paletteTag);

        ListTag siteTags = new ListTag();
        for (BuildSite s : buildSites) {
            CompoundTag st = new CompoundTag();
            st.putString("d", s.dimension());
            st.putLong("p", s.pos().asLong());
            siteTags.add(st);
        }
        tag.put("sites", siteTags);
        return tag;
    }

    public static CastMember load(CompoundTag tag) {
        CastMember m = new CastMember(tag.getUUID("id"), tag.getString("name"));
        m.consentAsked = tag.getBoolean("asked");
        m.chatConsent = tag.getBoolean("chat");
        m.habitsConsent = tag.getBoolean("habits");
        m.voiceConsent = tag.getBoolean("voice");
        m.voiceSelfOnly = tag.getBoolean("voiceSelf");
        if (tag.contains("skin")) m.skinValue = tag.getString("skin");
        if (tag.contains("skinSig")) m.skinSignature = tag.getString("skinSig");
        m.samples = tag.getLong("samples");
        m.playTicks = tag.getLong("playTicks");
        m.notesRound = tag.getInt("notesRound");
        for (Tag t : tag.getList("lines", Tag.TAG_STRING)) m.lines.add(t.getAsString());
        for (Tag t : tag.getList("calls", Tag.TAG_STRING)) m.callLines.add(t.getAsString());
        for (Tag t : tag.getList("lineLedger", Tag.TAG_COMPOUND)) {
            CompoundTag lt = (CompoundTag) t;
            String text = lt.getString("t");
            if (!m.lines.contains(text) && !m.callLines.contains(text)) continue;
            HeardRecord r = new HeardRecord(LineRole.parse(lt.getString("r")));
            readIds(lt.getList("h", Tag.TAG_INT_ARRAY), r.heard);
            readIds(lt.getList("p", Tag.TAG_INT_ARRAY), r.played);
            m.lineLedger.put(text, r);
        }
        for (String call : m.callLines) m.lineLedger.computeIfAbsent(call, k -> new HeardRecord(LineRole.CALL)).role = LineRole.CALL;
        for (Tag t : tag.getList("templatePlays", Tag.TAG_COMPOUND)) {
            CompoundTag tt = (CompoundTag) t;
            Set<UUID> to = new HashSet<>();
            readIds(tt.getList("p", Tag.TAG_INT_ARRAY), to);
            m.templatePlays.put(tt.getString("t"), to);
        }
        for (Tag t : tag.getList("cells", Tag.TAG_COMPOUND)) {
            CompoundTag ct = (CompoundTag) t;
            int[] c = ct.getIntArray("c");
            if (c.length != 4) continue;
            long key = ((long) (c[0] >> 2) << 32) | ((c[2] >> 2) & 0xffffffffL);
            m.cells.computeIfAbsent(ct.getString("d"), d -> new HashMap<>()).put(key, c);
        }
        CompoundTag paletteTag = tag.getCompound("palette");
        for (String k : paletteTag.getAllKeys()) m.palette.put(k, paletteTag.getInt(k));
        for (Tag t : tag.getList("sites", Tag.TAG_COMPOUND)) {
            CompoundTag st = (CompoundTag) t;
            m.buildSites.addLast(new BuildSite(st.getString("d"), BlockPos.of(st.getLong("p"))));
        }
        return m;
    }

    private static ListTag ids(Set<UUID> ids) {
        ListTag list = new ListTag();
        for (UUID id : ids) list.add(NbtUtils.createUUID(id));
        return list;
    }

    private static void readIds(ListTag list, Set<UUID> into) {
        for (Tag t : list) {
            try {
                into.add(NbtUtils.loadUUID(t));
            } catch (IllegalArgumentException e) {
                // a damaged id is just forgotten
            }
        }
    }
}
