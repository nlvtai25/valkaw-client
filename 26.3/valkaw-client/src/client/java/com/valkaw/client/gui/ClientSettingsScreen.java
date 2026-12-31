package com.valkaw.client.gui;

import com.valkaw.client.module.Category;
import com.valkaw.client.module.Module;
import com.valkaw.client.module.ModuleManager;
import com.valkaw.client.module.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Compact centered module manager. Slim category sidebar on the left,
 * Lunar/Badlion-style module tile grid on the right.
 */
public class ClientSettingsScreen extends Screen
{
	private static final Category[] TABS = Category.values();
	private static final Category[] SECTION_ORDER = { Category.HUD, Category.UTILITY, Category.PERFORMANCE };
	private static final String VERSION = FabricLoader.getInstance().getModContainer("valkawclient")
			.map(container -> "v" + container.getMetadata().getVersion().getFriendlyString()).orElse("v1.0.1");

	/** Shared grid & control metrics used by both rendering and hit-testing. */
	private static final int CARD_H = 58;
	private static final int CARD_GAP = 6;
	private static final int SECTION_H = 18;
	private static final int SECTION_BODY_GAP = 6;
	private static final int SECTION_GAP = 8;
	private static final int NAV_ROW_H = 22;
	private static final int NAV_ROW_STEP = 25;
	private static final int CHIP_H = 16;
	private static final int SEARCH_H = 18;
	private static final int CLOSE_SIZE = 18;
	private static final int BTN_H = 18;

	private final Screen parent;
	private final Map<String, Ui.Anim> toggleAnims = new HashMap<>();
	private final Map<Integer, String> keyLabels = new HashMap<>();
	private final Map<String, String> cardIcons = new HashMap<>();

	private Category tab;
	private boolean showGlobal;
	private Module selectedModule;
	private final SettingsDetailPanel detail = new SettingsDetailPanel();
	private final SettingsDetailPanel.Host detailHost = new SettingsDetailPanel.Host()
	{
		@Override
		public void click()
		{
			ClientSettingsScreen.this.click();
		}

		@Override
		public void backToGrid()
		{
			selectedModule = null;
			showGlobal = false;
			cached = null;
		}

		@Override
		public void openGlobal()
		{
			selectedModule = null;
			showGlobal = true;
			detail.openGlobal();
		}

		@Override
		public void openHudEditor()
		{
			minecraft.setScreenAndShow(new HudEditorScreen(ClientSettingsScreen.this));
		}

		@Override
		public void openCrosshairEditor(com.valkaw.client.module.hud.CrosshairModule crosshair)
		{
			minecraft.setScreenAndShow(new CrosshairEditorScreen(ClientSettingsScreen.this, crosshair));
		}

		@Override
		public void startEditorKeyBind()
		{
			bindingEditor = true;
		}

		@Override
		public String keyLabel(int key)
		{
			return ClientSettingsScreen.this.keyLabel(key);
		}
	};
	private String query = "";
	private boolean searchFocused;
	private boolean enabledOnly;
	private boolean bindingEditor;
	private int sortMode;
	private float scroll;
	private float scrollTarget;
	private float lastDt;
	private List<Module> cached;
	private String cacheKey = "";
	private GridLayout cachedGrid;
	private String gridCacheKey = "";

	private record Slot(Module module, int x, int y)
	{
	}

	private record Header(Category category, int count, int y)
	{
	}

	private record GridLayout(List<Header> headers, List<Slot> slots, int cardW, int contentH)
	{
	}

	// Screen-space layout, refreshed once per frame and reused by input handlers.
	private int pX;
	private int pY;
	private int pW;
	private int pH;
	private int sX;
	private int sY;
	private int sW;
	private int sH;
	private int mX;
	private int mW;
	private int gTop;
	private int gH;
	private int searchX;
	private int searchY;
	private int searchW;
	private int closeX;
	private int closeY;
	private int chipY;
	private int sortX;
	private int sortW;
	private int allX;
	private int allW;
	private int onX;
	private int onW;
	private int footerDivY;
	private int footerBtnY;
	private int btnHudX;
	private int btnHudW;
	private int btnResetX;
	private int btnResetW;
	private int btnKeyX;
	private int btnKeyW;
	private int btnBackX;
	private int btnBackW;

	public ClientSettingsScreen(Screen parent)
	{
		super(Component.literal("Client Settings"));
		this.parent = parent;
	}

	@Override
	protected void init()
	{
		layout();
	}

