package com.gearadvisor.ui;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.engine.Analysis;
import com.gearadvisor.engine.Upgrade;
import java.awt.Font;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

/**
 * The side panel: your best owned setup per combat style, the upgrades worth making per style and skill with their full
 * path and cost, items you could get rid of, then your gear by slot with its progression tier. Phase 4 replaces this
 * with tabs (gear, upgrades, sell, settings) and a bank overlay.
 */
public final class GearPanel extends PluginPanel
{
	private static final String GREY = "#9a9a9a";
	private static final String GAIN = "#7fc97f";
	private final JLabel status = new JLabel("Open your bank to scan your gear.");
	private final JPanel list = new JPanel();

	public GearPanel()
	{
		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		status.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
		list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
		list.setBackground(ColorScheme.DARK_GRAY_COLOR);
		add(status);
		add(list);
	}

	/** Call on the Swing thread. */
	public void show(Analysis a, boolean bankSeen, int datasetSize, String generated)
	{
		status.setText("<html>" + a.player.account + " · " + a.gearCount() + " gear items"
			+ (bankSeen ? "" : " (open your bank to include it)")
			+ (a.player.levelsKnown() ? "" : "<br>Waiting for your levels before suggesting sales and upgrades.")
			+ "<br><font color='" + GREY + "'>Wiki data " + generated + " · " + datasetSize + " items known</font></html>");
		list.removeAll();
		if (!a.setups.isEmpty())
		{
			header("Your best setups");
			for (Analysis.Setup st : a.setups)
			{
				StringBuilder items = new StringBuilder();
				for (GearItem g : st.items)
				{
					items.append(items.length() == 0 ? "" : ", ").append(escape(g.name));
				}
				row(String.format("%s · %.2f DPS", st.style, st.dps), escape(st.prayer) + (items.length() == 0 ? ""
					: "<br>" + items), "Average DPS over the reference monsters, with your best potion and prayer");
			}
		}
		a.upgrades.forEach((group, ups) ->
		{
			if (ups.isEmpty())
			{
				return;
			}
			header("Upgrades · " + group);
			for (Upgrade u : ups)
			{
				StringBuilder path = new StringBuilder(escape(u.costLabel()));
				for (Upgrade.Step step : u.steps)
				{
					path.append("<br>· ").append(escape(step.toString()));
				}
				row(escape(u.target.name) + " <font color='" + GAIN + "'>" + escape(u.gainLabel) + "</font>",
					path.toString(), tooltip(u.target));
			}
		});
		if (!a.redundant.isEmpty())
		{
			header("Could get rid of (" + a.redundant.size() + ")");
			for (Analysis.Suggestion s : a.redundant)
			{
				row(escape(s.item.name), escape(s.reason()) + ".<br>" + s.disposal.label, null);
			}
		}
		a.gear.forEach((slot, entries) ->
		{
			header(slot.label() + " (" + entries.size() + ")");
			for (Analysis.Owned o : entries)
			{
				String name = escape(o.item.name) + (o.quantity > 1 ? "  ×" + o.quantity : "");
				row(name, o.tier == null ? null : escape(o.tier.toString()), tooltip(o.item));
			}
		});
		list.revalidate();
		list.repaint();
	}

	private void header(String text)
	{
		JLabel h = new JLabel(text);
		h.setFont(h.getFont().deriveFont(Font.BOLD));
		h.setBorder(BorderFactory.createEmptyBorder(8, 0, 2, 0));
		list.add(h);
	}

	private void row(String title, String detail, String tooltip)
	{
		JLabel r = new JLabel("<html>" + title + (detail == null ? "" : "<br><font color='" + GREY + "'>" + detail
			+ "</font>") + "</html>");
		r.setBorder(BorderFactory.createEmptyBorder(1, 0, 3, 0));
		r.setToolTipText(tooltip);
		list.add(r);
	}

	private static String tooltip(GearItem i)
	{
		return "<html>Attack " + join(i.atk) + "<br>Defence " + join(i.def) + "<br>Str " + i.str + " · Ranged str "
			+ i.rstr + " · Magic dmg " + i.mdmg + "% · Prayer " + i.prayer
			+ (i.tradeable ? "<br>Tradeable" : "<br>Untradeable") + "</html>";
	}

	private static String join(short[] v)
	{
		return v[0] + " / " + v[1] + " / " + v[2] + " / " + v[3] + " / " + v[4];
	}

	private static String escape(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
