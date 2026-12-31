package com.pixy.bot;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * Stage 9 (pure Java): picks the identity of the next bot so that no two active bots ever share a name.
 * 1. a free name from the identity pool (all 100 now), 2. when the pool is used up: a NEW name forged from two
 * identity names (KaizenVex...), 3. only if even that is exhausted: Bot<n>. Names of removed bots are free again
 * (the caller's `free` test looks at the bots that exist right now).
 */
public final class UniqueNames {
    private UniqueNames() { }

    /** @param free true if no active / spawning bot and no real player uses the name */
    public static IdentityEntry choose(List<IdentityEntry> pool, Predicate<String> free, Random rnd, IntSupplier fallbackCounter) {
        List<IdentityEntry> freeIds = new ArrayList<>();
        for (IdentityEntry e : pool) if (free.test(e.name)) freeIds.add(e);
        if (!freeIds.isEmpty()) return freeIds.get(rnd.nextInt(freeIds.size()));

        List<String> bases = new ArrayList<>();
        for (IdentityEntry e : pool) bases.add(e.name);
        String skin = pool.isEmpty() ? null : pool.get(rnd.nextInt(pool.size())).skin;
        String name = NameForge.make(bases, free, rnd);
        while (name == null) { String f = "Bot" + fallbackCounter.getAsInt(); if (free.test(f)) name = f; }
        return new IdentityEntry(name, skin);
    }
}