	private void layout()
	{
		int maxW = Math.max(240, width - 32);
		int maxH = Math.max(180, height - 32);
		pW = Math.min(592, maxW);
		pH = Math.min(356, maxH);
		if (pW > width - 8)
		{
			pW = Math.max(200, width - 8);
		}
		if (pH > height - 8)
		{
			pH = Math.max(160, height - 8);
		}
		pX = (width - pW) / 2;
		pY = (height - pH) / 2;

		sX = pX + 10;
		sY = pY + 10;
		sW = pW >= 460 ? 124 : 38;
		sH = pH - 20;

		mX = sX + sW + 10;
		mW = (pX + pW - 14) - mX;

		closeX = mX + mW - CLOSE_SIZE;
		closeY = pY + 11;

		searchW = Math.min(156, Math.max(88, mW - 155));
		searchY = pY + 11;
		searchX = closeX - 6 - searchW;

		chipY = pY + 34;
		sortX = mX;
		sortW = Ui.width(font, "Sort: " + sortLabel()) + 12;
		onW = Ui.width(font, "On") + 12;
		onX = mX + mW - onW;
		allW = Ui.width(font, "All") + 12;
		allX = onX - 4 - allW;

		gTop = pY + 61;
		footerDivY = pY + pH - 33;
		footerBtnY = pY + pH - 25;
		gH = Math.max(40, (footerDivY - 5) - gTop);

		btnBackW = Ui.width(font, "Back") + 16;
		btnBackX = mX + mW - btnBackW;
		btnKeyW = Ui.width(font, "Editor key") + 16;
		btnKeyX = btnBackX - 5 - btnKeyW;
		btnResetW = Ui.width(font, "Reset") + 16;
		btnResetX = btnKeyX - 5 - btnResetW;
		btnHudW = Ui.width(font, "HUD editor") + 16;
		btnHudX = btnResetX - 5 - btnHudW;
		if (btnHudX < mX)
		{
			btnResetX = -1000;
			btnKeyX = -1000;
			btnHudX = btnBackX - 5 - btnHudW;
		}
		if (btnHudX < mX)
		{
			btnHudX = -1000;
		}
	}

	private int gridColumns()
	{
		return mW >= 360 ? 3 : mW >= 220 ? 2 : 1;
	}

	private int cardWidth(int columns)
	{
		return (mW - CARD_GAP * (columns - 1)) / columns;
	}

	private int contentToScreenY(int contentY)
	{
		return gTop + Math.round(contentY - scroll);
	}

	private GridLayout gridLayout()
	{
		List<Module> list = filtered();
		String key = cacheKey + "|" + mX + "|" + mW;
		if (cachedGrid != null && key.equals(gridCacheKey))
		{
			return cachedGrid;
		}
		int columns = gridColumns();
		int cardW = cardWidth(columns);
		List<Header> headers = new ArrayList<>();
		List<Slot> slots = new ArrayList<>(list.size());
		int contentH = 0;

		if (!list.isEmpty())
		{
			if (tab == null)
			{
				int cursorY = 0;
				boolean firstSection = true;
				List<Module> section = new ArrayList<>(list.size());
				for (Category category : SECTION_ORDER)
				{
					section.clear();
					for (Module module : list)
					{
						if (module.category() == category)
						{
							section.add(module);
						}
					}
					if (section.isEmpty())
					{
						continue;
					}
					if (!firstSection)
					{
						cursorY += SECTION_GAP;
					}
					firstSection = false;
					headers.add(new Header(category, section.size(), cursorY));
					cursorY += SECTION_H + SECTION_BODY_GAP;
					for (int i = 0; i < section.size(); i++)
					{
						int x = mX + (i % columns) * (cardW + CARD_GAP);
						int y = cursorY + (i / columns) * (CARD_H + CARD_GAP);
						slots.add(new Slot(section.get(i), x, y));
					}
					int rows = (section.size() + columns - 1) / columns;
					cursorY += rows * CARD_H + (rows - 1) * CARD_GAP;
				}
				contentH = cursorY;
			}
			else
			{
				for (int i = 0; i < list.size(); i++)
				{
					int x = mX + (i % columns) * (cardW + CARD_GAP);
					int y = (i / columns) * (CARD_H + CARD_GAP);
					slots.add(new Slot(list.get(i), x, y));
				}
				int rows = (list.size() + columns - 1) / columns;
				contentH = rows * CARD_H + (rows - 1) * CARD_GAP;
			}
		}

		cachedGrid = new GridLayout(headers, slots, cardW, contentH);
		gridCacheKey = key;
		return cachedGrid;
	}

	private float maxScroll()
	{
		return Math.max(0, gridLayout().contentH() - gH);
	}

	private int globalCardW()
	{
		return Math.min(mW, 300);
	}

	private int rowY(int index)
	{
		return sY + 43 + index * NAV_ROW_STEP;
	}

