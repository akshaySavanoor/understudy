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

    /** The awards page: who it haunted most, who it played most, the best (and worst) actor among the cast. */
    @org.jetbrains.annotations.Nullable
    static String awards(UnderstudyData data) {
        java.util.Map<String, Integer> haunted = new java.util.HashMap<>();
        java.util.Map<String, Integer> played = new java.util.HashMap<>();
        for (PlaybillEntry e : data.playbill) {
            for (String w : e.witnesses()) haunted.merge(w, 1, Integer::sum);
            if (!"nobody".equals(e.castName())) played.merge(e.castName(), 1, Integer::sum);
        }
        String bestActor = null, worstActor = null;
        int best = 0, worst = 0;
        for (java.util.Map.Entry<java.util.UUID, int[]> e : data.cueStats.entrySet()) {
            CastMember m = data.cast.get(e.getKey());
            if (m == null) continue;
            if (e.getValue()[0] > best) {
                best = e.getValue()[0];
                bestActor = m.name;
            }
            if (e.getValue()[1] > worst) {
                worst = e.getValue()[1];
                worstActor = m.name;
            }
        }
        StringBuilder b = new StringBuilder("AWARDS\n");
        int n = 0;
        String h = top(haunted);
        if (h != null) {
            b.append("\nMost haunted:\n  ").append(h).append(" (").append(haunted.get(h)).append(")\n");
            n++;
        }
        String p = top(played);
        if (p != null) {
            b.append("\nMost impersonated:\n  ").append(p).append(" (").append(played.get(p)).append(")\n");
            n++;
        }
        if (bestActor != null) {
            b.append("\nBest performance:\n  ").append(bestActor).append(" (").append(best).append(" cue").append(best == 1 ? "" : "s").append(")\n");
            n++;
        }
        if (worstActor != null) {
            b.append("\nMissed their cue:\n  ").append(worstActor).append(" (").append(worst).append(")\n");
            n++;
        }
        return n == 0 ? null : b.toString();
    }

    @org.jetbrains.annotations.Nullable
    private static String top(java.util.Map<String, Integer> counts) {
        String top = null;
        for (java.util.Map.Entry<String, Integer> e : counts.entrySet()) {
            if (top == null || e.getValue() > counts.get(top)) top = e.getKey();
        }
        return top;
    }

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
        String awards = awards(data);
        if (awards != null) pages.add(Filterable.passThrough(Component.literal(awards)));
        int start = Math.max(0, bill.size() - (MAX_PAGES - pages.size()));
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
