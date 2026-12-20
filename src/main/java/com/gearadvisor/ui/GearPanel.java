package com.gearadvisor.ui;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.engine.Analysis;
import com.gearadvisor.engine.Upgrade;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;

/**
 * The side panel, in four tabs:
 * <ul>
 * <li><b>Upgrades</b>: your best setup per combat style, then the best upgrades per style and skill with their full
 * path and cost, within your budget or time limit.</li>
 * <li><b>Sell</b> ("Clear out" for ironmen): gear made redundant by better gear you own, with a Keep button, and your
 * keep-list.</li>
 * <li><b>Unlocks</b>: upgrades with no coin or time cost to rank (point shops, minigames, untradeable recipes), with
 * what they need.</li>
 * <li><b>Gear</b>: what you own by slot, with its progression tier.</li>
 * </ul>
 * Built on the Swing thread from one analysis; nothing here touches the game.
 */
public final class GearPanel extends PluginPanel
{
	private static final String GREY = "#9a9a9a";
	private static final String GAIN = "#7fc97f";

	private final JLabel status = new JLabel("Open your bank to scan your gear.");
	private final JPanel gear = column(), upgrades = column(), sell = column(), unlocks = column();
	private final MaterialTab sellTab;
	private Consumer<String> onKeep = n -> { };
	private Consumer<String> onUnkeep = n -> { };
	private Consumer<Boolean> onVisible = v -> { };

	public GearPanel()
	{
		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		status.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
		status.setAlignmentX(LEFT_ALIGNMENT);
		JPanel display = new JPanel(new BorderLayout());
		display.setAlignmentX(LEFT_ALIGNMENT);
		MaterialTabGroup tabs = new MaterialTabGroup(display);
		tabs.setLayout(new GridLayout(1, 4, 2, 0));
		tabs.setAlignmentX(LEFT_ALIGNMENT);
		MaterialTab upgradesTab = new MaterialTab("Upgrades", tabs, upgrades);
		sellTab = new MaterialTab("Sell", tabs, sell);
		tabs.addTab(upgradesTab);
		tabs.addTab(sellTab);
		tabs.addTab(new MaterialTab("Unlocks", tabs, unlocks));
		tabs.addTab(new MaterialTab("Gear", tabs, gear));
		tabs.select(upgradesTab);
		add(status);
		add(tabs);
		add(display);
	}

	/** keep: an item's name to add to the keep-list; unkeep: one to take off it; visible: the panel opened or closed. */
	public void setListeners(Consumer<String> keep, Consumer<String> unkeep, Consumer<Boolean> visible)
	{
		onKeep = keep;
		onUnkeep = unkeep;
		onVisible = visible;
	}

	@Override
	public void onActivate()
	{
		onVisible.accept(true);
	}

	@Override
	public void onDeactivate()
	{
		onVisible.accept(false);
	}

	/**
	 * Call on the Swing thread.
	 *
	 * @param limits   "Budget 5.00m", "Up to 10 h" or null
	 * @param keepList names on your keep-list
	 * @param prices   where prices came from, for the status line
	 */
	public void show(Analysis a, boolean bankSeen, int datasetSize, String generated, String limits,
		Set<String> keepList, String prices)
	{
		boolean iron = a.player.account.ironman();
		status.setText("<html>" + a.player.account + " · " + a.gearCount() + " gear items"
			+ (bankSeen ? "" : " (open your bank to include it)")
			+ (a.player.levelsKnown() ? "" : "<br>Waiting for your levels before suggesting sales and upgrades.")
			+ "<br><font color='" + GREY + "'>Wiki data " + generated + " · " + datasetSize + " items known · "
			+ escape(prices) + "</font></html>");
		sellTab.setText(iron ? "Clear out" : "Sell");
		fillUpgrades(a, limits);
		fillSell(a, keepList, iron);
		fillUnlocks(a);
		fillGear(a);
		for (JPanel p : new JPanel[]{gear, upgrades, sell, unlocks})
		{
			p.revalidate();
			p.repaint();
		}
	}

	private void fillUpgrades(Analysis a, String limits)
	{
		upgrades.removeAll();
		if (!a.setups.isEmpty())
		{
			header(upgrades, "Your best setups");
			for (Analysis.Setup st : a.setups)
			{
				StringBuilder items = new StringBuilder();
				for (GearItem g : st.items)
				{
					items.append(items.length() == 0 ? "" : ", ").append(escape(g.name));
				}
				row(upgrades, String.format("%s · %.2f DPS", st.style, st.dps), escape(st.prayer)
						+ (items.length() == 0 ? "" : "<br>" + items),
					"Average DPS over the reference monsters, with your best potion and prayer", null, null);
			}
		}
		if (limits != null)
		{
			note(upgrades, limits + " (change it in the settings)");
		}
		boolean any = false;
		for (Map.Entry<String, List<Upgrade>> e : a.upgrades.entrySet())
		{
			List<Upgrade> ranked = new ArrayList<>();
			for (Upgrade u : e.getValue())
			{
				if (u.score >= 0)
				{
					ranked.add(u);
				}
			}
			if (ranked.isEmpty())
			{
				continue;
			}
			any = true;
			header(upgrades, e.getKey());
			for (Upgrade u : ranked)
			{
				upgradeRow(upgrades, u);
			}
		}
		if (!any && a.player.levelsKnown())
		{
			note(upgrades, "No upgrade with a known cost fits right now. See Unlocks for the rest.");
		}
	}

