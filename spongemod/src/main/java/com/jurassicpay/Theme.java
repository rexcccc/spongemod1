package com.jurassicpay;

/**
 * Indo'sPark / Jurassic Reborn color palette with 4 full Raptor Squad themes:
 * BLUE / COMET (electric slate + Shooting Star),
 * ECHO / STAR (warm orange/amber + Space),
 * DELTA / OGRE (deep forest green + Taiga),
 * CHARLIE / GRIM (teal ocean abyss + Oblivion).
 */
public final class Theme {
    private Theme() {}

    // Base shared semantic colors
    public static final int OBSIDIAN_BG     = 0xEB0F1B2A;
    public static final int OBSIDIAN_SOLID  = 0xFF0F1B2A;
    public static final int PANEL_DARK      = 0xE6152233;
    public static final int AMBER_GOLD      = 0xFFFBBF24;
    public static final int AMBER_SOFT      = 0xFFFDE68A;
    public static final int INGEN_RED       = 0xFFF87171;
    public static final int INGEN_RED_DARK  = 0xFF7A1818;
    public static final int JUNGLE_GREEN    = 0xFF4ADE80;
    public static final int CREAM_TEXT      = 0xFFF4E8C1;
    public static final int MUTED_STONE     = 0xFF9FB0C2;
    public static final int BORDER_DARK     = 0xFF2B3E52;

    public enum SquadTheme {
        BLUE(
                "PATRICK", "Patrick", "Starfish",
                0xEB220E1D, 0xFF1A0A16, 0xFF2D1426, 0xFF150812,
                0xFFF472B6, 0xFFFBCFE8, 0xFF6B2854, 0xFFC79BB8
        ),
        ECHO(
                "MR_KRABS", "Mr Krabs", "Krusty Krab",
                0xEB240B0C, 0xFF1A0708, 0xFF331113, 0xFF160607,
                0xFFFBBF24, 0xFFFDE68A, 0xFF7F1D1D, 0xFFD4A79A
        ),
        DELTA(
                "OGRE", "Ogre", "Taiga",
                0xEB0E2218, 0xFF0A1A12, 0xFF142E21, 0xFF09160F,
                0xFF4ADE80, 0xFF86EFAC, 0xFF23523B, 0xFF9AC2AE
        ),
        CHARLIE(
                "SPONGEBOB", "SpongeBob", "Bikini Bottom",
                0xEB0E2026, 0xFF0A1820, 0xFF142B33, 0xFF0A141A,
                0xFF2DD4BF, 0xFF67E8F9, 0xFF1D4F5C, 0xFF94BCC4
        );

        public final String id;
        public final String label;
        public final String subtitle;
        public final int bg;
        public final int stripBg;
        public final int panel;
        public final int sparkBg;
        public final int accent;
        public final int accentSoft;
        public final int border;
        public final int muted;

        SquadTheme(String id, String label, String subtitle, int bg, int stripBg, int panel, int sparkBg,
                   int accent, int accentSoft, int border, int muted) {
            this.id = id;
            this.label = label;
            this.subtitle = subtitle;
            this.bg = bg;
            this.stripBg = stripBg;
            this.panel = panel;
            this.sparkBg = sparkBg;
            this.accent = accent;
            this.accentSoft = accentSoft;
            this.border = border;
            this.muted = muted;
        }

        public static final SquadTheme[] ACTIVE_THEMES = { CHARLIE, BLUE, ECHO };

        public static SquadTheme fromName(String s) {
            if (s == null) return CHARLIE;
            if (s.equalsIgnoreCase("PATRICK") || s.equalsIgnoreCase("BLUE")) return BLUE;
            if (s.equalsIgnoreCase("MR_KRABS") || s.equalsIgnoreCase("MRKRABS") || s.equalsIgnoreCase("KRABS") || s.equalsIgnoreCase("ECHO")) return ECHO;
            return CHARLIE;
        }
    }

    public static SquadTheme active() {
        return JurassicPayConfig.get().getSquadTheme();
    }

    public static int withAlpha(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    public static int mix(int bg, int fg, float a) {
        int br = (bg >> 16) & 0xFF, bgc = (bg >> 8) & 0xFF, bb = bg & 0xFF;
        int fr = (fg >> 16) & 0xFF, fgc = (fg >> 8) & 0xFF, fb = fg & 0xFF;
        int r = Math.round(br * (1f - a) + fr * a);
        int gc = Math.round(bgc * (1f - a) + fgc * a);
        int b = Math.round(bb * (1f - a) + fb * a);
        return (0xFF << 24) | (r << 16) | (gc << 8) | b;
    }
}
