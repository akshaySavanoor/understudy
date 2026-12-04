package dev.understudy.director;

import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;

/** Private books. Nothing private is ever dropped on the ground where someone else could pick it up. */
public final class Books {
    private Books() {}

    /**
     * Opens {@code book} on the player's screen without giving them an item: their selected hotbar slot shows the book
     * for one packet, the book screen opens from it, and the slot is set straight back to what it really holds.
     */
    public static void open(ServerPlayer player, ItemStack book) {
        int slot = InventoryMenu.USE_ROW_SLOT_START + player.getInventory().getSelectedSlot();
        player.connection.send(new ClientboundContainerSetSlotPacket(0, player.inventoryMenu.incrementStateId(), slot, book));
        player.connection.send(new ClientboundOpenBookPacket(InteractionHand.MAIN_HAND));
        player.connection.send(new ClientboundContainerSetSlotPacket(0, player.inventoryMenu.incrementStateId(), slot,
                player.getInventory().getSelectedItem().copy()));
    }

    /** Into the inventory if there's room (so they can keep it, show it, hide it), otherwise it opens on screen. */
    public static void give(ServerPlayer player, ItemStack book) {
        if (!player.getInventory().add(book.copy())) open(player, book);
    }
}
