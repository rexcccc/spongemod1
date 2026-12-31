package com.jurassicpay;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.fabricmc.loader.api.FabricLoader;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;

/**
 * Centered floating Indo'sPark / Jurassic Reborn popup dashboard (MC 1.21.11 API compliant).
 * 7 tabs: Main, Safety, Animations, Alerts, Logs, Hotkeys, Settings.
 * Uses custom dark-themed clickable hitboxes (zero vanilla grey buttons overlapping bottom strips).
 */
public class SettingsScreen extends Screen {
    public enum Tab {
        MAIN("Main", true),
        HISTORY("History", true),
        SAFETY("Payment Settings", false),
        ORDER_ARROWS("Ely & Drag Arrows", false),
        ALERTS_FX("Alerts & FX", true),
        STREAM_CHAT("Stream Chat", true),
        HOTKEYS("Hotkeys", true),
        THEMES("Themes", true),
        ANIMATIONS("Animations", true),
        SETTINGS("Settings", true);

        public final String label;
        public final boolean showInBar;
        Tab(String label, boolean showInBar) {
            this.label = label;
            this.showInBar = showInBar;
        }
    }

    private record HitRect(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    private final Screen parent;
    private Tab activeTab = Tab.MAIN;
    private long tabSwitchMs = 0L;
    private long popupOpenMs = 0L;
    private int tabSlideDir = 1;
    private KeyMapping rebindingKey = null;
    private YearMonth historyMonth = YearMonth.now();
    private LocalDate selectedHistoryDay = LocalDate.now();
    private boolean historyShowLosses = false;
    private final List<HitRect> hitboxes = new ArrayList<>();
    private final List<CursorPt> cursorTrail = new ArrayList<>();
    private boolean cursorHidden = false;
    private int lastCursorX = -999, lastCursorY = -999;
    private long cursorClickMs = 0L;
    private int cursorClickX = 0, cursorClickY = 0;
    private record CursorPt(int x, int y, long ms) {}
    private int sliderX, sliderY, sliderW, sliderH;
    private boolean draggingSlider = false;
    private final float[] themeHoverAnim = new float[4];
    private long lastThemeAnimMs = System.currentTimeMillis();
    private EditBox channelBox;
    private EditBox prizeBox;
    private EditBox apexMinBox;
    private EditBox bigMinBox;
    private EditBox orderUpMinBox;
    private EditBox megaFxMinBox;
    private EditBox wumboMinBox;
    private EditBox patrickFxMinBox;
    private EditBox krabsBannerMinBox;
    private EditBox krabsFxMinBox;
    private EditBox elyArrowBox;
    private EditBox elyArrowItemBox;
    private EditBox dragHeadArrowBox;
    private EditBox dragHeadArrowItemBox;
    private EditBox elyOrderBox;
    private EditBox dragOrderBox;

    // Floating popup bounds calculated per frame/init
    private int wx, wy, ww, wh;
    private static final int HEADER_H = 24;
    private static final int FOOTER_H = 22;

    public SettingsScreen(Screen parent) {
        super(Component.literal("spongemod"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        computeWindowBounds();
        popupOpenMs = System.currentTimeMillis();
        StreamChatClient sc = StreamChatClient.get();
        GiveawayManager gm = GiveawayManager.get();

        channelBox = new EditBox(font, 0, 0, 100, 16, Component.literal("Channel"));
        channelBox.setMaxLength(32);
        channelBox.setValue(sc.channel == null ? "" : sc.channel);
        channelBox.setHint(Component.literal("channel name"));
        channelBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim().toLowerCase().replaceAll("^[@#]", "");
            sc.channel = clean;
        });
        channelBox.setVisible(false);
        channelBox.active = false;
        addRenderableWidget(channelBox);

        prizeBox = new EditBox(font, 0, 0, 80, 16, Component.literal("Prize"));
        prizeBox.setMaxLength(40);
        prizeBox.setValue(gm.prize == null ? "" : gm.prize);
        prizeBox.setHint(Component.literal("e.g. $500M"));
        prizeBox.setResponder(v -> gm.prize = v == null ? "" : v);
        prizeBox.setVisible(false);
        prizeBox.active = false;
        addRenderableWidget(prizeBox);

        JurassicPayConfig cfg = JurassicPayConfig.get();
        apexMinBox = new EditBox(font, 0, 0, 56, 15, Component.literal("Apex Min"));
        apexMinBox.setMaxLength(16);
        apexMinBox.setValue(cfg.minApexPopupThreshold == null ? "0" : cfg.minApexPopupThreshold);
        apexMinBox.setHint(Component.literal("e.g. 25M"));
        apexMinBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim().replace("$", "").replace(",", "");
            if (clean.isEmpty()) {
                cfg.minApexPopupThreshold = "0";
                cfg.save();
            } else {
                BigDecimal parsed = Money.parseCompact(clean);
                if (parsed != null && parsed.signum() >= 0) {
                    cfg.minApexPopupThreshold = clean;
                    cfg.save();
                }
            }
        });
        apexMinBox.setVisible(false);
        apexMinBox.active = false;
        addRenderableWidget(apexMinBox);

