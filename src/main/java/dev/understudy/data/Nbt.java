package dev.understudy.data;

import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.Tag;

import java.util.UUID;

/**
 * UUID and string helpers for NBT, written the same way 1.21.1 wrote them (a 4-int array), so worlds saved by older
 * versions of the mod still load.
 */
public final class Nbt {
    private Nbt() {}

    public static void putUuid(CompoundTag tag, String key, UUID id) {
        tag.put(key, uuidTag(id));
    }

    public static boolean hasUuid(CompoundTag tag, String key) {
        return tag.get(key) instanceof IntArrayTag a && a.size() == 4;
    }

    /** The UUID under {@code key}; a zero UUID when it is missing, as 1.21.1 did. */
    public static UUID uuid(CompoundTag tag, String key) {
        return tag.get(key) instanceof IntArrayTag a && a.size() == 4 ? UUIDUtil.uuidFromIntArray(a.getAsIntArray())
                : new UUID(0, 0);
    }

    public static IntArrayTag uuidTag(UUID id) {
        return new IntArrayTag(UUIDUtil.uuidToIntArray(id));
    }

    public static UUID uuid(Tag t) {
        return t instanceof IntArrayTag a && a.size() == 4 ? UUIDUtil.uuidFromIntArray(a.getAsIntArray())
                : new UUID(0, 0);
    }

    public static String string(Tag t) {
        return t.asString().orElse("");
    }
}
