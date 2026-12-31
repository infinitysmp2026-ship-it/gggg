package com.pixy.bot;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Stage 9 (pure Java): appends new identities to an existing pool. Existing entries are never changed, moved or removed. */
public final class IdentityMerge {
    private IdentityMerge() { }

    public static List<IdentityEntry> merge(List<IdentityEntry> existing, List<IdentityEntry> additions) {
        List<IdentityEntry> out = new ArrayList<>(existing);
        Set<String> names = new HashSet<>();
        for (IdentityEntry e : existing) names.add(e.name.toLowerCase(Locale.ROOT));
        for (IdentityEntry a : additions)
            if (names.add(a.name.toLowerCase(Locale.ROOT))) out.add(new IdentityEntry(a.name, a.skin));
        return out;
    }
}
