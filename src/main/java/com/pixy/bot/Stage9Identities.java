package com.pixy.bot;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 9: the 50 additional gaming usernames. Added to the identity pool AFTER the existing 50 (never replacing or
 * renaming any of them). The skin of each new name is borrowed from one of the existing identities' accounts (all
 * different from each other), because those accounts are known to exist; edit config/pixybot-identities.json to give
 * any name its own skin account.
 */
public final class Stage9Identities {
    private Stage9Identities() { }

    public static final String[] NAMES = {
        "NotYourRohan", "ItsRudra", "MrKabir", "DarkYash", "KillerArjun", "OPShiv", "ProKrish", "ToxicVeer", "RoyalRishi", "SilentRaj",
        "SavageSid", "UnknownRudra", "FoxyRohan", "CrazyFox", "ShadowWolf", "DemonAarav", "MrFox", "DarkPanther", "NinjaKabir", "GhostRishi",
        "AngryTiger", "WolfX", "BlackFox", "PsychoCat", "LuckyFox", "FrostWolf", "PhantomYash", "AlphaWolf", "GamingWithRohan", "ItsAaravYT",
        "RohanPlays", "YashGaming", "RudraYT", "HeyItsArjun", "ProWithRishi", "OfficialVeer", "ItsKrishOP", "AriseYT", "JustRudra", "ItsYourYash",
        "Zynox", "Xyro", "Damox", "Foxify", "Nexar", "Vexon", "Zyrex", "Draxon", "Xypher", "Foxzen"
    };

    public static List<IdentityEntry> list() {
        List<IdentityEntry> base = DefaultIdentities.list();
        List<IdentityEntry> out = new ArrayList<>(NAMES.length);
        for (int i = 0; i < NAMES.length; i++)
            out.add(new IdentityEntry(NAMES[i], base.get((i * 7 + 3) % base.size()).skin));   // 7 and 50 are coprime: all 50 skins differ
        return out;
    }
}