	private void fillSell(Analysis a, Set<String> keepList, boolean iron)
	{
		sell.removeAll();
		if (a.redundant.isEmpty())
		{
			note(sell, a.player.levelsKnown() ? "Nothing to get rid of: every item has a job no other item you own does"
				+ " better." : "Waiting for your levels.");
		}
		else
		{
			header(sell, (iron ? "Could clear out (" : "Could sell (") + a.redundant.size() + ")");
			for (Analysis.Suggestion s : a.redundant)
			{
				String name = s.item.name;
				row(sell, escape(name) + (s.quantity > 1 ? "  ×" + s.quantity : ""), escape(s.reason()) + ".<br>"
					+ escape(s.disposal.label), tooltip(s.item), "Keep", () -> onKeep.accept(name));
			}
		}
		if (!a.kept.isEmpty())
		{
			header(sell, "Kept for a reason (" + a.kept.size() + ")");
			for (Analysis.Suggestion s : a.kept)
			{
				row(sell, escape(s.item.name), escape(s.keptBecause), tooltip(s.item), null, null);
			}
		}
		if (!keepList.isEmpty())
		{
			header(sell, "Your keep-list (" + keepList.size() + ")");
			for (String name : keepList)
			{
				row(sell, escape(name), "Never suggested", null, "Remove", () -> onUnkeep.accept(name));
			}
		}
	}

	private void fillUnlocks(Analysis a)
	{
		unlocks.removeAll();
		boolean any = false;
		for (Map.Entry<String, List<Upgrade>> e : a.upgrades.entrySet())
		{
			boolean headed = false;
			for (Upgrade u : e.getValue())
			{
				if (u.score >= 0)
				{
					continue;
				}
				if (!headed)
				{
					header(unlocks, e.getKey());
					headed = true;
				}
				any = true;
				upgradeRow(unlocks, u);
			}
		}
		if (!any)
		{
			note(unlocks, a.player.levelsKnown() ? "No untradeable unlocks to show." : "Waiting for your levels.");
		}
	}

	private void fillGear(Analysis a)
	{
		gear.removeAll();
		a.gear.forEach((slot, entries) ->
		{
			header(gear, slot.label() + " (" + entries.size() + ")");
			for (Analysis.Owned o : entries)
			{
				String name = escape(o.item.name) + (o.quantity > 1 ? "  ×" + o.quantity : "");
				row(gear, name, o.tier == null ? null : escape(o.tier.toString()), tooltip(o.item), null, null);
			}
		});
	}

	private void upgradeRow(JPanel to, Upgrade u)
	{
		StringBuilder path = new StringBuilder(escape(u.costLabel()));
		for (Upgrade.Step step : u.steps)
		{
			path.append("<br>· ").append(escape(step.toString()));
		}
		row(to, escape(u.target.name) + " <font color='" + GAIN + "'>" + escape(u.gainLabel) + "</font>",
			path.toString(), tooltip(u.target), null, null);
	}

	// ---- building blocks -------------------------------------------------------------------------------------------

	private static JPanel column()
	{
		JPanel p = new JPanel();
		p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
		p.setBackground(ColorScheme.DARK_GRAY_COLOR);
		return p;
	}

	private static void header(JPanel to, String text)
	{
		JLabel h = new JLabel(text);
		h.setFont(h.getFont().deriveFont(Font.BOLD));
		h.setBorder(BorderFactory.createEmptyBorder(8, 0, 2, 0));
		h.setAlignmentX(LEFT_ALIGNMENT);
		to.add(h);
	}

	private static void note(JPanel to, String text)
	{
		JLabel n = new JLabel("<html><font color='" + GREY + "'>" + escape(text) + "</font></html>");
		n.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0));
		n.setAlignmentX(LEFT_ALIGNMENT);
		to.add(n);
	}

	private static void row(JPanel to, String title, String detail, String tooltip, String button, Runnable action)
	{
		JLabel r = new JLabel("<html>" + title + (detail == null ? "" : "<br><font color='" + GREY + "'>" + detail
			+ "</font>") + "</html>");
		r.setToolTipText(tooltip);
		JComponent line = r;
		if (button != null)
		{
			JPanel p = new JPanel(new BorderLayout(4, 0));
			p.setOpaque(false);
			p.add(r, BorderLayout.CENTER);
			JButton b = new JButton(button);
			b.setFocusable(false);
			b.setToolTipText(button.equals("Keep") ? "Never suggest getting rid of this" : "Take it off your keep-list");
			b.addActionListener(e -> action.run());
			JPanel east = new JPanel(new BorderLayout());
			east.setOpaque(false);
			east.add(b, BorderLayout.NORTH);
			p.add(east, BorderLayout.EAST);
			line = p;
		}
		line.setBorder(BorderFactory.createEmptyBorder(1, 0, 3, 0));
		line.setAlignmentX(LEFT_ALIGNMENT);
		to.add(line);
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
		return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