        bigMinBox = new EditBox(font, 0, 0, 56, 15, Component.literal("Big FX Min"));
        bigMinBox.setMaxLength(16);
        bigMinBox.setValue(cfg.bigPopupThreshold == null ? "500M" : cfg.bigPopupThreshold);
        bigMinBox.setHint(Component.literal("e.g. 250M"));
        bigMinBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim().replace("$", "").replace(",", "");
            if (!clean.isEmpty()) {
                BigDecimal parsed = Money.parseCompact(clean);
                if (parsed != null && parsed.signum() > 0) {
                    cfg.bigPopupThreshold = clean;
                    cfg.save();
                }
            }
        });
        bigMinBox.setVisible(false);
        bigMinBox.active = false;
        addRenderableWidget(bigMinBox);

        orderUpMinBox = new EditBox(font, 0, 0, 96, 15, Component.literal("Order Up Min"));
        orderUpMinBox.setMaxLength(18);
        orderUpMinBox.setValue(cfg.orderUpMinAmount == null ? "0" : cfg.orderUpMinAmount);
        orderUpMinBox.setHint(Component.literal("e.g. 500K, 25M"));
        orderUpMinBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim().replace("$", "").replace(",", "");
            if (clean.isEmpty()) {
                cfg.orderUpMinAmount = "0";
                cfg.save();
                return;
            }
            BigDecimal parsed = Money.parseCompact(clean);
            if (parsed != null && parsed.signum() >= 0) {
                cfg.orderUpMinAmount = clean;
                cfg.save();
            }
        });
        orderUpMinBox.setVisible(false);
        orderUpMinBox.active = false;
        addRenderableWidget(orderUpMinBox);

        megaFxMinBox = new EditBox(font, 0, 0, 96, 15, Component.literal("Mega FX Min"));
        megaFxMinBox.setMaxLength(18);
        megaFxMinBox.setValue(cfg.megaFxMinAmount == null ? "500M" : cfg.megaFxMinAmount);
        megaFxMinBox.setHint(Component.literal("e.g. 500M, 1B"));
        megaFxMinBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim().replace("$", "").replace(",", "");
            if (clean.isEmpty()) {
                cfg.megaFxMinAmount = "0";
                cfg.save();
                return;
            }
            BigDecimal parsed = Money.parseCompact(clean);
            if (parsed != null && parsed.signum() >= 0) {
                cfg.megaFxMinAmount = clean;
                cfg.save();
            }
        });
        megaFxMinBox.setVisible(false);
        megaFxMinBox.active = false;
        addRenderableWidget(megaFxMinBox);

        wumboMinBox = new EditBox(font, 0, 0, 96, 15, Component.literal("Wumbo Min"));
        wumboMinBox.setMaxLength(18);
        wumboMinBox.setValue(cfg.wumboMinAmount == null ? "0" : cfg.wumboMinAmount);
        wumboMinBox.setHint(Component.literal("e.g. 500K, 25M"));
        wumboMinBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim();
            if (clean.isEmpty()) {
                cfg.wumboMinAmount = "0";
                cfg.save();
                return;
            }
            BigDecimal parsed = Money.parseCompact(clean);
            if (parsed != null && parsed.signum() >= 0) {
                cfg.wumboMinAmount = clean;
                cfg.save();
            }
        });
        wumboMinBox.setVisible(false);
        wumboMinBox.active = false;
        addRenderableWidget(wumboMinBox);

        patrickFxMinBox = new EditBox(font, 0, 0, 96, 15, Component.literal("Patrick FX Min"));
        patrickFxMinBox.setMaxLength(18);
        patrickFxMinBox.setValue(cfg.patrickFxMinAmount == null ? "500M" : cfg.patrickFxMinAmount);
        patrickFxMinBox.setHint(Component.literal("e.g. 500M, 1B"));
        patrickFxMinBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim();
            if (clean.isEmpty()) {
                cfg.patrickFxMinAmount = "0";
                cfg.save();
                return;
            }
            BigDecimal parsed = Money.parseCompact(clean);
            if (parsed != null && parsed.signum() >= 0) {
                cfg.patrickFxMinAmount = clean;
                cfg.save();
            }
        });
        patrickFxMinBox.setVisible(false);
        patrickFxMinBox.active = false;
        addRenderableWidget(patrickFxMinBox);

        krabsBannerMinBox = new EditBox(font, 0, 0, 96, 15, Component.literal("Krabs Banner Min"));
        krabsBannerMinBox.setMaxLength(18);
        krabsBannerMinBox.setValue(cfg.krabsBannerMinAmount == null ? "0" : cfg.krabsBannerMinAmount);
        krabsBannerMinBox.setHint(Component.literal("e.g. 500K, 25M"));
        krabsBannerMinBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim();
            if (clean.isEmpty()) {
                cfg.krabsBannerMinAmount = "0";
                cfg.save();
                return;
            }
            BigDecimal parsed = Money.parseCompact(clean);
            if (parsed != null && parsed.signum() >= 0) {
                cfg.krabsBannerMinAmount = clean;
                cfg.save();
            }
        });
        krabsBannerMinBox.setVisible(false);
        krabsBannerMinBox.active = false;
        addRenderableWidget(krabsBannerMinBox);

        krabsFxMinBox = new EditBox(font, 0, 0, 96, 15, Component.literal("Krabs FX Min"));
        krabsFxMinBox.setMaxLength(18);
        krabsFxMinBox.setValue(cfg.krabsFxMinAmount == null ? "500M" : cfg.krabsFxMinAmount);
        krabsFxMinBox.setHint(Component.literal("e.g. 500M, 1B"));
        krabsFxMinBox.setResponder(v -> {
            String clean = v == null ? "" : v.trim();
            if (clean.isEmpty()) {
                cfg.krabsFxMinAmount = "0";
                cfg.save();
                return;
            }
            BigDecimal parsed = Money.parseCompact(clean);
            if (parsed != null && parsed.signum() >= 0) {
                cfg.krabsFxMinAmount = clean;
                cfg.save();
            }
        });
        krabsFxMinBox.setVisible(false);
        krabsFxMinBox.active = false;
        addRenderableWidget(krabsFxMinBox);

        elyArrowBox = new EditBox(font, 0, 0, 120, 15, Component.literal("Ely Arrow"));
        elyArrowBox.setMaxLength(48);
        elyArrowBox.setValue(cfg.elyArrowPrices == null ? "" : cfg.elyArrowPrices);
        elyArrowBox.setHint(Component.literal("e.g. 500M, 600M"));
        elyArrowBox.setResponder(v -> {
            cfg.elyArrowPrices = (v == null ? "" : v.trim());
            cfg.save();
        });
        elyArrowBox.setHint(Component.literal("Arrow $"));
        elyArrowBox.setVisible(false);
        elyArrowBox.active = false;
        addRenderableWidget(elyArrowBox);

        elyArrowItemBox = new EditBox(font, 0, 0, 60, 15, Component.literal("Ely Item $"));
        elyArrowItemBox.setMaxLength(24);
        elyArrowItemBox.setValue(cfg.elyArrowItemPrice == null ? "" : cfg.elyArrowItemPrice);
        elyArrowItemBox.setHint(Component.literal("Item $"));
        elyArrowItemBox.setResponder(v -> {
            cfg.elyArrowItemPrice = (v == null ? "" : v.trim());
            cfg.save();
        });
        elyArrowItemBox.setVisible(false);
        elyArrowItemBox.active = false;
        addRenderableWidget(elyArrowItemBox);

        dragHeadArrowBox = new EditBox(font, 0, 0, 120, 15, Component.literal("Drag Head Arrow"));
        dragHeadArrowBox.setMaxLength(48);
        dragHeadArrowBox.setValue(cfg.dragHeadArrowPrices == null ? "" : cfg.dragHeadArrowPrices);
        dragHeadArrowBox.setHint(Component.literal("e.g. 250M, 300M"));
        dragHeadArrowBox.setResponder(v -> {
            cfg.dragHeadArrowPrices = (v == null ? "" : v.trim());
            cfg.save();
        });
        dragHeadArrowBox.setHint(Component.literal("Arrow $"));
        dragHeadArrowBox.setVisible(false);
        dragHeadArrowBox.active = false;
        addRenderableWidget(dragHeadArrowBox);

        dragHeadArrowItemBox = new EditBox(font, 0, 0, 60, 15, Component.literal("Dragon Item $"));
        dragHeadArrowItemBox.setMaxLength(24);
        dragHeadArrowItemBox.setValue(cfg.dragHeadArrowItemPrice == null ? "" : cfg.dragHeadArrowItemPrice);
        dragHeadArrowItemBox.setHint(Component.literal("Item $"));
        dragHeadArrowItemBox.setResponder(v -> {
            cfg.dragHeadArrowItemPrice = (v == null ? "" : v.trim());
            cfg.save();
        });
        dragHeadArrowItemBox.setVisible(false);
        dragHeadArrowItemBox.active = false;
        addRenderableWidget(dragHeadArrowItemBox);

        elyOrderBox = new EditBox(font, 0, 0, 80, 15, Component.literal("Ely Order Cost"));
        elyOrderBox.setMaxLength(24);
        elyOrderBox.setValue(cfg.elyOrderBuyPrice == null ? "" : cfg.elyOrderBuyPrice);
        elyOrderBox.setHint(Component.literal("1 ely price"));
        elyOrderBox.setResponder(v -> {
            cfg.elyOrderBuyPrice = (v == null ? "" : v.trim());
            cfg.save();
        });
        elyOrderBox.setVisible(false);
        elyOrderBox.active = false;
        addRenderableWidget(elyOrderBox);

        dragOrderBox = new EditBox(font, 0, 0, 80, 15, Component.literal("Drag Order Cost"));
        dragOrderBox.setMaxLength(24);
        dragOrderBox.setValue(cfg.dragHeadOrderBuyPrice == null ? "" : cfg.dragHeadOrderBuyPrice);
        dragOrderBox.setHint(Component.literal("1 dragon head $"));
        dragOrderBox.setResponder(v -> {
            cfg.dragHeadOrderBuyPrice = (v == null ? "" : v.trim());
            cfg.save();
        });
        dragOrderBox.setVisible(false);
        dragOrderBox.active = false;
        addRenderableWidget(dragOrderBox);
    }

    private void computeWindowBounds() {
        ww = Math.max(410, Math.min(650, Math.round(width * 0.88f)));
        wh = Math.max(240, Math.min(390, Math.round(height * 0.84f)));
        wx = (width - ww) / 2;
        wy = (height - wh) / 2;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        cursorClickMs = System.currentTimeMillis();
        cursorClickX = (int) Math.round(mx);
        cursorClickY = (int) Math.round(my);
        if (activeTab == Tab.ALERTS_FX && sliderW > 0
                && mx >= sliderX && mx <= sliderX + sliderW
                && my >= sliderY - 4 && my <= sliderY + sliderH + 6) {
            draggingSlider = true;
            updateSlider(mx);
            return true;
        }
        for (int i = hitboxes.size() - 1; i >= 0; i--) {
            HitRect hr = hitboxes.get(i);
            if (hr.contains(mx, my)) {
                hr.action().run();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (draggingSlider) {
            updateSlider(event.x());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingSlider) {
            draggingSlider = false;
            JurassicPayConfig.get().save();
            return true;
        }
        return super.mouseReleased(event);
    }

    private void updateSlider(double mx) {
        double v = Math.max(0.0, Math.min(1.0, (mx - sliderX) / (double) Math.max(1, sliderW)));
        JurassicPayConfig.get().animationIntensity = v;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (rebindingKey != null) {
            int code = event.key();
            if (code == GLFW.GLFW_KEY_ESCAPE) {
                rebindingKey = null;
                return true;
            }
            if (code == GLFW.GLFW_KEY_BACKSPACE || code == GLFW.GLFW_KEY_DELETE) {
                rebindingKey.setKey(InputConstants.UNKNOWN);
                Notices.push("Keybind cleared", Theme.AMBER_GOLD);
            } else {
                rebindingKey.setKey(InputConstants.Type.KEYSYM.getOrCreate(code));
                Notices.push("Bound to " + rebindingKey.getTranslatedKeyMessage().getString(), Theme.JUNGLE_GREEN);
            }
            KeyMapping.resetMapping();
            if (minecraft != null && minecraft.options != null) {
                minecraft.options.save();
            }
            rebindingKey = null;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        computeWindowBounds();
        hitboxes.clear();
        sliderW = 0;

        Theme.SquadTheme th = Theme.active();
        JurassicPayConfig cfg = JurassicPayConfig.get();

        // Dim live Minecraft world behind floating popup
        long nowMs = System.currentTimeMillis();
        double animNow = (nowMs % 86_400_000L) / 1000.0;
        // Theme-specific popup open animation!
        float openDur = switch (th) {
            case CHARLIE -> 280f; // SpongeBob: buoyant bubble float
            case BLUE    -> 300f; // Patrick: goofy bounce & wobble
            case ECHO    -> 180f; // Mr Krabs: snappy cash-register slam
            default      -> 240f;
        };
        float openT = (!cfg.animPopupOpen || popupOpenMs == 0L) ? 1f : Math.min(1f, (nowMs - popupOpenMs) / openDur);
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        float openEase = openT >= 1f ? 1f : (float) (1.0 + c3 * Math.pow(openT - 1.0, 3) + c1 * Math.pow(openT - 1.0, 2));
        float openScale = 1f;
        float openShiftX = 0f;
        float openShiftY = 0f;
        if (openT < 1f) {
            switch (th) {
                case CHARLIE -> {
                    // SpongeBob: floats smoothly up from below like a bubble
                    float e = 1f - (1f - openT) * (1f - openT) * (1f - openT);
                    openScale = 0.90f + 0.10f * openEase;
                    openShiftY = (1f - e) * 28f;
                    openShiftX = (float) Math.sin(openT * Math.PI * 2.0) * (1f - openT) * 4f;
                }
                case BLUE -> {
                    // Patrick: bouncy cartoon pop with a playful wobble
                    openScale = 0.80f + 0.20f * openEase;
                    openShiftX = (float) Math.sin(openT * Math.PI * 3.0) * (1f - openT) * 8f;
                    openShiftY = (1f - Math.min(1f, openEase)) * 10f;
                }
                case ECHO -> {
                    // Mr Krabs: fast heavy drop slam from above
                    float e = 1f - (1f - openT) * (1f - openT);
                    openScale = 1.05f - 0.05f * e;
                    openShiftY = -(1f - e) * 24f;
                }
                default -> {
                    openScale = 0.88f + 0.12f * openEase;
                    openShiftY = (1f - openT) * 12f;
                }
            }
        }
        g.fill(0, 0, width, height, Theme.withAlpha(0xFF000000, 0.53f * Math.min(1f, openT * 1.4f)));
        g.pose().pushMatrix();
        if (openT < 1f) {
            float pcx = wx + ww / 2f;
            float pcy = wy + wh / 2f;
            g.pose().translate(pcx + openShiftX, pcy + openShiftY);
            g.pose().scale(openScale, openScale);
            g.pose().translate(-pcx, -pcy);
        }
        // Clean translucent glassmorphic frame (inspired by DonutSMP Streamer Utilitys)
        g.fill(wx + 3, wy + 3, wx + ww + 3, wy + wh + 3, 0x70000000);
        g.fill(wx, wy, wx + ww, wy + wh, Theme.withAlpha(th.bg, Math.min(0.84f, cfg.getPopupOpacity())));
        drawMenuThemeInsidePopup(g, th, animNow, wx + 1, wy + 1, wx + ww - 1, wy + wh - 1);
        drawBorder(g, wx, wy, ww, wh, Theme.mix(th.border, th.accent, 0.30f));

        // Sleek minimal header bar
        g.fill(wx + 1, wy + 1, wx + ww - 1, wy + HEADER_H, Theme.withAlpha(th.stripBg, 0.72f));
        g.fill(wx + 1, wy + HEADER_H, wx + ww - 1, wy + HEADER_H + 1, Theme.withAlpha(th.border, 0.75f));

        // Dynamic theme-matched pixel-art dino head emblem right next to Jurassic Reborn
        g.fill(wx + 8, wy + 3, wx + 26, wy + 21, th.sparkBg);
        drawBorder(g, wx + 8, wy + 3, 18, 18, th.accent);
        g.pose().pushMatrix();
        g.pose().translate(wx + 17f, wy + 12.5f);
        g.pose().scale(0.34f, 0.34f);
        drawThemeDinoHead(g, 0, 1, th);
        g.pose().popMatrix();

        // Top-left header name removed for cleaner bar

        // Top-right credit (scaled smaller using MC 1.21.11 Matrix3x2fStack) + X close button
        int closeX = wx + ww - 20;
        int closeY = wy + 4;
        boolean closeHover = mouseX >= closeX && mouseX <= closeX + 16 && mouseY >= closeY && mouseY <= closeY + 16;
        drawBtn(g, closeX, closeY, 16, 16, "X", closeHover ? Theme.INGEN_RED : th.panel, closeHover ? 0xFFFFFFFF : Theme.CREAM_TEXT, closeHover ? Theme.INGEN_RED : th.border,
                () -> minecraft.setScreen(parent));

        String credit = "Created by indominrex";
        g.pose().pushMatrix();
        float sc = 0.75f;
        g.pose().translate(closeX - 8 - font.width(credit) * sc, wy + 9);
        g.pose().scale(sc, sc);
        g.drawString(font, credit, 0, 0, th.muted, false);
        g.pose().popMatrix();

        // 7-tab pill bar (Safety moved inside Settings -> Payment Settings)
        List<Tab> visibleTabs = new ArrayList<>();
        for (Tab t : Tab.values()) {
            if (t.showInBar) visibleTabs.add(t);
        }
        int tabY = wy + HEADER_H + 6;
        int tabGap = 4;
        int tabH = 16;
        int totalW = ww - 24;
        int tabW = (totalW - (visibleTabs.size() - 1) * tabGap) / visibleTabs.size();
        int tx = wx + 12;
        for (Tab t : visibleTabs) {
            boolean active = (t == activeTab) || (t == Tab.SETTINGS && activeTab == Tab.SAFETY);
            boolean hov = mouseX >= tx && mouseX <= tx + tabW && mouseY >= tabY && mouseY <= tabY + tabH;
            if (active) {
                drawRoundedPill(g, tx, tabY, tabW, tabH, 6, Theme.withAlpha(Theme.mix(th.panel, th.accent, 0.26f), 0.92f), Theme.withAlpha(th.accent, 0.45f));
            } else if (hov) {
                drawRoundedPill(g, tx, tabY, tabW, tabH, 6, Theme.withAlpha(th.panel, 0.45f), Theme.withAlpha(th.border, 0.40f));
            }
            int fg = active ? th.accentSoft : (hov ? Theme.CREAM_TEXT : Theme.MUTED_STONE);
            g.drawString(font, t.label, tx + (tabW - font.width(t.label)) / 2, tabY + (tabH - 8) / 2, fg, false);
            final Tab pickTab = t;
            hitboxes.add(new HitRect(tx, tabY, tabW, tabH, () -> {
                if (pickTab != activeTab) {
                    tabSlideDir = pickTab.ordinal() >= activeTab.ordinal() ? 1 : -1;
                    tabSwitchMs = System.currentTimeMillis();
                    activeTab = pickTab;
                }
            }));
            tx += tabW + tabGap;
        }

        // Content area (strictly above footer strip!)
        int cx = wx + 12;
        int cy = tabY + tabH + 8;
        int cw = ww - 24;
        int ch = (wy + wh - FOOTER_H - 6) - cy;
        int sideW = 104;
        int mainW = cw - sideW - 10;

        if (channelBox != null) {
            boolean show = (activeTab == Tab.STREAM_CHAT);
            channelBox.setVisible(show);
            channelBox.active = show;
            if (!show) channelBox.setFocused(false);
        }
        if (prizeBox != null) {
            boolean show = (activeTab == Tab.STREAM_CHAT);
            prizeBox.setVisible(show);
            prizeBox.active = show;
            if (!show) prizeBox.setFocused(false);
        }
        if (apexMinBox != null) {
            boolean show = (activeTab == Tab.ALERTS_FX);
            apexMinBox.setVisible(show);
            apexMinBox.active = show;
            if (!show) apexMinBox.setFocused(false);
        }
        if (bigMinBox != null) {
            boolean show = (activeTab == Tab.ALERTS_FX);
            bigMinBox.setVisible(show);
            bigMinBox.active = show;
            if (!show) bigMinBox.setFocused(false);
        }
        if (orderUpMinBox != null) {
            boolean show = (activeTab == Tab.ANIMATIONS && th == Theme.SquadTheme.CHARLIE);
            orderUpMinBox.setVisible(show);
            orderUpMinBox.active = show;
            if (!show) orderUpMinBox.setFocused(false);
        }
        if (megaFxMinBox != null) {
            boolean show = (activeTab == Tab.ANIMATIONS && th == Theme.SquadTheme.CHARLIE);
            megaFxMinBox.setVisible(show);
            megaFxMinBox.active = show;
            if (!show) megaFxMinBox.setFocused(false);
        }
        if (wumboMinBox != null) {
            boolean show = (activeTab == Tab.ANIMATIONS && th == Theme.SquadTheme.BLUE);
            wumboMinBox.setVisible(show);
            wumboMinBox.active = show;
            if (!show) wumboMinBox.setFocused(false);
        }
        if (patrickFxMinBox != null) {
            boolean show = (activeTab == Tab.ANIMATIONS && th == Theme.SquadTheme.BLUE);
            patrickFxMinBox.setVisible(show);
            patrickFxMinBox.active = show;
            if (!show) patrickFxMinBox.setFocused(false);
        }
        if (krabsBannerMinBox != null) {
            boolean show = (activeTab == Tab.ANIMATIONS && th == Theme.SquadTheme.ECHO);
            krabsBannerMinBox.setVisible(show);
            krabsBannerMinBox.active = show;
            if (!show) krabsBannerMinBox.setFocused(false);
        }
        if (krabsFxMinBox != null) {
            boolean show = (activeTab == Tab.ANIMATIONS && th == Theme.SquadTheme.ECHO);
            krabsFxMinBox.setVisible(show);
            krabsFxMinBox.active = show;
            if (!show) krabsFxMinBox.setFocused(false);
        }
        if (elyArrowBox != null) {
            boolean show = (activeTab == Tab.ORDER_ARROWS);
            elyArrowBox.setVisible(show);
            elyArrowBox.active = show;
            if (!show) elyArrowBox.setFocused(false);
        }
        if (elyArrowItemBox != null) {
            boolean show = (activeTab == Tab.ORDER_ARROWS);
            elyArrowItemBox.setVisible(show);
            elyArrowItemBox.active = show;
            if (!show) elyArrowItemBox.setFocused(false);
        }
        if (dragHeadArrowBox != null) {
            boolean show = (activeTab == Tab.ORDER_ARROWS);
            dragHeadArrowBox.setVisible(show);
            dragHeadArrowBox.active = show;
            if (!show) dragHeadArrowBox.setFocused(false);
        }
        if (dragHeadArrowItemBox != null) {
            boolean show = (activeTab == Tab.ORDER_ARROWS);
            dragHeadArrowItemBox.setVisible(show);
            dragHeadArrowItemBox.active = show;
            if (!show) dragHeadArrowItemBox.setFocused(false);
        }
        if (elyOrderBox != null) {
            boolean show = (activeTab == Tab.ORDER_ARROWS);
            elyOrderBox.setVisible(show);
            elyOrderBox.active = show;
            if (!show) elyOrderBox.setFocused(false);
        }
        if (dragOrderBox != null) {
            boolean show = (activeTab == Tab.ORDER_ARROWS);
            dragOrderBox.setVisible(show);
            dragOrderBox.active = show;
            if (!show) dragOrderBox.setFocused(false);
        }

        // Smooth ease-out slide + fade transition whenever switching tabs
        float tabAge = cfg.animTabSlide ? Math.min(1f, (System.currentTimeMillis() - tabSwitchMs) / 200f) : 1f;
        float tabEase = 1f - (1f - tabAge) * (1f - tabAge) * (1f - tabAge);
        float slideX = (1f - tabEase) * 14f * tabSlideDir;
        float slideY = (1f - tabEase) * 3f;
        g.pose().pushMatrix();
        if (tabAge < 1f) {
            g.pose().translate(slideX, slideY);
        }
        switch (activeTab) {
            case MAIN -> renderMainTab(g, cx, cy, mainW, sideW, ch, mouseX, mouseY, th);
            case HISTORY -> renderHistoryTab(g, cx, cy, cw, ch, mouseX, mouseY, th);
            case SAFETY -> renderSafetyTab(g, cx, cy, mainW, sideW, ch, th, cfg);
            case ORDER_ARROWS -> renderOrderArrowsTab(g, cx, cy, mainW, sideW, ch, th, cfg);
            case ALERTS_FX -> renderAlertsFxTab(g, cx, cy, mainW, sideW, ch, th, cfg);
            case STREAM_CHAT -> renderStreamChatTab(g, cx, cy, cw, ch, th);
            case HOTKEYS -> renderHotkeysTab(g, cx, cy, cw, ch, th);
            case THEMES -> renderThemesTab(g, cx, cy, cw, ch, mouseX, mouseY, th, cfg);
            case ANIMATIONS -> renderAnimationsTab(g, cx, cy, mainW, sideW, ch, th, cfg);
            case SETTINGS -> renderSettingsTab(g, cx, cy, mainW, sideW, ch, th, cfg);
        }
        g.pose().popMatrix();
        if (tabAge < 1f) {
            // Soft fading glass wash across the content pane for a smooth cross-fade feel
            g.fill(cx, cy, cx + cw, cy + ch, Theme.withAlpha(th.bg, (1f - tabEase) * 0.42f));
        }

        // Bottom animated Raptor Squad strip (strictly inside footer!)
        if (false) { // Creature Strip removed
            int fy = wy + wh - FOOTER_H;
            g.fill(wx + 1, fy, wx + ww - 1, wy + wh - 1, th.stripBg);
            g.fill(wx + 1, fy, wx + ww - 1, fy + 1, Theme.mix(th.bg, th.accent, 0.45f));
            JurassicHud.drawThemeCreatureStrip(g, wx + 1, fy + 1, ww - 2, FOOTER_H - 2, th, true);
        }

        g.pose().popMatrix();

        super.render(g, mouseX, mouseY, partialTick);
        if (JurassicHud.isOrderUpActive()) {
            JurassicHud.drawOrderUpBanner(g, minecraft);
        }
        if (JurassicHud.isWumboActive()) {
            JurassicHud.drawWumboBanner(g, minecraft);
        }
        if (JurassicHud.isMegaFxActive()) {
            JurassicHud.drawMegaFx(g, minecraft);
        }
        if (JurassicHud.isPatrickFxActive()) {
            JurassicHud.drawPatrickFx(g, minecraft);
        }
        if (JurassicHud.isKrabsBannerActive()) {
            JurassicHud.drawKrabsBanner(g, minecraft);
        }
        if (JurassicHud.isKrabsFxActive()) {
            JurassicHud.drawKrabsFx(g, minecraft);
        }

        if (cfg.customCrosshair) {
            setCursorHidden(true);
            renderCustomPopupCursor(g, mouseX, mouseY, th);
        } else {
            setCursorHidden(false);
        }
    }

    @Override
    public void removed() {
        setCursorHidden(false);
        super.removed();
    }

    private void setCursorHidden(boolean hide) {
        if (this.cursorHidden == hide) return;
        this.cursorHidden = hide;
        if (this.minecraft != null && this.minecraft.getWindow() != null) {
            try {
                GLFW.glfwSetInputMode(
                        this.minecraft.getWindow().handle(),
                        GLFW.GLFW_CURSOR,
                        hide ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL
                );
            } catch (Throwable ignored) {}
        }
    }

    private void renderCustomPopupCursor(GuiGraphics g, int mx, int my, Theme.SquadTheme th) {
        long nowMs = System.currentTimeMillis();
        if (mx != lastCursorX || my != lastCursorY) {
            int dx = mx - lastCursorX;
            int dy = my - lastCursorY;
            if (lastCursorX < -500 || (dx * dx + dy * dy) >= 6) {
                cursorTrail.add(new CursorPt(mx, my, nowMs));
                if (cursorTrail.size() > 14) cursorTrail.remove(0);
                lastCursorX = mx;
                lastCursorY = my;
            }
        }
        cursorTrail.removeIf(p -> (nowMs - p.ms) > 340L);

        // Theme-matched fading motion trail
        for (int i = 0; i < cursorTrail.size(); i++) {
            CursorPt p = cursorTrail.get(i);
            float age = (nowMs - p.ms) / 340f;
            float alpha = (1f - age) * (1f - age) * 0.72f;
            if (alpha <= 0.03f) continue;
            switch (th) {
                case BLUE -> {
                    int c = (i % 2 == 0) ? 0xFF38BDF8 : 0xFFF97316;
                    g.fill(p.x, p.y, p.x + 1, p.y + 1, Theme.withAlpha(c, alpha));
                }
                case ECHO -> {
                    int c = (i % 2 == 0) ? 0xFFFEF08A : 0xFFFB923C;
                    g.fill(p.x, p.y, p.x + 1, p.y + 1, Theme.withAlpha(c, alpha));
                    if (i % 3 == 0) {
                        g.fill(p.x - 1, p.y, p.x + 2, p.y + 1, Theme.withAlpha(0xFFFEF08A, alpha * 0.45f));
                        g.fill(p.x, p.y - 1, p.x + 1, p.y + 2, Theme.withAlpha(0xFFFEF08A, alpha * 0.45f));
                    }
                }
                case DELTA -> {
                    int rise = Math.round(age * 4f);
                    int c = (i % 2 == 0) ? 0xFFBEF264 : 0xFF4ADE80;
                    g.fill(p.x, p.y - rise, p.x + 1, p.y - rise + 1, Theme.withAlpha(c, alpha));
                }
                case CHARLIE -> {
                    int rise = Math.round(age * 5f);
                    int c = Theme.withAlpha(0xFF67E8F9, alpha * 0.85f);
                    g.fill(p.x, p.y - rise, p.x + 2, p.y - rise + 2, c);
                    g.fill(p.x, p.y - rise, p.x + 1, p.y - rise + 1, Theme.withAlpha(0xFFFFFFFF, alpha * 0.9f));
                }
            }
        }

        // Smooth 24-point 1px click ripple
        long cElapsed = nowMs - cursorClickMs;
        if (cursorClickMs > 0L && cElapsed >= 0L && cElapsed < 280L) {
            float cp = cElapsed / 280f;
            float ease = 1f - (1f - cp) * (1f - cp);
            float fade = (1f - cp) * 0.85f;
            int rr = 3 + Math.round(ease * 10f);
            int rc = Theme.withAlpha(th.accentSoft, fade);
            for (int i = 0; i < 24; i++) {
                double ang = (Math.PI * 2.0 * i) / 24.0;
                int rx = cursorClickX + (int) Math.round(Math.cos(ang) * rr);
                int ry = cursorClickY + (int) Math.round(Math.sin(ang) * rr);
                g.fill(rx, ry, rx + 1, ry + 1, rc);
            }
        }

        // Two-pass theme-matched pixel pointer (hotspot at exact mx, my)
        for (int pass = 0; pass < 2; pass++) {
            boolean sh = (pass == 0);
            int ox = mx + (sh ? 1 : 0);
            int oy = my + (sh ? 1 : 0);
            int sd = 0xAA04060A;
            switch (th) {
                case BLUE -> {
                    // VELO: Sharp raptor-claw cyan/ice arrow with ember tip
                    int edge = sh ? sd : 0xFF0284C7;
                    int body = sh ? sd : 0xFF38BDF8;
                    int hi   = sh ? sd : 0xFFE0F2FE;
                    g.fill(ox, oy, ox + 1, oy + 9, edge);
                    g.fill(ox + 1, oy + 1, ox + 2, oy + 8, body);
                    g.fill(ox + 2, oy + 2, ox + 3, oy + 7, body);
                    g.fill(ox + 3, oy + 3, ox + 4, oy + 6, body);
                    g.fill(ox + 4, oy + 4, ox + 5, oy + 6, edge);
                    g.fill(ox + 5, oy + 5, ox + 6, oy + 6, edge);
                    g.fill(ox + 1, oy + 1, ox + 2, oy + 5, hi);
                    g.fill(ox + 2, oy + 7, ox + 3, oy + 10, edge);
                    g.fill(ox + 3, oy + 8, ox + 4, oy + 11, body);
                    // Glowing mini orange-hot tip at click hotspot
                    g.fill(ox, oy, ox + 1, oy + 1, sh ? sd : 0xFFF97316);
                }
                case ECHO -> {
                    // STAR: Sleek golden starlight arrow + white spark tip
                    int edge = sh ? sd : 0xFF9A3412;
                    int body = sh ? sd : 0xFFFB923C;
                    int gold = sh ? sd : 0xFFFEF08A;
                    g.fill(ox, oy, ox + 1, oy + 9, edge);
                    g.fill(ox + 1, oy + 1, ox + 2, oy + 8, body);
                    g.fill(ox + 2, oy + 2, ox + 3, oy + 7, body);
                    g.fill(ox + 3, oy + 3, ox + 4, oy + 6, gold);
                    g.fill(ox + 4, oy + 4, ox + 6, oy + 5, edge);
                    g.fill(ox + 1, oy + 1, ox + 2, oy + 4, gold);
                    g.fill(ox + 2, oy + 7, ox + 3, oy + 10, edge);
                    g.fill(ox + 3, oy + 8, ox + 4, oy + 10, gold);
                    g.fill(ox, oy, ox + 1, oy + 1, sh ? sd : 0xFFFFFFFF);
                }
                case DELTA -> {
                    // OGRE: Emerald leaf-blade jungle pointer w/ lime highlight
                    int edge = sh ? sd : 0xFF064E3B;
                    int body = sh ? sd : 0xFF16A34A;
                    int hi   = sh ? sd : 0xFF86EFAC;
                    g.fill(ox, oy, ox + 1, oy + 9, edge);
                    g.fill(ox + 1, oy + 1, ox + 2, oy + 8, body);
                    g.fill(ox + 2, oy + 2, ox + 3, oy + 7, body);
                    g.fill(ox + 3, oy + 3, ox + 4, oy + 6, body);
                    g.fill(ox + 4, oy + 4, ox + 6, oy + 5, edge);
                    g.fill(ox + 1, oy + 1, ox + 2, oy + 5, hi);
                    g.fill(ox + 2, oy + 7, ox + 3, oy + 10, edge);
                    g.fill(ox + 3, oy + 8, ox + 4, oy + 10, body);
                    g.fill(ox, oy, ox + 1, oy + 1, sh ? sd : 0xFFBEF264);
                }
                case CHARLIE -> {
                    // GRIM: Prismarine aqua trident-tip pointer w/ white specular glint
                    int edge = sh ? sd : 0xFF0F766E;
                    int body = sh ? sd : 0xFF2DD4BF;
                    int hi   = sh ? sd : 0xFFCFFAFE;
                    g.fill(ox, oy, ox + 1, oy + 9, edge);
                    g.fill(ox + 1, oy + 1, ox + 2, oy + 8, body);
                    g.fill(ox + 2, oy + 2, ox + 3, oy + 7, body);
                    g.fill(ox + 3, oy + 3, ox + 4, oy + 6, body);
                    g.fill(ox + 4, oy + 4, ox + 6, oy + 5, edge);
                    g.fill(ox + 1, oy + 1, ox + 2, oy + 5, hi);
                    g.fill(ox + 2, oy + 7, ox + 3, oy + 10, edge);
                    g.fill(ox + 3, oy + 8, ox + 4, oy + 10, hi);
                    g.fill(ox, oy, ox + 1, oy + 1, sh ? sd : 0xFFFFFFFF);
                }
            }
        }
    }

    private static final String[] SPRITE_AXOLOTL = {
        ".M............M.",
        "MM.M..PPPP..M.MM",
        ".mMPPPPPPPPPPMm.",
        "..mPPLLLLLLLPP..",
        "MMmPLLLLLLLLPmMM",
        ".mmPLLKKLLKKLP..",
        "..mPLLLLLLLLPm..",
        "MMmPLLSLLLLSLP..",
        ".mmPPLLLLLLPP...",
        "...PPPPSSPPPP...",
        "....PPssssPP....",
        ".....PPPPPP.....",
    };
    private static final String[] SPRITE_PIRANHA = {
        "...........BB.......",
        "..........BTTB......",
        ".........BTTggB.....",
        "..BB....BGGGGGGGB...",
        ".BTTB..BGGgggggGGB..",
        ".BTTB.BGGggGGGgGKKB.",
        "..BTTBGGGGGGGGGGKRB.",
        "..BTTBGGgGGGRRRGGGWB",
        ".BTTB.BGRRRRRRRRBBBB",
        ".BTTB..BRRRRRRRWBBWB",
        "..BB....BrrRRRRRRBB.",
        ".........BrrRRrrB...",
        "..........BBBBBB....",
        "....................",
    };
    private static final String[] SPRITE_SATURN = {
        "................",
        ".......OOOO.....",
        ".....OOYYYYOO...",
        "....OYYWWWWYYO..",
        "..QQOYYWWWWYOQ..",
        ".QYYQOOYYYYOYQ..",
        "QYYYYQQQOOQYYQ..",
        ".QQYYYYYYYYQQ...",
        "...QQOOOOOOQ....",
        "......OOOO......",
        "................",
        "................",
    };
    private static final String[] SPRITE_MARS = {
        "................",
        "......CCRR......",
        "....CCRRRRRR....",
        "...RRRRdRRRRR...",
        "...RRRddRRRrr...",
        "..RRRRRRRRrrrr..",
        "..RRRRRRRrrddrr.",
        "..RRRRrRRrrddrr.",
        "...RRrrrRRRRrr..",
        "...RRRRRRRRRR...",
        "....rrRRRRrr....",
        "......rrrr......",
    };

    private static int graphSpriteColor(char ch) {
        return switch (ch) {
            case 'M' -> 0xFFDB2777;
            case 'm' -> 0xFFEC4899;
            case 'P' -> 0xFFF472B6;
            case 'L' -> 0xFFFBCFE8;
            case 'S' -> 0xFFF9A8D4;
            case 'K' -> 0xFF18181B;
            case 'T' -> 0xFF0F766E;
            case 'D' -> 0xFF064E3B;
            case 'G' -> 0xFF047857;
            case 'g' -> 0xFF10B981;
            case 'R' -> 0xFFDC2626;
            case 'r' -> 0xFF991B1B;
            case 'd' -> 0xFF7F1D1D;
            case 'B' -> 0xFF111827;
            case 'W' -> 0xFFFFFFFF;
            case 'C' -> 0xFFFECACA;
            case 'O' -> 0xFFD97706;
            case 'Y' -> 0xFFFBBF24;
            case 'Q' -> 0xFFFDE68A;
            case 'y' -> 0xFFD99A00;
            case 'b' -> 0xFF7C4A21;
            case 'c' -> 0xFF38BDF8;
            case 'w' -> 0xFFE5E7EB;
            default -> 0;
        };
    }

    private static final String[] SPRITE_SPONGEBOB = {
        "..BBBBBBBBBBBB..",
        ".BYYYYyYYYYYyyB.",
        ".ByYYYYYYYYYYyB.",
        ".BYYWWWBWWWWYYB.",
        ".BYWccKWWccKWYB.",
        ".BYWWWWWWWWWwYB.",
        ".BYYYYYYyYYYYYB.",
        ".BYBWWWWWWWWBYB.",
        ".BYYBRWWRWWRBYB.",
        ".BYYYYBBBBBBYYB.",
        ".BYYYYyYYYYYYyB.",
        "..BBBBBBBBBBBB..",
        "..BWWWWWRWWWWB..",
        "..BbbbbRbbbbbb..",
        "...BBbbbbbBBb...",
        "....BYY..BYY....",
    };
    private static final String[] SPRITE_PLANKTON = {
        "..g........g..",
        "...g......g...",
        "...G......G...",
        "....G.BB.G....",
        "....BGGGGGB...",
        "...BGgGGggGB..",
        "...BGgBBBBGB..",
        "...BGQQQRQGB..",
        "...BGQQQQQGB..",
        "...BGgBBBBGB..",
        "...BGggGGgGB..",
        "...BGgKWWKGB..",
        "...BGgGGGGGB..",
        "...BGGgGGgGB..",
        "....BGGGGGB...",
        ".....B.B.B....",
        ".....B...B....",
        "..............",
    };

    /** Draws a crisp pixel-art marker at the graph live tip:
     *  UP (profit) -> SpongeBob | DOWN (loss) -> Plankton */
    private void drawThemeGraphMarker(GuiGraphics g, int cx, int cy, Theme.SquadTheme th, boolean goingUp) {
        String[] sprite = goingUp ? SPRITE_SPONGEBOB : SPRITE_PLANKTON;
        int ox = cx - sprite[0].length() / 2;
        int oy = cy - sprite.length / 2;
        for (int row = 0; row < sprite.length; row++) {
            String line = sprite[row];
            for (int col = 0; col < line.length(); col++) {
                int c = graphSpriteColor(line.charAt(col));
                if (c != 0) {
                    g.fill(ox + col, oy + row, ox + col + 1, oy + row + 1, c);
                }
            }
        }
    }

    private void renderMainTab(GuiGraphics g, int x, int y, int mainW, int sideW, int availH, int mx, int my, Theme.SquadTheme th) {
        ProfitTracker pt = ProfitTracker.get();
        BalanceHistory bh = BalanceHistory.get();
        BigDecimal net = pt.getNetProfit();
        int netCol = net.signum() > 0 ? Theme.JUNGLE_GREEN : (net.signum() < 0 ? Theme.INGEN_RED : Theme.CREAM_TEXT);

        long nowMs = System.currentTimeMillis();
        float pulse = 0.55f + 0.45f * (float) Math.sin(nowMs * 0.005);

        // TODAY hero card with subtle accent wash & live status pill
        int sumH = 34;
        drawRoundedPill(g, x, y, mainW, sumH, 4, Theme.withAlpha(th.panel, Math.min(0.68f, JurassicPayConfig.get().getButtonOpacity())), Theme.withAlpha(Theme.mix(th.border, th.accent, 0.32f), 0.80f));
        g.drawString(font, "TODAY'S PROFIT", x + 10, y + 4, th.muted, false);
        g.pose().pushMatrix();
        g.pose().translate(x + 10f, y + 15f);
        g.pose().scale(1.18f, 1.18f);
        g.drawString(font, ParkFont.bold(Money.formatSigned(net)), 0, 0, netCol, false);
        g.pose().popMatrix();
        String track = pt.tracking ? "LIVE" : "PAUSED";
        int badgeCol = pt.tracking ? Theme.JUNGLE_GREEN : Theme.AMBER_GOLD;
        int pillW = font.width(track) + 18;
        int pillX = x + mainW - pillW - 8;
        int pillY = y + 9;
        drawRoundedPill(g, pillX, pillY, pillW, 15, 5, Theme.withAlpha(badgeCol, 0.14f), Theme.withAlpha(badgeCol, 0.65f));
        g.fill(pillX + 6, pillY + 6, pillX + 9, pillY + 9, Theme.withAlpha(badgeCol, pt.tracking ? pulse : 0.9f));
        g.drawString(font, track, pillX + 12, pillY + 4, badgeCol, false);

        // Compute today's UP (peak high) and DOWN (lowest dip) directly from points + current net
        List<BalanceHistory.Point> raw = bh.points;
        double peakVal = Math.max(0.0, net.doubleValue());
        double lowVal = Math.min(0.0, net.doubleValue());
        for (BalanceHistory.Point p : raw) {
            if (p.value() > peakVal) peakVal = p.value();
            if (p.value() < lowVal) lowVal = p.value();
        }

        // Connected TODAY BALANCE chart with live UP / DOWN stats on the header
        int chartLabelY = y + sumH + 6;
        g.drawString(font, "TODAY BALANCE", x, chartLabelY, Theme.CREAM_TEXT, false);
        String lowTxt = "▼ " + Money.formatSigned(BigDecimal.valueOf(lowVal));
        String upTxt  = "▲ " + Money.formatSigned(BigDecimal.valueOf(peakVal));
        int lxEnd = x + mainW;
        g.drawString(font, lowTxt, lxEnd - font.width(lowTxt), chartLabelY, Theme.INGEN_RED, false);
        int upX = lxEnd - font.width(lowTxt) - 8 - font.width(upTxt);
        g.drawString(font, upTxt, upX, chartLabelY, Theme.JUNGLE_GREEN, false);

        int chartY = chartLabelY + 11;
        int btnH = 18;
        int btnY = y + availH - btnH;
        int splitY = btnY - 19;
        int statsY = splitY - 26;
        int chartH = Math.max(52, statsY - chartY - 14);
        int chartW = mainW - 46;

        g.fill(x, chartY, x + chartW, chartY + chartH, Theme.withAlpha(th.sparkBg, JurassicPayConfig.get().getButtonOpacity()));
        drawBorder(g, x, chartY, chartW, chartH, th.border);

        // Subtle horizontal dashed gridlines
        for (int r = 1; r <= 3; r++) {
            int gy = chartY + (chartH * r) / 4;
            for (int dx = 4; dx < chartW - 4; dx += 6) {
                g.fill(x + dx, gy, x + Math.min(chartW - 2, dx + 3), gy + 1, Theme.withAlpha(0xFFFFFFFF, 0.05f));
            }
        }
        // Time gridlines
        String[] times = {"00:00", "06:00", "12:00", "18:00", "24:00"};
        for (int i = 0; i < times.length; i++) {
            int gx = x + Math.round((chartW - 1) * (i / 4f));
            g.fill(gx, chartY + 1, gx + 1, chartY + chartH - 1, Theme.withAlpha(0xFFFFFFFF, 0.11f));
            int lx = i == 4 ? gx - font.width(times[i]) : (i == 0 ? gx : gx - font.width(times[i]) / 2);
            g.drawString(font, times[i], lx, chartY + chartH + 2, th.muted, false);
        }

        // Build chart points anchored at $0 so line is ALWAYS connected
        double minV = 0, maxV = 1, curV = net.doubleValue();
        for (BalanceHistory.Point p : raw) {
            minV = Math.min(minV, p.value());
            maxV = Math.max(maxV, p.value());
        }
        minV = Math.min(minV, curV);
        maxV = Math.max(maxV, curV);
        if (Math.abs(maxV - minV) < 1.0) { minV -= 100; maxV += 100; }
        double padV = (maxV - minV) * 0.16;
        minV -= padV;
        maxV += padV;

        int zeroY = chartY + chartH - (int) Math.round(((0 - minV) / (maxV - minV)) * (chartH - 14)) - 7;
        g.fill(x + 1, zeroY, x + chartW - 1, zeroY + 1, Theme.withAlpha(Theme.AMBER_GOLD, 0.40f));

        // Y-axis labels
        g.drawString(font, Money.format(BigDecimal.valueOf(maxV)), x + chartW + 3, chartY + 2, th.muted, false);
        g.drawString(font, Money.format(BigDecimal.valueOf(minV)), x + chartW + 3, chartY + chartH - 9, th.muted, false);

        int lastPx = x + 6;
        int lastPy = zeroY;
        int lineCol = net.signum() < 0 ? Theme.INGEN_RED : Theme.JUNGLE_GREEN;
        int fillCol = Theme.withAlpha(lineCol, 0.20f);

        int peakPx = -1, peakPy = -1;
        int lowPx = -1, lowPy = -1;
        int hoverIdx = -1, hoverPx = 0, hoverPy = 0;
        int bestHoverDist = 9999;
        boolean mouseInChart = mx >= x && mx <= x + chartW && my >= chartY && my <= chartY + chartH;

        if (raw.isEmpty()) {
            // Flat baseline anchored at $0
            drawChartSegment(g, x + 6, zeroY, x + chartW - 16, zeroY, lineCol, fillCol, chartY + chartH - 1);
            lastPx = x + chartW - 16;
            lastPy = zeroY;
        } else {
            int n = raw.size();
            int prevX = x + 6, prevY = zeroY;
            double bestPeak = -1e18, bestLow = 1e18;
            for (int i = 0; i < n; i++) {
                BalanceHistory.Point p = raw.get(i);
                int px = x + 6 + (int) Math.round((i / (double) Math.max(1, n - 1)) * (chartW - 22));
                int py = chartY + chartH - (int) Math.round(((p.value() - minV) / (maxV - minV)) * (chartH - 14)) - 7;
                drawChartSegment(g, prevX, prevY, px, py, lineCol, fillCol, chartY + chartH - 1);
                if (i < n - 1) g.fill(px - 1, py - 1, px + 2, py + 2, p.value() >= 0 ? Theme.JUNGLE_GREEN : Theme.INGEN_RED);
                if (p.value() > bestPeak) { bestPeak = p.value(); peakPx = px; peakPy = py; }
                if (p.value() < bestLow)  { bestLow  = p.value(); lowPx  = px; lowPy  = py; }
                if (mouseInChart) {
                    int dist = Math.abs(mx - px);
                    if (dist < bestHoverDist) { bestHoverDist = dist; hoverIdx = i; hoverPx = px; hoverPy = py; }
                }
                prevX = px;
                prevY = py;
            }
            lastPx = prevX;
            lastPy = prevY;

            // Floating Peak HIGH & Low DIP labels right on the graph
            if (peakPx >= 0 && bestPeak > 0.01 && Math.abs(peakPx - lastPx) > 26) {
                String pLbl = "▲" + Money.format(BigDecimal.valueOf(bestPeak));
                int plx = Math.max(x + 2, Math.min(x + chartW - font.width(pLbl) - 2, peakPx - font.width(pLbl) / 2));
                int ply = Math.max(chartY + 2, peakPy - 11);
                g.drawString(font, pLbl, plx, ply, Theme.JUNGLE_GREEN, false);
            }
            if (lowPx >= 0 && bestLow < -0.01 && Math.abs(lowPx - lastPx) > 26) {
                String lLbl = "▼" + Money.format(BigDecimal.valueOf(Math.abs(bestLow)));
                int llx = Math.max(x + 2, Math.min(x + chartW - font.width(lLbl) - 2, lowPx - font.width(lLbl) / 2));
                int lly = Math.min(chartY + chartH - 10, lowPy + 4);
                g.drawString(font, lLbl, llx, lly, Theme.INGEN_RED, false);
            }
        }

        // Current balance Y-axis pill
        int yPillY = Math.max(chartY, Math.min(chartY + chartH - 11, lastPy - 5));
        g.fill(x + chartW + 2, yPillY, x + mainW, yPillY + 11, lineCol);
        String yPillTxt = pt.hasBalance() ? Money.format(pt.getBalance()) : Money.formatSigned(net);
        g.drawString(font, yPillTxt, x + chartW + 4, yPillY + 2, 0xFF0A1016, false);

        // Live UP/DOWN pill right next to the SpongeBob/Plankton tip
        String tipTxt = (net.signum() >= 0 ? "▲ " : "▼ ") + Money.formatSigned(net);
        int tipW = font.width(tipTxt) + 8;
        int tipX = Math.max(x + 3, lastPx - tipW - 10);
        int tipY = Math.max(chartY + 2, Math.min(chartY + chartH - 13, lastPy - 6));
        drawRoundedPill(g, tipX, tipY, tipW, 11, 3, Theme.withAlpha(0xFF07161E, 0.90f), Theme.withAlpha(lineCol, 0.85f));
        g.drawString(font, tipTxt, tipX + 4, tipY + 2, lineCol, false);

        // Crisp live white dot + SpongeBob (up) / Plankton (down) marker
        g.fill(lastPx - 2, lastPy - 2, lastPx + 3, lastPy + 3, 0xFFFFFFFF);
        drawThemeGraphMarker(g, lastPx, lastPy - 12, th, net.signum() >= 0);

        // Interactive hover crosshair & exact UP/DOWN tooltip inside chart
        if (hoverIdx >= 0) {
            BalanceHistory.Point hp = raw.get(hoverIdx);
            int hc = hp.value() >= 0 ? Theme.JUNGLE_GREEN : Theme.INGEN_RED;
            g.fill(hoverPx, chartY + 1, hoverPx + 1, chartY + chartH - 1, Theme.withAlpha(0xFFFFFFFF, 0.45f));
            g.fill(hoverPx - 2, hoverPy - 2, hoverPx + 3, hoverPy + 3, hc);
            String hTime = String.format("%02d:%02d", Math.max(0, hp.minuteOfDay()) / 60, Math.max(0, hp.minuteOfDay()) % 60);
            String hVal = (hp.value() >= 0 ? "▲ " : "▼ ") + Money.formatSigned(BigDecimal.valueOf(hp.value()));
            String hTxt = hTime + "  " + hVal;
            int hw = font.width(hTxt) + 10;
            int hx = Math.max(x + 3, Math.min(x + chartW - hw - 3, hoverPx - hw / 2));
            int hy = chartY + 3;
            drawRoundedPill(g, hx, hy, hw, 12, 3, Theme.withAlpha(0xFF06131A, 0.94f), hc);
            g.drawString(font, hTxt, hx + 5, hy + 2, hc, false);
        }

        // 4 framed stat mini-cards with colored top accents
        int gap = 4;
        int cardW = (mainW - gap * 3) / 4;
        String[] sLabels = {"TOTAL NET", "BEST DAY", "WORST DAY", "AVG / DAY"};
        String[] sVals = {Money.formatSigned(net), Money.formatSigned(bh.getBestDay()), Money.formatSigned(bh.getWorstDay()), Money.formatSigned(bh.getAverageDay())};
        int[] sCols = {netCol, Theme.JUNGLE_GREEN, Theme.INGEN_RED, Theme.AMBER_GOLD};
        for (int i = 0; i < 4; i++) {
            int sx = x + i * (cardW + gap);
            g.fill(sx, statsY, sx + cardW, statsY + 23, Theme.withAlpha(th.panel, JurassicPayConfig.get().getButtonOpacity()));
            drawBorder(g, sx, statsY, cardW, 23, Theme.mix(th.border, sCols[i], 0.35f));
            g.fill(sx + 1, statsY + 1, sx + cardW - 1, statsY + 3, Theme.withAlpha(sCols[i], 0.85f));
            g.drawString(font, sLabels[i], sx + 4, statsY + 5, th.muted, false);
            g.drawString(font, sVals[i], sx + 4, statsY + 13, sCols[i], false);
        }

        // SPLIT SESSION button above PAUSE SESSION & RESET TODAY
        drawBtn(g, x, splitY, mainW, 16, "SPLIT SESSION", Theme.mix(th.panel, th.accent, 0.14f), th.accentSoft, th.accent, () -> {
            BalanceHistory.SavedSession saved = bh.saveSplitSession(pt.getNetProfit().doubleValue());
            pt.resetDay();
            bh.points.clear();
            bh.save();
            Notices.push("Saved " + saved.id + " • New session started!", th.accent);
        });

        // Custom dark themed action buttons lifted cleanly above footer!
        int bw = (mainW - 8) / 2;
        drawBtn(g, x, btnY, bw, btnH, pt.tracking ? "PAUSE SESSION" : "START SESSION", th.panel, Theme.CREAM_TEXT, th.accent,
                pt::toggleTracking);
        drawBtn(g, x + bw + 8, btnY, bw, btnH, "RESET TODAY", th.panel, Theme.INGEN_RED, Theme.INGEN_RED, () -> {
            pt.resetDay();
            bh.points.clear();
            bh.save();
            Notices.push("Sponge profit reset to $0", th.accent);
        });

        // Right-side IN-GAME BALANCE card + live 3D player skin card (stops cleanly above footer!)
        int rx = x + mainW + 10;
        drawBtn(g, rx, y, sideW, 18, "HUD Editor", th.panel, th.accentSoft, th.accent,
                () -> minecraft.setScreen(new HudEditorScreen(this)));

        // Live In-Game Balance card
        int by = y + 23;
        int balH = 36;
        g.fill(rx, by, rx + sideW, by + balH, Theme.withAlpha(Theme.mix(th.panel, Theme.AMBER_GOLD, 0.14f), JurassicPayConfig.get().getButtonOpacity()));
        drawBorder(g, rx, by, sideW, balH, Theme.AMBER_GOLD);
        g.fill(rx, by, rx + sideW, by + 2, Theme.AMBER_GOLD);
        g.fill(rx + 6, by + 7, rx + 12, by + 13, Theme.AMBER_GOLD);
        g.fill(rx + 7, by + 8, rx + 11, by + 12, 0xFFFFFCE8);
        String balLbl = pt.hasBalance() ? "BALANCE" : "NET PROFIT";
        g.drawString(font, balLbl, rx + 15, by + 6, th.muted, false);
        String balTxt = pt.hasBalance() ? Money.format(pt.getBalance()) : Money.formatSigned(pt.getNetProfit());
        if (balTxt.length() > 13) balTxt = balTxt.substring(0, 13);
        int balCol = pt.hasBalance() ? Theme.AMBER_GOLD : (pt.getNetProfit().signum() >= 0 ? Theme.JUNGLE_GREEN : Theme.INGEN_RED);
        g.drawString(font, balTxt, rx + sideW / 2 - font.width(balTxt) / 2, by + 20, balCol, false);

        int sy = by + balH + 6;
        int sh = Math.max(48, (y + availH) - sy);
        g.fill(rx, sy, rx + sideW, sy + sh, Theme.withAlpha(th.panel, JurassicPayConfig.get().getButtonOpacity()));
        g.fill(rx + 1, sy + 1, rx + sideW - 1, sy + sh / 2, Theme.withAlpha(th.accent, 0.06f));
        drawBorder(g, rx, sy, sideW, sh, Theme.mix(th.border, th.accent, 0.45f));
        // Clean border without thick left stripe
        // Subtle spotlight pedestal ring under avatar
        int podY = sy + sh - 22;
        g.fill(rx + 16, podY, rx + sideW - 16, podY + 2, Theme.withAlpha(th.accent, 0.40f));
        g.fill(rx + 26, podY - 1, rx + sideW - 26, podY + 3, Theme.withAlpha(th.accent, 0.16f));

        if (minecraft != null && minecraft.player != null) {
            int sc = Math.min(42, Math.max(24, sh / 3));
            float lockX = rx + sideW / 2f;
            float lockY = sy + (sh - 18) / 2f;
            // Locked facing forward (pass center instead of mouseX/mouseY)
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    g, rx + 4, sy + 4, rx + sideW - 4, sy + sh - 18,
                    sc, 0.0625f, lockX, lockY, minecraft.player
            );
            // Dino head overlay removed — show the player's actual in-game avatar & face cleanly!

            String name = minecraft.player.getName().getString();
            g.drawString(font, name, rx + sideW / 2 - font.width(name) / 2, sy + sh - 13, Theme.CREAM_TEXT, false);
        }
    }

    private static final String[] HEAD_BLUE = {
            "....OOOOOO..OOOO........",
            "...OMLLLLMOOLHHLOO......",
            "..ODMBBBBLLLLLLLMMOO....",
            ".ODMMBBBBMOOLLLLLMLOO...",
            ".ODMMMBBMODGGOLMLMMMO...",
            "ODMMMMBBMOOGGPMLNNMMMO..",
            "ODMMMBBMMOOOOLLLLLMMMO..",
            "ODMMMMBMMLLLLLLMMMMOO...",
            "ODMMMMMMLLMMMMORWRWRO...",
            "ODMMMMMOMMMMMORRRRRRO...",
            ".ODMMMMOOMLLORRRRRROO...",
            ".ODMMMDMOOORRRRRRROO....",
            "..ODMMDMMOORRRRWROO.....",
            "..ODMMDDMMMORWRWRO......",
            "...ODMDDMMMOMMLLLOO.....",
            "...ODMDMMLMMOOMLLMMO....",
            "....ODMDMMMMMOOOOOMO....",
            "....ODDDDDDDDO...OOO....",
            ".....OOOOOOOO...........",
            "........................"
    };

    private static final String[] HEAD_ECHO = {
            "...........OO...........",
            "..........OCLO..........",
            ".........OCHLCO.........",
            "........OCHHLLCO........",
            ".......OCHHHLLLCO.......",
            "......OOCHHHLLLCOO......",
            "....OODMMHHHHLLMMDOO....",
            "...ODMMLLMMMMMMLLMMDO...",
            "..ODMOOOGGMLLMGGOOOMDO..",
            ".ODMMOGWPMMLMMMPWGOOMDO.",
            ".ODMMOGGPPMMMMMPGGOMMDO.",
            "..ODMMOOEEMMMMMEEOOMDO..",
            "...ODMMMMMLLLLMMMMMDO...",
            ".....OOBBBBHHBBBBOO.....",
            "......OBBBNHHNBBBO......",
            ".......OBBBHHBBBO.......",
            "........OBBHHBBO........",
            ".........OBHHBO.........",
            "..........OHBO..........",
            "...........OO..........."
    };

    private static final String[] HEAD_DELTA = {
            ".......OOOOO..OOOOO.....",
            "......OMLLLMOOLHLLLO....",
            ".....ODMDLLLLLLNNLLMO...",
            "....ODMODGGOLLLLLLLLMO..",
            "...ODMMOOGGOLLLLLLLLMMO.",
            "...ODMMOOOOLLLLLOOOOOO..",
            "..ODMMLLLLLMMMMORWRWRWO.",
            "..ODMMOMLLMMMMORRRRRWRO.",
            "..ODMMOOMLLLLORRRRRRRO..",
            "..ODMMMOMTRRRORRRRRRO...",
            ".ODMMMMOMTTRRRRRRRROO...",
            ".ODMMMDMOOORRRRTTTRO....",
            ".ODMMMDMMOORRRTTTTWOO...",
            ".ODMMDDMMMLORWRRWRWMO...",
            "..ODMDDMMMLMORWWRWMLO...",
            "..ODMDDMMLMMOOMLLLLMO...",
            "...ODMDMMLLMMOOOOOOMO...",
            "...ODMDMMMMMOO...OOOO...",
            "....ODDDDDDDO...........",
            ".....OOOOOOO............"
    };

    private static final String[] HEAD_CHARLIE = {
            "...........OO...........",
            "..........OHHO..........",
            ".........OBHHBO.........",
            ".......OODMBHBMDOO......",
            "......ODMMMBBMMMMDO.....",
            ".....ODMMLLBBLLMMMDO....",
            "...OODMMLLBBBBLLMMDOO...",
            "..ODMMMLOOIMMIOLMLMMDO..",
            ".ODMMMLOIWPGGPWIOLMMMDO.",
            ".ODMMMOOIIPGGPIIOOMMMDO.",
            "..ODMMMOEEEMMEEEOOMMDO..",
            "...ODMMMMLBHHBLMMMMDO...",
            "....ODMMMLMHHMLMMMDO....",
            ".....ODMMMNMMNMMMDO.....",
            "......ODMMBBBBMMDO......",
            "......ODWMLHHMLWDO......",
            ".......OWMMHHMMWO.......",
            "........OWMHHMWO........",
            ".........OOHHOO.........",
            "...........OO..........."
    };

    /** Draws the full 24x20 dino head at exact 1:1 integer pixels (top-left ox, oy) with zero scaling blur/jaggies. */
    public static void drawDinoHeadCrisp(GuiGraphics g, int ox, int oy, Theme.SquadTheme th) {
        drawThemeDinoHeadAt(g, ox, oy, 1, th);
    }

    private static int dinoHeadColor(Theme.SquadTheme th, char c) {
        return switch (th) {
            case ECHO -> switch (c) { case 'O' -> 0xFF2A1205; case 'D' -> 0xFF7C2D12; case 'M' -> 0xFFC2410C; case 'L' -> 0xFFEA580C; case 'C' -> 0xFFD97706; case 'B' -> 0xFFF59E0B; case 'H' -> 0xFFFDE68A; case 'E' -> 0xFF431407; case 'G' -> 0xFFFEF08A; case 'P' -> 0xFF0F172A; case 'W' -> 0xFFFFFFFF; case 'N' -> 0xFF451A03; default -> 0; };
            case DELTA -> switch (c) { case 'O' -> 0xFF041A0D; case 'D' -> 0xFF0A3A1E; case 'M' -> 0xFF15803D; case 'L' -> 0xFF22C55E; case 'S' -> 0xFF4ADE80; case 'H' -> 0xFF86EFAC; case 'E' -> 0xFF062915; case 'G' -> 0xFFFBBF24; case 'P' -> 0xFF0A0F14; case 'W' -> 0xFFFFFFFF; case 'N' -> 0xFF052E16; case 'R' -> 0xFF7F1D1D; case 'T' -> 0xFFDC2626; default -> 0; };
            case CHARLIE -> switch (c) { case 'O' -> 0xFF041A24; case 'D' -> 0xFF0B3B4E; case 'M' -> 0xFF0E7490; case 'L' -> 0xFF06B6D4; case 'B' -> 0xFF2DD4BF; case 'H' -> 0xFFA5F3FC; case 'G' -> 0xFF14B8A6; case 'I' -> 0xFF67E8F9; case 'E' -> 0xFF082F49; case 'P' -> 0xFF020617; case 'W' -> 0xFFFFFFFF; case 'N' -> 0xFF052330; case 'R' -> 0xFF083344; default -> 0; };
            default -> switch (c) { case 'O' -> 0xFF06131F; case 'D' -> 0xFF0D3A50; case 'M' -> 0xFF155E75; case 'L' -> 0xFF2289A6; case 'C' -> 0xFF0284C7; case 'B' -> 0xFF38BDF8; case 'H' -> 0xFFBAE6FD; case 'E' -> 0xFF0F2B3D; case 'G' -> 0xFFFBBF24; case 'P' -> 0xFF090D16; case 'W' -> 0xFFFFFFFF; case 'R' -> 0xFF7F1D1D; default -> 0; };
        };
    }

    /** Horizontal run-length encoded pixel-art draw: identical pixels, ~3-5x fewer quads. */
    private static void drawThemeDinoHeadAt(GuiGraphics g, int ox, int oy, int px, Theme.SquadTheme th) {
        String[] rows = switch (th) {
            case ECHO -> HEAD_ECHO;
            case DELTA -> HEAD_DELTA;
            case CHARLIE -> HEAD_CHARLIE;
            default -> HEAD_BLUE;
        };
        for (int ry = 0; ry < rows.length; ry++) {
            String row = rows[ry];
            int len = row.length();
            int y0 = oy + ry * px;
            int y1 = y0 + px;
            int rx = 0;
            while (rx < len) {
                char c = row.charAt(rx);
                if (c == '.') {
                    rx++;
                    continue;
                }
                int end = rx + 1;
                while (end < len && row.charAt(end) == c) {
                    end++;
                }
                int col = dinoHeadColor(th, c);
                if (col != 0) {
                    g.fill(ox + rx * px, y0, ox + end * px, y1, col);
                }
                rx = end;
            }
        }
    }

    private static void drawThemeDinoHead(GuiGraphics g, int hx, int hy, Theme.SquadTheme th) {
        String[] rows = switch (th) {
            case ECHO -> HEAD_ECHO;
            case DELTA -> HEAD_DELTA;
            case CHARLIE -> HEAD_CHARLIE;
            default -> HEAD_BLUE;
        };
        int px = 2; // crisp 48x40 pixel-art mascot head
        int ox = hx - (rows[0].length() * px) / 2;
        int oy = hy - (rows.length * px) / 2 - 2;
        drawThemeDinoHeadAt(g, ox, oy, px, th);
    }

    private void renderHistoryTab(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my, Theme.SquadTheme th) {
        BalanceHistory bh = BalanceHistory.get();
        ProfitTracker pt = ProfitTracker.get();
        LocalDate today = LocalDate.now();

        // Split upper area: calendar+graph left, TOP 5 Profit/Loss panel right
        int statsH = 22;
        int sideGap = 5;
        int sideW = Math.min(106, Math.max(92, cw / 4 + 4));
        int mainW = cw - sideW - sideGap;
        int sessBarH = 22;
        int bodyH = ch - statsH - sessBarH - 6;

        // Top toolbar: [ < ]  Month  [ > ]  [ Today ]   MONTH pill
        int barH = 16;
        drawBtn(g, x, y, 16, barH, "<", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            historyMonth = historyMonth.minusMonths(1);
        });
        String mTitle = historyMonth.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH));
        int titleW = Math.max(54, font.width(mTitle) + 8);
        g.drawString(font, mTitle, x + 18 + (titleW - font.width(mTitle)) / 2, y + 4, th.accentSoft, false);
        int nx = x + 20 + titleW;
        drawBtn(g, nx, y, 16, barH, ">", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            historyMonth = historyMonth.plusMonths(1);
        });
        drawBtn(g, nx + 20, y, 38, barH, "Today", th.panel, Theme.CREAM_TEXT, th.accent, () -> {
            historyMonth = YearMonth.now();
            selectedHistoryDay = LocalDate.now();
        });

        long nowMs = System.currentTimeMillis();
        float pulse = 0.55f + 0.45f * (float) Math.sin(nowMs * 0.006);
        BigDecimal monthNet = bh.getMonthNet(historyMonth);
        int mCol = monthNet.signum() > 0 ? Theme.JUNGLE_GREEN : (monthNet.signum() < 0 ? Theme.INGEN_RED : th.muted);
        String mTxt = Money.formatSigned(monthNet);
        int mPillW = font.width(mTxt) + 10;
        int mPillX = x + mainW - mPillW;
        if (mPillX > nx + 60) {
            drawRoundedPill(g, mPillX, y + 1, mPillW, 14, 4, Theme.withAlpha(mCol, 0.16f), Theme.withAlpha(mCol, 0.72f));
            g.drawString(font, mTxt, mPillX + 5, y + 4, mCol, false);
        }

        // Weekday header (Mon .. Sun)
        int gridY = y + barH + 5;
        int colW = mainW / 7;
        int gapX = 1;
        int gapY = 1;
        String[] wk = {"Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"};
        for (int c = 0; c < 7; c++) {
            int cx = x + c * colW;
            g.drawString(font, wk[c], cx + (colW - font.width(wk[c])) / 2, gridY, th.muted, false);
        }
        gridY += 10;

        // Calendar grid rows
        LocalDate first = historyMonth.atDay(1);
        int firstOffset = first.getDayOfWeek().getValue() - 1;
        int daysInMonth = historyMonth.lengthOfMonth();
        int totalRows = (firstOffset + daysInMonth + 6) / 7;
        int calH = Math.min(76, Math.max(56, (bodyH * 44) / 100));
        int cellH = Math.max(10, (calH - (totalRows - 1) * gapY) / totalRows);

        double maxAbsDay = 1.0;
        for (int day = 1; day <= daysInMonth; day++) {
            BigDecimal dv = bh.getDayNet(historyMonth.atDay(day));
            if (dv != null) maxAbsDay = Math.max(maxAbsDay, dv.abs().doubleValue());
        }

        for (int day = 1; day <= daysInMonth; day++) {
            LocalDate d = historyMonth.atDay(day);
            int slot = firstOffset + (day - 1);
            int row = slot / 7;
            int col = slot % 7;
            int cellX = x + col * colW;
            int cellY = gridY + row * (cellH + gapY);
            int cellW = (col == 6) ? (x + mainW - cellX) : (colW - gapX);

            BigDecimal val = bh.getDayNet(d);
            boolean hasData = (val != null && val.signum() != 0);
            boolean isSel = d.equals(selectedHistoryDay);
            boolean isToday = d.equals(today);
            boolean hov = mx >= cellX && mx <= cellX + cellW && my >= cellY && my <= cellY + cellH;

            int bg = Theme.withAlpha(th.panel, JurassicPayConfig.get().getButtonOpacity());
            int topBarCol = 0;
            if (hasData) {
                float heat = 0.34f + 0.42f * (float) Math.min(1.0, val.abs().doubleValue() / maxAbsDay);
                bg = val.signum() > 0 ? Theme.mix(th.bg, 0xFF16A34A, heat) : Theme.mix(th.bg, 0xFFDC2626, heat);
                topBarCol = val.signum() > 0 ? Theme.JUNGLE_GREEN : Theme.INGEN_RED;
            }
            if (hov && !isSel) {
                bg = Theme.mix(bg, th.accent, 0.24f);
            }

            g.fill(cellX, cellY, cellX + cellW, cellY + cellH, bg);
            if (topBarCol != 0) {
                g.fill(cellX + 1, cellY + 1, cellX + cellW - 1, cellY + 3, topBarCol);
            }
            if (isSel) {
                drawBorder(g, cellX, cellY, cellW, cellH, Theme.AMBER_GOLD);
                g.fill(cellX - 1, cellY - 1, cellX + 4, cellY + 1, 0xFFFFFFFF);
                g.fill(cellX + cellW - 4, cellY - 1, cellX + cellW + 1, cellY + 1, 0xFFFFFFFF);
            } else if (isToday) {
                drawBorder(g, cellX, cellY, cellW, cellH, th.accent);
            } else if (hov) {
                drawBorder(g, cellX, cellY, cellW, cellH, th.accentSoft);
            } else {
                drawBorder(g, cellX, cellY, cellW, cellH, Theme.mix(th.bg, th.border, 0.7f));
            }

            g.drawString(font, String.valueOf(day), cellX + 3, cellY + Math.max(1, (cellH - 8) / 2), isSel ? 0xFFFFFFFF : Theme.CREAM_TEXT, false);

            if (hasData) {
                String amt = Money.formatSigned(val);
                int maxAmtW = cellW - font.width(String.valueOf(day)) - 5;
                if (font.width(amt) <= maxAmtW) {
                    g.drawString(font, amt, cellX + cellW - font.width(amt) - 2, cellY + Math.max(1, (cellH - 8) / 2),
                            val.signum() > 0 ? 0xFFDCFCE7 : 0xFFFEE2E2, false);
                }
            }

            final LocalDate pick = d;
            hitboxes.add(new HitRect(cellX, cellY, cellW, cellH, () -> selectedHistoryDay = pick));
        }

        // Bottom Graph for selected day (left column)
        int graphLabelY = gridY + totalRows * (cellH + gapY) + 5;
        List<BalanceHistory.Point> pts = bh.getDayPoints(selectedHistoryDay);
        BigDecimal selNet = bh.getDayNet(selectedHistoryDay);
        if (selNet == null) selNet = BigDecimal.ZERO;
        boolean isSelectedToday = selectedHistoryDay.equals(today);

        String graphTitle = "GRAPH - " + selectedHistoryDay.toString();
        g.drawString(font, graphTitle, x, graphLabelY + 2, th.accent, false);

        // Continue Graph & Carry to Tomorrow controls (updates ONLY the live Park Profit graph, History stays at $0)
        int ctrlY = graphLabelY - 1;
        int ctrlH = 12;
        boolean carryTom = pt.carryGraphToTomorrow;
        String tomLbl = carryTom ? "Tomorrow: ON" : "Tomorrow: OFF";
        int tomW = Math.max(62, font.width(tomLbl) + 8);
        int tomX = x + mainW - tomW;
        int tomCol = carryTom ? Theme.JUNGLE_GREEN : th.muted;
        drawBtn(g, tomX, ctrlY, tomW, ctrlH, tomLbl,
                carryTom ? Theme.mix(th.bg, Theme.JUNGLE_GREEN, 0.20f) : th.panel,
                tomCol, carryTom ? Theme.JUNGLE_GREEN : th.border, () -> {
                    pt.toggleCarryGraphToTomorrow();
                    Notices.push(pt.carryGraphToTomorrow
                            ? "Graph will continue tomorrow (History starts at $0)"
                            : "Tomorrow graph carry-over OFF", th.accent);
                });

        final BigDecimal carryDayNet = selNet;
        String contLbl = isSelectedToday ? "Bring Today" : "Continue Graph";
        int contW = Math.max(54, font.width(contLbl) + 8);
        int contX = tomX - contW - 3;
        if (contX > x + font.width(graphTitle) + 4) {
            drawBtn(g, contX, ctrlY, contW, ctrlH, contLbl,
                    Theme.mix(th.bg, th.accent, 0.16f), th.accentSoft, th.accent, () -> {
                        if (isSelectedToday) {
                            pt.carryGraphToTomorrow = true;
                            pt.save();
                            Notices.push("Today's graph (" + Money.formatSigned(carryDayNet) + ") will continue tomorrow", th.accent);
                        } else {
                            pt.setGraphCarryOffset(carryDayNet);
                            Notices.push("Graph continuing from " + Money.formatSigned(carryDayNet) + " (History starts at $0)", th.accent);
                        }
                    });
        }

        int axisH = 10;
        int chartY = graphLabelY + 12;
        int chartH = Math.max(30, (y + ch - statsH - axisH) - chartY);
        int pillW = 44;
        int chartW = mainW - pillW - 3;

        g.fill(x, chartY, x + chartW, chartY + chartH, Theme.withAlpha(th.sparkBg, JurassicPayConfig.get().getButtonOpacity()));
        drawBorder(g, x, chartY, chartW, chartH, th.border);

        for (int i = 1; i < 4; i++) {
            int gy = chartY + (chartH * i) / 4;
            for (int dx = 3; dx < chartW - 3; dx += 6) {
                g.fill(x + dx, gy, x + Math.min(chartW - 2, dx + 3), gy + 1, Theme.withAlpha(0xFFFFFFFF, 0.06f));
            }
        }
        for (int i = 1; i < 4; i++) {
            int gx = x + (chartW * i) / 4;
            g.fill(gx, chartY + 1, gx + 1, chartY + chartH - 1, Theme.withAlpha(0xFFFFFFFF, 0.11f));
        }

        double minV = 0.0, maxV = 0.0;
        for (BalanceHistory.Point p : pts) {
            if (p.value() < minV) minV = p.value();
            if (p.value() > maxV) maxV = p.value();
        }
        double span = Math.max(1.0, maxV - minV);
        minV -= span * 0.12;
        maxV += span * 0.12;
        span = maxV - minV;

        int zeroY = chartY + chartH - 3 - (int) (((0.0 - minV) / span) * (chartH - 6));
        zeroY = Math.max(chartY + 2, Math.min(chartY + chartH - 2, zeroY));
        g.fill(x + 1, zeroY, x + chartW - 1, zeroY + 1, Theme.withAlpha(Theme.AMBER_GOLD, 0.40f));

        int lineCol = selNet.signum() < 0 ? Theme.INGEN_RED : th.accent;
        int fillCol = Theme.withAlpha(lineCol, 0.16f);
        int lastPx = x + 4;
        int lastPy = zeroY;

        if (pts.isEmpty()) {
            g.fill(x + 2, zeroY, x + chartW - 2, zeroY + 1, Theme.withAlpha(lineCol, 0.45f));
            String emptyTxt = "No events on " + selectedHistoryDay.toString();
            g.drawString(font, emptyTxt, x + (chartW - font.width(emptyTxt)) / 2, chartY + (chartH - 8) / 2 - 4, th.muted, false);
            lastPx = x + chartW - 6;
            lastPy = zeroY;
        } else {
            int n = pts.size();
            int prevX = x + 2, prevY = zeroY;
            for (int i = 0; i < n; i++) {
                BalanceHistory.Point p = pts.get(i);
                int px = x + 4 + (int) ((p.minuteOfDay() / 1440.0) * (chartW - 10));
                int py = chartY + chartH - 3 - (int) (((p.value() - minV) / span) * (chartH - 6));
                py = Math.max(chartY + 2, Math.min(chartY + chartH - 2, py));
                if (i == 0) {
                    prevX = px;
                    prevY = py;
                } else {
                    drawLine(g, prevX, prevY, px, py, lineCol);
                    int loX = Math.min(prevX, px), hiX = Math.max(prevX, px);
                    for (int fx = loX; fx <= hiX; fx += 2) {
                        int topY = Math.min(prevY, py);
                        g.fill(fx, topY, fx + 1, Math.max(topY, zeroY), fillCol);
                    }
                    prevX = px;
                    prevY = py;
                }
                lastPx = px;
                lastPy = py;
            }
            int tipRad = 3 + (int) Math.round(pulse * 2.0);
            g.fill(lastPx - tipRad, lastPy - tipRad, lastPx + tipRad + 1, lastPy + tipRad + 1, Theme.withAlpha(lineCol, 0.28f * pulse));
            g.fill(lastPx - 2, lastPy - 2, lastPx + 3, lastPy + 3, 0xFFFFFFFF);
        }

        // Active carry-over chip inside top-left of chart with 1-click clear
        if (pt.hasGraphCarry()) {
            String carryTxt = "CARRY " + Money.formatSigned(pt.getGraphCarryOffset()) + " x";
            int cwTag = font.width(carryTxt) + 8;
            int cxTag = x + 3;
            int cyTag = chartY + 3;
            int cCol = pt.getGraphCarryOffset().signum() < 0 ? Theme.INGEN_RED : th.accent;
            g.fill(cxTag, cyTag, cxTag + cwTag, cyTag + 10, Theme.withAlpha(0xFF060A10, 0.78f));
            drawBorder(g, cxTag, cyTag, cwTag, 10, Theme.withAlpha(cCol, 0.80f));
            g.drawString(font, carryTxt, cxTag + 4, cyTag + 1, cCol, false);
            hitboxes.add(new HitRect(cxTag, cyTag, cwTag, 10, () -> {
                pt.clearGraphCarry();
                Notices.push("Graph carry-over cleared", th.accent);
            }));
        }

        // Y-axis pill inside left column
        int pillY = Math.max(chartY, Math.min(chartY + chartH - 11, lastPy - 5));
        g.fill(x + chartW + 2, pillY, x + mainW, pillY + 11, lineCol);
        String yPill = (selectedHistoryDay.equals(today) && pt.hasBalance())
                ? Money.format(pt.getBalance())
                : Money.formatSigned(selNet);
        g.drawString(font, yPill, x + chartW + 4, pillY + 2, 0xFF0A1016, false);

        // Time axis ticks
        int axY = chartY + chartH + 2;
        String[] ticks = {"00:00", "12:00", "24:00"};
        for (int i = 0; i < ticks.length; i++) {
            int tx = x + (chartW * i) / (ticks.length - 1);
            int ox = (i == ticks.length - 1) ? (tx - font.width(ticks[i])) : (i == 0 ? tx : tx - font.width(ticks[i]) / 2);
            g.drawString(font, ticks[i], ox, axY, th.muted, false);
        }

        // Right Column: TOP 5 Players (Profit / Loss with Swap button)
        int rx = x + mainW + sideGap;
        int ry = y;
        int rh = ch - statsH - 4;
        boolean showLosses = historyShowLosses;
        int modeCol = showLosses ? Theme.INGEN_RED : Theme.JUNGLE_GREEN;

        g.fill(rx, ry, rx + sideW, ry + rh, Theme.withAlpha(th.panel, JurassicPayConfig.get().getButtonOpacity()));
        drawBorder(g, rx, ry, sideW, rh, Theme.mix(th.border, modeCol, 0.45f));
        g.fill(rx + 1, ry + 1, rx + sideW - 1, ry + 3, modeCol);

        // Panel header + compact Swap button
        String headTitle = showLosses ? "TOP LOSS" : "TOP 5";
        g.drawString(font, headTitle, rx + 4, ry + 6, modeCol, false);

        int swapW = 30;
        int swapX = rx + sideW - swapW - 3;
        int swapY = ry + 4;
        drawBtn(g, swapX, swapY, swapW, 12, "Swap", Theme.mix(th.bg, modeCol, 0.20f), modeCol, Theme.withAlpha(modeCol, 0.7f),
                () -> historyShowLosses = !historyShowLosses);

        // Selected day subtitle
        g.drawString(font, selectedHistoryDay.toString(), rx + 5, ry + 19, th.muted, false);
        g.fill(rx + 5, ry + 29, rx + sideW - 5, ry + 30, Theme.mix(th.border, modeCol, 0.30f));

        List<BalanceHistory.PlayerStat> top = bh.getTopPlayersForDay(selectedHistoryDay, !showLosses, 5);
        int listTop = ry + 34;
        int listH = Math.max(40, rh - 38);

        if (top.isEmpty()) {
            String e1 = showLosses ? "No payouts sent" : "No profit from";
            String e2 = showLosses ? "on this day." : "players yet.";
            g.drawString(font, e1, rx + (sideW - font.width(e1)) / 2, listTop + listH / 2 - 9, th.muted, false);
            g.drawString(font, e2, rx + (sideW - font.width(e2)) / 2, listTop + listH / 2 + 1, th.muted, false);
        } else {
            double maxAbs = Math.max(1.0, top.get(0).net().abs().doubleValue());
            int rowH = Math.min(21, Math.max(16, listH / 5));
            for (int i = 0; i < top.size(); i++) {
                BalanceHistory.PlayerStat ps = top.get(i);
                int py = listTop + i * rowH;
                int innerW = sideW - 10;

                // Subtle row card tint (#1 gets a brighter highlight)
                int rowBg = i == 0 ? Theme.mix(th.bg, modeCol, 0.16f) : Theme.mix(th.bg, th.panel, 0.4f);
                g.fill(rx + 4, py, rx + sideW - 4, py + rowH - 2, rowBg);
                g.fill(rx + 4, py, rx + 6, py + rowH - 2, i == 0 ? modeCol : Theme.withAlpha(modeCol, 0.55f));

                String rank = "#" + (i + 1);
                int rankCol = i == 0 ? Theme.AMBER_GOLD : th.muted;
                g.drawString(font, rank, rx + 8, py + 3, rankCol, false);

                String amtStr = Money.formatSigned(ps.net());
                int amtW = font.width(amtStr);
                g.drawString(font, amtStr, rx + sideW - amtW - 7, py + 3, modeCol, false);

                int maxNameW = innerW - font.width(rank) - amtW - 12;
                String name = ps.player();
                if (font.width(name) > maxNameW && maxNameW > 12) {
                    while (name.length() > 1 && font.width(name + "..") > maxNameW) {
                        name = name.substring(0, name.length() - 1);
                    }
                    name = name + "..";
                }
                g.drawString(font, name, rx + 8 + font.width(rank) + 3, py + 3, Theme.CREAM_TEXT, false);

                // Proportional bar along bottom of row
                int barX = rx + 8;
                int barW = sideW - 15;
                int barY = py + rowH - 5;
                g.fill(barX, barY, barX + barW, barY + 2, th.sparkBg);
                float frac = (float) Math.min(1.0, ps.net().abs().doubleValue() / maxAbs);
                int fw = Math.max(2, Math.round(barW * frac));
                g.fill(barX, barY, barX + fw, barY + 2, Theme.withAlpha(modeCol, i == 0 ? 0.95f : 0.65f));
            }
        }

        // Saved Split Sessions strip with RESTART buttons (right above bottom stat cards)
        int sessY = y + ch - statsH - sessBarH - 2;
        g.fill(x, sessY, x + cw, sessY + sessBarH, Theme.withAlpha(th.panel, JurassicPayConfig.get().getButtonOpacity()));
        drawBorder(g, x, sessY, cw, sessBarH, Theme.mix(th.border, th.accent, 0.35f));
        g.drawString(font, "SAVED SESSIONS", x + 5, sessY + 7, th.accent, false);
        if (bh.savedSessions == null || bh.savedSessions.isEmpty()) {
            g.drawString(font, "None yet — click SPLIT SESSION on Main", x + 98, sessY + 7, th.muted, false);
        } else {
            int maxShow = Math.min(2, bh.savedSessions.size());
            int chipX = x + 96;
            int chipW = Math.max(90, (cw - 102 - (maxShow - 1) * 4) / maxShow);
            for (int si = 0; si < maxShow; si++) {
                BalanceHistory.SavedSession snap = bh.savedSessions.get(si);
                int scx = chipX + si * (chipW + 4);
                g.fill(scx, sessY + 3, scx + chipW, sessY + sessBarH - 3, th.sparkBg);
                drawBorder(g, scx, sessY + 3, chipW, sessBarH - 6, th.border);
                String lbl = snap.time + " " + Money.formatSigned(BigDecimal.valueOf(snap.netProfit));
                int lcol = snap.netProfit >= 0 ? Theme.JUNGLE_GREEN : Theme.INGEN_RED;
                g.drawString(font, lbl, scx + 4, sessY + 7, lcol, false);
                int rbw = 42;
                final BalanceHistory.SavedSession targetSnap = snap;
                drawBtn(g, scx + chipW - rbw - 2, sessY + 4, rbw, sessBarH - 8, "RESTART",
                        Theme.mix(th.panel, th.accent, 0.22f), th.accentSoft, th.accent, () -> {
                            bh.restoreSession(targetSnap);
                            activeTab = Tab.MAIN;
                            Notices.push("Restarted session " + targetSnap.id, th.accent);
                        });
            }
        }

        // Bottom 4 framed stat mini-cards (full width)
        int sy = y + ch - statsH;
        int sGap = 4;
        int sCardW = (cw - sGap * 3) / 4;
        int netCol = selNet.signum() > 0 ? Theme.JUNGLE_GREEN : (selNet.signum() < 0 ? Theme.INGEN_RED : Theme.CREAM_TEXT);
        String balTxt = pt.hasBalance() ? Money.format(pt.getBalance()) : Money.formatSigned(pt.getNetProfit());
        String[] hLabels = {"DAY NET", "EVENTS", "BALANCE", "MONTH NET"};
        String[] hVals = {Money.formatSigned(selNet), String.valueOf(bh.getDayEvents(selectedHistoryDay)), balTxt, Money.formatSigned(monthNet)};
        int[] hCols = {netCol, th.accentSoft, Theme.AMBER_GOLD, mCol};
        for (int i = 0; i < 4; i++) {
            int scx = x + i * (sCardW + sGap);
            g.fill(scx, sy, scx + sCardW, sy + statsH, Theme.withAlpha(th.panel, JurassicPayConfig.get().getButtonOpacity()));
            drawBorder(g, scx, sy, sCardW, statsH, Theme.mix(th.border, hCols[i], 0.35f));
            g.fill(scx + 1, sy + 1, scx + sCardW - 1, sy + 3, Theme.withAlpha(hCols[i], 0.85f));
            g.drawString(font, hLabels[i], scx + 4, sy + 4, th.muted, false);
            g.drawString(font, hVals[i], scx + 4, sy + 12, hCols[i], false);
        }
    }

    private void renderOrderArrowsTab(GuiGraphics g, int x, int y, int mainW, int sideW, int availH, Theme.SquadTheme th, JurassicPayConfig cfg) {
        g.drawString(font, "ELY & DRAGON HEAD ARROWS", x, y + 2, Theme.AMBER_GOLD, false);
        drawBtn(g, x + mainW - 62, y - 2, 62, 14, "< Settings", th.panel, th.accentSoft, th.border, () -> activeTab = Tab.SETTINGS);
        int ry = y + 16;
        ry = toggleRow(g, x, ry, mainW, "Order Arrow Tracking", cfg.orderArrowsEnabled, th, () -> {
            cfg.orderArrowsEnabled = !cfg.orderArrowsEnabled;
            cfg.save();
        });

        // 2x2 grid: Left = PAID arrows (2 boxes: Arrow $ + Item $) | Right = ORDERED (1 item $ -> auto 2x!)
        int colGap = 6;
        int colW = (mainW - colGap) / 2;
        int colR = x + colW + colGap;
        int colRW = mainW - colW - colGap;
        int cardH = 39;

        // Top-Left: ELY ARROW (2 boxes: arrow price + item price)
        ry += 4;
        g.fill(x, ry, x + colW, ry + cardH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, x, ry, colW, cardH, Theme.mix(th.border, th.accent, 0.45f));
        g.fill(x, ry, x + colW, ry + 2, th.accent);
        drawPixelElytra(g, x + 6, ry + 5, th);
        g.drawString(font, "ELY ARROW", x + 21, ry + 5, th.accentSoft, false);
        int bwL = Math.max(28, (colW - 36) / 2);
        if (elyArrowBox != null) {
            elyArrowBox.setX(x + 6);
            elyArrowBox.setY(ry + 18);
            elyArrowBox.setWidth(bwL);
        }
        if (elyArrowItemBox != null) {
            elyArrowItemBox.setX(x + 9 + bwL);
            elyArrowItemBox.setY(ry + 18);
            elyArrowItemBox.setWidth(bwL);
        }
        drawBtn(g, x + colW - 21, ry + 18, 16, 15, "X", th.bg, Theme.INGEN_RED, Theme.INGEN_RED, () -> {
            cfg.elyArrowPrices = "";
            cfg.elyArrowItemPrice = "";
            cfg.save();
            if (elyArrowBox != null) elyArrowBox.setValue("");
            if (elyArrowItemBox != null) elyArrowItemBox.setValue("");
        });

        // Top-Right: ELY ORDERS
        g.fill(colR, ry, colR + colRW, ry + cardH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, colR, ry, colRW, cardH, Theme.mix(th.border, th.accent, 0.45f));
        g.fill(colR, ry, colR + colRW, ry + 2, th.accent);
        drawPixelElytra(g, colR + 6, ry + 5, th);
        g.drawString(font, "ELY ORDERS", colR + 21, ry + 5, th.accentSoft, false);
        if (cfg.elyOrderBuyPrice != null && !cfg.elyOrderBuyPrice.isBlank()) {
            BigDecimal e2 = cfg.getOrder2xCost("Ely Arrow", BigDecimal.ZERO);
            if (e2.signum() > 0) {
                String e2Txt = "2x -" + Money.format(e2);
                int e2x = colR + colRW - font.width(e2Txt) - 5;
                if (e2x > colR + 21 + font.width("ELY ORDERS") + 3) {
                    g.drawString(font, e2Txt, e2x, ry + 5, Theme.INGEN_RED, false);
                }
            }
        }
        if (elyOrderBox != null) {
            elyOrderBox.setX(colR + 6);
            elyOrderBox.setY(ry + 18);
            elyOrderBox.setWidth(Math.max(40, colRW - 30));
        }
        drawBtn(g, colR + colRW - 21, ry + 18, 16, 15, "X", th.bg, Theme.INGEN_RED, Theme.INGEN_RED, () -> {
            cfg.elyOrderBuyPrice = "";
            cfg.save();
            if (elyOrderBox != null) elyOrderBox.setValue("");
        });

        // Bottom-Left: DRAGON HEAD (2 boxes: arrow price + item price)
        ry += cardH + 5;
        g.fill(x, ry, x + colW, ry + cardH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, x, ry, colW, cardH, Theme.mix(th.border, Theme.AMBER_GOLD, 0.45f));
        g.fill(x, ry, x + colW, ry + 2, Theme.AMBER_GOLD);
        drawPixelDragonHead(g, x + 6, ry + 3, th);
        g.drawString(font, "DRAGON HEAD", x + 21, ry + 5, Theme.AMBER_GOLD, false);
        if (dragHeadArrowBox != null) {
            dragHeadArrowBox.setX(x + 6);
            dragHeadArrowBox.setY(ry + 18);
            dragHeadArrowBox.setWidth(bwL);
        }
        if (dragHeadArrowItemBox != null) {
            dragHeadArrowItemBox.setX(x + 9 + bwL);
            dragHeadArrowItemBox.setY(ry + 18);
            dragHeadArrowItemBox.setWidth(bwL);
        }
        drawBtn(g, x + colW - 21, ry + 18, 16, 15, "X", th.bg, Theme.INGEN_RED, Theme.INGEN_RED, () -> {
            cfg.dragHeadArrowPrices = "";
            cfg.dragHeadArrowItemPrice = "";
            cfg.save();
            if (dragHeadArrowBox != null) dragHeadArrowBox.setValue("");
            if (dragHeadArrowItemBox != null) dragHeadArrowItemBox.setValue("");
        });

        // Bottom-Right: DRAGON ORDERS
        g.fill(colR, ry, colR + colRW, ry + cardH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, colR, ry, colRW, cardH, Theme.mix(th.border, Theme.AMBER_GOLD, 0.45f));
        g.fill(colR, ry, colR + colRW, ry + 2, Theme.AMBER_GOLD);
        drawPixelDragonHead(g, colR + 6, ry + 3, th);
        g.drawString(font, "DRAGON HEAD ORDERS", colR + 21, ry + 5, Theme.AMBER_GOLD, false);
        if (cfg.dragHeadOrderBuyPrice != null && !cfg.dragHeadOrderBuyPrice.isBlank()) {
            BigDecimal d2 = cfg.getOrder2xCost("Dragon Head", BigDecimal.ZERO);
            if (d2.signum() > 0) {
                String d2Txt = "2x -" + Money.format(d2);
                int d2x = colR + colRW - font.width(d2Txt) - 5;
                if (d2x > colR + 21 + font.width("DRAGON HEAD ORDERS") + 3) {
                    g.drawString(font, d2Txt, d2x, ry + 5, Theme.INGEN_RED, false);
                }
            }
        }
        if (dragOrderBox != null) {
            dragOrderBox.setX(colR + 6);
            dragOrderBox.setY(ry + 18);
            dragOrderBox.setWidth(Math.max(40, colRW - 30));
        }
        drawBtn(g, colR + colRW - 21, ry + 18, 16, 15, "X", th.bg, Theme.INGEN_RED, Theme.INGEN_RED, () -> {
            cfg.dragHeadOrderBuyPrice = "";
            cfg.save();
            if (dragOrderBox != null) dragOrderBox.setValue("");
        });

        // Pending queued orders box (full width below 2x2 grid)
        ry += cardH + 5;
        int queueH = Math.max(40, (y + availH) - ry - 14);
        ProfitTracker pt = ProfitTracker.get();
        List<ProfitTracker.PendingArrowOrder> queue = pt.getPendingArrowOrders();
        g.fill(x, ry, x + mainW, ry + queueH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, x, ry, mainW, queueH, th.border);
        g.drawString(font, "PENDING ELY / DRAGON HEAD ORDERS (" + queue.size() + ")", x + 8, ry + 5, th.accent, false);
        if (!queue.isEmpty()) {
            drawBtn(g, x + mainW - 22, ry + 3, 16, 12, "X", th.bg, Theme.INGEN_RED, Theme.INGEN_RED, () -> {
                pt.clearPendingArrowOrders();
                Notices.push("Pending arrow orders cleared", Theme.AMBER_GOLD);
            });
            int qy = ry + 18;
            for (int i = 0; i < Math.min(3, queue.size()); i++) {
                if (qy + 14 > ry + queueH) break;
                final int idx = i;
                ProfitTracker.PendingArrowOrder ord = queue.get(i);
                String typeLbl = ord.type().contains("Ely") ? "ely arrow" : "dragon head";
                String statusLbl = ord.displayStatus();
                String priceLbl = " " + Money.format(ord.paidAmount());
                int tailW = font.width(statusLbl) + font.width(priceLbl);
                int statusCol = "ORDERED".equalsIgnoreCase(statusLbl) ? Theme.AMBER_GOLD : Theme.JUNGLE_GREEN;
                String baseTxt = ord.player() + " " + typeLbl + " ";
                int maxBaseW = mainW - 88 - tailW;
                while (baseTxt.length() > 8 && font.width(baseTxt) > maxBaseW) {
                    baseTxt = baseTxt.substring(0, baseTxt.length() - 3) + ".. ";
                }
                int sx0 = x + 8;
                g.drawString(font, baseTxt, sx0, qy + 3, Theme.CREAM_TEXT, false);
                int sx1 = sx0 + font.width(baseTxt);
                g.drawString(font, statusLbl, sx1, qy + 3, statusCol, false);
                g.drawString(font, priceLbl, sx1 + font.width(statusLbl), qy + 3, th.accentSoft, false);
                // WON = deduct item cost (PAID uses Item $ box; ORDERED uses Order $ x2!)
                drawBtn(g, x + mainW - 72, qy, 32, 13, "WON", Theme.mix(th.bg, Theme.INGEN_RED, 0.24f), Theme.INGEN_RED, Theme.INGEN_RED, () -> {
                    ProfitTracker.PendingArrowOrder done = pt.removePendingArrowOrder(idx);
                    if (done != null) {
                        BigDecimal fullCost = cfg.getArrowWinCost(done.type(), done.displayStatus(), done.paidAmount());
                        pt.addBuy(fullCost);
                        BalanceHistory.get().recordPlayerDelta(done.player(), fullCost.negate());
                        BalanceHistory.get().addLog(done.type() + " WON by " + done.player() + " (-" + Money.format(fullCost) + ")", false);
                        Notices.push(done.player() + " WON -> -" + Money.format(fullCost), Theme.INGEN_RED);
                    }
                });
                // LOST = kept payment (+ profit stays up)
                drawBtn(g, x + mainW - 37, qy, 32, 13, "LOST", Theme.mix(th.bg, Theme.JUNGLE_GREEN, 0.22f), Theme.JUNGLE_GREEN, Theme.JUNGLE_GREEN, () -> {
                    ProfitTracker.PendingArrowOrder done = pt.removePendingArrowOrder(idx);
                    if (done != null) {
                        BalanceHistory.get().addLog(done.type() + " LOST by " + done.player() + " (+" + Money.format(done.paidAmount()) + ")", true);
                        Notices.push(done.player() + " LOST -> kept +" + Money.format(done.paidAmount()), Theme.JUNGLE_GREEN);
                    }
                });
                qy += 15;
            }
        } else {
            g.drawString(font, "No players waiting — pays matching a price above queue here.", x + 8, ry + 20, th.muted, false);
        }

        // Compact footer note
        g.drawString(font, "PAID WON deducts Item $  •  ORDERED WON deducts 2x Order $.", x, y + availH - 9, th.muted, false);

        // Right sidebar summary card
        int rx = x + mainW + 10;
        g.fill(rx, y, rx + sideW, y + availH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, rx, y, sideW, availH, th.border);
        g.drawCenteredString(font, "HOW IT WORKS", rx + sideW / 2, y + 7, Theme.AMBER_GOLD);
        int iy = y + 22;
        g.drawString(font, "1. Left (PAID):", rx + 6, iy, th.accentSoft, false); iy += 10;
        g.drawString(font, "   Arrow $ + Item $", rx + 6, iy, th.muted, false); iy += 14;
        g.drawString(font, "2. Right (ORDER):", rx + 6, iy, Theme.AMBER_GOLD, false); iy += 10;
        g.drawString(font, "   1 item $ (auto x2)", rx + 6, iy, th.muted, false); iy += 14;
        g.drawString(font, "3. Click WON:", rx + 6, iy, Theme.INGEN_RED, false); iy += 10;
        g.drawString(font, "   updates graph &", rx + 6, iy, th.muted, false); iy += 10;
        g.drawString(font, "   flips + to -!", rx + 6, iy, th.muted, false);
    }

    private static final String[] PIXEL_ELYTRA = {
            "...OO..OO...",
            "..OHSOOSHA..",
            ".OHLSSSSLHO.",
            ".OMLSOOSLMO.",
            ".ODML..LMDO.",
            "OODML..LMDDO",
            ".ODMO..OMDO.",
            "..ODO..ODO..",
            "...OO..OO...",
    };

    private static void drawPixelElytra(GuiGraphics g, int ox, int oy, Theme.SquadTheme th) {
        for (int ry = 0; ry < PIXEL_ELYTRA.length; ry++) {
            String row = PIXEL_ELYTRA[ry];
            for (int rx = 0; rx < row.length(); rx++) {
                int col = switch (row.charAt(rx)) {
                    case 'O' -> th.accent;
                    case 'H' -> 0xFFCBD5E1;
                    case 'S' -> 0xFF94A3B8;
                    case 'L' -> 0xFF7B8599;
                    case 'M' -> 0xFF5B6378;
                    case 'D' -> 0xFF3E4556;
                    case 'A' -> th.accentSoft;
                    default -> 0;
                };
                if (col != 0) g.fill(ox + rx, oy + ry, ox + rx + 1, oy + ry + 1, col);
            }
        }
    }

    private static final Identifier TEX_DRAGON_HEAD_COMET = Identifier.fromNamespaceAndPath("jurassicpay", "textures/gui/icon_dragon_head_comet.png");
    private static final Identifier TEX_DRAGON_HEAD_STAR  = Identifier.fromNamespaceAndPath("jurassicpay", "textures/gui/icon_dragon_head_star.png");
    private static final Identifier TEX_DRAGON_HEAD_OGRE  = Identifier.fromNamespaceAndPath("jurassicpay", "textures/gui/icon_dragon_head_ogre.png");
    private static final Identifier TEX_DRAGON_HEAD_GRIM  = Identifier.fromNamespaceAndPath("jurassicpay", "textures/gui/icon_dragon_head_grim.png");
    private static final Identifier TEX_OCEAN_BG = Identifier.fromNamespaceAndPath("jurassicpay", "textures/gui/ocean_bg.png");

    private static void drawPixelDragonHead(GuiGraphics g, int ox, int oy, Theme.SquadTheme th) {
        Identifier tex = switch (th) {
            case ECHO -> TEX_DRAGON_HEAD_STAR;
            case DELTA -> TEX_DRAGON_HEAD_OGRE;
            case CHARLIE -> TEX_DRAGON_HEAD_GRIM;
            default -> TEX_DRAGON_HEAD_COMET;
        };
        g.blit(RenderPipelines.GUI_TEXTURED, tex, ox, oy, 0, 0, 12, 12, 12, 12);
    }

    private void renderSafetyTab(GuiGraphics g, int x, int y, int mainW, int sideW, int availH, Theme.SquadTheme th, JurassicPayConfig cfg) {
        g.drawString(font, "PAYMENT SETTINGS", x, y + 2, th.accent, false);
        drawBtn(g, x + mainW - 62, y - 2, 62, 14, "< Settings", th.panel, th.accentSoft, th.border, () -> activeTab = Tab.SETTINGS);
        int ry = y + 16;
        ry = toggleRow(g, x, ry, mainW, "High-Voltage /pay Confirm", cfg.confirmPayEnabled, th, () -> { cfg.confirmPayEnabled = !cfg.confirmPayEnabled; cfg.save(); });
        ry = toggleRow(g, x, ry, mainW, "Max Single /pay Cap", cfg.maxSingleCapEnabled, th, () -> { cfg.maxSingleCapEnabled = !cfg.maxSingleCapEnabled; cfg.save(); });
        ry = toggleRow(g, x, ry, mainW, "Duplicate /pay Guard (10s)", cfg.duplicatePayGuard, th, () -> { cfg.duplicatePayGuard = !cfg.duplicatePayGuard; cfg.save(); });
        ry = toggleRow(g, x, ry, mainW, "Confirm Cooldown (1.5s)", cfg.confirmCooldown, th, () -> { cfg.confirmCooldown = !cfg.confirmCooldown; cfg.save(); });

        ry += 6;
        g.drawString(font, "CONFIRM THRESHOLD", x, ry, th.muted, false);
        ry += 11;
        chipRow(g, x, ry, new String[]{"100M", "500M", "1B", "5B", "10B"}, cfg.confirmPayThreshold, th, val -> { cfg.confirmPayThreshold = val; cfg.save(); });

        ry += 24;
        g.drawString(font, "HARD CAP LIMIT", x, ry, th.muted, false);
        ry += 11;
        chipRow(g, x, ry, new String[]{"5B", "10B", "25B", "50B", "OFF"}, cfg.hardCapLimit, th, val -> { cfg.hardCapLimit = val; cfg.save(); });

        // Right-side status panel
        int rx = x + mainW + 10;
        g.fill(rx, y, rx + sideW, y + availH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, rx, y, sideW, availH, cfg.confirmPayEnabled ? Theme.JUNGLE_GREEN : Theme.INGEN_RED);
        g.drawCenteredString(font, cfg.confirmPayEnabled ? "FENCE ACTIVE" : "FENCE OFF", rx + sideW / 2, y + 12, cfg.confirmPayEnabled ? Theme.JUNGLE_GREEN : Theme.INGEN_RED);
        g.drawCenteredString(font, "Gate: $" + cfg.confirmPayThreshold, rx + sideW / 2, y + 30, Theme.CREAM_TEXT);
        g.drawCenteredString(font, "Cap: " + cfg.hardCapLimit, rx + sideW / 2, y + 44, th.muted);
        drawBtn(g, rx + 8, y + availH - 26, sideW - 16, 18, "Test Modal", th.bg, th.accentSoft, th.accent, () -> {
            minecraft.setScreen(new ConfirmPayScreen(this, "RexHost", Money.parseCompact("5B"), "pay RexHost 5B"));
        });
    }

    private void renderAlertsFxTab(GuiGraphics g, int x, int y, int mainW, int sideW, int availH, Theme.SquadTheme th, JurassicPayConfig cfg) {
        g.drawString(font, "ALERTS & ANIMATIONS", x, y, th.accent, false);

        // Compact 2-column toggle grid (all 6 toggles preserved!)
        int ry = y + 13;
        int colGap = 6;
        int halfW = (mainW - colGap) / 2;
        miniToggle(g, x, ry, halfW, "Pay Animation", cfg.payAnimationEnabled, th, () -> { cfg.payAnimationEnabled = !cfg.payAnimationEnabled; cfg.save(); });
        miniToggle(g, x + halfW + colGap, ry, halfW, "Big Pay Popup", cfg.popupEnabled, th, () -> { cfg.popupEnabled = !cfg.popupEnabled; cfg.save(); });
        ry += 17;
        // Creature Strip toggle removed
        miniToggle(g, x + halfW + colGap, ry, halfW, "Sound Alerts", cfg.soundEffects, th, () -> { cfg.soundEffects = !cfg.soundEffects; cfg.save(); });
        ry += 17;
        miniToggle(g, x, ry, halfW, "Toast Notices", cfg.toastNotices, th, () -> { cfg.toastNotices = !cfg.toastNotices; cfg.save(); });
        miniToggle(g, x + halfW + colGap, ry, halfW, "Streak Alert", cfg.streakAlerts, th, () -> { cfg.streakAlerts = !cfg.streakAlerts; cfg.save(); });

        // Particle density slider (36 -> 80 particles on Big FX)
        ry += 19;
        int pct = (int) Math.round(cfg.animationIntensity * 100.0);
        g.drawString(font, "BIG FX PARTICLES (" + pct + "%)", x, ry, th.muted, false);
        ry += 9;
        sliderX = x;
        sliderY = ry;
        sliderW = mainW - 6;
        sliderH = 8;
        g.fill(sliderX, sliderY, sliderX + sliderW, sliderY + sliderH, th.sparkBg);
        drawBorder(g, sliderX, sliderY, sliderW, sliderH, th.border);
        int fillW = Math.round((float) cfg.animationIntensity * (sliderW - 2));
        g.fill(sliderX + 1, sliderY + 1, sliderX + 1 + fillW, sliderY + sliderH - 1, th.accent);
        int knobX = sliderX + fillW;
        g.fill(knobX - 2, sliderY - 2, knobX + 4, sliderY + sliderH + 2, Theme.AMBER_GOLD);

        // Speed & Popup style chip rows
        ry += 13;
        g.drawString(font, "SPEED", x, ry, th.muted, false);
        ry += 9;
        chipRow(g, x, ry, new String[]{"Slow", "Normal", "Fast", "Turbo"}, cfg.swimSpeed, th, val -> { cfg.swimSpeed = val; cfg.save(); });

        ry += 18;
        g.drawString(font, "POPUP STYLE (BIG FX)", x, ry, th.muted, false);
        ry += 9;
        chipRow(g, x, ry, new String[]{"Slide Down", "Roar Zoom", "Amber Flash", "Minimal"}, cfg.popupStyle, th, val -> { cfg.popupStyle = val; cfg.save(); });

        // Apex Payout minimum: presets + editable custom amount box
        ry += 18;
        g.drawString(font, "APEX PAYOUT MIN (TYPE OR PICK)", x, ry, th.muted, false);
        ry += 9;
        String[] apexPresets = new String[]{"0", "1M", "10M", "50M"};
        chipRow(g, x, ry, apexPresets, cfg.minApexPopupThreshold, th, val -> {
            cfg.minApexPopupThreshold = val;
            cfg.save();
            if (apexMinBox != null) apexMinBox.setValue(val);
        });
        int boxW = 60;
        int boxX = x + mainW - boxW - 4;
        if (apexMinBox != null) {
            apexMinBox.setX(boxX);
            apexMinBox.setY(ry);
            apexMinBox.setWidth(boxW);
            apexMinBox.setHeight(15);
        }

        // Big FX cinematic minimum: presets + editable custom amount box
        ry += 18;
        g.drawString(font, "BIG FX MIN (TYPE OR PICK)", x, ry, th.muted, false);
        ry += 9;
        String[] bigPresets = new String[]{"100M", "500M", "1B", "5B"};
        chipRow(g, x, ry, bigPresets, cfg.bigPopupThreshold, th, val -> {
            cfg.bigPopupThreshold = val;
            cfg.save();
            if (bigMinBox != null) bigMinBox.setValue(val);
        });
        if (bigMinBox != null) {
            bigMinBox.setX(boxX);
            bigMinBox.setY(ry);
            bigMinBox.setWidth(boxW);
            bigMinBox.setHeight(15);
        }

        ry += 18;
        g.drawString(font, "SOUND STYLE", x, ry, th.muted, false);
        ry += 9;
        chipRow(g, x, ry, new String[]{"Amber Chime", "T-Rex Roar", "Electric Fence", "Muted"}, cfg.alertSoundStyle, th, val -> { cfg.alertSoundStyle = val; cfg.save(); });

        // Right-side TEST ALERTS panel (HUD OVERLAYS moved to Settings tab)
        int rx = x + mainW + 10;
        g.fill(rx, y, rx + sideW, y + availH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, rx, y, sideW, availH, th.border);
        g.drawCenteredString(font, "TEST ALERTS", rx + sideW / 2, y + 8, th.accent);
        int by = y + 24;
        drawBtn(g, rx + 6, by, sideW - 12, 18, "Apex Payout", th.bg, Theme.AMBER_GOLD, Theme.AMBER_GOLD, () -> {
            PaymentPopup.triggerTest(false, "RexHost", Money.parseCompact("250M"));
            minecraft.setScreen(null);
        });
        drawBtn(g, rx + 6, by + 24, sideW - 12, 18, "Unreal Payout", th.bg, Theme.INGEN_RED, Theme.INGEN_RED, () -> {
            PaymentPopup.triggerTest(true, "IndomRex", cfg.getBigPopupThresholdValue());
            minecraft.setScreen(null);
        });
        drawBtn(g, rx + 6, by + 48, sideW - 12, 18, "Toast Notice", th.bg, Theme.JUNGLE_GREEN, Theme.JUNGLE_GREEN, () -> {
            Notices.push("Test payout +$50M!", th.accent);
        });
        g.drawString(font, "HUD Overlays moved", rx + 8, y + availH - 22, th.muted, false);
        g.drawString(font, "to Settings tab.", rx + 8, y + availH - 12, th.muted, false);
    }

    private void compactToggle(GuiGraphics g, int x, int y, int w, String label, boolean on, Theme.SquadTheme th, Runnable action) {
        drawBtn(g, x, y, w, 12, label + (on ? ": ON" : ": OFF"),
                on ? Theme.mix(th.bg, th.accent, 0.24f) : Theme.withAlpha(th.sparkBg, 0.85f),
                on ? th.accentSoft : th.muted,
                on ? th.accent : th.border,
                action);
    }

    private void renderAnimationsTab(GuiGraphics g, int x, int y, int mainW, int sideW, int availH, Theme.SquadTheme th, JurassicPayConfig cfg) {
        g.drawString(font, "ANIMATIONS", x, y, th.accent, false);

        int ry = y + 11;
        int colGap = 5;
        int halfW = (mainW - colGap) / 2;

        compactToggle(g, x, ry, halfW, "Popup Open FX", cfg.animPopupOpen, th, () -> {
            cfg.animPopupOpen = !cfg.animPopupOpen;
            cfg.save();
            if (cfg.animPopupOpen) popupOpenMs = System.currentTimeMillis();
        });
        compactToggle(g, x + halfW + colGap, ry, halfW, "Tab Slide FX", cfg.animTabSlide, th, () -> {
            cfg.animTabSlide = !cfg.animTabSlide;
            cfg.save();
        });
        ry += 14;
        compactToggle(g, x, ry, halfW, "Pay Popup FX", cfg.payAnimationEnabled, th, () -> {
            cfg.payAnimationEnabled = !cfg.payAnimationEnabled;
            cfg.save();
        });
        compactToggle(g, x + halfW + colGap, ry, halfW, "Big Pay Popup", cfg.popupEnabled, th, () -> {
            cfg.popupEnabled = !cfg.popupEnabled;
            cfg.save();
        });

        // Theme-specific Payment FX controls (switches dynamically with active theme!)
        ry += 18;
        int ouToggleW = (int) (mainW * 0.66f);
        int boxAreaX = x + ouToggleW + 6;
        int boxW = Math.max(44, mainW - ouToggleW - 6);

        if (th == Theme.SquadTheme.CHARLIE) {
            // SpongeBob: Order Up! (Payment FX) + Order Up! Extra Patty
            compactToggle(g, x, ry + 1, ouToggleW, "Order Up! (Payment FX)", cfg.animOrderUp, th, () -> {
                cfg.animOrderUp = !cfg.animOrderUp;
                cfg.save();
                if (cfg.animOrderUp) {
                    JurassicHud.triggerOrderUp("indominrex", new java.math.BigDecimal("100000000"), true);
                }
            });
            if (orderUpMinBox != null) {
                orderUpMinBox.setX(boxAreaX);
                orderUpMinBox.setY(ry);
                orderUpMinBox.setWidth(boxW);
            }
            BigDecimal curMin = cfg.getOrderUpMinAmountValue();
            String minHint = curMin.signum() <= 0
                    ? "Min: $0 (all payments)"
                    : ("Min: " + Money.format(curMin) + "+");
            g.pose().pushMatrix();
            g.pose().translate(x + 2f, ry + 16f);
            g.pose().scale(0.80f, 0.80f);
            g.drawString(font, "SpongeBob theme  •  " + minHint, 0, 0, th.muted, false);
            g.pose().popMatrix();

            ry += 28;
            compactToggle(g, x, ry + 1, ouToggleW, "Order Up! Extra Patty", cfg.animMegaFx, th, () -> {
                cfg.animMegaFx = !cfg.animMegaFx;
                cfg.save();
                if (cfg.animMegaFx) {
                    JurassicHud.triggerMegaFx("indominrex", new java.math.BigDecimal("500000000"), true);
                }
            });
            if (megaFxMinBox != null) {
                megaFxMinBox.setX(boxAreaX);
                megaFxMinBox.setY(ry);
                megaFxMinBox.setWidth(boxW);
            }
            BigDecimal curMega = cfg.getMegaFxMinAmountValue();
            String megaHint = curMega.signum() <= 0
                    ? "Min: $0 (all payments)"
                    : ("Min: " + Money.format(curMega) + "+");
            g.pose().pushMatrix();
            g.pose().translate(x + 2f, ry + 16f);
            g.pose().scale(0.80f, 0.80f);
            g.drawString(font, "SpongeBob theme  •  " + megaHint, 0, 0, th.muted, false);
            g.pose().popMatrix();
        } else if (th == Theme.SquadTheme.BLUE) {
            // Patrick: Wumbo! (Payment FX) + No, This Is Patrick!
            compactToggle(g, x, ry + 1, ouToggleW, "Wumbo! (Payment FX)", cfg.animWumbo, th, () -> {
                cfg.animWumbo = !cfg.animWumbo;
                cfg.save();
                if (cfg.animWumbo) {
                    JurassicHud.triggerWumbo("indominrex", new java.math.BigDecimal("100000000"), true);
                }
            });
            if (wumboMinBox != null) {
                wumboMinBox.setX(boxAreaX);
                wumboMinBox.setY(ry);
                wumboMinBox.setWidth(boxW);
            }
            BigDecimal curWumbo = cfg.getWumboMinAmountValue();
            String wumboHint = curWumbo.signum() <= 0
                    ? "Min: $0 (all payments)"
                    : ("Min: " + Money.format(curWumbo) + "+");
            g.pose().pushMatrix();
            g.pose().translate(x + 2f, ry + 16f);
            g.pose().scale(0.80f, 0.80f);
            g.drawString(font, "Patrick theme  •  " + wumboHint, 0, 0, th.muted, false);
            g.pose().popMatrix();

            ry += 28;
            compactToggle(g, x, ry + 1, ouToggleW, "No, This Is Patrick!", cfg.animPatrickFx, th, () -> {
                cfg.animPatrickFx = !cfg.animPatrickFx;
                cfg.save();
                if (cfg.animPatrickFx) {
                    JurassicHud.triggerPatrickFx("indominrex", new java.math.BigDecimal("500000000"), true);
                }
            });
            if (patrickFxMinBox != null) {
                patrickFxMinBox.setX(boxAreaX);
                patrickFxMinBox.setY(ry);
                patrickFxMinBox.setWidth(boxW);
            }
            BigDecimal curPat = cfg.getPatrickFxMinAmountValue();
            String patHint = curPat.signum() <= 0
                    ? "Min: $0 (all payments)"
                    : ("Min: " + Money.format(curPat) + "+");
            g.pose().pushMatrix();
            g.pose().translate(x + 2f, ry + 16f);
            g.pose().scale(0.80f, 0.80f);
            g.drawString(font, "Patrick theme  •  " + patHint, 0, 0, th.muted, false);
            g.pose().popMatrix();
        } else {
            // Mr Krabs: Money! (Payment FX) + Me Millionth Dollar!
            compactToggle(g, x, ry + 1, ouToggleW, "Money! (Payment FX)", cfg.animKrabsBanner, th, () -> {
                cfg.animKrabsBanner = !cfg.animKrabsBanner;
                cfg.save();
                if (cfg.animKrabsBanner) {
                    JurassicHud.triggerKrabsBanner("indominrex", new java.math.BigDecimal("100000000"), true);
                }
            });
            if (krabsBannerMinBox != null) {
                krabsBannerMinBox.setX(boxAreaX);
                krabsBannerMinBox.setY(ry);
                krabsBannerMinBox.setWidth(boxW);
            }
            BigDecimal curKb = cfg.getKrabsBannerMinAmountValue();
            String kbHint = curKb.signum() <= 0
                    ? "Min: $0 (all payments)"
                    : ("Min: " + Money.format(curKb) + "+");
            g.pose().pushMatrix();
            g.pose().translate(x + 2f, ry + 16f);
            g.pose().scale(0.80f, 0.80f);
            g.drawString(font, "Mr Krabs theme  •  " + kbHint, 0, 0, th.muted, false);
            g.pose().popMatrix();

            ry += 28;
            compactToggle(g, x, ry + 1, ouToggleW, "Me Millionth Dollar!", cfg.animKrabsFx, th, () -> {
                cfg.animKrabsFx = !cfg.animKrabsFx;
                cfg.save();
                if (cfg.animKrabsFx) {
                    JurassicHud.triggerKrabsFx("indominrex", new java.math.BigDecimal("500000000"), true);
                }
            });
            if (krabsFxMinBox != null) {
                krabsFxMinBox.setX(boxAreaX);
                krabsFxMinBox.setY(ry);
                krabsFxMinBox.setWidth(boxW);
            }
            BigDecimal curKf = cfg.getKrabsFxMinAmountValue();
            String kfHint = curKf.signum() <= 0
                    ? "Min: $0 (all payments)"
                    : ("Min: " + Money.format(curKf) + "+");
            g.pose().pushMatrix();
            g.pose().translate(x + 2f, ry + 16f);
            g.pose().scale(0.80f, 0.80f);
            g.drawString(font, "Mr Krabs theme  •  " + kfHint, 0, 0, th.muted, false);
            g.pose().popMatrix();
        }

        // Right column: live animated theme preview + quick test button (theme-aware!)
        int sx = x + mainW + 10;
        g.drawString(font, "LIVE PREVIEW", sx, y, th.accent, false);
        int pvY = y + 14;
        int pvH = Math.max(44, Math.min(62, availH - 58));
        double now = (System.currentTimeMillis() % 86_400_000L) / 1000.0;
        JurassicHud.drawSparklineThemeBg(g, sx, pvY, sideW, pvH, th, now, false);
        drawBorder(g, sx, pvY, sideW, pvH, th.accent);

        int btnY = pvY + pvH + 8;
        drawBtn(g, sx, btnY, sideW, 15, "Test Payment FX", Theme.mix(th.bg, th.accent, 0.25f), th.accentSoft, th.accent, () -> {
            JurassicHud.triggerDinoHype(false);
            JurassicHud.triggerBalanceDelta(new java.math.BigDecimal("100000000"));
            if (th == Theme.SquadTheme.BLUE) {
                JurassicHud.triggerWumbo("indominrex", new java.math.BigDecimal("100000000"), true);
            } else if (th == Theme.SquadTheme.CHARLIE) {
                JurassicHud.triggerOrderUp("indominrex", new java.math.BigDecimal("100000000"), true);
            } else {
                JurassicHud.triggerKrabsBanner("indominrex", new java.math.BigDecimal("100000000"), true);
            }
        });
    }

    private void renderThemesTab(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my, Theme.SquadTheme th, JurassicPayConfig cfg) {
        g.drawString(font, "THEMES", x, y, th.accent, false);
        String hint = "Click any card to equip theme";
        g.drawString(font, hint, x + cw - font.width(hint), y, th.muted, false);

        Theme.SquadTheme[] all = Theme.SquadTheme.ACTIVE_THEMES;
        int gap = 8;
        int cardW = (cw - gap * (all.length - 1)) / all.length;
        int cardY = y + 14;
        int cardH = Math.max(88, ch - 16);

        long nowMs = System.currentTimeMillis();
        float dt = Math.min(0.08f, Math.max(0.001f, (nowMs - lastThemeAnimMs) / 1000f));
        lastThemeAnimMs = nowMs;

        // Smooth per-card hover progress; draw hovered card last so pop-out overlaps cleanly
        int hoveredIdx = -1;
        for (int i = 0; i < all.length; i++) {
            int cx = x + i * (cardW + gap);
            boolean hov = mx >= cx && mx <= cx + cardW && my >= cardY && my <= cardY + cardH;
            if (hov) hoveredIdx = i;
            float target = hov ? 1f : 0f;
            if (i < themeHoverAnim.length) {
                themeHoverAnim[i] += (target - themeHoverAnim[i]) * Math.min(1f, dt * 13f);
                if (Math.abs(themeHoverAnim[i] - target) < 0.005f) themeHoverAnim[i] = target;
            }
        }

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < all.length; i++) {
            if (i != hoveredIdx) order.add(i);
        }
        if (hoveredIdx >= 0) order.add(hoveredIdx);

        for (int i : order) {
            Theme.SquadTheme t = all[i];
            int cx = x + i * (cardW + gap);
            boolean sel = (t == th);
            float hp = (i < themeHoverAnim.length) ? themeHoverAnim[i] : 0f;
            float ease = 1f - (1f - hp) * (1f - hp);

            String species = switch (t) {
                case CHARLIE -> "SquarePants";
                case BLUE -> "Starfish";
                case ECHO -> "Krusty Krab";
                default -> "Bikini Bottom";
            };
            String eventName = switch (t) {
                case CHARLIE -> "Bikini Bottom";
                case BLUE -> "Patrick's Rock";
                case ECHO -> "Money Vault";
                default -> "Bikini Bottom";
            };
            String fxName = switch (t) {
                case CHARLIE -> "Fish, jellyfish & bubbles";
                case BLUE -> "Pink starfish & bubbles";
                case ECHO -> "Gold coins & dollar bills";
                default -> "Waves & bubbles";
            };

            // Pop-out scale & upward lift centered on the card
            float scale = 1.0f;
            float liftY = 0f;
            float centerX = cx + cardW / 2f;
            float centerY = cardY + cardH / 2f;

            g.pose().pushMatrix();
            g.pose().translate(centerX, centerY + liftY);
            g.pose().scale(scale, scale);
            g.pose().translate(-centerX, -centerY);

            // Expanding drop shadow + soft theme outer glow on hover
            if (ease > 0.02f) {
                int shOff = Math.round(2 + 4 * ease);
                g.fill(cx + shOff, cardY + shOff, cx + cardW + shOff, cardY + cardH + shOff, Theme.withAlpha(0xFF000000, 0.55f * ease));
                g.fill(cx - 2, cardY - 2, cx + cardW + 2, cardY + cardH + 2, Theme.withAlpha(t.accent, 0.22f * ease));
            }

            // Card background, border & glowing left accent strip
            int cardBg = Theme.mix(t.panel, t.accent, 0.16f * ease);
            g.fill(cx, cardY, cx + cardW, cardY + cardH, cardBg);
            int borderCol = sel ? t.accent : Theme.mix(t.border, t.accentSoft, ease);
            drawBorder(g, cx, cardY, cardW, cardH, borderCol);
            g.fill(cx, cardY, cx + (sel || ease > 0.4f ? 3 : 2), cardY + cardH, (sel || ease > 0.2f) ? t.accent : Theme.withAlpha(t.accent, 0.65f));

            // Theme title & theme subtitle (Shooting Star / Space / Taiga / Oblivion)
            g.drawString(font, t.id, cx + 8, cardY + 7, t.accent, false);
            g.drawString(font, t.subtitle, cx + 8, cardY + 18, ease > 0.3f ? t.accentSoft : t.muted, false);

            // Active check badge in top-right when selected
            if (sel) {
                String badge = "ACTIVE";
                int bw = font.width(badge) + 6;
                g.fill(cx + cardW - bw - 5, cardY + 6, cx + cardW - 5, cardY + 16, t.accent);
                g.drawString(font, badge, cx + cardW - bw - 2, cardY + 7, 0xFF0A1016, false);
            }

            // Theme Dino Head preview box (gentle bob when hovered) + actual dinosaur name under face
            int midX = cx + cardW / 2;
            int boxTop = cardY + 30;
            int infoH = 44;
            int boxH = Math.max(48, cardH - 30 - infoH - 24);
            g.fill(cx + 6, boxTop, cx + cardW - 6, boxTop + boxH, t.sparkBg);
            drawBorder(g, cx + 6, boxTop, cardW - 12, boxH, t.border);
            int bob = 0;
            int headY = boxTop + (boxH - 12) / 2 + bob;
            float headScale = Math.min(1.0f, (boxH - 18) / 42.0f);
            g.pose().pushMatrix();
            g.pose().translate(midX, headY);
            g.pose().scale(headScale, headScale);
            drawThemeDinoHead(g, 0, 0, t);
            g.pose().popMatrix();
            // Render actual dinosaur name centered directly under the face
            int dinoCol = ease > 0.3f ? Theme.CREAM_TEXT : t.accentSoft;
            g.drawString(font, species, midX - font.width(species) / 2, boxTop + boxH - 12, dinoCol, false);

            // Color swatches + Accent hex + Unreal Payout & Banner FX info
            int iy = boxTop + boxH + 4;
            int swGap = 3;
            int swW = Math.max(6, (cardW - 16 - swGap * 4) / 5);
            int[] swatches = new int[]{t.bg, t.panel, t.accent, t.accentSoft, t.border};
            for (int sIdx = 0; sIdx < swatches.length; sIdx++) {
                int sx = cx + 8 + sIdx * (swW + swGap);
                g.fill(sx, iy, sx + swW, iy + 6, swatches[sIdx] | 0xFF000000);
                drawBorder(g, sx, iy, swW, 6, Theme.withAlpha(0xFFFFFFFF, 0.22f));
            }
            iy += 9;
            float tsc = 0.72f;
            String hexStr = String.format("Accent: #%06X", t.accent & 0xFFFFFF);
            g.pose().pushMatrix(); g.pose().translate(cx + 8, iy); g.pose().scale(tsc, tsc);
            g.drawString(font, hexStr, 0, 0, t.accent, false);
            g.pose().popMatrix();
            iy += 8;
            g.pose().pushMatrix(); g.pose().translate(cx + 8, iy); g.pose().scale(tsc, tsc);
            g.drawString(font, "UNREAL PAYOUT:", 0, 0, t.muted, false);
            g.pose().popMatrix();
            iy += 7;
            g.pose().pushMatrix(); g.pose().translate(cx + 8, iy); g.pose().scale(tsc, tsc);
            g.drawString(font, eventName, 0, 0, Theme.CREAM_TEXT, false);
            g.pose().popMatrix();
            iy += 8;
            g.pose().pushMatrix(); g.pose().translate(cx + 8, iy); g.pose().scale(tsc, tsc);
            g.drawString(font, "FX: " + fxName, 0, 0, t.accentSoft, false);
            g.pose().popMatrix();

            // Bottom action pill button
            int btnY = cardY + cardH - 20;
            String btnTxt = sel ? "EQUIPPED" : "SELECT";
            int bBg = sel ? t.accent : Theme.mix(t.bg, t.accent, 0.28f * ease);
            int bFg = sel ? Theme.AMBER_GOLD : Theme.CREAM_TEXT;
            g.fill(cx + 8, btnY, cx + cardW - 8, btnY + 14, bBg);
            drawBorder(g, cx + 8, btnY, cardW - 16, 14, t.accent);
            g.drawString(font, btnTxt, midX - font.width(btnTxt) / 2, btnY + 3, bFg, false);

            g.pose().popMatrix();

            // Entire card is clickable (keep original hit region so hover never flickers)
            final Theme.SquadTheme picked = t;
            hitboxes.add(new HitRect(cx, cardY, cardW, cardH, () -> {
                cfg.theme = picked.id;
                cfg.save();
                Notices.push("Theme: " + picked.label, picked.accent);
            }));
        }
    }

    private void renderSettingsTab(GuiGraphics g, int x, int y, int mainW, int sideW, int availH, Theme.SquadTheme th, JurassicPayConfig cfg) {
        g.drawString(font, "SETTINGS", x, y, th.accent, false);
        int ry = y + 16;
        ry = toggleRow(g, x, ry, mainW, "Sound Effects", cfg.soundEffects, th, () -> { cfg.soundEffects = !cfg.soundEffects; cfg.save(); });
        ry = toggleRow(g, x, ry, mainW, "Chat Colors", cfg.chatColors, th, () -> { cfg.chatColors = !cfg.chatColors; cfg.save(); });
        ry = toggleRow(g, x, ry, mainW, "Track Sells & Buys", cfg.trackSells, th, () -> {
            boolean nv = !cfg.trackSells;
            cfg.trackSells = nv;
            cfg.trackBuys = nv;
            cfg.save();
        });
        ry = toggleRow(g, x, ry, mainW, "Save Data on Exit", cfg.saveDataOnExit, th, () -> { cfg.saveDataOnExit = !cfg.saveDataOnExit; cfg.save(); });

        // HUD SIZE stepper: [ - ] [ 100% ] [ + ]
        ry += 5;
        g.drawString(font, "HUD SIZE", x, ry + 5, th.muted, false);
        int sx = x + 94;
        drawBtn(g, sx, ry, 22, 16, "-", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            cfg.hudScalePercent = Math.max(50, cfg.hudScalePercent - 10);
            cfg.save();
        });
        g.fill(sx + 26, ry, sx + 74, ry + 16, th.sparkBg);
        drawBorder(g, sx + 26, ry, 48, 16, th.accent);
        { String s = cfg.hudScalePercent + "%"; g.drawString(font, s, sx + 50 - font.width(s) / 2, ry + 5, Theme.CREAM_TEXT, false); }
        drawBtn(g, sx + 78, ry, 22, 16, "+", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            cfg.hudScalePercent = Math.min(150, cfg.hudScalePercent + 10);
            cfg.save();
        });

        // POPUP OPACITY stepper right below HUD SIZE: [ - ] [ 90% ] [ + ]
        ry += 21;
        g.drawString(font, "POPUP OPACITY", x, ry + 5, th.muted, false);
        drawBtn(g, sx, ry, 22, 16, "-", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            cfg.popupOpacityPercent = Math.max(30, cfg.popupOpacityPercent - 10);
            cfg.save();
        });
        g.fill(sx + 26, ry, sx + 74, ry + 16, th.sparkBg);
        drawBorder(g, sx + 26, ry, 48, 16, th.accent);
        { String s = cfg.popupOpacityPercent + "%"; g.drawString(font, s, sx + 50 - font.width(s) / 2, ry + 5, Theme.CREAM_TEXT, false); }
        drawBtn(g, sx + 78, ry, 22, 16, "+", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            cfg.popupOpacityPercent = Math.min(100, cfg.popupOpacityPercent + 10);
            cfg.save();
        });

        // BUTTON OPACITY stepper right below POPUP OPACITY: [ - ] [ 85% ] [ + ]
        ry += 21;
        g.drawString(font, "GUI OPACITY", x, ry + 5, th.muted, false);
        drawBtn(g, sx, ry, 22, 16, "-", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            cfg.buttonOpacityPercent = Math.max(0, cfg.buttonOpacityPercent - 10);
            cfg.save();
        });
        g.fill(sx + 26, ry, sx + 74, ry + 16, Theme.withAlpha(th.sparkBg, cfg.getButtonOpacity()));
        drawBorder(g, sx + 26, ry, 48, 16, th.accent);
        { String s = cfg.buttonOpacityPercent + "%"; g.drawString(font, s, sx + 50 - font.width(s) / 2, ry + 5, Theme.CREAM_TEXT, false); }
        drawBtn(g, sx + 78, ry, 22, 16, "+", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            cfg.buttonOpacityPercent = Math.min(100, cfg.buttonOpacityPercent + 10);
            cfg.save();
        });

        // Profit HUD Display Mode (Both / Graph Only / Money Only)
        ry += 22;
        g.drawString(font, "PROFIT HUD DISPLAY", x, ry, th.muted, false);
        ry += 10;
        chipRow(g, x, ry, new String[]{"Both", "Graph Only", "Money Only"}, cfg.profitHudMode, th, val -> {
            cfg.profitHudMode = val;
            cfg.save();
        });

        // Sub-tab buttons opening Payment Settings & Order Arrows
        ry += 20;
        int subGap = 6;
        int subW = (mainW - subGap) / 2;
        drawBtn(g, x, ry, subW, 18, "Payment Settings >", Theme.mix(th.panel, th.accent, 0.16f), th.accentSoft, th.accent,
                () -> activeTab = Tab.SAFETY);
        drawBtn(g, x + subW + subGap, ry, mainW - subW - subGap, 18, "Ely & Drag Arrows >", Theme.mix(th.panel, Theme.AMBER_GOLD, 0.16f), Theme.AMBER_GOLD, Theme.AMBER_GOLD,
                () -> activeTab = Tab.ORDER_ARROWS);

        // Full-height unified right sidebar: HUD OVERLAYS (zero button collisions!)
        int rx = x + mainW + 10;
        g.fill(rx, y, rx + sideW, y + availH, Theme.withAlpha(th.panel, cfg.getButtonOpacity()));
        drawBorder(g, rx, y, sideW, availH, th.border);
        g.drawCenteredString(font, "HUD OVERLAYS", rx + sideW / 2, y + 6, th.accent);
        int oy = y + 18;
        oy = miniToggle(g, rx + 6, oy, sideW - 12, "Profit HUD", cfg.showProfitHud, th, () -> { cfg.showProfitHud = !cfg.showProfitHud; cfg.save(); });
        oy = miniToggle(g, rx + 6, oy, sideW - 12, "Compact Bar", cfg.compactProfitHud, th, () -> { cfg.compactProfitHud = !cfg.compactProfitHud; cfg.save(); });
        oy = miniToggle(g, rx + 6, oy, sideW - 12, "Streak HUD", cfg.showStreakHud, th, () -> { cfg.showStreakHud = !cfg.showStreakHud; cfg.save(); });
        oy = miniToggle(g, rx + 6, oy, sideW - 12, "Tax HUD", cfg.showTaxHud, th, () -> { cfg.showTaxHud = !cfg.showTaxHud; cfg.save(); });
        oy = miniToggle(g, rx + 6, oy, sideW - 12, "Giveaway", cfg.showGiveawayHud, th, () -> { cfg.showGiveawayHud = !cfg.showGiveawayHud; cfg.save(); });
        oy = miniToggle(g, rx + 6, oy, sideW - 12, "Balance HUD", cfg.showBalanceHud, th, () -> { cfg.showBalanceHud = !cfg.showBalanceHud; cfg.save(); });
        oy = miniToggle(g, rx + 6, oy, sideW - 12, "Crosshair", cfg.customCrosshair, th, () -> { cfg.customCrosshair = !cfg.customCrosshair; cfg.save(); });

        // Clean divider separating toggles from layout & utility actions
        int divY = oy + 3;
        g.fill(rx + 8, divY, rx + sideW - 8, divY + 1, Theme.withAlpha(th.border, 0.75f));
        oy = divY + 6;

        int footerBtnY = y + availH - 21;
        if (oy + 16 <= footerBtnY - 14) {
            drawBtn(g, rx + 6, oy, sideW - 12, 16, "Reset Best (" + ProfitTracker.get().bestStreak + ")", th.bg, Theme.AMBER_GOLD, Theme.AMBER_GOLD, () -> {
                ProfitTracker.get().resetBestStreak();
                Notices.push("Best streak reset to 0", Theme.AMBER_GOLD);
            });
            oy += 20;
        }

        // Compact footer anchored cleanly at bottom of the unified HUD OVERLAYS bar
        if (oy + 2 <= footerBtnY - 10) {
            g.drawCenteredString(font, "spongemod v1.0", rx + sideW / 2, footerBtnY - 11, th.muted);
        }
        int halfBtn = (sideW - 15) / 2;
        drawBtn(g, rx + 6, footerBtnY, halfBtn, 15, "Config", th.bg, Theme.CREAM_TEXT, th.border,
                () -> Util.getPlatform().openPath(FabricLoader.getInstance().getConfigDir()));
        drawBtn(g, rx + 9 + halfBtn, footerBtnY, halfBtn, 15, "Reset", th.bg, Theme.INGEN_RED, Theme.INGEN_RED, () -> {
            cfg.resetDefaults();
            Notices.push("Settings reset to defaults", Theme.AMBER_GOLD);
        });
    }

    private void renderStreamChatTab(GuiGraphics g, int x, int y, int totalW, int availH, Theme.SquadTheme th) {
        StreamChatClient sc = StreamChatClient.get();
        GiveawayManager gm = GiveawayManager.get();
        gm.isTimerExpired();

        int gap = 8;
        int rightW = Math.min(196, Math.max(166, (totalW * 38) / 100));
        int leftW = totalW - rightW - gap;

        // === LEFT: STREAM CHAT ===
        g.drawString(font, "STREAM CHAT", x, y, th.accent, false);
        int cy = y + 11;

        // Connection bar
        g.fill(x, cy, x + leftW, cy + 20, th.panel);
        drawBorder(g, x, cy, leftW, 20, th.border);
        boolean isTw = "Twitch".equalsIgnoreCase(sc.platform);
        drawBtn(g, x + 3, cy + 2, 40, 16, "Twitch", isTw ? 0xFF5C2D91 : th.sparkBg, isTw ? 0xFFFFFFFF : th.muted, isTw ? 0xFFA855F7 : th.border,
                () -> sc.platform = "Twitch");
        drawBtn(g, x + 46, cy + 2, 46, 16, "YouTube", !isTw ? 0xFF991B1B : th.sparkBg, !isTw ? 0xFFFFFFFF : th.muted, !isTw ? Theme.INGEN_RED : th.border,
                () -> sc.platform = "YouTube");

        // Channel box (click Paste to load from clipboard)
        int pasteW = 36;
        int connW = 54;
        int chBoxX = x + 96;
        int chBoxW = Math.max(40, leftW - 96 - pasteW - connW - 12);
        if (channelBox != null) {
            channelBox.setX(chBoxX);
            channelBox.setY(cy + 2);
            channelBox.setWidth(chBoxW);
        }

        drawBtn(g, chBoxX + chBoxW + 3, cy + 2, pasteW, 16, "Paste", th.sparkBg, th.accentSoft, th.border, () -> {
            String clip = minecraft != null ? minecraft.keyboardHandler.getClipboard() : "";
            if (clip != null && !clip.isBlank()) {
                String clean = clip.trim().toLowerCase().replaceAll("^[@#]", "").split("\\s+")[0];
                sc.channel = clean;
                if (channelBox != null) channelBox.setValue(clean);
            }
        });
        drawBtn(g, x + leftW - connW - 3, cy + 2, connW, 16, sc.connected ? "Leave" : "Connect",
                sc.connected ? 0xFF450A0A : Theme.mix(th.panel, Theme.JUNGLE_GREEN, 0.25f),
                sc.connected ? Theme.INGEN_RED : Theme.JUNGLE_GREEN,
                sc.connected ? Theme.INGEN_RED : Theme.JUNGLE_GREEN, () -> {
                    if (sc.connected) sc.disconnect();
                    else sc.connect(sc.channel);
                });

        // Live Chat Mirror
        int feedY = cy + 24;
        int feedH = Math.max(70, availH - 72);
        g.fill(x, feedY, x + leftW, feedY + feedH, th.sparkBg);
        drawBorder(g, x, feedY, leftW, feedH, th.border);
        g.drawString(font, sc.statusText, x + 6, feedY + 4, sc.connected ? Theme.JUNGLE_GREEN : th.accent, false);
        drawBtn(g, x + leftW - 58, feedY + 2, 54, 12, "Test !join", th.panel, Theme.AMBER_GOLD, Theme.AMBER_GOLD, sc::addTestJoin);
        g.fill(x + 4, feedY + 16, x + leftW - 4, feedY + 17, th.border);

        int maxRows = Math.max(1, (feedH - 22) / 13);
        int totalMsgs = sc.messages.size();
        int startIdx = Math.max(0, totalMsgs - maxRows);
        int my = feedY + 20;
        for (int i = startIdx; i < totalMsgs; i++) {
            final int delIdx = i;
            StreamChatClient.ChatMsg m = sc.messages.get(i);
            String line = m.user() + ": " + m.text();
            int maxChars = Math.max(16, (leftW - 32) / 5);
            if (line.length() > maxChars) line = line.substring(0, maxChars - 2) + "..";
            g.drawString(font, line, x + 6, my, m.badgeColor() == 0xFF38BDF8 ? th.accentSoft : Theme.CREAM_TEXT, false);
            drawBtn(g, x + leftW - 16, my - 1, 12, 11, "x", th.panel, Theme.INGEN_RED, th.border, () -> sc.removeMessage(delIdx));
            my += 13;
        }

        // Quick filter toggles along bottom of left column
        int togY = feedY + feedH + 6;
        int tw3 = (leftW - 8) / 3;
        drawBtn(g, x, togY, tw3, 16, "Badges: " + (sc.showBadges ? "ON" : "OFF"),
                sc.showBadges ? Theme.mix(th.panel, Theme.JUNGLE_GREEN, 0.22f) : th.panel,
                sc.showBadges ? Theme.JUNGLE_GREEN : th.muted, sc.showBadges ? Theme.JUNGLE_GREEN : th.border,
                () -> sc.showBadges = !sc.showBadges);
        drawBtn(g, x + tw3 + 4, togY, tw3, 16, "Hide !: " + (sc.hideCommands ? "ON" : "OFF"),
                sc.hideCommands ? Theme.mix(th.panel, th.accent, 0.22f) : th.panel,
                sc.hideCommands ? th.accentSoft : th.muted, sc.hideCommands ? th.accent : th.border,
                () -> sc.hideCommands = !sc.hideCommands);
        drawBtn(g, x + (tw3 + 4) * 2, togY, tw3, 16, "Drag HUD", th.panel, Theme.AMBER_GOLD, Theme.AMBER_GOLD,
                () -> minecraft.setScreen(new HudEditorScreen(this)));

        // === RIGHT: GIVEAWAY BOX ===
        int rx = x + leftW + gap;
        g.drawString(font, "GIVEAWAY", rx, y, Theme.AMBER_GOLD, false);
        int gy0 = cy;
        int gh = availH - 12;
        g.fill(rx, gy0, rx + rightW, gy0 + gh, th.panel);
        drawBorder(g, rx, gy0, rightW, gh, th.accent);
        g.fill(rx + 6, gy0, rx + rightW - 6, gy0 + 2, Theme.AMBER_GOLD);

        int pad = 6;
        int halfW = (rightW - pad * 3) / 2;
        int ry = gy0 + 6;

        // Row 1: Game: <mode> (opens 20-game GiveawayArcadeScreen!) | Join: IGN
        String gLabel = gm.selectedGame.title;
        if (gLabel.length() > 11) gLabel = gLabel.substring(0, 10) + ".";
        drawBtn(g, rx + pad, ry, halfW, 18, "Game: " + gLabel, Theme.mix(th.sparkBg, th.accent, 0.22f), th.accentSoft, th.accent,
                () -> minecraft.setScreen(new GiveawayArcadeScreen(this)));
        drawBtn(g, rx + pad * 2 + halfW, ry, halfW, 18, "Setup & Chars", Theme.mix(th.sparkBg, Theme.AMBER_GOLD, 0.22f), Theme.AMBER_GOLD, Theme.AMBER_GOLD,
                () -> minecraft.setScreen(new GiveawayConfigScreen(this)));
        ry += 22;

        // Row 2: Join word | Prize (with Paste support)
        g.fill(rx + pad, ry, rx + pad + halfW, ry + 16, th.sparkBg);
        drawBorder(g, rx + pad, ry, halfW, 16, th.border);
        g.drawString(font, gm.joinWord + (gm.joinByIgn ? " <ign>" : ""), rx + pad + 4, ry + 4, Theme.CREAM_TEXT, false);

        if (prizeBox != null) {
            prizeBox.setX(rx + pad * 2 + halfW);
            prizeBox.setY(ry);
            prizeBox.setWidth(halfW);
        }
        ry += 20;

        // Row 3: Start game | Play / Spin!
        drawBtn(g, rx + pad, ry, halfW, 18, gm.acceptingEntries ? "Stop Entry" : "Start game",
                Theme.mix(th.sparkBg, gm.acceptingEntries ? Theme.INGEN_RED : Theme.JUNGLE_GREEN, 0.24f),
                gm.acceptingEntries ? Theme.INGEN_RED : Theme.JUNGLE_GREEN,
                gm.acceptingEntries ? Theme.INGEN_RED : Theme.JUNGLE_GREEN, () -> {
                    if (gm.acceptingEntries) gm.stopGame();
                    else gm.startGame();
                });
        drawBtn(g, rx + pad * 2 + halfW, ry, halfW, 18, "Play Game",
                Theme.mix(th.sparkBg, Theme.AMBER_GOLD, 0.28f), Theme.AMBER_GOLD, Theme.AMBER_GOLD,
                () -> minecraft.setScreen(new GiveawayGameScreen(this, gm.selectedGame)));
        ry += 22;

        // Row 4: Reroll | Winners: N | Timer: Nm | Clear
        int qW = (rightW - pad * 5) / 4;
        drawBtn(g, rx + pad, ry, qW, 15, "Reroll", th.sparkBg, th.muted, th.border, () -> {
            String w = gm.pickRandomWinner();
            if (!w.isEmpty()) Notices.push("Winner: " + w, Theme.AMBER_GOLD);
        });
        drawBtn(g, rx + pad * 2 + qW, ry, qW, 15, "Win:" + gm.winnersCount, th.sparkBg, Theme.CREAM_TEXT, th.border,
                () -> gm.winnersCount = (gm.winnersCount % 5) + 1);
        drawBtn(g, rx + pad * 3 + qW * 2, ry, qW, 15, gm.getRemainingTimerText(), th.sparkBg, th.accentSoft, th.border,
                () -> gm.timerMinutes = (gm.timerMinutes >= 10) ? 0 : gm.timerMinutes + 1);
        drawBtn(g, rx + pad * 4 + qW * 3, ry, qW, 15, "Clear", th.sparkBg, Theme.INGEN_RED, th.border, gm::clearEntrants);
        ry += 20;

        // Entrants strip with live Minecraft skin heads!
        int entH = Math.max(30, (gy0 + gh - 16) - ry);
        g.fill(rx + pad, ry, rx + rightW - pad, ry + entH, th.sparkBg);
        drawBorder(g, rx + pad, ry, rightW - pad * 2, entH, th.border);
        g.drawString(font, "ENTRANTS (" + gm.entrants.size() + ")", rx + pad + 5, ry + 3, th.accent, false);
        int ex = rx + pad + 6;
        int ey = ry + 15;
        int shown = 0;
        for (String ign : gm.entrants) {
            if (ey + 18 > ry + entH - 2) break;
            gm.drawSkinHead(g, ign, ex, ey, 2);
            ex += 22;
            shown++;
            if (ex + 22 > rx + rightW - pad - 4) {
                ex = rx + pad + 6;
                ey += 20;
            }
            if (shown >= 24) break;
        }

        // Bottom status line
        String st = gm.acceptingEntries ? ("OPEN: " + gm.joinWord + " (" + gm.entrants.size() + ")")
                : (!gm.lastWinner.isEmpty() ? ("Last win: " + gm.lastWinner) : "No game running");
        g.drawString(font, st, rx + pad, gy0 + gh - 12, gm.acceptingEntries ? Theme.JUNGLE_GREEN : Theme.AMBER_GOLD, false);
    }

    private void renderHotkeysTab(GuiGraphics g, int x, int y, int w, int availH, Theme.SquadTheme th) {
        g.drawString(font, "HOTKEYS", x, y + 2, th.accent, false);
        drawBtn(g, x + w - 82, y - 2, 82, 15, "Reset Defaults", th.panel, Theme.CREAM_TEXT, th.border, () -> {
            rebindingKey = null;
            JurassicPayClient.resetDefaultKeys(minecraft);
            Notices.push("Hotkeys reset to defaults", Theme.AMBER_GOLD);
        });

        String[] labels = {
            "Open spongemod Dashboard",
            "Open HUD Drag Editor",
            "Start / Pause Profit Tracking",
            "Reset Today's Profit",
            "Hunt Streak +1",
            "Reset Hunt Streak",
        };
        KeyMapping[] keys = {
            JurassicPayClient.openSettingsKey,
            JurassicPayClient.editHudKey,
            JurassicPayClient.toggleProfitKey,
            JurassicPayClient.resetProfitKey,
            JurassicPayClient.winStreakKey,
            JurassicPayClient.loseStreakKey,
        };

        int ry = y + 18;
        int rowH = 19;
        for (int i = 0; i < labels.length; i++) {
            KeyMapping km = keys[i];
            boolean listening = (km != null && km == rebindingKey);

            g.fill(x, ry, x + w, ry + rowH, th.panel);
            drawBorder(g, x, ry, w, rowH, listening ? Theme.AMBER_GOLD : th.border);
            g.fill(x, ry, x + 2, ry + rowH, listening ? Theme.AMBER_GOLD : th.accent);
            g.drawString(font, labels[i], x + 8, ry + 6, Theme.CREAM_TEXT, false);

            // Keybind button + small unbind X button
            int unbindW = 16;
            int btnW = 78;
            int ux = x + w - unbindW - 4;
            int bx = ux - btnW - 4;
            String keyTxt = listening ? "> Press key <" : (km != null ? km.getTranslatedKeyMessage().getString() : "None");
            int kBg = listening ? Theme.mix(th.bg, Theme.AMBER_GOLD, 0.28f) : th.sparkBg;
            int kFg = listening ? Theme.AMBER_GOLD : th.accentSoft;
            int kBd = listening ? Theme.AMBER_GOLD : th.accent;

            drawBtn(g, bx, ry + 2, btnW, rowH - 4, keyTxt, kBg, kFg, kBd, () -> {
                if (km != null) {
                    rebindingKey = (rebindingKey == km) ? null : km;
                }
            });
            drawBtn(g, ux, ry + 2, unbindW, rowH - 4, "x", th.bg, Theme.INGEN_RED, th.border, () -> {
                if (km != null) {
                    rebindingKey = null;
                    km.setKey(InputConstants.UNKNOWN);
                    KeyMapping.resetMapping();
                    if (minecraft != null && minecraft.options != null) minecraft.options.save();
                    Notices.push("Keybind cleared", Theme.AMBER_GOLD);
                }
            });
            ry += rowH + 4;
        }
        String hint = rebindingKey != null
                ? "Press any key to bind  •  ESC cancels  •  Backspace clears"
                : "Click a key button to rebind  •  Syncs with Minecraft Controls";
        g.drawString(font, hint, x, ry + 5, rebindingKey != null ? Theme.AMBER_GOLD : th.muted, false);
    }

    private int toggleRow(GuiGraphics g, int x, int y, int w, String label, boolean state, Theme.SquadTheme th, Runnable onToggle) {
        g.fill(x, y, x + w, y + 17, th.panel);
        drawBorder(g, x, y, w, 17, th.border);
        g.drawString(font, label, x + 8, y + 5, Theme.CREAM_TEXT, false);
        int bw = 38;
        drawBtn(g, x + w - bw - 3, y + 2, bw, 13, state ? "ON" : "OFF", state ? Theme.mix(th.bg, Theme.JUNGLE_GREEN, 0.24f) : th.bg, state ? Theme.JUNGLE_GREEN : Theme.INGEN_RED, state ? Theme.JUNGLE_GREEN : th.border, onToggle);
        return y + 20;
    }

    private int miniToggle(GuiGraphics g, int x, int y, int w, String label, boolean state, Theme.SquadTheme th, Runnable onToggle) {
        drawBtn(g, x, y, w, 16, label + ": " + (state ? "ON" : "OFF"), state ? Theme.mix(th.bg, th.accent, 0.25f) : th.bg, state ? th.accentSoft : th.muted, state ? th.accent : th.border, onToggle);
        return y + 19;
    }

    private void chipRow(GuiGraphics g, int x, int y, String[] opts, String active, Theme.SquadTheme th, java.util.function.Consumer<String> onSelect) {
        int cx = x;
        for (String opt : opts) {
            int cw = Math.max(36, font.width(opt) + 12);
            boolean sel = opt.equalsIgnoreCase(active);
            drawBtn(g, cx, y, cw, 16, opt, sel ? Theme.mix(th.panel, Theme.AMBER_GOLD, 0.22f) : th.panel, sel ? Theme.AMBER_GOLD : Theme.CREAM_TEXT, sel ? Theme.AMBER_GOLD : th.border, () -> onSelect.accept(opt));
            cx += cw + 4;
        }
    }

    private void drawBtn(GuiGraphics g, int x, int y, int w, int h, String text, int bg, int fg, int border, Runnable action) {
        // Rounded pill shape with user-configurable button opacity (0% = glass transparent!)
        float alpha = JurassicPayConfig.get().getButtonOpacity();
        int r = Math.min(5, Math.min(w, h) / 2 - 1);
        int fillCol = Theme.withAlpha(bg, alpha * (((bg >>> 24) & 0xFF) / 255.0f));
        drawRoundedPill(g, x, y, w, h, r, fillCol, border);
        // Disable Minecraft's muddy drop shadow on buttons so text stays razor-sharp!
        int tx = x + (w - font.width(text)) / 2;
        int ty = y + (h - 7) / 2;
        g.drawString(font, text, tx, ty, fg, false);
        hitboxes.add(new HitRect(x, y, w, h, action));
    }

    private void drawRoundedPill(GuiGraphics g, int x, int y, int w, int h, int r, int bg, int border) {
        int bgAlpha = (bg >>> 24) & 0xFF;
        // Draw hollow 1px border ring + translucent inner fill so 0% opacity is genuinely see-through!
        for (int row = 0; row < h; row++) {
            int outerInset = cornerInset(row, h, r);
            if (row == 0 || row == h - 1) {
                g.fill(x + outerInset, y + row, x + w - outerInset, y + row + 1, border);
            } else {
                int prev = cornerInset(row - 1, h, r);
                int next = cornerInset(row + 1, h, r);
                int innerInset = Math.max(outerInset + 1, Math.max(prev + 1, next + 1));
                // Left & right border edges
                if (innerInset > outerInset) {
                    g.fill(x + outerInset, y + row, x + innerInset, y + row + 1, border);
                    g.fill(x + w - innerInset, y + row, x + w - outerInset, y + row + 1, border);
                }
                // Inner translucent fill
                if (bgAlpha > 0 && x + w - innerInset > x + innerInset) {
                    g.fill(x + innerInset, y + row, x + w - innerInset, y + row + 1, bg);
                }
            }
        }
    }

    private static int cornerInset(int row, int h, int r) {
        if (r <= 0) return 0;
        int dy = -1;
        if (row < r) dy = r - row;
        else if (row >= h - r) dy = row - (h - r - 1);
        if (dy <= 0) return 0;
        return r - (int) Math.floor(Math.sqrt(Math.max(0, r * r - dy * dy)));
    }

    private void drawStat(GuiGraphics g, int x, int y, String label, String value, int col, Theme.SquadTheme th) {
        g.drawString(font, label, x, y, th.muted, false);
        g.drawString(font, value, x, y + 9, col, false);
    }

    private void drawBorder(GuiGraphics g, int x, int y, int w, int h, int col) {
        g.fill(x, y, x + w, y + 1, col);
        g.fill(x, y + h - 1, x + w, y + h, col);
        g.fill(x, y, x + 1, y + h, col);
        g.fill(x + w - 1, y, x + w, y + h, col);
    }

    private void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= steps; i++) {
            int px = x0 + Math.round((x1 - x0) * (i / (float) steps));
            int py = y0 + Math.round((y1 - y0) * (i / (float) steps));
            g.fill(px, py, px + 2, py + 2, col);
        }
    }

    private void drawChartSegment(GuiGraphics g, int x0, int y0, int x1, int y1, int col, int fillCol, int bottomY) {
        int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= steps; i++) {
            int px = x0 + Math.round((x1 - x0) * (i / (float) steps));
            int py = y0 + Math.round((y1 - y0) * (i / (float) steps));
            if (py < bottomY) g.fill(px, py, px + 1, bottomY, fillCol);
            g.fill(px, py, px + 2, py + 2, col);
        }
    }

    private void drawDinoTracker(GuiGraphics g, int x, int y, boolean up) {
        if (up) {
            // Detailed pixel-art T-Rex (when >= $0)
            int green = Theme.JUNGLE_GREEN, dark = 0xFF15803D, belly = 0xFFBBF7D0, teeth = 0xFFFFFFFF;
            g.fill(x - 6, y + 6, x - 1, y + 8, dark);    // tail
            g.fill(x - 2, y + 5, x + 2, y + 9, green);
            g.fill(x + 1, y + 4, x + 7, y + 9, green);   // torso
            g.fill(x + 2, y + 8, x + 6, y + 10, belly);  // belly
            g.fill(x + 2, y + 3, x + 6, y + 4, dark);    // back ridge
            g.fill(x + 7, y + 6, x + 10, y + 7, Theme.AMBER_GOLD); // tiny arm
            g.fill(x + 5, y, x + 13, y + 4, green);      // big head
            g.fill(x + 6, y, x + 12, y + 1, dark);       // brow
            g.fill(x + 9, y + 1, x + 10, y + 2, 0xFF0A1016); // eye
            g.fill(x + 6, y + 4, x + 12, y + 5, dark);   // lower jaw
            g.fill(x + 9, y + 3, x + 10, y + 4, teeth);  // teeth
            g.fill(x + 11, y + 3, x + 12, y + 4, teeth);
            g.fill(x + 1, y + 9, x + 3, y + 12, dark);   // legs
            g.fill(x + 5, y + 9, x + 7, y + 12, dark);
        } else {
            // Detailed pixel-art Triceratops (when < $0)
            int red = Theme.INGEN_RED, dark = Theme.INGEN_RED_DARK, horn = Theme.CREAM_TEXT, belly = 0xFFFECACA;
            g.fill(x - 7, y + 6, x - 3, y + 8, dark);    // tail
            g.fill(x - 4, y + 4, x + 4, y + 9, red);     // body
            g.fill(x - 3, y + 8, x + 3, y + 10, belly);  // belly
            g.fill(x + 3, y, x + 7, y + 7, dark);        // armored frill
            g.fill(x + 4, y - 1, x + 6, y + 1, Theme.AMBER_GOLD); // frill rim
            g.fill(x + 6, y + 3, x + 12, y + 8, red);    // head
            g.fill(x + 8, y + 4, x + 9, y + 5, 0xFF0A1016); // eye
            g.fill(x + 6, y + 1, x + 10, y + 2, horn);   // upper horns
            g.fill(x + 9, y + 2, x + 13, y + 3, horn);
            g.fill(x + 12, y + 5, x + 14, y + 6, horn);  // nose horn
            g.fill(x - 3, y + 9, x - 1, y + 12, dark);   // four sturdy legs
            g.fill(x + 2, y + 9, x + 4, y + 12, dark);
            g.fill(x + 7, y + 8, x + 9, y + 11, dark);
        }
    }

    /** Helper that fills a rectangle strictly clipped inside popup bounds [xMin..xMax, yMin..yMax]. */
    private static void drawOceanMonument(GuiGraphics g, int cx, int baseY, double now,
                                          int bx0, int by0, int bx1, int by1) {
        // Small Minecraft Ocean Monument built from prismarine, dark prismarine trim & glowing sea lanterns
        int darkP = Theme.withAlpha(0xFF103F44, 0.92f);
        int midP = Theme.withAlpha(0xFF1F6E6E, 0.90f);
        int lightP = Theme.withAlpha(0xFF399A8E, 0.88f);
        int archBg = Theme.withAlpha(0xFF04141B, 0.95f);
        float lanternPulse = 0.78f + 0.22f * (float) Math.sin(now * 2.2);
        int lantern = Theme.withAlpha(0xFFD9FFF8, 0.92f * lanternPulse);
        int lanternHalo = Theme.withAlpha(0xFF67E8F9, 0.26f * lanternPulse);

        // Stepped base foundation & side wings
        clipFill(g, cx - 34, baseY - 6, cx + 34, baseY + 2, darkP, bx0, by0, bx1, by1);
        clipFill(g, cx - 32, baseY - 12, cx - 18, baseY - 6, midP, bx0, by0, bx1, by1);
        clipFill(g, cx + 18, baseY - 12, cx + 32, baseY - 6, midP, bx0, by0, bx1, by1);
        clipFill(g, cx - 32, baseY - 12, cx - 18, baseY - 11, lightP, bx0, by0, bx1, by1);
        clipFill(g, cx + 18, baseY - 12, cx + 32, baseY - 11, lightP, bx0, by0, bx1, by1);

        // Stepped pyramid body (4 tiers)
        clipFill(g, cx - 26, baseY - 16, cx + 26, baseY - 6, midP, bx0, by0, bx1, by1);
        clipFill(g, cx - 26, baseY - 16, cx + 26, baseY - 15, lightP, bx0, by0, bx1, by1);
        clipFill(g, cx - 20, baseY - 24, cx + 20, baseY - 16, midP, bx0, by0, bx1, by1);
        clipFill(g, cx - 20, baseY - 24, cx + 20, baseY - 23, lightP, bx0, by0, bx1, by1);
        clipFill(g, cx - 13, baseY - 31, cx + 13, baseY - 24, midP, bx0, by0, bx1, by1);
        clipFill(g, cx - 13, baseY - 31, cx + 13, baseY - 30, lightP, bx0, by0, bx1, by1);
        // Crown pedestal + top sea lantern beacon
        clipFill(g, cx - 7, baseY - 36, cx + 7, baseY - 31, darkP, bx0, by0, bx1, by1);
        clipFill(g, cx - 5, baseY - 38, cx + 5, baseY - 34, lanternHalo, bx0, by0, bx1, by1);
        clipFill(g, cx - 2, baseY - 36, cx + 2, baseY - 33, lantern, bx0, by0, bx1, by1);

        // Flanking prismarine pillars along the front facade
        int[] pillars = {-22, -11, 10, 21};
        for (int ox : pillars) {
            clipFill(g, cx + ox, baseY - 18, cx + ox + 2, baseY, darkP, bx0, by0, bx1, by1);
        }

        // Iconic central arched entrance + glowing interior sea lantern
        clipFill(g, cx - 7, baseY - 14, cx + 7, baseY, archBg, bx0, by0, bx1, by1);
        clipFill(g, cx - 5, baseY - 16, cx + 5, baseY - 14, archBg, bx0, by0, bx1, by1);
        clipFill(g, cx - 2, baseY - 11, cx + 2, baseY - 7, lanternHalo, bx0, by0, bx1, by1);
        clipFill(g, cx - 1, baseY - 10, cx + 1, baseY - 8, Theme.withAlpha(0xFF67E8F9, 0.72f * lanternPulse), bx0, by0, bx1, by1);

        // Glowing sea lantern windows on wings and pyramid facade
        int[][] lanterns = {{-27, -10}, {-17, -20}, {15, -20}, {25, -10}, {-9, -27}, {7, -27}};
        for (int[] l : lanterns) {
            int lx = cx + l[0], ly = baseY + l[1];
            clipFill(g, lx - 1, ly - 1, lx + 3, ly + 3, lanternHalo, bx0, by0, bx1, by1);
            clipFill(g, lx, ly, lx + 2, ly + 2, lantern, bx0, by0, bx1, by1);
        }

        // Tiny glowing-eyed Guardian swimming lazily beside the monument
        int gx = cx - 34 + (int) Math.round(Math.sin(now * 0.9) * 8.0);
        int gy = baseY - 26 + (int) Math.round(Math.cos(now * 1.4) * 4.0);
        clipFill(g, gx, gy, gx + 4, gy + 4, Theme.withAlpha(0xFF2DD4BF, 0.80f), bx0, by0, bx1, by1);
        clipFill(g, gx + 1, gy + 1, gx + 2, gy + 2, 0xFFFB923C, bx0, by0, bx1, by1);
        clipFill(g, gx - 2, gy + 1, gx, gy + 3, Theme.withAlpha(0xFF1F6E6E, 0.75f), bx0, by0, bx1, by1);
    }

    private static void drawBranchCoral(GuiGraphics g, int x, int baseY, int h, int hiCol, int baseCol,
                                        int bx0, int by0, int bx1, int by1) {
        int b = Theme.withAlpha(baseCol, 0.82f);
        int hi = Theme.withAlpha(hiCol, 0.86f);
        clipFill(g, x - 1, baseY - h, x + 2, baseY, b, bx0, by0, bx1, by1);
        clipFill(g, x - 1, baseY - h, x + 2, baseY - h + 3, hi, bx0, by0, bx1, by1);
        clipFill(g, x - 7, baseY - h + 6, x - 1, baseY - h + 9, b, bx0, by0, bx1, by1);
        clipFill(g, x - 7, baseY - h + 1, x - 5, baseY - h + 9, hi, bx0, by0, bx1, by1);
        clipFill(g, x + 2, baseY - h + 9, x + 8, baseY - h + 12, b, bx0, by0, bx1, by1);
        clipFill(g, x + 6, baseY - h + 3, x + 8, baseY - h + 12, hi, bx0, by0, bx1, by1);
    }

    private static void drawTubeCoral(GuiGraphics g, int x, int baseY, int hiCol, int baseCol,
                                      int bx0, int by0, int bx1, int by1) {
        int[] ox = {-5, -1, 3};
        int[] hs = {15, 21, 13};
        for (int i = 0; i < ox.length; i++) {
            clipFill(g, x + ox[i], baseY - hs[i], x + ox[i] + 3, baseY, Theme.withAlpha(baseCol, 0.82f), bx0, by0, bx1, by1);
            clipFill(g, x + ox[i], baseY - hs[i], x + ox[i] + 3, baseY - hs[i] + 2, Theme.withAlpha(hiCol, 0.90f), bx0, by0, bx1, by1);
        }
    }

    private static void drawSwayingPine(GuiGraphics g, int baseX, int baseY, int totalH, int maxHalfW, int tiers,
                                        double swayAmp, double phase, double now, boolean foreground,
                                        int bx0, int by0, int bx1, int by1) {
        double wind = Math.sin(now * 1.15 + phase) * 0.72 + Math.sin(now * 2.15 + phase * 1.7) * 0.28;
        int canopyTopY = baseY - totalH;
        int trunkTopY = baseY - (totalH * 72) / 100;
        int trunkAlphaCol = foreground ? Theme.withAlpha(0xFF281A10, 0.92f) : Theme.withAlpha(0xFF15281E, 0.60f);
        int trunkHiCol = foreground ? Theme.withAlpha(0xFF473020, 0.85f) : Theme.withAlpha(0xFF1E3A2C, 0.45f);

        // Gently bending trunk anchored at baseY
        for (int y = trunkTopY; y < baseY; y += 6) {
            float hFrac = (baseY - y) / (float) Math.max(1, totalH);
            int shift = (int) Math.round(hFrac * hFrac * swayAmp * wind);
            int halfT = Math.max(1, (int) Math.round((foreground ? 2.6 : 1.8) * (1.0 - hFrac * 0.65)));
            clipFill(g, baseX + shift - halfT, y, baseX + shift + halfT + 1, y + 6, trunkAlphaCol, bx0, by0, bx1, by1);
            if (foreground) {
                clipFill(g, baseX + shift - halfT + 1, y, baseX + shift + 1, y + 6, trunkHiCol, bx0, by0, bx1, by1);
            }
        }

        // Layered serrated drooping conifer tiers (drawn bottom to top so upper tiers overlap cleanly)
        int foliageH = (totalH * 82) / 100;
        int foliageStartY = baseY - (totalH * 14) / 100;
        int shadowCol = foreground ? Theme.withAlpha(0xFF041A0F, 0.94f) : Theme.withAlpha(0xFF072318, 0.52f);
        int midCol = foreground ? Theme.withAlpha(0xFF0F4A2B, 0.92f) : Theme.withAlpha(0xFF0D3A26, 0.48f);
        int upperCol = foreground ? Theme.withAlpha(0xFF186A3B, 0.90f) : Theme.withAlpha(0xFF145335, 0.44f);
        int rimCol = foreground ? Theme.withAlpha(0xFF4ADE80, 0.42f) : Theme.withAlpha(0xFF4ADE80, 0.16f);

        for (int t = 0; t < tiers; t++) {
            // t=0 is bottom widest tier, t=tiers-1 is crown spire
            float tf = t / (float) Math.max(1, tiers - 1);
            int tierBaseY = foliageStartY - Math.round(tf * foliageH * 0.80f);
            int tierH = Math.max(8, Math.round((foliageH / (float) tiers) * (1.55f - tf * 0.28f)));
            int tierMaxHW = Math.max(3, Math.round(maxHalfW * (1.0f - tf * 0.68f)));

            for (int r = 0; r < tierH; r += 5) {
                float rf = r / (float) Math.max(1, tierH - 1); // 0=top of tier, 1=bottom skirt
                int ry = tierBaseY - tierH + r;
                float hFrac = (baseY - ry) / (float) Math.max(1, totalH);
                double sway = hFrac * hFrac * swayAmp * wind;
                // Secondary tip flutter near outer lower boughs
                double flutter = Math.sin(now * 2.6 + phase + t * 0.9) * (rf * 0.55);
                int cx = baseX + (int) Math.round(sway + flutter);

                // Slightly concave pine flare with subtle serration
                float flare = (float) Math.pow(rf, 0.82);
                int hw = Math.max(1, Math.round(tierMaxHW * flare));
                int edgeCol = (r >= tierH - 2) ? shadowCol : (rf < 0.35f ? upperCol : midCol);

                clipFill(g, cx - hw, ry, cx + hw + 1, ry + 5, edgeCol, bx0, by0, bx1, by1);

                // Drooping outer bough tips on lower half of each tier
                if (foreground && r >= tierH - 5 && hw >= 4) {
                    int tipDrop = 2;
                    clipFill(g, cx - hw - 1, ry + 1, cx - hw + 3, ry + 1 + tipDrop, shadowCol, bx0, by0, bx1, by1);
                    clipFill(g, cx + hw - 2, ry + 1, cx + hw + 2, ry + 1 + tipDrop, shadowCol, bx0, by0, bx1, by1);
                    clipFill(g, cx - hw, ry, cx - hw + 2, ry + 1, upperCol, bx0, by0, bx1, by1);
                    clipFill(g, cx + hw - 1, ry, cx + hw + 1, ry + 1, upperCol, bx0, by0, bx1, by1);
                }

                // Sunlit emerald rim catching canopy god-rays on upper-left edge
                if (foreground && hw >= 4 && r < tierH - 5 && r == 0) {
                    int rimW = Math.max(2, hw / 2);
                    clipFill(g, cx - hw, ry, cx - hw + rimW, ry + 1, rimCol, bx0, by0, bx1, by1);
                }
            }
        }

        // Crisp swaying top spire needle
        float tipHFrac = 1.0f;
        int tipX = baseX + (int) Math.round(tipHFrac * tipHFrac * swayAmp * wind);
        clipFill(g, tipX, canopyTopY - 3, tipX + 1, canopyTopY + 3, upperCol, bx0, by0, bx1, by1);
        clipFill(g, tipX, canopyTopY - 3, tipX + 1, canopyTopY, rimCol, bx0, by0, bx1, by1);
    }

    private static void clipFill(GuiGraphics g, int x0, int y0, int x1, int y1, int col, int xMin, int yMin, int xMax, int yMax) {
        int cx0 = Math.max(xMin, x0);
        int cy0 = Math.max(yMin, y0);
        int cx1 = Math.min(xMax, x1);
        int cy1 = Math.min(yMax, y1);
        if (cx1 > cx0 && cy1 > cy0) g.fill(cx0, cy0, cx1, cy1, col);
    }

    /** Renders rich, cinematic animated theme scenery INSIDE the floating main menu popup window. */
    private void drawMenuThemeInsidePopup(GuiGraphics g, Theme.SquadTheme th, double now, int bx0, int by0, int bx1, int by1) {
        int pw = Math.max(1, bx1 - bx0);
        int ph = Math.max(1, by1 - by0);
        switch (th) {
            case ECHO -> {
                // MR KRABS (Money Vault): Bikini Bottom backdrop + rich crimson tint + rising gold coins & dollar bills!
                g.blit(RenderPipelines.GUI_TEXTURED, TEX_OCEAN_BG, bx0, by0, 0, 0, pw, ph, pw, ph);
                clipFill(g, bx0, by0, bx1, by1, Theme.withAlpha(0xFF220709, 0.62f), bx0, by0, bx1, by1);
                // Floating golden coins
                for (int i = 0; i < 12; i++) {
                    int cx = bx0 + ((i * 59 + 23) % Math.max(1, pw - 16)) + (int) Math.round(Math.sin(now * 1.4 + i) * 6.0);
                    int cy = by1 - 12 - (int) (((now * (16.0 + (i % 3) * 6.0) + i * 37.0) % Math.max(1, ph - 16)));
                    clipFill(g, cx, cy, cx + 6, cy + 6, Theme.withAlpha(0xFFD97706, 0.90f), bx0, by0, bx1, by1);
                    clipFill(g, cx + 1, cy + 1, cx + 5, cy + 5, Theme.withAlpha(0xFFFBBF24, 0.95f), bx0, by0, bx1, by1);
                    clipFill(g, cx + 2, cy + 1, cx + 4, cy + 3, Theme.withAlpha(0xFFFEF08A, 0.90f), bx0, by0, bx1, by1);
                }
                // Drifting green dollar bills
                for (int i = 0; i < 7; i++) {
                    int dx = bx0 + ((i * 83 + 41) % Math.max(1, pw - 22)) + (int) Math.round(Math.sin(now * 1.1 + i * 1.9) * 10.0);
                    int dy = by1 - 10 - (int) (((now * (12.0 + (i % 3) * 5.0) + i * 49.0) % Math.max(1, ph - 12)));
                    clipFill(g, dx, dy, dx + 12, dy + 6, Theme.withAlpha(0xFF15803D, 0.85f), bx0, by0, bx1, by1);
                    clipFill(g, dx + 1, dy + 1, dx + 11, dy + 5, Theme.withAlpha(0xFF4ADE80, 0.82f), bx0, by0, bx1, by1);
                    clipFill(g, dx + 5, dy + 2, dx + 7, dy + 4, Theme.withAlpha(0xFF14532D, 0.88f), bx0, by0, bx1, by1);
                }
            }
            case BLUE -> {
                // PATRICK (Patrick's Rock): Bikini Bottom backdrop + dreamy pink tint + floating coral starfish & bubbles!
                g.blit(RenderPipelines.GUI_TEXTURED, TEX_OCEAN_BG, bx0, by0, 0, 0, pw, ph, pw, ph);
                clipFill(g, bx0, by0, bx1, by1, Theme.withAlpha(0xFF280B20, 0.56f), bx0, by0, bx1, by1);
                // Floating pink pixel starfish
                for (int i = 0; i < 8; i++) {
                    int sx = bx0 + ((i * 71 + 29) % Math.max(1, pw - 18)) + (int) Math.round(Math.sin(now * 1.1 + i * 1.5) * 9.0);
                    int sy = by0 + 28 + ((i * 39) % Math.max(40, ph - 76)) + (int) Math.round(Math.cos(now * 1.5 + i) * 6.0);
                    int pCol = Theme.withAlpha(i % 2 == 0 ? 0xFFF472B6 : 0xFFFB7185, 0.86f);
                    int cCol = Theme.withAlpha(0xFFFCE7F3, 0.82f);
                    clipFill(g, sx + 3, sy, sx + 5, sy + 8, pCol, bx0, by0, bx1, by1);
                    clipFill(g, sx, sy + 3, sx + 8, sy + 5, pCol, bx0, by0, bx1, by1);
                    clipFill(g, sx + 1, sy + 6, sx + 3, sy + 9, pCol, bx0, by0, bx1, by1);
                    clipFill(g, sx + 5, sy + 6, sx + 7, sy + 9, pCol, bx0, by0, bx1, by1);
                    clipFill(g, sx + 3, sy + 3, sx + 5, sy + 5, cCol, bx0, by0, bx1, by1);
                }
                // Soft rising pink-tinted bubbles
                for (int i = 0; i < 16; i++) {
                    int bx = bx0 + ((i * 63 + 13) % Math.max(1, pw)) + (int) Math.round(Math.sin(now * 1.4 + i) * 4.0);
                    int by = by1 - 16 - (int) (((now * (15.0 + (i % 4) * 4.0) + i * 33.0) % Math.max(1, ph - 20)));
                    int sz = (i % 4 == 0) ? 4 : 3;
                    clipFill(g, bx, by, bx + sz, by + sz, Theme.withAlpha(0xFFFBCFE8, 0.36f), bx0, by0, bx1, by1);
                    clipFill(g, bx, by, bx + 1, by + 1, Theme.withAlpha(0xFFFFFFFF, 0.72f), bx0, by0, bx1, by1);
                }
            }
            case DELTA -> {
                // OGRE: golden-emerald canopy sunbeams + curved jungle ferns + glowing mushrooms + lush vines + 28 fireflies!
                for (int h = 48; h >= 16; h -= 16) {
                    clipFill(g, bx0, by1 - h, bx1, by1, Theme.withAlpha(0xFF15803D, (1f - h / 54f) * 0.18f), bx0, by0, bx1, by1);
                }
                // Diagonal golden-emerald volumetric sunbeams filtering through canopy
                int[] beamXs = {bx0 + 18, bx0 + pw / 3, bx1 - pw / 3, bx1 - 76};
                for (int i = 0; i < beamXs.length; i++) {
                    int sway = (int) Math.round(Math.sin(now * 0.55 + i * 1.2) * 6.0);
                    for (int y = by0; y < by1; y += 18) {
                        float dt = (y - by0) / (float) ph;
                        int bx = beamXs[i] + sway + Math.round(dt * 34f);
                        int bw = 18 + Math.round(dt * 18f);
                        clipFill(g, bx, y, bx + bw, y + 18, Theme.withAlpha(i % 2 == 0 ? 0xFF86EFAC : 0xFFFEF08A, (1f - dt * 0.85f) * 0.085f), bx0, by0, bx1, by1);
                    }
                }
                // 2-depth swaying tiered pine forest framing bottom corners
                int[][] backPines = {
                        {bx0 + 36, 48, 16}, {bx0 + 96, 38, 13},
                        {bx1 - 96, 38, 13}, {bx1 - 36, 50, 16}
                };
                for (int i = 0; i < backPines.length; i++) {
                    int[] bp = backPines[i];
                    drawSwayingPine(g, bp[0], by1, bp[1], bp[2], 4, 2.8, i * 0.85 + 0.6, now, false, bx0, by0, bx1, by1);
                }
                int[][] frontPines = {
                        {bx0 + 16, 78, 22}, {bx0 + 68, 56, 17},
                        {bx1 - 68, 56, 17}, {bx1 - 16, 82, 23}
                };
                for (int i = 0; i < frontPines.length; i++) {
                    int[] fp = frontPines[i];
                    drawSwayingPine(g, fp[0], by1, fp[1], fp[2], 5, 4.6, i * 0.72, now, true, bx0, by0, bx1, by1);
                }
                // Arched prehistoric jungle fern fronds curving from bottom-left and bottom-right
                for (int side = -1; side <= 1; side += 2) {
                    int rootX = side < 0 ? (bx0 + 6) : (bx1 - 6);
                    for (int f = 0; f < 3; f++) {
                        int len = 28 + f * 10;
                        for (int k = 0; k < len; k += 5) {
                            float ft = k / (float) len;
                            int fx = rootX - side * Math.round(ft * (26 + f * 12));
                            int fy = by1 - (int) Math.round(Math.sin(ft * Math.PI * 0.75) * (20 + f * 10));
                            clipFill(g, fx - 1, fy - 1, fx + 3, fy + 3, Theme.withAlpha(f == 0 ? 0xFF15803D : 0xFF22C55E, 0.58f), bx0, by0, bx1, by1);
                            if (k % 6 == 0) {
                                clipFill(g, fx - 2, fy - 3, fx + 2, fy, Theme.withAlpha(0xFF4ADE80, 0.45f), bx0, by0, bx1, by1);
                            }
                        }
                    }
                }
                // Glowing bioluminescent mushrooms casting soft lime-emerald pools in bottom corners
                int[][] shrooms = {{bx0 + 36, by1 - 12, 7}, {bx0 + 48, by1 - 8, 5}, {bx1 - 38, by1 - 13, 7}, {bx1 - 50, by1 - 8, 5}};
                float mPulse = 0.72f + 0.28f * (float) Math.sin(now * 2.4);
                for (int[] sh : shrooms) {
                    int sx = sh[0], sy = sh[1], sr = sh[2];
                    // Soft circular glow pool around cap
                    for (int dy = -sr - 4; dy <= sr + 4; dy += 4) {
                        int hw = (int) Math.round(Math.sqrt(Math.max(0.0, (sr + 4) * (sr + 4) - dy * dy)));
                        clipFill(g, sx - hw, sy + dy, sx + hw, sy + dy + 4, Theme.withAlpha(0xFF86EFAC, 0.12f * mPulse), bx0, by0, bx1, by1);
                    }
                    // Stalk + glowing dome cap
                    clipFill(g, sx - 1, sy, sx + 2, by1, 0xFFDCFCE7, bx0, by0, bx1, by1);
                    for (int dy = -sr / 2; dy <= 1; dy += 2) {
                        int hw = Math.max(2, (int) Math.round(Math.sqrt(Math.max(0.0, (sr * sr) / 4.0 - dy * dy)) * 1.4));
                        clipFill(g, sx - hw, sy + dy, sx + hw, sy + dy + 2, dy < -1 ? 0xFF86EFAC : 0xFF22C55E, bx0, by0, bx1, by1);
                    }
                    clipFill(g, sx - 2, sy - 2, sx - 1, sy - 1, 0xFFFEF08A, bx0, by0, bx1, by1);
                }
                // 6 lush swaying jungle vines draping from top with multi-shade leaves
                int[] vxs = {bx0 + 12, bx0 + 36, bx0 + 68, bx1 - 68, bx1 - 36, bx1 - 12};
                for (int i = 0; i < vxs.length; i++) {
                    int vl = ph / 2 + (i % 3) * 24;
                    for (int y = 0; y < vl; y += 10) {
                        int sway = (int) Math.round(Math.sin(now * 1.4 + i * 1.0 + y * 0.03) * (y * 0.055));
                        int vx = vxs[i] + sway;
                        clipFill(g, vx, by0 + y, vx + 2, by0 + y + 10, Theme.withAlpha(0xFF22C55E, 0.44f), bx0, by0, bx1, by1);
                        if (y % 10 == 0) {
                            clipFill(g, vx - 4, by0 + y, vx + 6, by0 + y + 3, Theme.withAlpha(0xFF4ADE80, 0.38f), bx0, by0, bx1, by1);
                            clipFill(g, vx - 2, by0 + y, vx + 4, by0 + y + 1, Theme.withAlpha(0xFFBBF7D0, 0.32f), bx0, by0, bx1, by1);
                        }
                    }
                }
                // Visible flowing wind breeze ribbons sweeping left -> right across the forest
                for (int w = 0; w < 3; w++) {
                    double period = 3.2 + w * 0.55;
                    double wp = ((now + w * 0.92) % period) / period;
                    int headX = bx0 - 40 + (int) Math.round(wp * (pw + 110));
                    int baseY = by0 + 36 + w * 28 + (w % 2) * 8;
                    int ribbonLen = 38 + (w % 3) * 18;
                    float fadeInOut = (float) Math.sin(wp * Math.PI);
                    for (int k = 0; k < ribbonLen; k += 5) {
                        float kt = k / (float) ribbonLen;
                        int rx = headX - k;
                        int ry = baseY + (int) Math.round(Math.sin((rx - bx0) * 0.045 + now * 2.2 + w) * 4.5);
                        float ra = (1f - kt) * fadeInOut * 0.56f;
                        clipFill(g, rx, ry, rx + 3, ry + 1, Theme.withAlpha(0xFFDCFCE7, ra), bx0, by0, bx1, by1);
                        if (k < ribbonLen / 2) {
                            clipFill(g, rx, ry + 1, rx + 2, ry + 2, Theme.withAlpha(0xFF86EFAC, ra * 0.55f), bx0, by0, bx1, by1);
                        }
                    }
                }
                // 14 tumbling leaves riding the wind gusts from left to right
                for (int i = 0; i < 8; i++) {
                    double speed = 44.0 + (i % 4) * 14.0;
                    int lx = bx0 - 10 + (int) (((now * speed + i * 53.0) % (pw + 26)));
                    int ly = by0 + 28 + ((i * 31) % Math.max(40, ph - 48))
                            + (int) Math.round(Math.sin(now * 2.6 + i * 1.4) * 9.0);
                    int tilt = ((int) Math.round(now * 6.0 + i)) % 2;
                    int lCol = (i % 3 == 0) ? 0xFF4ADE80 : ((i % 3 == 1) ? 0xFF86EFAC : 0xFFBEF264);
                    if (tilt == 0) {
                        clipFill(g, lx, ly, lx + 4, ly + 2, Theme.withAlpha(lCol, 0.72f), bx0, by0, bx1, by1);
                    } else {
                        clipFill(g, lx + 1, ly - 1, lx + 3, ly + 3, Theme.withAlpha(lCol, 0.72f), bx0, by0, bx1, by1);
                    }
                    clipFill(g, lx - 3, ly + 1, lx, ly + 2, Theme.withAlpha(0xFFDCFCE7, 0.25f), bx0, by0, bx1, by1);
                }
                // 28 warm golden-lime fireflies drifting lazily
                for (int i = 0; i < 14; i++) {
                    float a = 0.28f + 0.66f * (0.5f + 0.5f * (float) Math.sin(now * (2.0 + (i % 5) * 0.4) + i * 1.7));
                    int fx = bx0 + 12 + (int) Math.round((0.5 + 0.46 * Math.sin(now * (0.38 + (i % 3) * 0.14) + i * 1.9)) * (pw - 24));
                    int fy = by0 + 22 + (int) Math.round((0.5 + 0.46 * Math.cos(now * (0.52 + (i % 4) * 0.11) + i * 2.3)) * (ph - 36));
                    clipFill(g, fx - 3, fy - 3, fx + 4, fy + 4, Theme.withAlpha(0xFFBEF264, a * 0.14f), bx0, by0, bx1, by1);
                    clipFill(g, fx - 1, fy - 1, fx + 2, fy + 2, Theme.withAlpha(0xFFBEF264, a * 0.35f), bx0, by0, bx1, by1);
                    clipFill(g, fx, fy, fx + 2, fy + 2, Theme.withAlpha(0xFFFEF08A, a * 0.90f), bx0, by0, bx1, by1);
                }
            }
            case CHARLIE -> {
                // OCEAN (Bikini Bottom): flat cartoon underwater town backdrop + subtle dark scrim + live swimming pixel fish & jellyfish!
                g.blit(RenderPipelines.GUI_TEXTURED, TEX_OCEAN_BG, bx0, by0, 0, 0, pw, ph, pw, ph);
                // Subtle dark tint so dashboard cards & text stay crisp and easy to read
                clipFill(g, bx0, by0, bx1, by1, Theme.withAlpha(0xFF031018, 0.28f), bx0, by0, bx1, by1);

                // 3 gentle pink SpongeBob-style jellyfish bobbing in the upper/mid water
                for (int j = 0; j < 3; j++) {
                    int jx = bx0 + (pw * (j + 1)) / 4 + (int) Math.round(Math.sin(now * 0.7 + j * 2.1) * 14.0);
                    int jy = by0 + 52 + (j * 28) % Math.max(36, ph - 135) + (int) Math.round(Math.sin(now * 1.9 + j * 1.7) * 5.0);
                    drawSwimJellyfish(g, jx, jy, now + j * 1.4, bx0, by0, bx1, by1);
                }

                // 9 lively cartoon pixel-art fish swimming smoothly across the ocean
                int[][] palettes = {
                    {0xFFFB923C, 0xFFEA580C, 0xFFFFFFFF}, // Clownfish (orange + white stripes)
                    {0xFF38BDF8, 0xFF0284C7, 0xFFFACC15}, // Blue Tang (sky blue + yellow fin)
                    {0xFFFACC15, 0xFFEAB308, 0xFFFEF08A}, // Yellow Tang (bright gold)
                    {0xFF2DD4BF, 0xFF0D9488, 0xFFF472B6}, // Mint-Coral Reef Fish
                    {0xFFF472B6, 0xFFDB2777, 0xFFFCE7F3}  // Pink Reef Fish
                };
                int waterH = Math.max(54, ph - 108);
                for (int i = 0; i < 9; i++) {
                    boolean right = (i % 2 == 0);
                    double speed = 15.0 + (i % 4) * 6.5;
                    int travel = (int) (((now * speed + i * 71.0) % (pw + 56)) - 28);
                    int fx = right ? (bx0 + travel) : (bx1 - travel);
                    int fy = by0 + 40 + ((i * 29) % waterH) + (int) Math.round(Math.sin(now * 2.4 + i * 1.3) * 4.0);
                    int tailWag = (int) Math.round(Math.sin(now * 10.5 + i) * 1.2);
                    int[] pal = palettes[i % palettes.length];
                    int scale = (i % 3 == 0) ? 2 : 1;
                    drawSwimFishSprite(g, fx, fy, right, pal[0], pal[1], pal[2], tailWag, scale, i % 5 == 0, bx0, by0, bx1, by1);
                }

                // Gentle rising bubbles drifting toward the surface
                for (int i = 0; i < 18; i++) {
                    int bx = bx0 + ((i * 61 + 17) % Math.max(1, pw)) + (int) Math.round(Math.sin(now * 1.6 + i) * 3.5);
                    int by = by1 - 18 - (int) (((now * (19.0 + (i % 4) * 5.0) + i * 31.0) % Math.max(1, ph - 24)));
                    int sz = (i % 4 == 0) ? 4 : (i % 2 == 0 ? 3 : 2);
                    clipFill(g, bx, by, bx + sz, by + sz, Theme.withAlpha(0xFFCFFAFE, 0.34f), bx0, by0, bx1, by1);
                    if (sz >= 3) {
                        clipFill(g, bx, by, bx + 1, by + 1, Theme.withAlpha(0xFFFFFFFF, 0.72f), bx0, by0, bx1, by1);
                    }
                }
            }

        }
    }


    /** Draws a crisp cartoon pixel-art fish swimming left or right with wagging tail & dark outline. */
    private static void drawSwimFishSprite(GuiGraphics g, int x, int y, boolean right,
                                           int bodyCol, int finCol, int stripeCol,
                                           int tailWag, int s, boolean striped,
                                           int bx0, int by0, int bx1, int by1) {
        // 13x8 sprite facing right; O=outline, B=body, F=fin, S=stripe, W=eye white, E=pupil
        String[] sprite = striped ? new String[] {
            ".....OOOOO...",
            "....OFFFFO...",
            ".O..OBSSBBBO.",
            "OFOOOBSSBWWOO",
            "OFOOBBSSBWEWO",
            "OFOOOBSSBBBBO",
            ".O..OOBBBOOO.",
            "......OOOO..."
        } : new String[] {
            ".....OOOOO...",
            "....OFFFFO...",
            ".O..OBBBBBBO.",
            "OFOOOBBBBWWOO",
            "OFOOBBBBBWEWO",
            "OFOOOBBBBBBBO",
            ".O..OOBBBOOO.",
            "......OOOO..."
        };
        int outCol = Theme.withAlpha(0xFF0A1622, 0.88f);
        int bCol = Theme.withAlpha(bodyCol, 0.94f);
        int fCol = Theme.withAlpha(finCol, 0.95f);
        int stCol = Theme.withAlpha(stripeCol, 0.90f);
        for (int r = 0; r < sprite.length; r++) {
            String row = sprite[r];
            for (int c = 0; c < row.length(); c++) {
                char ch = row.charAt(c);
                if (ch == '.') continue;
                int col = switch (ch) {
                    case 'O' -> outCol;
                    case 'B' -> bCol;
                    case 'F' -> fCol;
                    case 'S' -> stCol;
                    case 'W' -> 0xFFFFFFFF;
                    case 'E' -> 0xFF0F172A;
                    default -> bCol;
                };
                int dx = right ? c : (row.length() - 1 - c);
                int dy = r + (c <= 2 ? tailWag : 0);
                clipFill(g, x + dx * s, y + dy * s, x + (dx + 1) * s, y + (dy + 1) * s, col, bx0, by0, bx1, by1);
            }
        }
    }

    /** Draws a soft pink SpongeBob-style jellyfish bobbing with swaying tentacles. */
    private static void drawSwimJellyfish(GuiGraphics g, int x, int y, double t,
                                          int bx0, int by0, int bx1, int by1) {
        int bell = Theme.withAlpha(0xFFF472B6, 0.72f);
        int spot = Theme.withAlpha(0xFFDB2777, 0.78f);
        int rim  = Theme.withAlpha(0xFFFCE7F3, 0.65f);
        int tent = Theme.withAlpha(0xFFF9A8D4, 0.58f);
        // Rounded bell dome
        clipFill(g, x + 2, y, x + 8, y + 1, rim, bx0, by0, bx1, by1);
        clipFill(g, x + 1, y + 1, x + 9, y + 5, bell, bx0, by0, bx1, by1);
        clipFill(g, x, y + 4, x + 10, y + 6, bell, bx0, by0, bx1, by1);
        // Spots on bell
        clipFill(g, x + 2, y + 2, x + 4, y + 3, spot, bx0, by0, bx1, by1);
        clipFill(g, x + 6, y + 2, x + 8, y + 4, spot, bx0, by0, bx1, by1);
        // Swaying trailing tentacles
        for (int k = 0; k < 4; k++) {
            int tx = x + 1 + k * 2;
            for (int seg = 0; seg < 6; seg++) {
                int sway = (int) Math.round(Math.sin(t * 4.2 + seg * 0.7 + k) * (seg * 0.35));
                clipFill(g, tx + sway, y + 6 + seg, tx + sway + 1, y + 7 + seg, tent, bx0, by0, bx1, by1);
            }
        }
    }

    /** Draws a smooth multi-band layered planet with soft atmosphere halo clipped strictly inside popup bounds. */
    private static void drawClippedPlanet(GuiGraphics g, int cx, int cy, int r, int hiCol, int midCol, int darkCol,
                                          boolean ringed, int ringCol, int xMin, int yMin, int xMax, int yMax) {
        // Soft outer atmospheric glow
        clipFill(g, cx - r - 4, cy - r - 4, cx + r + 4, cy + r + 4, Theme.withAlpha(hiCol, 0.08f), xMin, yMin, xMax, yMax);
        if (ringed) {
            int rw = (int) Math.round(r * 1.9);
            for (int rx = -rw; rx <= rw; rx += 4) {
                int ry = cy - 2 + (int) Math.round(rx * -0.24);
                clipFill(g, cx + rx, ry, cx + rx + 4, ry + 2, Theme.withAlpha(ringCol, 0.36f), xMin, yMin, xMax, yMax);
            }
        }
        for (int dy = -r; dy <= r; dy += 3) {
            int hw = (int) Math.round(Math.sqrt(Math.max(0.0, r * r - dy * dy)));
            int bandCol = dy < -r / 3 ? hiCol : (dy < r / 3 ? midCol : darkCol);
            clipFill(g, cx - hw, cy + dy, cx + hw + 1, cy + dy + 3, Theme.withAlpha(bandCol, 0.68f), xMin, yMin, xMax, yMax);
            if (dy > -r / 2 && hw > 3) {
                clipFill(g, cx + hw / 4, cy + dy, cx + hw + 1, cy + dy + 3, Theme.withAlpha(0xFF000000, 0.28f), xMin, yMin, xMax, yMax);
            }
        }
        if (ringed) {
            int rw = (int) Math.round(r * 1.9);
            for (int rx = -rw; rx <= rw; rx += 4) {
                int ry = cy + 2 + (int) Math.round(rx * -0.24);
                if (ry > cy - r / 3) {
                    clipFill(g, cx + rx, ry, cx + rx + 4, ry + 2, Theme.withAlpha(ringCol, 0.66f), xMin, yMin, xMax, yMax);
                }
            }
        }
    }
}