	private int globalRowY()
	{
		return Math.max(rowY(TABS.length + 1) + 4, sY + sH - 48);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)
	{
		lastDt = Ui.dt();
		graphics.fillGradient(0, 0, width, height, 0xA8080A10, 0xB8080A10);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)
	{
		float dt = lastDt;
		layout();
		Ui.window(graphics, pX, pY, pW, pH, Ui.ACCENT);
		drawSidebar(graphics, mouseX, mouseY);
		if (selectedModule != null || showGlobal)
		{
			detail.renderHeader(graphics, font, detailHost, mX, pY, mW, mouseX, mouseY, dt);
			detail.renderBody(graphics, font, detailHost, mX, gTop, mW, gH, mouseX, mouseY, dt);
		}
		else
		{
			drawHeader(graphics, mouseX, mouseY);
			drawGrid(graphics, mouseX, mouseY, dt);
		}
		drawFooter(graphics, mouseX, mouseY);
		if (bindingEditor)
		{
			drawBindingBanner(graphics);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	}

	// ------------------------------------------------------------- sidebar

	private void drawSidebar(GuiGraphicsExtractor graphics, int mouseX, int mouseY)
	{
		Ui.round(graphics, sX, sY, sW, sH, 10, Ui.LINE_SOFT);
		Ui.round(graphics, sX + 1, sY + 1, sW - 2, sH - 2, 9, 0xFF141820);

		boolean narrow = sW < 90;
		if (narrow)
		{
			Ui.logo(graphics, sX + sW / 2, sY + 19, 20);
		}
		else
		{
			Ui.logo(graphics, sX + 20, sY + 20, 20);
			Ui.text(graphics, font, "Valkaw", sX + 34, sY + 11, Ui.TEXT);
			Ui.text(graphics, font, "Settings", sX + 34, sY + 21, Ui.MUTED);
		}
		Ui.divider(graphics, sX + 8, sY + 36, sW - 16);

		for (int index = 0; index <= TABS.length; index++)
		{
			Category category = index == 0 ? null : TABS[index - 1];
			int y = rowY(index);
			boolean active = tab == category && !showGlobal;
			boolean hot = over(mouseX, mouseY, sX + 5, y, sW - 10, NAV_ROW_H);
			int accent = category == null ? Ui.ACCENT : accent(category);
			int count = category == null ? ModuleManager.get().all().size() : ModuleManager.get().byCategory(category).size();

			if (active)
			{
				Ui.round(graphics, sX + 5, y, sW - 10, NAV_ROW_H, 6, Ui.alpha(accent, 0.14F));
				Ui.round(graphics, sX + 5, y + 5, 2, NAV_ROW_H - 10, 1, accent);
			}
			else if (hot)
			{
				Ui.round(graphics, sX + 5, y, sW - 10, NAV_ROW_H, 6, 0x0FFFFFFF);
			}

			int tileX = narrow ? sX + (sW - 16) / 2 : sX + 8;
			Ui.round(graphics, tileX, y + 3, 16, 16, 5, Ui.alpha(accent, active ? 0.24F : 0.12F));
			Ui.icon(graphics, category == null ? "grid" : catIcon(category), tileX + 8, y + 11, accent);

			if (!narrow)
			{
				String countStr = Integer.toString(count);
				int countW = Ui.width(font, countStr);
				String label = category == null ? "All" : title(category);
				Ui.text(graphics, font, Ui.fit(font, label, sW - 42 - countW), sX + 28, y + 7, active ? Ui.TEXT : Ui.TEXT_2);
				Ui.textRight(graphics, font, countStr, sX + sW - 9, y + 7, active ? accent : Ui.MUTED);
			}
		}

		int globalY = globalRowY();
		boolean globalActive = showGlobal;
		boolean globalHot = over(mouseX, mouseY, sX + 5, globalY, sW - 10, NAV_ROW_H);
		if (globalActive)
		{
			Ui.round(graphics, sX + 5, globalY, sW - 10, NAV_ROW_H, 6, Ui.alpha(Ui.ACCENT, 0.14F));
			Ui.round(graphics, sX + 5, globalY + 5, 2, NAV_ROW_H - 10, 1, Ui.ACCENT);
		}
		else if (globalHot)
		{
			Ui.round(graphics, sX + 5, globalY, sW - 10, NAV_ROW_H, 6, 0x0FFFFFFF);
		}
		int globalTileX = narrow ? sX + (sW - 16) / 2 : sX + 8;
		Ui.round(graphics, globalTileX, globalY + 3, 16, 16, 5, Ui.alpha(Ui.ACCENT, globalActive ? 0.24F : 0.12F));
		Ui.icon(graphics, "gear", globalTileX + 8, globalY + 11, Ui.ACCENT);
		if (!narrow)
		{
			Ui.text(graphics, font, Ui.fit(font, "Global Settings", sW - 33), sX + 27, globalY + 7,
					globalActive ? Ui.TEXT : Ui.TEXT_2);
			Ui.divider(graphics, sX + 8, sY + sH - 21, sW - 16);
			Ui.text(graphics, font, Ui.fit(font, "Fabric " + VERSION, sW - 18), sX + 9, sY + sH - 14, Ui.MUTED);
		}
	}

	// -------------------------------------------------------------- header

	private void drawHeader(GuiGraphicsExtractor graphics, int mouseX, int mouseY)
	{
		String heading = showGlobal ? "Global Settings" : tab == null ? "Modules" : title(tab);
		Ui.text(graphics, font, heading, mX, pY + 16, Ui.TEXT);

		if (!showGlobal)
		{
			String badge = enabled() + "/" + ModuleManager.get().all().size() + " on";
			int badgeX = mX + Ui.width(font, heading) + 7;
			int badgeW = Ui.width(font, badge) + 10;
			if (badgeX + badgeW < searchX - 8)
			{
				Ui.round(graphics, badgeX, pY + 13, badgeW, 14, 4, Ui.alpha(Ui.ACCENT, 0.14F));
				Ui.text(graphics, font, badge, badgeX + 5, pY + 16, Ui.ACCENT);
			}

			drawSearchBox(graphics, mouseX, mouseY);

			String sortText = "Sort: " + sortLabel();
			boolean overSort = over(mouseX, mouseY, sortX, chipY, sortW, CHIP_H);
			boolean overAll = over(mouseX, mouseY, allX, chipY, allW, CHIP_H);
			boolean overOn = over(mouseX, mouseY, onX, chipY, onW, CHIP_H);
			chip(graphics, sortText, sortX, chipY, sortW, sortMode != 0, overSort);
			chip(graphics, "All", allX, chipY, allW, tab == null && !enabledOnly, overAll);
			chip(graphics, "On", onX, chipY, onW, enabledOnly, overOn);
		}
		else
		{
			Ui.text(graphics, font, Ui.fit(font, "Shared text style for modules using 'Use global'", mW),
					mX, pY + 37, Ui.MUTED);
		}

		boolean closeHot = over(mouseX, mouseY, closeX, closeY, CLOSE_SIZE, CLOSE_SIZE);
		Ui.round(graphics, closeX, closeY, CLOSE_SIZE, CLOSE_SIZE, 5, closeHot ? 0x1FFFFFFF : 0x0CFFFFFF);
		Ui.closeIcon(graphics, closeX + 6, closeY + 6, closeHot ? Ui.TEXT : Ui.MUTED);
		Ui.divider(graphics, mX, pY + 55, mW);
	}

	private void drawSearchBox(GuiGraphicsExtractor graphics, int mouseX, int mouseY)
	{
		boolean hot = over(mouseX, mouseY, searchX, searchY, searchW, SEARCH_H);
		int border = searchFocused ? Ui.alpha(Ui.ACCENT, 0.65F) : hot ? 0x2EFFFFFF : Ui.LINE_SOFT;
		int fill = searchFocused ? 0xFF191E28 : hot ? 0xFF1D222D : 0xFF151922;
		Ui.round(graphics, searchX, searchY, searchW, SEARCH_H, 6, border);
		Ui.round(graphics, searchX + 1, searchY + 1, searchW - 2, SEARCH_H - 2, 5, fill);

		// Crisp 7x7 hollow magnifying glass with diagonal handle; text starts at +19 so it never overlaps.
		int ix = searchX + 6;
		int iy = searchY + 5;
		int ic = searchFocused ? Ui.ACCENT : Ui.MUTED;
		graphics.fill(ix + 1, iy, ix + 4, iy + 1, ic);
		graphics.fill(ix + 1, iy + 4, ix + 4, iy + 5, ic);
		graphics.fill(ix, iy + 1, ix + 1, iy + 4, ic);
		graphics.fill(ix + 4, iy + 1, ix + 5, iy + 4, ic);
		graphics.fill(ix + 4, iy + 4, ix + 5, iy + 5, ic);
		graphics.fill(ix + 5, iy + 5, ix + 6, iy + 6, ic);
		graphics.fill(ix + 6, iy + 6, ix + 7, iy + 7, ic);

		int textX = searchX + 19;
		int maxTextW = Math.max(16, searchW - 19 - (query.isEmpty() ? 6 : 18));
		String shown = query.isEmpty()
				? (searchFocused ? "" : Ui.fit(font, "Search modules", maxTextW))
				: Ui.fit(font, query, maxTextW);
		Ui.text(graphics, font, shown, textX, searchY + 5, query.isEmpty() ? Ui.MUTED : Ui.TEXT);

		if (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0)
		{
			int caret = Math.min(searchX + searchW - (query.isEmpty() ? 5 : 16), textX + Ui.width(font, shown) + 1);
			graphics.fill(caret, searchY + 4, caret + 1, searchY + SEARCH_H - 4, Ui.TEXT);
		}
		if (!query.isEmpty())
		{
			boolean clearHot = over(mouseX, mouseY, searchX + searchW - 16, searchY, 16, SEARCH_H);
			Ui.closeIcon(graphics, searchX + searchW - 12, searchY + 6, clearHot ? Ui.TEXT : Ui.MUTED);
		}
	}

	private void chip(GuiGraphicsExtractor graphics, String label, int x, int y, int w, boolean active, boolean hot)
	{
		int bg = active ? Ui.alpha(Ui.ACCENT, 0.20F) : hot ? 0x1AFFFFFF : 0x0EFFFFFF;
		Ui.round(graphics, x, y, w, CHIP_H, 5, bg);
		if (active)
		{
			Ui.roundOutline(graphics, x, y, w, CHIP_H, 5, Ui.alpha(Ui.ACCENT, 0.45F));
		}
		Ui.text(graphics, font, label, x + 6, y + 4, active ? Ui.ACCENT : hot ? Ui.TEXT : Ui.TEXT_2);
	}

	// -------------------------------------------------------- global & grid

	private void drawGlobal(GuiGraphicsExtractor graphics, int mouseX, int mouseY)
	{
		int cardW = globalCardW();
		int x = mX;
		int y = gTop;
		boolean hot = over(mouseX, mouseY, x, y, cardW, CARD_H);
		TextStyle global = ModuleManager.get().globalStyle();

		Ui.round(graphics, x, y, cardW, CARD_H, 8, hot ? Ui.alpha(Ui.ACCENT, 0.60F) : Ui.LINE_SOFT);
		Ui.round(graphics, x + 1, y + 1, cardW - 2, CARD_H - 2, 7, hot ? 0xFF212630 : 0xFF171B22);
		Ui.text(graphics, font, "Text Color", x + 12, y + 14, Ui.TEXT);
		Ui.text(graphics, font, Ui.fit(font, "Global color for HUD text using 'Use global'.", cardW - 58),
				x + 12, y + 28, Ui.MUTED);

		int swatch = global.primary();
		Ui.round(graphics, x + cardW - 38, y + 19, 18, 18, 5, 0x26FFFFFF);
		graphics.fill(x + cardW - 37, y + 20, x + cardW - 21, y + 36, swatch | 0xFF000000);
		Ui.chevron(graphics, x + cardW - 14, y + 25, hot ? Ui.ACCENT : Ui.MUTED, true);
	}

	private void drawGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float dt)
	{
		GridLayout grid = gridLayout();
		float maxScroll = maxScroll();
		scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
		scroll += (scrollTarget - scroll) * Math.min(1.0F, dt * 26.0F);
		if (Math.abs(scrollTarget - scroll) < 0.4F)
		{
			scroll = scrollTarget;
		}
		scroll = Math.max(0, Math.min(maxScroll, scroll));

		if (grid.slots().isEmpty())
		{
			Ui.text(graphics, font, query.isEmpty() ? "No modules here." : "Nothing matches \"" + query + "\".",
					mX, gTop + 6, Ui.MUTED);
			return;
		}

		graphics.enableScissor(mX, gTop, mX + mW, gTop + gH);
		for (Header header : grid.headers())
		{
			int y = contentToScreenY(header.y());
			if (y + SECTION_H <= gTop || y >= gTop + gH)
			{
				continue;
			}
			drawSectionHeader(graphics, header, y);
		}
		for (Slot slot : grid.slots())
		{
			int y = contentToScreenY(slot.y());
			if (y + CARD_H <= gTop || y >= gTop + gH)
			{
				continue;
			}
			boolean hot = mouseY >= gTop && mouseY < gTop + gH
					&& over(mouseX, mouseY, slot.x(), y, grid.cardW(), CARD_H);
			drawCard(graphics, slot.module(), slot.x(), y, grid.cardW(), CARD_H, hot, dt);
		}
		graphics.disableScissor();

		if (maxScroll > 0)
		{
			Ui.scrollbar(graphics, mX + mW + 5, gTop, gH, scroll / maxScroll,
					Math.min(1.0F, (float) gH / grid.contentH()), Ui.ACCENT);
		}
	}

