package com.gearadvisor.ui;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Slot;
import com.gearadvisor.engine.Activity;
import com.gearadvisor.engine.Analysis;
import com.gearadvisor.engine.Focus;
import com.gearadvisor.engine.Places;
import com.gearadvisor.engine.Progression;
import com.gearadvisor.engine.Purpose;
import com.gearadvisor.engine.Upgrade;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;

/**
 * The side panel, in three tabs:
 * <ul>
 * <li><b>Upgrades</b>: Combat or Skilling. Combat: bosses, monsters or both, a search for one monster, and a style
 * (all, melee, ranged, magic). All styles shows the best next upgrades and your setups; one style shows its setup as
 * the in-game equipment grid: click a slot for every step above what you wear there, its cost, whether you can afford
 * it, and what you can sell from that slot. Skilling: a skill and an activity in it.</li>
 * <li><b>Sell</b> ("Clear out" for ironmen): gear outdone by gear you own, most valuable first, each with where it is in
 * your bank, Find (picks it out in the bank) and Keep.</li>
 * <li><b>Gear</b>: everything you own as icons, with a name filter; click one to find it in the bank.</li>
 * </ul>
 * Built on the Swing thread from one analysis; nothing here touches the game.
 */
public final class GearPanel extends PluginPanel
{
	private static final String COMBAT = "Combat", SKILLING = "Skilling", ALL_SKILLS = "All skills";
	private static final int MATCHES = 8;

	private final ItemManager items;
	private final JLabel title = Look.bold("Gear Advisor", Color.WHITE);
	private final JLabel status = Look.text("Open your bank so I can see your gear.", Look.WIDTH - 12, Look.MUTED,
		true);
	private final JPanel findBar = new JPanel(new BorderLayout(6, 0));
	private final JLabel findText = Look.text("", Look.WIDTH - 70, Color.BLACK, true);
	private final JPanel upgrades = Look.column(null), sell = Look.column(null), gear = Look.column(null);
	private final MaterialTab sellTab;

	// filters: built once and re-arranged, so typing survives a new analysis
	private final JPanel filters = Look.column(null);
	private final JComboBox<String> area = new JComboBox<>(new String[]{COMBAT, SKILLING});
	private final JComboBox<Focus.Target> target = new JComboBox<>(Focus.Target.values());
	private static final String ANY_TYPE = "Any type";
	private final JComboBox<String> type = new JComboBox<>();
	private final JCheckBox task = new JCheckBox("On a slayer task");
	private final JComboBox<Focus.Weapon> weapon = new JComboBox<>();
	private final IconTextField search = new IconTextField();
	private final JPanel matches = Look.column(null);
	private final JToggleButton[] styles = new JToggleButton[4];
	private static final Focus.View[] STYLE_VIEWS = {Focus.View.OVERALL, Focus.View.MELEE, Focus.View.RANGED,
		Focus.View.MAGIC};
	private final JComboBox<String> skill = new JComboBox<>();
	private final JComboBox<String> activity = new JComboBox<>();
	private final IconTextField gearFilter = new IconTextField();
	private static final String[] GEAR_KINDS = {"All gear", "Melee", "Ranged", "Magic", "Skilling", "Other"};
	private final JComboBox<String> gearKind = new JComboBox<>(GEAR_KINDS);
	private final JComboBox<String> gearOrder = new JComboBox<>(new String[]{"By value", "By slot"});
	private MaterialTabGroup tabGroup;
	private MaterialTab upgradesTab, gearTab;
	private boolean bankOpen;
	private boolean syncing;   // setting the filters from an analysis: not a choice of yours
	private Focus focus = Focus.OVERALL;
	private List<String> bosses = Collections.emptyList(), others = Collections.emptyList();
	private Set<String> bossSet = Collections.emptySet();
	private Map<String, List<String>> parts = Collections.emptyMap();   // encounter -> its monsters (raid rooms)
	private Set<String> partNames = Collections.emptySet();
	private Set<String> tasks = Collections.emptySet();   // monsters a slayer master assigns

	private Consumer<String> onKeep = n -> { };
	private Consumer<String> onUnkeep = n -> { };
	private Consumer<Boolean> onVisible = v -> { };
	private Consumer<Focus> onFocus = f -> { };
	private Consumer<int[]> onFind = ids -> { };

	private Analysis last;
	private Set<String> lastKeep = Collections.emptySet();
	private Map<Integer, Integer> tabs = Collections.emptyMap();
	private final Map<String, Slot> chosenSlot = new HashMap<>();   // per combat style
	private final Set<String> open = new HashSet<>();               // cards showing their details
	private final Set<Integer> finding = new LinkedHashSet<>();     // item ids picked out in the bank
	private final Map<String, List<GearItem>> trial = new HashMap<>();   // per combat style: gear being tried on
	private String trialNote;                                       // why the last try-on didn't go on; shown once
	private ProgressionWindow tree;                                 // made the first time a slot's path is opened

