package dev.understudy.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** One performance, as recorded for the Playbill. */
public record PlaybillEntry(long timeMillis, String castName, List<String> witnesses, List<String> lines,
                            int blocksPlaced, String exit) {

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("t", timeMillis);
        tag.putString("cast", castName);
        tag.put("w", toList(witnesses));
        tag.put("l", toList(lines));
        tag.putInt("b", blocksPlaced);
        tag.putString("exit", exit);
        return tag;
    }

    public static PlaybillEntry load(CompoundTag tag) {
        return new PlaybillEntry(tag.getLong("t"), tag.getString("cast"), fromList(tag.getList("w", Tag.TAG_STRING)),
                fromList(tag.getList("l", Tag.TAG_STRING)), tag.getInt("b"), tag.getString("exit"));
    }

    private static ListTag toList(List<String> values) {
        ListTag list = new ListTag();
        for (String v : values) list.add(StringTag.valueOf(v));
        return list;
    }

    private static List<String> fromList(ListTag list) {
        List<String> out = new ArrayList<>();
        for (Tag t : list) out.add(t.getAsString());
        return out;
    }
}