	private void drawSectionHeader(GuiGraphicsExtractor graphics, Header header, int y)
	{
		int accent = accent(header.category());
		Ui.round(graphics, mX, y, mW, SECTION_H, 4, 0x99161B24);
		Ui.round(graphics, mX, y + 3, 3, SECTION_H - 6, 1, accent);

		String label = header.category().name();
		String countText = "(" + header.count() + ")";
		int labelX = mX + 9;
		int countX = labelX + Ui.width(font, label) + 5;
		Ui.text(graphics, font, label, labelX, y + 5, accent);
		Ui.text(graphics, font, countText, countX, y + 5, Ui.MUTED);

		int ruleX = countX + Ui.width(font, countText) + 8;
		int ruleEnd = mX + mW - 8;
		if (ruleEnd > ruleX)
		{
			int ruleY = y + SECTION_H / 2;
			graphics.fill(ruleX, ruleY, ruleEnd, ruleY + 1, Ui.LINE);
		}
	}

	private void drawCard(GuiGraphicsExtractor graphics, Module module, int x, int y, int cardW, int cardH,
			boolean hot, float dt)
	{
		boolean toggleable = !module.keyOnly() && !module.isAction();
		Ui.Anim anim = toggleAnims.computeIfAbsent(module.id(),
				id -> new Ui.Anim(toggleable && module.isEnabled() ? 1.0F : 0.0F));
		anim.to(toggleable && module.isEnabled() ? 1.0F : 0.0F).speed(18.0F);
		float on = anim.update(dt);
		int accent = accent(module.category());

		int offBorder = hot ? 0x30FFFFFF : Ui.LINE_SOFT;
		int onBorder = Ui.alpha(accent, hot ? 0.85F : 0.62F);
		int border = Ui.mix(offBorder, onBorder, on);
		int baseFill = hot ? 0xFF212630 : 0xFF171B22;
		int fill = Ui.mix(baseFill, accent | 0xFF000000, on * (hot ? 0.12F : 0.08F));

		Ui.round(graphics, x, y, cardW, cardH, 8, border);
		Ui.round(graphics, x + 1, y + 1, cardW - 2, cardH - 2, 7, fill);

		Ui.round(graphics, x + 8, y + 7, 22, 22, 6, Ui.alpha(accent, 0.12F + on * 0.15F + (hot ? 0.04F : 0.0F)));
		Ui.icon(graphics, iconFor(module), x + 19, y + 18, on > 0.5F || hot ? accent : Ui.alpha(accent, 0.82F));

		if (module.keyOnly())
		{
			String keyText = Ui.fit(font, keyLabel(module.key()), Math.max(24, cardW - 48));
			int kw = Math.max(22, Ui.width(font, keyText) + 10);
			int kx = x + cardW - 8 - kw;
			Ui.round(graphics, kx, y + 11, kw, 14, 4, Ui.alpha(accent, 0.18F));
			Ui.textCenter(graphics, font, keyText, kx + kw / 2, y + 14, accent);
		}
		else if (module.isAction())
		{
			String statusText = Ui.fit(font, module.status(), Math.max(30, cardW - 48));
			int sw = Math.max(24, Ui.width(font, statusText) + 10);
			int sx = x + cardW - 8 - sw;
			Ui.round(graphics, sx, y + 11, sw, 14, 4, Ui.alpha(accent, 0.16F));
			Ui.textCenter(graphics, font, statusText, sx + sw / 2, y + 14, accent);
		}
		else
		{
			Ui.toggle(graphics, x + cardW - 30, y + 12, on, accent);
		}

		Ui.text(graphics, font, Ui.fit(font, module.name(), cardW - 16), x + 8, y + 34, Ui.TEXT);

		String sub = module.keyOnly() ? "Hold " + keyLabel(module.key()) : Ui.categoryLabel(module.category());
		int subMaxW = cardW - 16;
		if (module.hasOptions())
		{
			if (hot && cardW >= 128)
			{
				Ui.textRight(graphics, font, "Options", x + cardW - 20, y + 45, Ui.TEXT_2);
				Ui.icon(graphics, "gear", x + cardW - 12, y + 48, Ui.ACCENT);
				subMaxW = Math.max(24, cardW - 32 - Ui.width(font, "Options"));
			}
			else
			{
				Ui.icon(graphics, "gear", x + cardW - 12, y + 48, hot ? Ui.ACCENT : Ui.alpha(Ui.MUTED, 0.55F));
				subMaxW = cardW - 24;
			}
		}
		else if (cardW >= 110)
		{
			String lbl = "Toggle only";
			Ui.textRight(graphics, font, lbl, x + cardW - 8, y + 45, Ui.alpha(Ui.MUTED, 0.55F));
			subMaxW = Math.max(24, cardW - 18 - Ui.width(font, lbl));
		}
		if (!module.keyOnly() && module.keybindable() && module.key() >= 0 && subMaxW > 46)
		{
			String kb = keyLabel(module.key());
			sub = kb + " · " + sub;
		}
		Ui.text(graphics, font, Ui.fit(font, sub, subMaxW), x + 8, y + 45, module.keyOnly() ? accent : Ui.MUTED);
	}

