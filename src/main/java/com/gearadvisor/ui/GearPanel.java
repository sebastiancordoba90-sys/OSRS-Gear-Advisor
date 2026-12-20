package com.gearadvisor.ui;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.engine.Analysis;
import com.gearadvisor.engine.Focus;
import com.gearadvisor.engine.Upgrade;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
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
 * <li><b>Upgrades</b>: what to show (Overall, Melee, Ranged, Magic, Skilling) and its filters (weapon type and target
 * for a combat style, a skill for skilling). Overall lists the best next upgrade per style and skill in priority order;
 * the others show, slot by slot, what you use now and every step above it with its cost, what you can sell from that
 * slot to pay for it, and whether your cash covers it.</li>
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
	private static final String OK = "#7fc97f", MAYBE = "#e0b040", NO = "#e06666";

	private final JLabel status = new JLabel("Open your bank to scan your gear.");
	private final JPanel gear = column(), upgrades = column(), sell = column(), unlocks = column();
	private final MaterialTab sellTab;
	private Consumer<String> onKeep = n -> { };
	private Consumer<String> onUnkeep = n -> { };
	private Consumer<Boolean> onVisible = v -> { };
	private Consumer<Focus> onFocus = f -> { };
	private final JComboBox<Focus.View> view = new JComboBox<>(Focus.View.values());
	private final JComboBox<Focus.Weapon> weapon = new JComboBox<>();
	private final JComboBox<Focus.Target> target = new JComboBox<>(Focus.Target.values());
	private final JComboBox<String> skill = new JComboBox<>();
	private final JPanel filters = new JPanel(new GridLayout(0, 1, 0, 2));
	private boolean syncing;   // filling the boxes from an analysis: not a choice of yours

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
		JPanel upgradesPage = column();
		filters.setOpaque(false);
		filters.setAlignmentX(LEFT_ALIGNMENT);
		filters.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
		upgrades.setAlignmentX(LEFT_ALIGNMENT);
		upgradesPage.add(filters);
		upgradesPage.add(upgrades);
		for (JComboBox<?> box : new JComboBox<?>[]{view, weapon, target, skill})
		{
			box.setFocusable(false);
			box.addActionListener(e -> chosen());
		}
		view.setToolTipText("What to show: the best next step overall, one combat style, or skilling");
		weapon.setToolTipText("Only weapons of this type (the rest of the set follows)");
		target.setToolTipText("The monsters DPS is judged against");
		skill.setToolTipText("One skill, or every skill");
		MaterialTab upgradesTab = new MaterialTab("Upgrades", tabs, upgradesPage);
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

	/**
	 * keep: an item's name to add to the keep-list; unkeep: one to take off it; focus: the Upgrades filters changed;
	 * visible: the panel opened or closed.
	 */
	public void setListeners(Consumer<String> keep, Consumer<String> unkeep, Consumer<Focus> focus,
		Consumer<Boolean> visible)
	{
		onKeep = keep;
		onUnkeep = unkeep;
		onFocus = focus;
		onVisible = visible;
	}

	/** A filter box changed: the dependent boxes follow the view, then the plugin runs the analysis again. */
	private void chosen()
	{
		if (syncing)
		{
			return;
		}
		Focus.View v = (Focus.View) view.getSelectedItem();
		Focus.Weapon w = (Focus.Weapon) weapon.getSelectedItem();
		Focus.Target t = (Focus.Target) target.getSelectedItem();
		Object sk = skill.getSelectedItem();
		Focus f = new Focus(v, t, w, sk == null || skill.getSelectedIndex() == 0 ? null : sk.toString());
		layoutFilters(f, null);
		onFocus.accept(f);
	}

	/** Shows the boxes this view uses, with the weapon types of its style; skills are refilled when given. */
	private void layoutFilters(Focus f, List<String> skills)
	{
		syncing = true;
		try
		{
			view.setSelectedItem(f.view);
			weapon.removeAllItems();
			weapon.addItem(Focus.Weapon.ANY);
			for (Focus.Weapon w : Focus.Weapon.values())
			{
				if (w.view == f.view)
				{
					weapon.addItem(w);
				}
			}
			weapon.setSelectedItem(f.weapon);
			target.setSelectedItem(f.target);
			if (skills != null)
			{
				skill.removeAllItems();
				skill.addItem("Every skill");
				skills.forEach(skill::addItem);
			}
			skill.setSelectedItem(f.skill == null ? "Every skill" : f.skill);
			filters.removeAll();
			filters.add(labelled("Show", view));
			if (f.view.combat())
			{
				filters.add(labelled("Weapon", weapon));
				filters.add(labelled("Against", target));
			}
			else if (f.view == Focus.View.SKILLING)
			{
				filters.add(labelled("Skill", skill));
			}
			filters.revalidate();
			filters.repaint();
		}
		finally
		{
			syncing = false;
		}
	}

	private static JPanel labelled(String text, JComponent box)
	{
		JPanel p = new JPanel(new BorderLayout(6, 0));
		p.setOpaque(false);
		JLabel l = new JLabel(text);
		l.setPreferredSize(new java.awt.Dimension(52, l.getPreferredSize().height));
		p.add(l, BorderLayout.WEST);
		p.add(box, BorderLayout.CENTER);
		return p;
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
		List<String> skills = new ArrayList<>();
		for (String g : a.tracks.keySet())
		{
			if (!combat(g))
			{
				skills.add(g);
			}
		}
		layoutFilters(a.focus, skills);
		if (!a.player.levelsKnown())
		{
			note(upgrades, "Waiting for your levels.");
			return;
		}
		boolean iron = a.player.account.ironman();
		note(upgrades, "Cash " + gp(a.cash) + " (coins and platinum you hold)" + (limits != null ? " · " + limits
			+ " (settings)" : ""));
		Focus.View v = a.focus.view;
		if (v == Focus.View.OVERALL)
		{
			setups(a, null);
			header(upgrades, "Next upgrades, in priority order");
			if (a.overall.isEmpty())
			{
				note(upgrades, "Nothing with a known cost fits right now. See Unlocks.");
			}
			int n = 1;
			for (Upgrade u : a.overall)
			{
				row(upgrades, n++ + ". " + escape(u.group + " · " + u.slot) + ": " + escape(u.target.name) + " <font color='"
					+ GAIN + "'>" + escape(u.gainLabel) + "</font>", details(u, true, iron), tooltip(u.target), null, null);
			}
			return;
		}
		if (v.combat())
		{
			setups(a, v.label);
			tracks(a.tracks.getOrDefault(v.label, Collections.emptyList()), iron, false);
			return;
		}
		boolean any = false;
		for (Map.Entry<String, List<Analysis.Track>> e : a.tracks.entrySet())
		{
			if (combat(e.getKey()) || (a.focus.skill != null && !a.focus.skill.equals(e.getKey()))
				|| e.getValue().isEmpty())
			{
				continue;
			}
			any = true;
			header(upgrades, e.getKey());
			tracks(e.getValue(), iron, true);
		}
		if (!any)
		{
			note(upgrades, "No skilling upgrade fits right now.");
		}
	}

	private static boolean combat(String group)
	{
		return group.equals("Melee") || group.equals("Ranged") || group.equals("Magic");
	}

	/** Your best set for one style (or all three), with its DPS against the monsters your filters pick. */
	private void setups(Analysis a, String style)
	{
		if (a.setups.isEmpty())
		{
			return;
		}
		header(upgrades, style == null ? "Your best setups" : "Your best " + style.toLowerCase() + " setup");
		for (Analysis.Setup st : a.setups)
		{
			if (style != null && !st.style.equals(style))
			{
				continue;
			}
			StringBuilder items = new StringBuilder();
			for (GearItem g : st.items)
			{
				items.append(items.length() == 0 ? "" : ", ").append(escape(g.name));
			}
			row(upgrades, String.format("%s · %.2f DPS", st.style, st.dps), escape(st.prayer)
					+ (items.length() == 0 ? "" : "<br>" + items),
				"Average DPS against the monsters your filters pick, with your best potion and prayer", null, null);
		}
	}

	/**
	 * Slot by slot: what you use now, then every step above it (cheapest first; each does more than the last). The
	 * best value you can afford is starred. What you can sell from the slot is listed once, under the steps.
	 */
	private void tracks(List<Analysis.Track> tracks, boolean iron, boolean small)
	{
		if (tracks.isEmpty())
		{
			note(upgrades, "No upgrade with a known cost fits right now. See Unlocks for the rest.");
			return;
		}
		for (Analysis.Track t : tracks)
		{
			String now = t.from.isEmpty() ? "nothing yet" : names(t.from);
			JLabel h = new JLabel("<html><b>" + escape(t.slot) + "</b> <font color='" + GREY + "'>· now " + escape(now)
				+ "</font></html>");
			h.setBorder(BorderFactory.createEmptyBorder(small ? 4 : 8, 0, 1, 0));
			h.setAlignmentX(LEFT_ALIGNMENT);
			upgrades.add(h);
			for (Upgrade u : t.rungs)
			{
				boolean pick = u == t.pick;
				row(upgrades, "&nbsp;→ " + escape(u.target.name) + " <font color='" + GAIN + "'>" + escape(u.gainLabel)
						+ "</font>" + (pick ? " <font color='" + MAYBE + "'>★ best value</font>" : ""),
					"&nbsp;&nbsp;&nbsp;" + details(u, false, iron), tooltip(u.target), null, null);
			}
			String sales = sales(t.pick);
			if (!sales.isEmpty())
			{
				row(upgrades, "&nbsp;<font color='" + GREY + "'>You can sell for this slot:</font>", sales, null, null,
					null);
			}
		}
	}

	/** Cost and whether you can afford it; how to get it when it's more than a purchase; with sales, what to sell. */
	private String details(Upgrade u, boolean withSales, boolean iron)
	{
		StringBuilder d = new StringBuilder();
		if (!u.from.isEmpty() && withSales)
		{
			d.append("Replaces ").append(escape(names(u.from))).append("<br>");
		}
		d.append(escape(u.costLabel()));
		if (u.price != Long.MIN_VALUE && u.price > 0)
		{
			String color = u.afford == Upgrade.Afford.NOW ? OK : u.afford == Upgrade.Afford.WITH_SALES ? MAYBE : NO;
			d.append(" · <font color='").append(color).append("'>").append(escape(u.affordLabel())).append("</font>");
		}
		boolean plainBuy = u.steps.size() == 1 && u.steps.get(0).kind == Upgrade.Kind.BUY;
		if (!plainBuy)
		{
			for (Upgrade.Step step : u.steps)
			{
				d.append("<br>· ").append(escape(step.toString()));
			}
		}
		if (withSales)
		{
			String s = sales(u);
			if (!s.isEmpty())
			{
				d.append("<br>You can sell: ").append(s);
			}
		}
		return d.toString();
	}

	private static String sales(Upgrade u)
	{
		StringBuilder s = new StringBuilder();
		for (Upgrade.Step step : u.sales)
		{
			s.append(s.length() == 0 ? "" : "<br>").append("· ").append(escape(step.toString()));
		}
		return s.toString();
	}

	private static String names(List<GearItem> items)
	{
		StringBuilder b = new StringBuilder();
		for (GearItem g : items)
		{
			b.append(b.length() == 0 ? "" : " + ").append(g.name);
		}
		return b.toString();
	}

	/** "12.3m", "450k", "950". */
	private static String gp(long v)
	{
		return Upgrade.gp(v).substring(1);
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
			long total = 0;
			for (Analysis.Suggestion s : a.redundant)
			{
				total += s.worth == null ? 0 : Math.max(0, s.worth.gp);
			}
			header(sell, (iron ? "Could clear out (" : "Could sell (") + a.redundant.size() + ")"
				+ (total > 0 ? " · about " + gp(total) : ""));
			note(sell, "Gear you own that better gear you own already outdoes, most valuable first.");
			for (Analysis.Suggestion s : a.redundant)
			{
				String name = s.item.name;
				String how = s.worth != null && s.worth.gp > 0 ? escape(s.worth.toString()) : escape(s.disposal.label);
				row(sell, escape(name) + (s.quantity > 1 ? "  ×" + s.quantity : ""), escape(s.reason()) + ".<br>" + how,
					tooltip(s.item), "Keep", () -> onKeep.accept(name));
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
