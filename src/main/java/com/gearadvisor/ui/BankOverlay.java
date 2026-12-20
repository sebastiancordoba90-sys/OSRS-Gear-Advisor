package com.gearadvisor.ui;

import com.gearadvisor.GearAdvisorConfig;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.Arrays;
import javax.inject.Inject;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;

/**
 * Drawn only while the bank is open. Finding (from the panel's "Find in bank"): every other item is dimmed and the
 * ones you asked for get a yellow frame, so they stand out wherever you scroll. Otherwise, when switched on in the
 * settings: a red frame on gear you could sell. Both read sorted id arrays: no allocation per frame.
 */
public final class BankOverlay extends WidgetItemOverlay
{
	private static final Color FIND = new Color(255, 215, 60);
	private static final Color DIM = new Color(0, 0, 0, 170);
	private static final Color SELL = new Color(220, 60, 50, 220);
	private static final BasicStroke THICK = new BasicStroke(2f), THIN = new BasicStroke(1f);

	private final ItemManager itemManager;
	private final GearAdvisorConfig config;
	private volatile int[] find = new int[0];
	private volatile int[] sell = new int[0];

	@Inject
	BankOverlay(ItemManager itemManager, GearAdvisorConfig config)
	{
		this.itemManager = itemManager;
		this.config = config;
		showOnBank();
	}

	/** Canonical item ids to pick out; empty to stop. */
	public void setFind(int[] ids)
	{
		find = sorted(ids);
	}

	public boolean finding()
	{
		return find.length > 0;
	}

	/** Canonical item ids of gear you could sell. */
	public void setSell(int[] ids)
	{
		sell = sorted(ids);
	}

	private static int[] sorted(int[] ids)
	{
		int[] c = ids.clone();
		Arrays.sort(c);
		return c;
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem item)
	{
		int[] f = find;
		boolean marked = config.bankSell() && sell.length > 0;
		if (f.length == 0 && !marked)
		{
			return;
		}
		int id = itemManager.canonicalize(itemId);
		Rectangle b = item.getCanvasBounds();
		if (f.length > 0)
		{
			if (Arrays.binarySearch(f, id) >= 0)
			{
				g.setStroke(THICK);
				g.setColor(FIND);
				g.drawRect(b.x, b.y, b.width - 1, b.height - 1);
			}
			else
			{
				g.setColor(DIM);
				g.fillRect(b.x, b.y, b.width, b.height);
			}
			return;
		}
		if (Arrays.binarySearch(sell, id) >= 0)
		{
			g.setStroke(THIN);
			g.setColor(SELL);
			g.drawRect(b.x, b.y, b.width - 1, b.height - 1);
		}
	}
}
