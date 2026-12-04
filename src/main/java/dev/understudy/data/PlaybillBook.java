package dev.understudy.data;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** The Playbill: a written book listing every performance - who it played, who saw it, what it said. */
public final class PlaybillBook {
    private static final int MAX_PAGES = 90;

    private PlaybillBook() {}

    public static ItemStack create(UnderstudyData data) {
        List<PlaybillEntry> bill = data.playbill;
        SimpleDateFormat fmt = new SimpleDateFormat("MMM d, HH:mm");
        List<Filterable<Component>> pages = new ArrayList<>();
        Season season = data.season;
        String run = season.ended ? "Closing night."
                : "Round " + season.round + (data.endless ? "" : " of " + data.rounds) + "."
                + (season.rage > 0 ? "\nIt is angry (" + season.rage + "/" + Season.MAX_RAGE + ")." : "");
        pages.add(Filterable.passThrough(Component.literal("PLAYBILL\n\nEvery time the Understudy went on in someone's place.\n\n"
                + bill.size() + " entr" + (bill.size() == 1 ? "y" : "ies") + ".\n" + run
                + "\n\nThank you for rehearsing with me.")));
        int start = Math.max(0, bill.size() - (MAX_PAGES - 1));
        for (PlaybillEntry e : bill.subList(start, bill.size())) {
            StringBuilder page = new StringBuilder();
            page.append(fmt.format(new Date(e.timeMillis()))).append("\n\nPlayed: ").append(e.castName())
                    .append("\nSeen by: ").append(e.witnesses().isEmpty() ? "no one" : String.join(", ", e.witnesses()));
            if (!e.lines().isEmpty()) page.append("\nSaid: \"").append(String.join("\" / \"", e.lines())).append('"');
            if (e.blocksPlaced() > 0) page.append("\nBuilt: ").append(e.blocksPlaced()).append(" block(s)");
            page.append("\n").append(e.exit());
            String text = page.length() > 250 ? page.substring(0, 247) + "..." : page.toString();
            pages.add(Filterable.passThrough(Component.literal(text)));
        }
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(Filterable.passThrough("Playbill"), "The Understudy", 0, pages, true));
        return book;
    }
}