	public GearPanel(ItemManager items)
	{
		this.items = items;
		setLayout(new BorderLayout(0, 6));
		JPanel top = Look.column(null);
		title.setAlignmentX(LEFT_ALIGNMENT);
		status.setAlignmentX(LEFT_ALIGNMENT);
		top.add(title);
		top.add(status);
		findBar.setBackground(new Color(255, 215, 60));
		findBar.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 4));
		findBar.setAlignmentX(LEFT_ALIGNMENT);
		findBar.add(findText, BorderLayout.CENTER);
		findBar.add(button("Stop", "Show the whole bank again", () -> find(Collections.emptySet())), BorderLayout.EAST);
		findBar.setVisible(false);
		top.add(Look.gap(4));
		top.add(Look.fit(findBar));

		JPanel display = new JPanel(new BorderLayout());
		display.setOpaque(false);
		tabGroup = new MaterialTabGroup(display);
		tabGroup.setLayout(new FlowLayout(FlowLayout.LEFT, 6, 0));   // each tab as wide as its name
		JPanel upgradesPage = Look.column(null);
		filters.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0));
		upgradesPage.add(filters);
		upgradesPage.add(upgrades);
		buildFilters();
		JPanel gearPage = Look.column(null);
		gearFilter.setIcon(IconTextField.Icon.SEARCH);
		gearFilter.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		gearFilter.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		gearFilter.setToolTipText("Type part of an item's name");
		gearFilter.getDocument().addDocumentListener(onType(this::fillGear));
		gearFilter.addClearListener(this::fillGear);
		for (JComboBox<String> box : java.util.Arrays.asList(gearKind, gearOrder))
		{
			box.setFocusable(false);
			box.addActionListener(e -> fillGear());
		}
		gearKind.setToolTipText("Only gear for one style, skilling tools and outfits, or the rest");
		gearOrder.setToolTipText("Most valuable first, or grouped by slot");
		JPanel gearBoxes = new JPanel(new GridLayout(1, 2, 4, 0));
		gearBoxes.setOpaque(false);
		gearBoxes.add(gearKind);
		gearBoxes.add(gearOrder);
		gearPage.add(Look.gap(6));
		gearPage.add(sized(gearBoxes));
		gearPage.add(Look.gap(3));
		gearPage.add(sized(gearFilter));
		gearPage.add(gear);
		upgradesTab = new MaterialTab("Upgrades", tabGroup, upgradesPage);
		sellTab = new MaterialTab("Sell", tabGroup, sell);
		gearTab = new MaterialTab("Gear", tabGroup, gearPage);
		gearTab.setOnSelectEvent(() -> bankOpen);   // finding things in a bank that isn't open makes no sense
		setBankOpen(false);
		for (MaterialTab t : new MaterialTab[]{upgradesTab, sellTab, gearTab})
		{
			tabGroup.addTab(t);
		}
		tabGroup.select(upgradesTab);
		top.add(Look.gap(6));
		tabGroup.setAlignmentX(LEFT_ALIGNMENT);
		top.add(tabGroup);
		add(top, BorderLayout.NORTH);
		add(display, BorderLayout.CENTER);
		layoutFilters();
	}

	/**
	 * keep: an item's name to add to the keep-list; unkeep: one to take off it; focus: the Upgrades filters changed;
	 * find: item ids to pick out in the bank (empty to stop); visible: the panel opened or closed.
	 */
	public void setListeners(Consumer<String> keep, Consumer<String> unkeep, Consumer<Focus> focus,
		Consumer<int[]> find, Consumer<Boolean> visible)
	{
		onKeep = keep;
		onUnkeep = unkeep;
		onFocus = focus;
		onFind = find;
		onVisible = visible;
	}

	/** The bank interface opened or closed: the Gear tab, and finding in it, work only while it's open. */
	public void setBankOpen(boolean open)
	{
		bankOpen = open;
		gearTab.setForeground(open ? Color.WHITE : ColorScheme.MEDIUM_GRAY_COLOR);
		gearTab.setToolTipText(open ? "Everything you own; click one to find it in the bank"
			: "Open your bank to browse your gear and find it there");
		if (!open && gearTab.isSelected())
		{
			tabGroup.select(upgradesTab);
		}
	}

	/** The names the monster search offers. Call on the Swing thread. */
	public void setMonsters(List<String> bosses, List<String> others, Map<String, List<String>> parts,
		Set<String> tasks)
	{
		this.tasks = tasks;
		this.bosses = bosses;
		this.others = others;
		this.bossSet = new HashSet<>(bosses);
		this.parts = parts;
		Set<String> names = new HashSet<>();
		parts.values().forEach(names::addAll);
		this.partNames = names;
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
	 * @param limits   "Budget 5,000,000 gp", "Up to 10 h each" or null
	 * @param keepList names on your keep-list
	 * @param prices   where prices came from, for the status line
	 * @param bankTabs canonical item id → bank tab (1-9; 0 the main tab) from the last time the bank was open
	 */
	public void show(Analysis a, boolean bankSeen, int datasetSize, String generated, String limits,
		Set<String> keepList, String prices, Map<Integer, Integer> bankTabs)
	{
		last = a;
		lastKeep = keepList;
		tabs = bankTabs;
		boolean iron = a.player.account.ironman();
		title.setText("Gear Advisor · " + a.player.account);
		status.setText("<html><div style='width:" + (Look.WIDTH - 12) * 3 / 4 + "px'>"
			+ (a.player.levelsKnown() ? "Cash <font color='" + Look.hex(Look.MAYBE) + "'>" + gp(a.cash) + "</font> · " : "")
			+ a.gearCount() + " gear items" + (bankSeen ? "" : " · <font color='" + Look.hex(Look.MAYBE)
			+ "'>open your bank to include it</font>") + (limits != null ? " · " + Look.escape(limits) : "")
			+ "<br>Wiki data " + generated + " · " + Look.escape(prices) + "</div></html>");
		sellTab.setText(iron ? "Clear out" : "Sell");
		if (!sameFilters(a.focus.withView(Focus.View.OVERALL), focus.withView(Focus.View.OVERALL)))
		{
			trial.clear();   // another fight: what you tried on was judged against the old one
		}
		if (!sameFilters(a.focus, focus))
		{
			focus = a.focus;
			syncFilters();
		}
		else
		{
			layoutFilters();   // the hint names the searched monster's Wiki tables once they're known
		}
		fillUpgrades();
		fillSell(iron);
		fillGear();
	}

	private static boolean sameFilters(Focus a, Focus b)
	{
		return a.toString().equals(b.toString());
	}

	private static void refresh(JComponent p)
	{
		p.revalidate();
		p.repaint();
	}

	// ---- filters ---------------------------------------------------------------------------------------------------

	private void buildFilters()
	{
		area.setFocusable(false);
		area.setToolTipText("Gear for fighting, or skilling tools and outfits");
		area.addActionListener(e -> chosen(SKILLING.equals(area.getSelectedItem())
			? new Focus(Focus.View.SKILLING, null, null, null, null)
			: new Focus(Focus.View.OVERALL, null, null, null, null)));
		target.setFocusable(false);
		target.setToolTipText("What your DPS is judged against when you haven't searched for one monster");
		target.addActionListener(e ->
		{
			Focus.Target t = (Focus.Target) target.getSelectedItem();
			String m = focus.monster != null && fits(focus.monster, t) ? focus.monster : null;
			chosen(combat(focus.view, t, m));
		});
		search.setIcon(IconTextField.Icon.SEARCH);
		search.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		search.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		search.setToolTipText("Type a boss or monster, then pick it from the list");
		search.getDocument().addDocumentListener(onType(this::showMatches));
		search.addActionListener(e ->
		{
			List<String> m = matching(search.getText());
			if (!m.isEmpty())
			{
				pickMonster(m.get(0));
			}
		});
		search.addClearListener(() ->
		{
			if (!syncing && focus.monster != null)
			{
				chosen(combat(focus.view, focus.target, null));
			}
		});
		ButtonGroup group = new ButtonGroup();
		for (int i = 0; i < styles.length; i++)
		{
			Focus.View v = STYLE_VIEWS[i];
			JToggleButton b = new JToggleButton(i == 0 ? "All" : v.label);
			b.setFocusable(false);
			b.setFont(Look.small());
			b.setMargin(new Insets(2, 0, 2, 0));
			b.setToolTipText(i == 0 ? "Every style: the best next upgrades and your setups" : "Your " + v.label
				.toLowerCase(Locale.ROOT) + " setup and its upgrades, slot by slot");
			b.addActionListener(e -> chosen(combat(v, focus.target, focus.monster)));
			group.add(b);
			styles[i] = b;
		}
		type.addItem(ANY_TYPE);
		for (String[] k : Focus.TYPES)
		{
			type.addItem(k[1]);
		}
		type.setFocusable(false);
		type.setToolTipText("Monsters of one type: gear made for them (salve amulet, arclight, dragon hunter...) counts");
		type.addActionListener(e ->
		{
			String attr = null;
			for (String[] k : Focus.TYPES)
			{
				if (k[1].equals(type.getSelectedItem()))
				{
					attr = k[0];
				}
			}
			chosen(new Focus(focus.view, focus.target, focus.monster, attr, focus.task, focus.weapon, null, null));
		});
		task.setFocusable(false);
		task.setOpaque(false);
		task.setForeground(Look.MUTED);
		task.setToolTipText("A black mask or slayer helmet counts as on task");
		task.addActionListener(e -> chosen(new Focus(focus.view, focus.target, focus.monster, focus.type,
			task.isSelected(), focus.weapon, null, null)));
		weapon.setFocusable(false);
		weapon.setToolTipText("Melee by attack type, ranged by weapon, magic by spellbook or powered staff");
		weapon.addActionListener(e ->
		{
			Focus.Weapon w = (Focus.Weapon) weapon.getSelectedItem();
			if (w != null)
			{
				chosen(new Focus(focus.view, focus.target, focus.monster, focus.type, focus.task, w, null, null));
			}
		});
		skill.addItem(ALL_SKILLS);
		Activity.SKILLS.forEach(skill::addItem);
		skill.setFocusable(false);
		skill.setToolTipText("One skill, or every skill");
		skill.addActionListener(e ->
		{
			Object s = skill.getSelectedItem();
			chosen(new Focus(Focus.View.SKILLING, null, null, ALL_SKILLS.equals(s) ? null : (String) s, null));
		});
		activity.setFocusable(false);
		activity.setToolTipText("General: all the skill's gear. An activity: only the gear that matters there.");
		activity.addActionListener(e ->
		{
			Object s = activity.getSelectedItem();
			chosen(new Focus(Focus.View.SKILLING, null, null, focus.skill,
				s == null || Activity.GENERAL.equals(s) ? null : (String) s));
		});
	}

	/** A combat focus that keeps the type, task and weapon you picked (the weapon only on its own style). */
	private Focus combat(Focus.View v, Focus.Target t, String monster)
	{
		return new Focus(v, t, monster, focus.type, focus.task, focus.weapon, null, null);
	}

	/** A filter changed: show it at once, then let the plugin run the analysis again. */
	private void chosen(Focus f)
	{
		if (syncing)
		{
			return;
		}
		focus = f;
		syncFilters();
		onFocus.accept(f);
	}

	/** Sets every box from the focus, without counting as a choice. */
	private void syncFilters()
	{
		syncing = true;
		try
		{
			Focus f = focus;
			area.setSelectedItem(f.view.combat() ? COMBAT : SKILLING);
			target.setSelectedItem(f.target);
			String tl = Focus.typeLabel(f.type);
			type.setSelectedItem(tl == null ? ANY_TYPE : tl);
			boolean assignable = f.monster == null || tasks.isEmpty() || tasks.contains(f.monster);
			task.setEnabled(assignable);
			task.setSelected(f.task && assignable);
			task.setToolTipText(assignable ? "A black mask or slayer helmet counts as on task"
				: "No slayer master assigns " + f.monster);
			weapon.removeAllItems();
			if (f.view.style())
			{
				for (Focus.Weapon w : Focus.Weapon.values())
				{
					if (w == Focus.Weapon.ANY || w.view == f.view)
					{
						weapon.addItem(w);
					}
				}
				weapon.setSelectedItem(f.weapon);
			}
			String text = f.monster == null ? "" : f.monster;
			if (!text.equals(search.getText()))
			{
				search.setText(text);
			}
			for (int i = 0; i < styles.length; i++)
			{
				styles[i].setSelected(STYLE_VIEWS[i] == f.view);
			}
			skill.setSelectedItem(f.skill == null ? ALL_SKILLS : f.skill);
			activity.removeAllItems();
			if (f.skill != null)
			{
				Activity.of(f.skill).forEach(activity::addItem);
				activity.setSelectedItem(f.activity == null ? Activity.GENERAL : f.activity);
			}
		}
		finally
		{
			syncing = false;
		}
		matches.removeAll();
		layoutFilters();
	}

	/** The rows the focus uses: Combat's target, search and style, or Skilling's skill and activity. */
	private void layoutFilters()
	{
		filters.removeAll();
		filters.add(labelled("Gear for", area));
		if (focus.view.combat())
		{
			filters.add(Look.gap(3));
			filters.add(labelled("Against", target));
			filters.add(Look.gap(3));
			filters.add(labelled("Type", type));
			filters.add(Look.fit(task));
			filters.add(sized(search));
			filters.add(matches);
			filters.add(Look.gap(4));
			JPanel row = new JPanel(new GridLayout(1, 4, 2, 0));
			row.setOpaque(false);
			for (JToggleButton b : styles)
			{
				row.add(b);
			}
			filters.add(sized(row));
			if (focus.view.style())
			{
				filters.add(Look.gap(3));
				filters.add(labelled("Attack style", weapon));
			}
			filters.add(Look.gap(2));
			filters.add(Look.hint(judgedOn()));
		}
		else
		{
			filters.add(Look.gap(3));
			filters.add(labelled("Skill", skill));
			if (focus.skill != null && activity.getItemCount() > 1)
			{
				filters.add(Look.gap(3));
				filters.add(labelled("Activity", activity));
			}
		}
		refresh(filters);
	}

	private String judgedOn()
	{
		if (focus.monster != null)
		{
			List<String> wiki = last == null || !focus.monster.equals(last.focus.monster) ? Collections.emptyList()
				: last.wikiTables();
			return wiki.isEmpty() ? "DPS judged against " + focus.monster + "."
				: "Ranked by the Wiki's recommended gear for " + focus.monster + ": " + String.join(", ", wiki)
				+ ". Other styles and slots aren't suggested.";
		}
		switch (focus.target)
		{
			case BOSSES:
				return "DPS averaged over the bosses. Search to pick one.";
			case OTHERS:
				return "DPS averaged over common slayer and training monsters. Search to pick one.";
			default:
				return "DPS averaged over a mix of bosses and monsters. Search to pick one.";
		}
	}

	private boolean fits(String monster, Focus.Target t)
	{
		return t == Focus.Target.ANY || bossSet.contains(monster) == (t == Focus.Target.BOSSES);
	}

	/**
	 * Names for the search: those starting with what you typed first, then those where every word you typed starts a
	 * word of the name ("the" and "of" ignored: "the doom" finds Doom of Mokhaiotl), then those containing it.
	 */
	private List<String> matching(String typed)
	{
		String q = typed.trim().toLowerCase(Locale.ROOT);
		List<String> starts = new ArrayList<>(), words = new ArrayList<>(), contains = new ArrayList<>();
		if (q.isEmpty())
		{
			return starts;
		}
		List<String> qw = significant(q);
		Focus.Target t = (Focus.Target) target.getSelectedItem();
		List<List<String>> pools = new ArrayList<>();
		if (t != Focus.Target.OTHERS)
		{
			pools.add(bosses);
		}
		if (t != Focus.Target.BOSSES)
		{
			pools.add(others);
		}
		for (List<String> pool : pools)
		{
			for (String n : pool)
			{
				String l = n.toLowerCase(Locale.ROOT);
				if (l.startsWith(q))
				{
					starts.add(n);
				}
				else if (!qw.isEmpty() && everyWordStarts(qw, significant(l)))
				{
					words.add(n);
				}
				else if (l.contains(q))
				{
					contains.add(n);
				}
			}
		}
		starts.sort(String.CASE_INSENSITIVE_ORDER);
		words.sort(String.CASE_INSENSITIVE_ORDER);
		for (String n : Places.find(q, parts))
		{   // "colosseum", "inferno", "cox": the bosses there (when the target filter keeps them) and its monsters
			boolean listed = partNames.contains(n);
			for (List<String> pool : pools)
			{
				listed |= pool.contains(n);
			}
			if (listed && !starts.contains(n))
			{
				starts.add(n);
			}
		}
		for (String n : words)
		{
			if (!starts.contains(n))
			{
				starts.add(n);
			}
		}
		for (String n : contains)
		{
			if (!starts.contains(n))
			{
				starts.add(n);
			}
		}
		return starts.size() > MATCHES ? starts.subList(0, MATCHES) : starts;
	}

	private static List<String> significant(String lower)
	{
		List<String> out = new ArrayList<>();
		for (String w : lower.split("[^a-z0-9']+"))
		{
			if (!w.isEmpty() && !w.equals("the") && !w.equals("of"))
			{
				out.add(w);
			}
		}
		return out;
	}

	private static boolean everyWordStarts(List<String> typed, List<String> name)
	{
		for (String t : typed)
		{
			boolean hit = false;
			for (String w : name)
			{
				hit |= w.startsWith(t);
			}
			if (!hit)
			{
				return false;
			}
		}
		return true;
	}

	private void showMatches()
	{
		if (syncing)
		{
			return;
		}
		matches.removeAll();
		String typed = search.getText();
		if (!typed.trim().isEmpty() && !typed.equals(focus.monster))
		{
			List<String> found = matching(typed);
			if (found.isEmpty())
			{
				matches.add(Look.hint("No monster by that name."));
			}
			for (String n : found)
			{
				JPanel row = new JPanel(new BorderLayout(4, 0));
				row.setBackground(Look.CARD);
				row.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));
				row.add(Look.text(Look.escape(n), Look.WIDTH - 60, Color.WHITE, true), BorderLayout.CENTER);
				if (bossSet.contains(n))
				{
					row.add(Look.text("boss", 30, Look.MUTED, true), BorderLayout.EAST);
				}
				row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				onClick(row, () -> pickMonster(n));
				matches.add(Look.fit(row));
				matches.add(Look.gap(1));
			}
		}
		refresh(filters);
	}

	private void pickMonster(String name)
	{
		chosen(combat(focus.view, focus.target, name));
	}

	private static JPanel labelled(String text, JComponent box)
	{
		JPanel p = new JPanel(new BorderLayout(6, 0));
		p.setOpaque(false);
		JLabel l = new JLabel(text);
		l.setForeground(Look.MUTED);
		l.setPreferredSize(new Dimension(72, l.getPreferredSize().height));   // fits "Attack style"
		p.add(l, BorderLayout.WEST);
		p.add(box, BorderLayout.CENTER);
		return Look.fit(p);
	}

	/** Full width at the component's own height. */
	private static JComponent sized(JComponent c)
	{
		int h = Math.max(c.getPreferredSize().height, 26);
		c.setPreferredSize(new Dimension(Look.WIDTH, h));
		c.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
		c.setAlignmentX(LEFT_ALIGNMENT);
		return c;
	}

	private static DocumentListener onType(Runnable r)
	{
		return new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				r.run();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				r.run();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				r.run();
			}
		};
	}

	// ---- finding in the bank ---------------------------------------------------------------------------------------

	/** Picks these items out in the bank (or stops, when they're the ones already picked or the set is empty). */
	private void find(Collection<Integer> ids)
	{
		Set<Integer> want = new LinkedHashSet<>(ids);
		want.remove(0);
		if (want.equals(finding))
		{
			want.clear();
		}
		finding.clear();
		finding.addAll(want);
		int[] out = new int[finding.size()];
		int i = 0;
		for (int id : finding)
		{
			out[i++] = id;
		}
		onFind.accept(out);
		if (finding.isEmpty())
		{
			findBar.setVisible(false);
		}
		else
		{
			int inBank = 0;
			for (int id : finding)
			{
				inBank += tabs.containsKey(id) ? 1 : 0;
			}
			findText.setText("<html><b>Finding " + finding.size() + (finding.size() == 1 ? " item" : " items")
				+ " in your bank</b><br>" + (inBank == 0 ? "None were in it when you last opened it."
				: (bankOpen ? "Framed yellow, the rest dimmed; scrolled to the first."
				: "Open the bank: they're framed yellow, the rest dimmed.") + where(finding)) + "</html>");
			findBar.setVisible(true);
		}
		refresh(this);
		if (last != null)
		{
			fillUpgrades();
			fillSell(last.player.account.ironman());
			fillGear();
		}
	}

	/** " In tabs 2 and 5." for the items found, when known. */
	private String where(Collection<Integer> ids)
	{
		Set<Integer> t = new java.util.TreeSet<>();
		for (int id : ids)
		{
			Integer tab = tabs.get(id);
			if (tab != null)
			{
				t.add(tab);
			}
		}
		if (t.isEmpty())
		{
			return "";
		}
		List<String> names = new ArrayList<>();
		for (int tab : t)
		{
			names.add(tab == 0 ? "the main tab" : "tab " + tab);
		}
		return " In " + String.join(", ", names) + ".";
	}

	/** "Bank tab 3", "Bank, main tab", or that it wasn't in the bank. */
	private String location(int id)
	{
		Integer t = tabs.get(id);
		return t == null ? "Not in your bank (worn or carried)" : t == 0 ? "Bank, main tab" : "Bank tab " + t;
	}

	private JComponent findButton(Collection<Integer> ids, String label)
	{
		boolean on = !finding.isEmpty() && finding.equals(new LinkedHashSet<>(ids));
		return button(on ? "Stop finding" : label, on ? "Show the whole bank again"
			: "Pick it out in your bank: the rest is dimmed while the bank is open", () -> find(ids));
	}

	/** Buttons in a row, left-aligned. */
	private static JComponent buttons(JComponent... bs)
	{
		JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		row.setOpaque(false);
		for (int i = 0; i < bs.length; i++)
		{
			if (i > 0)
			{
				row.add(Look.gap(1)).setPreferredSize(new Dimension(4, 1));
			}
			row.add(bs[i]);
		}
		return Look.fit(row);
	}

	// ---- upgrades --------------------------------------------------------------------------------------------------

	private void fillUpgrades()
	{
		upgrades.removeAll();
		Analysis a = last;
		if (a == null)
		{
			return;
		}
		if (!a.player.levelsKnown())
		{
			upgrades.add(Look.hint("Waiting for your levels (log in, or open the skills tab)."));
			refresh(upgrades);
			return;
		}
		Focus.View v = a.focus.view;
		if (v == Focus.View.OVERALL)
		{
			overall(a);
		}
		else if (v.style())
		{
			style(a, v.label);
		}
		else
		{
			skilling(a);
		}
		refresh(upgrades);
	}

	private static boolean combat(String group)
	{
		return group.equals("Melee") || group.equals("Ranged") || group.equals("Magic");
	}

	private void overall(Analysis a)
	{
		Analysis.Setup best = null;
		for (Analysis.Setup st : a.setups)
		{
			best = best == null || st.dps > best.dps ? st : best;
		}
		upgrades.add(Look.heading("Your setups"));
		upgrades.add(Look.hint("Click one to see it slot by slot."));
		for (Analysis.Setup st : a.setups)
		{
			JPanel row = Look.card(st == best && st.dps > 0 ? Look.ACCENT : null);
			JPanel head = new JPanel(new BorderLayout());
			head.setOpaque(false);
			head.setAlignmentX(LEFT_ALIGNMENT);
			head.add(Look.bold(st.style + (st == best && st.dps > 0 ? "  ★ best" : ""), Color.WHITE), BorderLayout.WEST);
			JLabel dps = new JLabel(st.dps > 0 ? String.format("%.2f DPS", st.dps) : "can't hit it");
			dps.setForeground(st.dps > 0 ? Look.GAIN : Look.NO);
			head.add(dps, BorderLayout.EAST);
			JPanel strip = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
			strip.setOpaque(false);
			for (GearItem g : st.items)
			{
				JLabel ic = Look.icon(items, g.id);
				ic.setToolTipText(g.name);
				strip.add(ic);
			}
			wrapFlow(strip, 5);
			JPanel body = Look.column(null);
			body.add(head);
			body.add(strip);
			row.add(body, BorderLayout.CENTER);
			row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			Focus.View v = Focus.View.valueOf(st.style.toUpperCase(Locale.ROOT));
			onClick(row, () -> chosen(combat(v, focus.target, focus.monster)));
			upgrades.add(Look.fit(row));
			upgrades.add(Look.gap(4));
		}
		upgrades.add(Look.heading("Best next upgrades"));
		upgrades.add(Look.hint("One per style. Green: you can afford it now. Amber: once you sell what it replaces."
			+ " Red: not yet. Click a card for details."));
		boolean any = false;
		for (Upgrade u : a.overall)
		{
			if (combat(u.group))
			{
				upgrades.add(card(u, u.group + " · " + u.slot, false));
				upgrades.add(Look.gap(4));
				any = true;
			}
		}
		if (!any)
		{
			upgrades.add(Look.hint("Nothing with a known cost fits right now."));
		}
	}

	/** A FlowLayout panel sized for rows of the given number of icons, so it wraps inside the sidebar. */
	private static void wrapFlow(JPanel strip, int perRow)
	{
		int rows = (strip.getComponentCount() + perRow - 1) / perRow;
		Dimension d = new Dimension(perRow * Look.ICON_W, Math.max(1, rows) * Look.ICON_H);
		strip.setPreferredSize(d);
		strip.setMaximumSize(d);
		strip.setAlignmentX(LEFT_ALIGNMENT);
	}

	/**
	 * One combat style: the setup as an equipment grid (with anything you're trying on), then the next upgrade for every
	 * slot; a clicked slot shows its steps instead, with a link to its detailed list. An upgrade's icon tries it on.
	 */
	private void style(Analysis a, String style)
	{
		Analysis.Setup setup = null;
		for (Analysis.Setup st : a.setups)
		{
			if (st.style.equals(style))
			{
				setup = st;
			}
		}
		List<Analysis.Track> tracks = a.tracks.getOrDefault(style, Collections.emptyList());
		Map<Slot, Analysis.Track> bySlot = new HashMap<>();
		Set<Slot> marked = EnumSet.noneOf(Slot.class);
		for (Analysis.Track t : tracks)
		{
			Slot s = slotNamed(t.slot);
			if (s != null)
			{
				bySlot.put(s, t);
				marked.add(s);
			}
		}
		Slot shown = chosenSlot.get(style);
		List<GearItem> trying = trial.get(style);
		Analysis.Fitting fit = a.fitting();
		double tryDps = trying != null && fit != null ? fit.dps(style, trying) : Double.NaN;

		JPanel head = Look.column(null);   // title over DPS: side by side they overlap in the narrow panel
		head.setBorder(BorderFactory.createEmptyBorder(8, 0, 2, 0));
		head.add(Look.bold((trying != null ? "Trying on: " : "Your ") + style.toLowerCase(Locale.ROOT) + " setup",
			Color.WHITE));
		if (setup != null)
		{
			JLabel dps;
			if (!Double.isNaN(tryDps))
			{
				double change = setup.dps > 0 ? (tryDps - setup.dps) / setup.dps : 0;
				dps = new JLabel(String.format("<html>%.2f → <b>%.2f</b> DPS (%+.1f%%)</html>", setup.dps, tryDps,
					change * 100));
				dps.setForeground(change > 0.0005 ? Look.GAIN : change < -0.0005 ? Look.NO : Look.TEXT);
				dps.setToolTipText(String.format("%+.1f%% against your setup, with %s and your best potion",
					change * 100, setup.prayer));
			}
			else
			{
				dps = new JLabel(setup.dps > 0 ? String.format("%.2f DPS", setup.dps) : "can't hit it");
				dps.setForeground(setup.dps > 0 ? Look.GAIN : Look.NO);
				dps.setToolTipText("With " + setup.prayer + " and your best potion");
			}
			dps.setAlignmentX(LEFT_ALIGNMENT);
			head.add(dps);
		}
		upgrades.add(Look.fit(head));
		if (setup != null && setup.dps <= 0 && focus.monster != null)
		{
			upgrades.add(Look.hint(Monster.onHotFloor(focus.monster)
				? focus.monster + "'s dungeon floor burns: wear boots of stone, brimstone or granite (none in your bank), or "
					+ "finish the Kourend & Kebos elite diary."
				: focus.monster + " can't be hit with " + style.toLowerCase(Locale.ROOT) + ". Pick another style."));
			return;
		}
		upgrades.add(new EquipmentGrid(items, EquipmentGrid.worn(trying != null ? trying : setup == null
			? Collections.emptyList() : setup.items), marked, shown, s ->
		{
			if (s == chosenSlot.get(style))
			{
				chosenSlot.remove(style);   // a second click goes back to every slot
			}
			else
			{
				chosenSlot.put(style, s);
			}
			fillUpgrades();
		}));
		if (setup != null)
		{
			upgrades.add(specRow(style, setup, shown == SPEC));
		}
		if (trying != null || trialNote != null)
		{
			JPanel bar = new JPanel(new BorderLayout(6, 0));
			bar.setOpaque(false);
			if (trialNote != null)
			{
				bar.add(Look.text(Look.escape(trialNote), Look.WIDTH - 110, Look.MAYBE, true), BorderLayout.CENTER);
			}
			if (trying != null)
			{
				bar.add(button("Reset", "Back to the setup you started with", () ->
				{
					trial.remove(style);
					trialNote = null;
					fillUpgrades();
				}), BorderLayout.EAST);
			}
			upgrades.add(Look.fit(bar));
			trialNote = null;
		}
		upgrades.add(Look.hint((tracks.isEmpty() ? "No upgrade with a known cost fits your filters. "
			: "Green arrow: that slot has an upgrade. ") + "Click a slot for its steps, again for every slot; click an "
			+ "upgrade's icon to try it on."));

		if (shown == SPEC)
		{
			specView(style, setup);
		}
		else if (shown == null)
		{
			upgrades.add(Look.heading("Next upgrade per slot"));
			upgrades.add(Look.hint("Biggest gain first."));
			if (tracks.isEmpty())
			{
				upgrades.add(Look.hint("Nothing better within your filters."));
			}
			List<Analysis.Track> byGain = new ArrayList<>(tracks);
			byGain.sort(Comparator.comparingDouble((Analysis.Track t) -> -gainOf(t.rungs.get(0))));
			for (Analysis.Track t : byGain)
			{
				upgrades.add(slotRow(style, t));
				upgrades.add(Look.gap(3));
			}
		}
		else
		{
			Slot treeSlot = shown;
			JPanel bar = new JPanel(new BorderLayout(6, 0));
			bar.setOpaque(false);
			bar.add(Look.heading(shown.label() + " upgrades"), BorderLayout.WEST);
			JLabel back = Look.text("<u>All slots</u>", 60, Look.MUTED, true);
			back.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			onClick(back, () ->
			{
				chosenSlot.remove(style);
				fillUpgrades();
			});
			bar.add(back, BorderLayout.EAST);
			upgrades.add(Look.fit(bar));
			JLabel more = Look.text("<u>View detailed list</u> ›", Look.WIDTH - 12, Look.ACCENT, true);
			more.setToolTipText("The whole path for this slot, early game to best in slot, in a window");
			more.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			onClick(more, () -> showTree(a, style, treeSlot));
			upgrades.add(Look.fit(more));
			upgrades.add(Look.gap(4));
			Analysis.Track t = bySlot.get(shown);
			if (t == null)
			{
				upgrades.add(Look.hint("Nothing better for this slot within your filters."));
			}
			else
			{
				ladder(t);
			}
			yours(a, style, shown, trying != null ? trying : setup == null ? Collections.emptyList() : setup.items);
		}
		unlocks(a.upgrades.getOrDefault(style, Collections.emptyList()));
	}

	/**
	 * An upgrade's icon. For a combat upgrade, clicking it tries the item on in that style's setup (switching to the
	 * style when another view is showing); it's framed while it's on.
	 */
	private JLabel tryIcon(Upgrade u)
	{
		JLabel ic = Look.icon(items, u.target.id);
		Focus.View v = viewOf(u.group);
		if (v == null || last == null || last.fitting() == null)
		{
			return ic;
		}
		List<GearItem> on = trial.get(u.group);
		boolean wearing = on != null && on.contains(u.target);
		ic.setBorder(BorderFactory.createLineBorder(wearing ? Look.MAYBE : Look.CARD, 1));
		ic.setToolTipText(wearing ? "On in your " + u.group.toLowerCase(Locale.ROOT) + " setup: click to take it off"
			: "Try it on in your " + u.group.toLowerCase(Locale.ROOT) + " setup");
		ic.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		ic.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				tryOn(u, wearing);
			}
		});
		return ic;
	}

	private static Focus.View viewOf(String group)
	{
		return group.equals("Melee") ? Focus.View.MELEE : group.equals("Ranged") ? Focus.View.RANGED
			: group.equals("Magic") ? Focus.View.MAGIC : null;
	}

	/** Puts the upgrade on in its style's trial setup (or, when it's on, puts back what it replaced). */
	private void tryOn(Upgrade u, boolean takeOff)
	{
		Analysis.Fitting fit = last.fitting();
		String style = u.group;
		List<GearItem> now = trial.get(style);
		if (now == null)
		{
			now = Collections.emptyList();
			for (Analysis.Setup st : last.setups)
			{
				if (st.style.equals(style))
				{
					now = st.items;
				}
			}
		}
		List<GearItem> next = now;
		if (takeOff)
		{
			for (GearItem g : u.from)
			{
				next = next == null ? null : fit.tryOn(style, next, g);
			}
			if (u.from.isEmpty())
			{
				next = new ArrayList<>(now);
				next.remove(u.target);
			}
		}
		else
		{
			next = fit.tryOn(style, now, u.target);
		}
		if (next == null)
		{
			trialNote = u.target.name + " can't go on with your " + (takeOff ? "setup" : "two-handed weapon") + ".";
		}
		else
		{
			trial.put(style, next);
		}
		Focus.View v = viewOf(style);
		if (focus.view != v)
		{
			chosen(combat(v, focus.target, focus.monster));
		}
		else
		{
			fillUpgrades();
		}
	}

	/**
	 * Every item you own for the slot that does this style's job, to wear instead of the pick: clicking one puts it on,
	 * with the DPS worked out again (Reset goes back).
	 */
	private void yours(Analysis a, String style, Slot slot, List<GearItem> wearing)
	{
		Purpose.Role role = "Melee".equals(style) ? Purpose.Role.MELEE : "Ranged".equals(style) ? Purpose.Role.RANGED
			: Purpose.Role.MAGIC;
		List<GearItem> mine = new ArrayList<>();
		for (Slot s : slot == Slot.WEAPON ? new Slot[]{Slot.WEAPON, Slot.TWO_HANDED} : new Slot[]{slot})
		{
			for (Analysis.Owned o : a.gear.getOrDefault(s, Collections.emptyList()))
			{
				if (!wearing.contains(o.item) && (o.purposes.stream().anyMatch(p -> p.role == role)
					|| s == Slot.AMMO && EquipmentGrid.blessing(o.item)))   // a blessing suits any style
				{
					mine.add(o.item);
				}
			}
		}
		if (mine.isEmpty() || a.fitting() == null)
		{
			return;
		}
		upgrades.add(Look.gap(6));
		upgrades.add(Look.heading("Your other " + slot.label().toLowerCase(Locale.ROOT) + " gear"));
		upgrades.add(Look.hint("Click one to wear it instead."));
		JPanel grid = new JPanel(new GridLayout(0, Math.max(1, (Look.WIDTH - 8) / (Look.ICON_W + 4)), 4, 4));
		grid.setOpaque(false);
		for (GearItem g : mine)
		{
			JLabel ic = Look.icon(items, g.id);
			ic.setToolTipText(g.name);
			ic.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			onClick(ic, () -> putOn(a, style, g));
			grid.add(ic);
		}
		upgrades.add(Look.fit(grid));
	}

	/** Wears one of your items in a style's setup (the trial one when there is one). */
	private void putOn(Analysis a, String style, GearItem g)
	{
		List<GearItem> now = trial.get(style);
		if (now == null)
		{
			now = Collections.emptyList();
			for (Analysis.Setup st : a.setups)
			{
				if (st.style.equals(style))
				{
					now = st.items;
				}
			}
		}
		List<GearItem> next = a.fitting().tryOn(style, now, g);
		if (next == null)
		{
			trialNote = g.name + " can't go on with your two-handed weapon.";
		}
		else
		{
			trial.put(style, next);
		}
		fillUpgrades();
	}

	/** The special attack "slot" under the grid (the grid's slots are the game's; this one is ours). */
	private static final Slot SPEC = Slot.OTHER;

	/** Under the grid: the spec weapon you'd bring, its energy; click for every option. */
	private JComponent specRow(String style, Analysis.Setup setup, boolean selected)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(selected ? Look.ACCENT
			: ColorScheme.MEDIUM_GRAY_COLOR, selected ? 2 : 1), BorderFactory.createEmptyBorder(2, 4, 2, 4)));
		GearItem g = setup.spec;
		row.add(g != null ? Look.icon(items, g.id) : Look.text("Spec", Look.ICON_W, Look.MUTED, true), BorderLayout.WEST);
		String what = g == null ? "No special attack weapon for this fight"
			: "<b>" + Look.escape(g.name) + "</b><br>Special attack · " + g.specEnergy + "% energy";
		row.add(Look.text(what, Look.WIDTH - Look.ICON_W - 30, g == null ? Look.MUTED : Look.TEXT, true),
			BorderLayout.CENTER);
		// an arrow when the Wiki's table ranks a spec weapon you don't have above yours (or you have none)
		int mine = setup.specs.stream().filter(o -> o.item == g).mapToInt(o -> o.tier < 0 ? Integer.MAX_VALUE : o.tier)
			.findFirst().orElse(Integer.MAX_VALUE);
		boolean better = setup.specs.stream().anyMatch(o -> !o.owned && (g == null || o.tier >= 0 && o.tier < mine));
		if (better)
		{
			JLabel up = Look.text("▲", 14, Look.GAIN, true);
			up.setToolTipText("A better special attack weapon to get");
			row.add(up, BorderLayout.EAST);
		}
		row.setToolTipText(g == null ? "Special attack: click for options" : g.specText);
		row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		onClick(row, () ->
		{
			if (chosenSlot.get(style) == SPEC)
			{
				chosenSlot.remove(style);
			}
			else
			{
				chosenSlot.put(style, SPEC);
			}
			fillUpgrades();
		});
		return Look.fit(row);
	}

	/** The special attack view: every spec weapon worth bringing, yours first in the Wiki's order, with its limits. */
	private void specView(String style, Analysis.Setup setup)
	{
		JPanel bar = new JPanel(new BorderLayout(6, 0));
		bar.setOpaque(false);
		bar.add(Look.heading("Special attack"), BorderLayout.WEST);
		JLabel back = Look.text("<u>All slots</u>", 60, Look.MUTED, true);
		back.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		onClick(back, () ->
		{
			chosenSlot.remove(style);
			fillUpgrades();
		});
		bar.add(back, BorderLayout.EAST);
		upgrades.add(Look.fit(bar));
		if (setup == null || setup.specs.isEmpty())
		{
			upgrades.add(Look.hint("No special attack weapon to suggest for this fight."));
			return;
		}
		upgrades.add(Look.hint(focus.monster != null && setup.specs.stream().anyMatch(o -> o.tier >= 0)
			? "In the Wiki's order for " + focus.monster + ". Click one you own to find it in your bank."
			: "The ones the Wiki's guides bring most. Click one you own to find it in your bank."));
		for (Analysis.Spec o : setup.specs)
		{
			JPanel c = new JPanel(new BorderLayout(6, 0));
			c.setBackground(o.item == setup.spec ? ColorScheme.DARK_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR);
			c.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
			JLabel ic = Look.icon(items, o.item.id);
			c.add(ic, BorderLayout.WEST);
			StringBuilder h = new StringBuilder("<b>").append(Look.escape(o.item.name)).append("</b>");
			h.append(o.item == setup.spec ? " · <span style='color:#7fd67f'>your spec</span>" : "");
			h.append("<br>").append(o.item.specEnergy).append("% energy");
			h.append(o.tier == 0 ? " · the Wiki's pick" : o.tier > 0 ? " · Wiki tier " + (o.tier + 1) : "");
			h.append(o.owned ? " · yours" : o.price > 0 ? " · " + gp(o.price) : o.item.tradeable ? "" : " · untradeable");
			if (o.item.specText != null)
			{
				h.append("<br><span style='color:#a0a0a0'>").append(Look.escape(o.item.specText)).append("</span>");
			}
			if (o.note != null)
			{
				h.append("<br><span style='color:#e0b050'>").append(Look.escape(o.note)).append("</span>");
			}
			c.add(Look.text(h.toString(), Look.WIDTH - Look.ICON_W - 24, Look.TEXT, true), BorderLayout.CENTER);
			if (o.owned)
			{
				c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				onClick(c, () -> find(List.of(o.item.id)));
			}
			upgrades.add(Look.fit(c));
			upgrades.add(Look.gap(3));
		}
	}

	/** Opens (or refreshes) the progression window for one style's slot. */
	private void showTree(Analysis a, String style, Slot slot)
	{
		Progression p = a.progression(style, slot);
		if (p == null)
		{
			return;
		}
		if (tree == null)
		{
			tree = new ProgressionWindow(SwingUtilities.getWindowAncestor(this), items, id -> find(List.of(id)));
		}
		tree.show(p);
	}

	/** "Weapon" → WEAPON; tracks are named by slot label. */
	private static Slot slotNamed(String label)
	{
		for (Slot s : Slot.values())
		{
			if (s.label().equals(label))
			{
				return s;
			}
		}
		return null;
	}

	/** What you use now, every step above it, and what you can sell from the slot. */
	private void ladder(Analysis.Track t)
	{
		JPanel now = new JPanel(new BorderLayout(6, 0));
		now.setOpaque(false);
		now.setAlignmentX(LEFT_ALIGNMENT);
		if (t.from.isEmpty())
		{
			now.add(Look.text("Now: nothing in this slot", Look.WIDTH - 20, Look.MUTED, true), BorderLayout.CENTER);
		}
		else
		{
			JPanel icons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
			icons.setOpaque(false);
			for (GearItem g : t.from)
			{
				icons.add(Look.icon(items, g.id));
			}
			now.add(icons, BorderLayout.WEST);
			now.add(Look.text("Now: " + Look.escape(names(t.from)), Math.max(60, Look.WIDTH - 60 - 36 * t.from.size()),
				Look.MUTED, true), BorderLayout.CENTER);
		}
		upgrades.add(Look.fit(now));
		upgrades.add(Look.gap(4));
		for (Upgrade u : t.rungs)
		{
			upgrades.add(card(u, null, u == t.pick && t.rungs.size() > 1));
			upgrades.add(Look.gap(4));
		}
		if (!t.pick.sales.isEmpty())
		{
			List<Integer> ids = new ArrayList<>();
			for (Upgrade.Step s : t.pick.sales)
			{
				ids.add(s.itemId);
			}
			upgrades.add(Look.heading("You can sell for this slot"));
			for (Upgrade.Step s : t.pick.sales)
			{
				upgrades.add(stepRow(s));
			}
			upgrades.add(Look.gap(3));
			upgrades.add(buttons(findButton(ids, "Find these in your bank")));
		}
	}

	/** What an upgrade adds, for ordering: its DPS for combat, else its gain (tiers, XP). */
	private static double gainOf(Upgrade u)
	{
		return Double.isNaN(u.dpsGain()) ? u.gain : u.dpsGain();
	}

	/** A compact row for a slot's next step up; clicking opens that slot. */
	private JComponent slotRow(String style, Analysis.Track t)
	{
		Upgrade u = t.rungs.get(0);
		JPanel row = Look.card(affordColor(u));
		row.add(tryIcon(u), BorderLayout.WEST);
		row.add(Look.text("<b>" + Look.escape(t.slot) + "</b>: " + Look.escape(u.target.name) + "<br><font color='"
			+ Look.hex(Look.GAIN) + "'>" + Look.escape(u.gainLabel) + "</font> · " + Look.escape(shortCost(u)),
			Look.WIDTH - 72, Look.TEXT, true), BorderLayout.CENTER);
		row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		onClick(row, () ->
		{
			chosenSlot.put(style, slotNamed(t.slot));
			fillUpgrades();
		});
		return Look.fit(row);
	}

	private void skilling(Analysis a)
	{
		boolean any = false;
		for (Map.Entry<String, List<Analysis.Track>> e : a.tracks.entrySet())
		{
			List<Upgrade> earned = a.upgrades.getOrDefault(e.getKey(), Collections.emptyList());
			boolean hasEarned = earned.stream().anyMatch(u -> u.score < 0);
			if (combat(e.getKey()) || (a.focus.skill != null && !a.focus.skill.equals(e.getKey()))
				|| (e.getValue().isEmpty() && !hasEarned))
			{
				continue;
			}
			any = true;
			upgrades.add(Look.heading(e.getKey() + (a.focus.activity != null ? " · " + a.focus.activity : "")));
			for (Analysis.Track t : e.getValue())
			{
				JPanel sub = new JPanel(new BorderLayout(6, 0));
				sub.setOpaque(false);
				if (!t.from.isEmpty())
				{
					sub.add(Look.icon(items, t.from.get(0).id), BorderLayout.WEST);
				}
				sub.add(Look.text("<b>" + Look.escape(t.slot) + "</b><br>now " + Look.escape(t.from.isEmpty()
					? "none" : names(t.from)), Look.WIDTH - 60, Look.MUTED, true), BorderLayout.CENTER);
				upgrades.add(Look.fit(sub));
				upgrades.add(Look.gap(3));
				for (Upgrade u : t.rungs)
				{
					upgrades.add(card(u, null, u == t.pick && t.rungs.size() > 1));
					upgrades.add(Look.gap(4));
				}
			}
			if (a.focus.skill != null)
			{
				unlocks(earned);
			}
		}
		if (!any)
		{
			upgrades.add(Look.hint(a.focus.skill == null ? "No skilling upgrade fits right now."
				: "Nothing above what you have for " + a.focus.skill + (a.focus.activity != null ? " at "
				+ a.focus.activity : "") + "."));
		}
	}

	/** Items with no coin or time cost to rank (point shops, minigames, untradeable recipes), with what they need. */
	private void unlocks(List<Upgrade> group)
	{
		List<Upgrade> earned = new ArrayList<>();
		for (Upgrade u : group)
		{
			if (u.score < 0)
			{
				earned.add(u);
			}
		}
		if (earned.isEmpty())
		{
			return;
		}
		upgrades.add(Look.heading("Earned in game"));
		upgrades.add(Look.hint("No GE price or known effort: point shops, minigames, untradeable rewards."));
		for (Upgrade u : earned)
		{
			upgrades.add(card(u, u.slot, false));
			upgrades.add(Look.gap(4));
		}
	}

	/**
	 * One upgrade as a card: icon, name, gain, cost coloured by whether you can afford it. Click for the details: what
	 * it replaces, how to get it, what you can sell.
	 */
	private JComponent card(Upgrade u, String label, boolean best)
	{
		String key = u.group + "|" + u.slot + "|" + u.target.id;
		boolean expanded = open.contains(key);
		Color ac = affordColor(u);
		JPanel c = Look.card(ac);
		c.add(tryIcon(u), BorderLayout.WEST);
		JPanel body = Look.column(null);
		int w = Look.WIDTH - 76;
		StringBuilder top = new StringBuilder();
		if (label != null)
		{
			top.append("<font color='").append(Look.hex(Look.MUTED)).append("'>").append(Look.escape(label))
				.append("</font><br>");
		}
		top.append("<b>").append(Look.escape(u.target.name)).append("</b>");
		if (best)
		{
			top.append(" <font color='").append(Look.hex(Look.MAYBE)).append("'>★ best value</font>");
		}
		top.append("<br><font color='").append(Look.hex(Look.GAIN)).append("'>").append(Look.escape(u.gainLabel))
			.append("</font>");
		body.add(Look.text(top.toString(), w, Color.WHITE, false));
		String cost = Look.escape(u.costLabel()) + (u.price != Long.MIN_VALUE && u.price > 0
			? "<br><font color='" + Look.hex(ac == null ? Look.MUTED : ac) + "'>" + Look.escape(u.affordLabel())
			+ "</font>" : "");
		body.add(Look.text(cost, w, Look.TEXT, true));
		boolean plainBuy = u.steps.size() == 1 && u.steps.get(0).kind == Upgrade.Kind.BUY;
		boolean hasMore = !u.sales.isEmpty() || !u.from.isEmpty() || !plainBuy;
		if (expanded)
		{
			body.add(Look.gap(4));
			if (!u.from.isEmpty())
			{
				body.add(Look.text("Replaces " + Look.escape(names(u.from)), w, Look.MUTED, true));
			}
			if (!plainBuy)
			{
				body.add(Look.text("<b>How to get it</b>", w, Look.TEXT, true));
				for (Upgrade.Step s : u.steps)
				{
					body.add(Look.text("· " + Look.escape(s.toString()), w, Look.MUTED, true));
				}
			}
			if (!u.sales.isEmpty())
			{
				body.add(Look.text("<b>You can sell</b> (about " + gp(u.salesGp()) + ")", w, Look.TEXT, true));
				for (Upgrade.Step s : u.sales)
				{
					body.add(Look.text("· " + Look.escape(s.toString()) + " · " + Look.escape(location(s.itemId)), w,
						Look.MUTED, true));
				}
			}
			body.add(Look.text("▾ less", w, Look.MUTED, true));
		}
		else if (hasMore)
		{
			body.add(Look.text("▸ details", w, Look.MUTED, true));
		}
		c.add(body, BorderLayout.CENTER);
		c.setToolTipText(tooltip(u.target));
		if (hasMore)
		{
			c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			onClick(c, () ->
			{
				if (!open.remove(key))
				{
					open.add(key);
				}
				fillUpgrades();
			});
		}
		return Look.fit(c);
	}

	/** A sale with its item's icon and where it is: "Sell Rune full helm (GE, after tax) +41.4k · Bank tab 2". */
	private JComponent stepRow(Upgrade.Step s)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		JLabel ic = Look.icon(items, s.itemId);
		if (finding.contains(s.itemId))
		{
			ic.setBorder(BorderFactory.createLineBorder(new Color(255, 215, 60), 1));
		}
		row.add(ic, BorderLayout.WEST);
		String gpText = s.gp > 0 ? " <font color='" + Look.hex(Look.GAIN) + "'>+" + gp(s.gp) + "</font>" : "";
		row.add(Look.text(Look.escape(s.kind.label + " " + s.what) + gpText + "<br><font color='" + Look.hex(Look.MUTED)
			+ "'>" + Look.escape(location(s.itemId)) + "</font>", Look.WIDTH - 60, Look.TEXT, true), BorderLayout.CENTER);
		row.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
		return Look.fit(row);
	}

	private static Color affordColor(Upgrade u)
	{
		if (u.price == Long.MIN_VALUE)
		{
			return Double.isNaN(u.hours) ? null : Look.OK;
		}
		switch (u.afford)
		{
			case NOW:
				return Look.OK;
			case WITH_SALES:
				return Look.MAYBE;
			default:
				return Look.NO;
		}
	}

	/** "1.43m · can afford", "74.0m · sell first", "≈ 6.8 h". */
	private static String shortCost(Upgrade u)
	{
		if (u.price == Long.MIN_VALUE || u.price <= 0)
		{
			return u.costLabel();
		}
		String a = u.afford == Upgrade.Afford.NOW ? "can afford" : u.afford == Upgrade.Afford.WITH_SALES
			? "sell first" : "short " + gp(u.shortfall);
		return gp(u.price) + " · " + a;
	}

	// ---- sell ------------------------------------------------------------------------------------------------------

	private void fillSell(boolean iron)
	{
		sell.removeAll();
		Analysis a = last;
		if (a.redundant.isEmpty())
		{
			sell.add(Look.heading(iron ? "Nothing to clear out" : "Nothing to sell"));
			sell.add(Look.hint(a.player.levelsKnown() ? "Every item you own has a job no other item you own does better."
				: "Waiting for your levels."));
		}
		else
		{
			long total = 0;
			List<Integer> ids = new ArrayList<>();
			for (Analysis.Suggestion s : a.redundant)
			{
				total += s.worth == null ? 0 : Math.max(0, s.worth.gp);
				ids.add(s.item.id);
			}
			sell.add(Look.heading((iron ? "Could clear out: " : "Could sell: ") + a.redundant.size() + " items"
				+ (total > 0 ? " · " + gp(total) : "")));
			sell.add(Look.hint("Gear that better gear you own already outdoes, most valuable first. Find picks it out"
				+ " in your bank; Keep stops suggesting it."));
			sell.add(buttons(findButton(ids, "Find them all in your bank")));
			sell.add(Look.gap(6));
			for (Analysis.Suggestion s : a.redundant)
			{
				sell.add(sellCard(s));
				sell.add(Look.gap(4));
			}
		}
		if (!a.kept.isEmpty())
		{
			sell.add(Look.heading("Kept for a reason"));
			for (Analysis.Suggestion s : a.kept)
			{
				JPanel c = Look.card(null);
				c.add(Look.icon(items, s.item.id), BorderLayout.WEST);
				c.add(Look.text("<b>" + Look.escape(s.item.name) + "</b><br>" + Look.escape(s.keptBecause),
					Look.WIDTH - 76, Look.TEXT, true), BorderLayout.CENTER);
				sell.add(Look.fit(c));
				sell.add(Look.gap(4));
			}
		}
		if (!lastKeep.isEmpty())
		{
			sell.add(Look.heading("Your keep-list"));
			for (String name : lastKeep)
			{
				JPanel c = Look.card(null);
				c.add(Look.text(Look.escape(name), Look.WIDTH - 100, Look.TEXT, true), BorderLayout.CENTER);
				c.add(button("Remove", "Take it off your keep-list", () -> onUnkeep.accept(name)), BorderLayout.EAST);
				sell.add(Look.fit(c));
				sell.add(Look.gap(4));
			}
		}
		refresh(sell);
	}

	private JComponent sellCard(Analysis.Suggestion s)
	{
		JPanel c = Look.card(finding.contains(s.item.id) ? new Color(255, 215, 60) : Look.NO);
		c.add(Look.icon(items, s.item.id), BorderLayout.WEST);
		String worth = s.worth != null && s.worth.gp > 0 ? "<font color='" + Look.hex(Look.GAIN) + "'>+" + gp(s.worth.gp)
			+ "</font> · " + Look.escape(s.worth.kind.label.toLowerCase(Locale.ROOT)) : Look.escape(s.disposal.label);
		String by = s.beatenBy.isEmpty() ? "" : "Outdone by " + Look.escape(names(s.beatenBy)) + "<br>";
		JPanel body = Look.column(null);
		body.add(Look.text("<b>" + Look.escape(s.item.name) + "</b>" + (s.quantity > 1 ? " ×" + s.quantity : "") + "<br>"
			+ worth + "<br><font color='" + Look.hex(Look.MUTED) + "'>" + by + Look.escape(location(s.item.id))
			+ "</font>", Look.WIDTH - 76, Look.TEXT, true));
		body.add(Look.gap(4));
		String name = s.item.name;
		body.add(buttons(findButton(Collections.singletonList(s.item.id), "Find"),
			button("Keep", "Never suggest getting rid of this", () -> onKeep.accept(name))));
		c.add(body, BorderLayout.CENTER);
		c.setToolTipText("<html>" + Look.escape(s.reason()) + "<br>" + Look.escape(s.worth != null ? s.worth.toString()
			: s.disposal.label) + "</html>");
		return Look.fit(c);
	}

	private static JComponent button(String text, String tip, Runnable action)
	{
		JButton b = new JButton(text);
		b.setFocusable(false);
		b.setFont(Look.small());
		b.setMargin(new Insets(1, 4, 1, 4));
		b.setToolTipText(tip);
		b.addActionListener(e -> action.run());
		JPanel east = new JPanel(new BorderLayout());
		east.setOpaque(false);
		east.add(b, BorderLayout.NORTH);
		return east;
	}

	// ---- gear ------------------------------------------------------------------------------------------------------

	private void fillGear()
	{
		gear.removeAll();
		Analysis a = last;
		if (a == null)
		{
			return;
		}
		String q = gearFilter.getText().trim().toLowerCase(Locale.ROOT);
		String kind = (String) gearKind.getSelectedItem();
		boolean bySlot = "By slot".equals(gearOrder.getSelectedItem());
		gear.add(Look.hint("Everything you own" + (bySlot ? ", by slot" : ", most valuable first")
			+ ". Click an item to scroll to it in your bank; hover for its value and where it sits on its progression."));
		Map<String, List<Analysis.Owned>> groups = new java.util.LinkedHashMap<>();
		for (Map.Entry<Slot, List<Analysis.Owned>> e : a.gear.entrySet())
		{
			for (Analysis.Owned o : e.getValue())
			{
				if ((q.isEmpty() || o.item.name.toLowerCase(Locale.ROOT).contains(q)) && kindOf(o, kind))
				{
					groups.computeIfAbsent(bySlot ? e.getKey().label() : "", k -> new ArrayList<>()).add(o);
				}
			}
		}
		boolean any = false;
		for (Map.Entry<String, List<Analysis.Owned>> e : groups.entrySet())
		{
			List<Analysis.Owned> shown = e.getValue();
			shown.sort((x, y) -> Long.compare(y.value, x.value));
			any = true;
			if (bySlot)
			{
				gear.add(Look.heading(e.getKey() + " (" + shown.size() + ")"));
			}
			else
			{
				gear.add(Look.gap(4));
			}
			JPanel grid = new JPanel(new GridLayout(0, 5, 2, 2));
			grid.setOpaque(false);
			grid.setAlignmentX(LEFT_ALIGNMENT);
			for (Analysis.Owned o : shown)
			{
				JLabel ic = Look.icon(items, o.item.id);
				ic.setOpaque(true);
				ic.setBackground(Look.CARD);
				boolean found = finding.contains(o.item.id);
				ic.setBorder(BorderFactory.createLineBorder(found ? new Color(255, 215, 60)
					: ColorScheme.MEDIUM_GRAY_COLOR, found ? 2 : 1));
				ic.setToolTipText("<html><b>" + Look.escape(o.item.name) + "</b>" + (o.quantity > 1 ? " ×" + o.quantity
					: "") + (o.value > 0 ? "<br>Worth " + gp(o.value) : "")
					+ (o.tier == null ? "" : "<br>" + Look.escape(o.tier.toString())) + "<br>"
					+ Look.escape(location(o.item.id)) + "</html>");
				ic.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				int id = o.item.id;
				ic.addMouseListener(new MouseAdapter()
				{
					@Override
					public void mouseClicked(MouseEvent ev)
					{
						find(Collections.singletonList(id));
					}
				});
				grid.add(ic);
			}
			int rows = (shown.size() + 4) / 5;
			grid.setMaximumSize(new Dimension(5 * (Look.ICON_W + 4), rows * (Look.ICON_H + 4)));
			gear.add(grid);
		}
		if (!any)
		{
			gear.add(Look.hint(a.gear.isEmpty() ? "No gear seen yet: open your bank." : "Nothing you own matches that."));
		}
		refresh(gear);
	}

	/** Whether owned gear is of the kind the Gear tab's filter picks. */
	private static boolean kindOf(Analysis.Owned o, String kind)
	{
		boolean melee = o.does(Purpose.Role.MELEE), ranged = o.does(Purpose.Role.RANGED),
			magic = o.does(Purpose.Role.MAGIC), skilling = o.does(Purpose.Role.TOOL) || o.does(Purpose.Role.OUTFIT);
		switch (kind == null ? "" : kind)
		{
			case "Melee": return melee;
			case "Ranged": return ranged;
			case "Magic": return magic;
			case "Skilling": return skilling;
			case "Other": return !melee && !ranged && !magic && !skilling;
			default: return true;
		}
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------

	private static void onClick(JComponent c, Runnable action)
	{
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				action.run();
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				c.setBackground(Look.CARD_HOVER);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				c.setBackground(Look.CARD);
			}
		});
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

	private static String tooltip(GearItem i)
	{
		return "<html><b>" + Look.escape(i.name) + "</b><br>Attack " + join(i.atk) + "<br>Defence " + join(i.def)
			+ "<br>Str " + i.str + " · Ranged str " + i.rstr + " · Magic dmg " + i.mdmg + "% · Prayer " + i.prayer
			+ (i.tradeable ? "<br>Tradeable" : "<br>Untradeable") + "</html>";
	}

	private static String join(short[] v)
	{
		return v[0] + " / " + v[1] + " / " + v[2] + " / " + v[3] + " / " + v[4];
	}
}