	// -------------------------------------------------------------- footer

	private void drawFooter(GuiGraphicsExtractor graphics, int mouseX, int mouseY)
	{
		Ui.divider(graphics, mX, footerDivY, mW);

		if (selectedModule != null || showGlobal)
		{
			String label = showGlobal ? "Back to All" : "Done";
			int dw = Ui.width(font, label) + 18;
			int dx = mX + mW - dw;
			Ui.text(graphics, font, "Changes save automatically", mX, footerBtnY + 5, Ui.MUTED);
			Ui.button(graphics, font, dx, footerBtnY, label, Ui.ACCENT,
					over(mouseX, mouseY, dx, footerBtnY, dw, BTN_H), true);
			return;
		}

		int rightLimit = btnHudX > 0 ? btnHudX : btnBackX;
		String status = enabled() + " of " + ModuleManager.get().all().size() + " enabled";
		if (rightLimit - mX >= Ui.width(font, status) + 10)
		{
			Ui.text(graphics, font, status, mX, footerBtnY + 5, Ui.MUTED);
		}
		else
		{
			String compact = enabled() + "/" + ModuleManager.get().all().size() + " on";
			if (rightLimit - mX >= Ui.width(font, compact) + 8)
			{
				Ui.text(graphics, font, compact, mX, footerBtnY + 5, Ui.MUTED);
			}
		}

		if (btnHudX > 0)
		{
			Ui.button(graphics, font, btnHudX, footerBtnY, "HUD editor", Ui.ACCENT,
					over(mouseX, mouseY, btnHudX, footerBtnY, btnHudW, BTN_H), true);
		}
		if (btnResetX > 0)
		{
			Ui.button(graphics, font, btnResetX, footerBtnY, "Reset", Ui.ACCENT,
					over(mouseX, mouseY, btnResetX, footerBtnY, btnResetW, BTN_H), false);
			Ui.button(graphics, font, btnKeyX, footerBtnY, "Editor key", Ui.ACCENT,
					over(mouseX, mouseY, btnKeyX, footerBtnY, btnKeyW, BTN_H), false);
		}
		Ui.button(graphics, font, btnBackX, footerBtnY, "Back", Ui.ACCENT,
				over(mouseX, mouseY, btnBackX, footerBtnY, btnBackW, BTN_H), false);
	}

