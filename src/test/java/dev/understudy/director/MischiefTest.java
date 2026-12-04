package dev.understudy.director;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MischiefTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // 26.x binds item components while data packs load; a unit test has to do that step itself.
        net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS
                .build(net.minecraft.data.registries.VanillaRegistries.createLookup())
                .forEach(net.minecraft.core.component.DataComponentInitializers.PendingComponents::apply);
    }

    private static int total(SimpleContainer c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) n += c.getItem(i).getCount();
        return n;
    }

    @Test
    void framingMovesItemsWithoutLosingOrCopyingAny() {
        SimpleContainer victim = new SimpleContainer(27);
        victim.setItem(0, new ItemStack(Items.DIAMOND, 5));
        victim.setItem(4, new ItemStack(Items.IRON_INGOT, 32));
        victim.setItem(9, new ItemStack(Items.BREAD, 7));
        SimpleContainer framed = new SimpleContainer(27);
        framed.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        int before = total(victim) + total(framed);

        int moved = Mischief.moveStacks(victim, framed, 2, RandomSource.create(1));

        assertEquals(2, moved);
        assertEquals(before, total(victim) + total(framed), "nothing deleted, nothing duplicated");
        assertEquals(64, framed.getItem(0).getCount(), "existing stacks are never touched");
    }

    @Test
    void aFullChestTakesNothing() {
        SimpleContainer victim = new SimpleContainer(9);
        victim.setItem(0, new ItemStack(Items.DIAMOND, 5));
        SimpleContainer full = new SimpleContainer(1);
        full.setItem(0, new ItemStack(Items.DIRT, 64));
        assertEquals(0, Mischief.moveStacks(victim, full, 2, RandomSource.create(1)));
        assertEquals(5, victim.getItem(0).getCount());
    }
}
