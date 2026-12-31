package com.pixy.bot;

import java.util.Random;

/**
 * Stage 9 (pure Java): the playful "trolling" routine of one bot against one player:
 * APPROACH -> STRIKE (one or two controlled hits) -> BACKOFF (walk backwards, make distance) -> PAUSE (wait, strafe or
 * hop = change position) -> APPROACH again ... Never continuous combat: every round has a back-off and a pause.
 */
public final class TrollScript {
    public enum Phase { APPROACH, STRIKE, BACKOFF, PAUSE }

    // ---- outputs for this tick
    public boolean moveToward, sprint, hit, back, hop;
    public int strafe;                          // -1 / 0 / +1

    private final Random rnd;
    private Phase phase = Phase.APPROACH;
    private int hitsLeft, ticksInPhase, pauseLeft, strafeDir;
    private double backDist;
    private int rounds, hitsDone;

    public static final double STRIKE_RANGE = 2.9;

    public TrollScript(long seed) { rnd = new Random(seed ^ 0x7B011L); reset(); }

    public void reset() { phase = Phase.APPROACH; ticksInPhase = 0; rounds = 0; hitsDone = 0; clear(); }

    public Phase phase() { return phase; }
    public int rounds() { return rounds; }
    public int hitsDone() { return hitsDone; }

    private void clear() { moveToward = sprint = hit = back = hop = false; strafe = 0; }

    private void to(Phase p) { phase = p; ticksInPhase = 0; }

    /**
     * @param dist        distance to the player
     * @param attackReady the bot's attack cooldown is (almost) full
     * @param canHurt     it is acceptable to hit the player now (health high enough, etc.)
     * @param backBlocked there is no safe ground behind the bot
     */
    public void tick(double dist, boolean attackReady, boolean canHurt, boolean backBlocked) {
        clear();
        ticksInPhase++;
        switch (phase) {
            case APPROACH -> {
                moveToward = true;
                sprint = dist > 8.0;
                if (dist <= STRIKE_RANGE) { to(Phase.STRIKE); hitsLeft = 1 + rnd.nextInt(2); }
            }
            case STRIKE -> {
                if (dist > STRIKE_RANGE + 1.5) { to(Phase.APPROACH); return; }       // the player stepped away
                if (!canHurt) hitsLeft = 0;                                           // player is low: just a scare, no hits
                else if (attackReady && ticksInPhase >= 3 + rnd.nextInt(3)) { hit = true; hitsLeft--; hitsDone++; }
                if (hitsLeft <= 0 || ticksInPhase > 60) { to(Phase.BACKOFF); backDist = 4.5 + rnd.nextDouble() * 3.0; }
            }
            case BACKOFF -> {
                back = true;
                if (dist >= backDist || ticksInPhase > 70 || backBlocked) {
                    to(Phase.PAUSE);
                    pauseLeft = 50 + rnd.nextInt(90);                       // 2.5 - 7 s between rounds
                    int kind = rnd.nextInt(4);                                        // 2/4 strafe, 1/4 hop, 1/4 just stand
                    strafeDir = kind <= 1 ? (rnd.nextBoolean() ? 1 : -1) : 0;
                    if (kind == 2) hop = true;
                    rounds++;
                }
            }
            case PAUSE -> {
                strafe = strafeDir;
                if (--pauseLeft <= 0) to(Phase.APPROACH);
            }
        }
    }
}