	private void drawBindingBanner(GuiGraphicsExtractor graphics)
	{
		int w = Math.min(280, width - 32);
		int x = (width - w) / 2;
		int y = Math.min(height - 42, pY + pH + 8);
		Ui.panel(graphics, x, y, w, 32, 8, 0xFF1B1F27);
		Ui.text(graphics, font, "Press a key for HUD editor", x + 10, y + 6, Ui.TEXT);
		Ui.text(graphics, font, "Esc clears the shortcut", x + 10, y + 18, Ui.MUTED);
	}

	// --------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick)
	{
		layout();
		double mx = event.x();
		double my = event.y();

		if (over(mx, my, closeX, closeY, CLOSE_SIZE, CLOSE_SIZE))
		{
			detail.flushBeforeClose();
			onClose();
			return true;
		}

		if (over(mx, my, sX + 5, globalRowY(), sW - 10, NAV_ROW_H))
		{
			showGlobal = true;
			selectedModule = null;
			tab = null;
			cached = null;
			scroll = scrollTarget = 0;
			searchFocused = false;
			detail.openGlobal();
			click();
			return true;
		}

		for (int index = 0; index <= TABS.length; index++)
		{
			if (over(mx, my, sX + 5, rowY(index), sW - 10, NAV_ROW_H))
			{
				if (selectedModule != null || showGlobal)
				{
					detail.flushBeforeClose();
				}
				showGlobal = false;
				selectedModule = null;
				tab = index == 0 ? null : TABS[index - 1];
				cached = null;
				scroll = scrollTarget = 0;
				click();
				return true;
			}
		}

		if (selectedModule != null || showGlobal)
		{
			String label = showGlobal ? "Back to All" : "Done";
			int dw = Ui.width(font, label) + 18;
			int dx = mX + mW - dw;
			if (over(mx, my, dx, footerBtnY, dw, BTN_H))
			{
				detail.flushBeforeClose();
				selectedModule = null;
				showGlobal = false;
				cached = null;
				click();
				return true;
			}
			if (detail.mouseClicked(font, detailHost, mX, gTop, mW, gH, mx, my))
			{
				return true;
			}
			return super.mouseClicked(event, doubleClick);
		}

		if (!showGlobal)
		{
			searchFocused = over(mx, my, searchX, searchY, searchW, SEARCH_H);
			if (!query.isEmpty() && over(mx, my, searchX + searchW - 16, searchY, 16, SEARCH_H))
			{
				query = "";
				cached = null;
				scroll = scrollTarget = 0;
				click();
				return true;
			}
			if (searchFocused)
			{
				click();
				return true;
			}

			if (over(mx, my, allX, chipY, allW, CHIP_H))
			{
				tab = null;
				enabledOnly = false;
				cached = null;
				scroll = scrollTarget = 0;
				click();
				return true;
			}
			if (over(mx, my, onX, chipY, onW, CHIP_H))
			{
				enabledOnly = !enabledOnly;
				cached = null;
				scroll = scrollTarget = 0;
				click();
				return true;
			}
			if (over(mx, my, sortX, chipY, sortW, CHIP_H))
			{
				sortMode = (sortMode + 1) % 4;
				cached = null;
				scroll = scrollTarget = 0;
				click();
				return true;
			}
		}
		else
		{
			searchFocused = false;
		}

		if (btnHudX > 0 && over(mx, my, btnHudX, footerBtnY, btnHudW, BTN_H))
		{
			click();
			minecraft.setScreenAndShow(new HudEditorScreen(this));
			return true;
		}
		if (btnResetX > 0 && over(mx, my, btnResetX, footerBtnY, btnResetW, BTN_H))
		{
			ModuleManager.get().resetPositions();
			click();
			return true;
		}
		if (btnKeyX > 0 && over(mx, my, btnKeyX, footerBtnY, btnKeyW, BTN_H))
		{
			bindingEditor = true;
			click();
			return true;
		}
		if (over(mx, my, btnBackX, footerBtnY, btnBackW, BTN_H))
		{
			onClose();
			return true;
		}

		int index = indexAt(mx, my);
		if (index >= 0)
		{
			GridLayout grid = gridLayout();
			Slot slot = grid.slots().get(index);
			Module module = slot.module();
			int cardW = grid.cardW();
			int x = slot.x();
			int y = contentToScreenY(slot.y());
			if (module.isAction())
			{
				click();
				if (module.settings().isEmpty())
				{
					module.onKey();
				}
				else
				{
					selectedModule = module;
					showGlobal = false;
					detail.openModule(module);
				}
			}
			else if (module.keyOnly())
			{
				click();
				selectedModule = module;
				showGlobal = false;
				detail.openModule(module);
			}
			else if (event.button() == 1 && module.hasOptions())
			{
				click();
				selectedModule = module;
				showGlobal = false;
				detail.openModule(module);
			}
			else if (!module.hasOptions() || (mx >= x + cardW - 38 && my < y + 31))
			{
				module.toggle();
				ModuleManager.get().save();
				cached = null;
				click();
			}
			else
			{
				click();
				selectedModule = module;
				showGlobal = false;
				detail.openModule(module);
			}
			return true;
		}

		return super.mouseClicked(event, doubleClick);
	}

