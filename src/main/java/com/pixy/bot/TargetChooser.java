package com.pixy.bot;

import java.util.UUID;

/**
 * Stage 10 (pure logic): ONE place that decides which source owns a bot's target.
 * Priority, highest first:  DUEL  >  RETALIATION  >  MANUAL (add targeting)  >  TRACK  >  WAR  >  PEOPLE  >  NONE.
 * A bot keeps its current valid target unless a HIGHER-priority source offers one (no flip-flopping between equals).
 * Invalid / teammate targets are removed by the caller BEFORE this is asked (loyalty always wins).
 */
public final class TargetChooser {
    public enum Source { NONE, PEOPLE, WAR, TRACK, MANUAL, RETALIATION, DUEL }

    public record Choice(UUID target, Source source) {
        public static final Choice NONE = new Choice(null, Source.NONE);
    }

    private TargetChooser() { }

    /**
     * @param current        the bot's current valid target (or null)
     * @param currentSource  why it has it
     * @param retaliation    valid priority threat (or null)
     * @param manual         valid manual assignment (or null)
     * @param war            best war enemy (or null)
     * @param people         best global-people target (or null)
     */
    public static Choice choose(UUID current, Source currentSource, UUID retaliation, UUID manual, UUID war, UUID people) {
        return choose(current, currentSource, null, retaliation, manual, null, war, people);
    }

    public static Choice choose(UUID current, Source currentSource, UUID duel, UUID retaliation, UUID manual, UUID track, UUID war, UUID people) {
        Choice best = duel != null        ? new Choice(duel, Source.DUEL)
                    : retaliation != null ? new Choice(retaliation, Source.RETALIATION)
                    : manual != null      ? new Choice(manual, Source.MANUAL)
                    : track != null       ? new Choice(track, Source.TRACK)
                    : war != null         ? new Choice(war, Source.WAR)
                    : people != null      ? new Choice(people, Source.PEOPLE) : Choice.NONE;
        if (current != null && currentSource != null && currentSource.ordinal() >= best.source().ordinal()
                && currentSource != Source.NONE) return new Choice(current, currentSource);   // sticky
        return best.target() == null && current != null ? new Choice(current, currentSource) : best;
    }
}
