package com.gearadvisor.ui;

import com.gearadvisor.GearAdvisorConfig;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.util.function.Supplier;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/**
 * Bank marks, drawn only while the bank is open: a tier letter in the top-right corner of gear (E early, M mid, L late,
 * X end game) and a red bottom-left corner on gear you could get rid of. Each can be switched off in the settings.
 */
public final class GearOverlay extends WidgetItemOverlay
{
	private static final Color TIER = new Color(255, 215, 90);
	private static final Color SELL = new Color(220, 60, 50, 210);

	private final ItemManager itemManager;
	private final GearAdvisorConfig config;
	private Supplier<BankMarks> marks = () -> BankMarks.NONE;

	@Inject
	GearOverlay(ItemManager itemManager, GearAdvisorConfig config)
	{
		this.itemManager = itemManager;
		this.config = config;
		showOnBank();
	}

	public void setMarks(Supplier<BankMarks> marks)
	{
		this.marks = marks;
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem item)
	{
		BankMarks m = marks.get();
		if (m.size() == 0)
		{
			return;
		}
		int id = itemManager.canonicalize(itemId);
		Rectangle b = item.getCanvasBounds();
		if (config.bankSell() && m.sell(id))
		{
			g.setColor(SELL);
			int bottom = b.y + b.height;   // bottom-left: the game draws stack sizes top-left
			g.fill(new Polygon(new int[]{b.x, b.x + 9, b.x}, new int[]{bottom, bottom, bottom - 9}, 3));
		}
		char letter = config.bankTier() ? m.letter(id) : 0;
		if (letter != 0)
		{
			Font f = FontManager.getRunescapeSmallFont();
			g.setFont(f);
			String s = String.valueOf(letter);
			int x = b.x + b.width - g.getFontMetrics().stringWidth(s) - 1;
			int y = b.y + g.getFontMetrics().getAscent() - 1;
			g.setColor(Color.BLACK);
			g.drawString(s, x + 1, y + 1);
			g.setColor(TIER);
			g.drawString(s, x, y);
		}
	}
}