	private int indexAt(double mx, double my)
	{
		if (my < gTop || my >= gTop + gH || mx < mX || mx >= mX + mW)
		{
			return -1;
		}
		GridLayout grid = gridLayout();
		List<Slot> slots = grid.slots();
		int cardW = grid.cardW();
		for (int index = 0; index < slots.size(); index++)
		{
			Slot slot = slots.get(index);
			int y = contentToScreenY(slot.y());
			if (y + CARD_H <= gTop || y >= gTop + gH)
			{
				continue;
			}
			if (over(mx, my, slot.x(), y, cardW, CARD_H))
			{
				return index;
			}
		}
		return -1;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY)
	{
		if ((selectedModule != null || showGlobal) && detail.mouseDragged(event.x()))
		{
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event)
	{
		if ((selectedModule != null || showGlobal) && detail.mouseReleased())
		{
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY)
	{
		if ((selectedModule != null || showGlobal) && mouseX >= mX && mouseX <= mX + mW + 10 && mouseY >= gTop && mouseY <= gTop + gH)
		{
			return detail.mouseScrolled(scrollY, gH);
		}
		if (!showGlobal && mouseX >= mX && mouseX <= mX + mW + 10 && mouseY >= gTop && mouseY <= gTop + gH)
		{
			scrollTarget = Math.max(0, Math.min(maxScroll(), scrollTarget - (float) scrollY * 32.0F));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event)
	{
		if (bindingEditor)
		{
			int key = event.key();
			ModuleManager.get().setEditorKey(key == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN.getValue() : key);
			ModuleManager.get().save();
			bindingEditor = false;
			return true;
		}
		if ((selectedModule != null || showGlobal) && detail.keyPressed(event, detailHost))
		{
			return true;
		}
		if (event.key() == InputConstants.KEY_ESCAPE)
		{
			if (selectedModule != null || showGlobal)
			{
				detail.flushBeforeClose();
				selectedModule = null;
				showGlobal = false;
				cached = null;
				return true;
			}
			onClose();
			return true;
		}
		if (searchFocused && event.key() == InputConstants.KEY_BACKSPACE && !query.isEmpty())
		{
			query = query.substring(0, query.length() - 1);
			cached = null;
			scroll = scrollTarget = 0;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event)
	{
		if ((selectedModule != null || showGlobal) && detail.charTyped(event))
		{
			return true;
		}
		if (!searchFocused)
		{
			return super.charTyped(event);
		}
		String typed = event.codepointAsString();
		if (!typed.isEmpty() && query.length() < 24)
		{
			query += typed;
			cached = null;
			scroll = scrollTarget = 0;
			return true;
		}
		return super.charTyped(event);
	}

	// -------------------------------------------------------------- helpers

	private List<Module> filtered()
	{
		String key = (tab == null ? "ALL" : tab.name()) + "|" + enabledOnly + "|" + query + "|" + sortMode;
		if (cached != null && key.equals(cacheKey))
		{
			return cached;
		}
		List<Module> source = tab == null ? ModuleManager.get().all() : ModuleManager.get().byCategory(tab);
		String needle = query.trim().toLowerCase(Locale.ROOT);
		List<Module> list = new ArrayList<>(source.size());
		for (Module module : source)
		{
			if (enabledOnly && !module.isEnabled())
			{
				continue;
			}
			if (!needle.isEmpty()
					&& !module.name().toLowerCase(Locale.ROOT).contains(needle)
					&& !module.id().toLowerCase(Locale.ROOT).contains(needle))
			{
				continue;
			}
			list.add(module);
		}
		switch (sortMode)
		{
			case 1 -> list.sort(Comparator.comparing(Module::name, String.CASE_INSENSITIVE_ORDER));
			case 2 -> list.sort(Comparator.comparing(Module::name, String.CASE_INSENSITIVE_ORDER).reversed());
			case 3 -> list.sort(Comparator.comparing(module -> !module.isEnabled()));
		}
		cached = list;
		cacheKey = key;
		cachedGrid = null;
		return list;
	}

	private int enabled()
	{
		int count = 0;
		for (Module module : ModuleManager.get().all())
		{
			if (module.isEnabled())
			{
				count++;
			}
		}
		return count;
	}

	private static String title(Category category)
	{
		return category == Category.PERFORMANCE ? "Performance" : category == Category.UTILITY ? "Utility" : "HUD";
	}

	private String sortLabel()
	{
		return switch (sortMode)
		{
			case 1 -> "A-Z";
			case 2 -> "Z-A";
			case 3 -> "On first";
			default -> "Default";
		};
	}

	private static int accent(Category category)
	{
		return category == Category.PERFORMANCE ? Ui.GREEN : category == Category.UTILITY ? Ui.COPPER : Ui.ACCENT;
	}

	private void click()
	{
		AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
	}

	/** Short uppercase label for a GLFW key code, e.g. C or LEFT ALT. */
	private String keyLabel(int key)
	{
		String cached = keyLabels.get(key);
		if (cached != null)
		{
			return cached;
		}
		String label;
		if (key < 0)
		{
			label = "UNBOUND";
		}
		else
		{
			String name = com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(key)
					.getDisplayName().getString();
			label = name.toUpperCase(Locale.ROOT);
		}
		keyLabels.put(key, label);
		return label;
	}

	private static boolean over(double mx, double my, int x, int y, int w, int h)
	{
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	@Override
	public void onClose()
	{
		detail.flushBeforeClose();
		ModuleManager.get().save();
		minecraft.setScreenAndShow(parent);
	}

	@Override
	public boolean isPauseScreen()
	{
		return false;
	}

	private String catIcon(Category category)
	{
		return switch (category)
		{
			case HUD -> "layers";
			case PERFORMANCE -> "bolt";
			case UTILITY -> "wrench";
		};
	}

	private String iconFor(Module module)
	{
		return cardIcons.computeIfAbsent(module.id(), id -> resolveIcon(module));
	}

	private String resolveIcon(Module module)
	{
		String id = module.id();
		if (id.contains("fps")) return "gauge";
		if (id.contains("ping") || id.contains("network") || id.contains("latency")) return "signal";
		if (id.contains("coord") || id.contains("biome") || id.contains("direction")) return "compass";
		if (id.contains("armor") || id.contains("health") || id.contains("protection")) return "shield";
		if (id.contains("potion") || id.contains("effect")) return "flask";
		if (id.contains("cps") || id.contains("key") || id.contains("sprint")) return "keyboard";
		if (id.contains("memory") || id.contains("ram") || id.contains("tick")) return "chip";
		if (id.contains("time") || id.contains("clock") || id.contains("session")) return "clock";
		if (id.contains("chat") || id.contains("message")) return "chat";
		if (id.contains("scoreboard") || id.contains("tab") || id.contains("list")) return "layers";
		if (id.contains("crosshair")) return "crosshair";
		if (id.contains("hit") || id.contains("damage") || id.contains("reach")) return "target";
		if (id.contains("fog") || id.contains("water") || id.contains("weather") || id.contains("rain")) return "droplet";
		if (id.contains("bright") || id.contains("gamma") || id.contains("light")) return "sun";
		if (id.contains("zoom") || id.contains("eye")) return "eye";
		if (id.contains("particle") || id.contains("animation") || id.contains("effect")) return "sparkle";
		if (id.contains("item") || id.contains("durability") || id.contains("block")) return "cube";
		if (id.contains("player") || id.contains("nametag") || id.contains("entity")) return "users";
		if (id.contains("freelook") || id.contains("motion") || id.contains("speed")) return "arrow";
		return catIcon(module.category());
	}
}
