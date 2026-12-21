package com.gearadvisor;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.Skills;
import com.gearadvisor.engine.AccountType;
import com.gearadvisor.engine.Analysis;
import com.gearadvisor.engine.Combat;
import com.gearadvisor.engine.Engine;
import com.gearadvisor.engine.Focus;
import com.gearadvisor.engine.Limits;
import com.gearadvisor.engine.PlayerState;
import com.gearadvisor.engine.Prices;
import com.gearadvisor.ui.BankOverlay;
import com.gearadvisor.ui.GearPanel;
import com.gearadvisor.ui.Icons;
import com.google.gson.Gson;
import com.google.inject.Provides;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.ScriptID;
import net.runelite.api.Skill;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import okhttp3.OkHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gear Advisor: tags the gear you own by progression tier, flags items made redundant by better ones you own, and ranks
 * upgrades per combat style and skill with their full path and cost. It only reads game state: no clicking, no
 * automation. Work happens off the client thread, debounced, and only when your items, levels or settings change.
 * Prices are RuneLite's own (the Wiki real-time prices it already fetches): no extra network calls.
 */
@PluginDescriptor(
	name = "Gear Advisor",
	description = "Tags the gear you own by progression and suggests upgrades and sales",
	tags = {"gear", "bank", "upgrade", "progression", "bis", "ironman"}
)
public class GearAdvisorPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(GearAdvisorPlugin.class);
	private static final long DEBOUNCE_MS = 600;
	private static final int[] WATCHED = {InventoryID.BANK, InventoryID.INV, InventoryID.WORN, InventoryID.LOOTING_BAG};
	private static final long PRICES_MAX_AGE_MS = 15 * 60_000;
	private static final long LIVE_PRICES_MAX_AGE_MS = 5 * 60_000;
	/** Knight Waves done, Piety and Chivalry unlocked: the game's own client script 10172 checks state > 7. */
	private static final int KNIGHT_WAVES_DONE = 8;

	@Inject private Client client;
	@Inject private ClientThread clientThread;
	@Inject private ItemManager itemManager;
	@Inject private ClientToolbar clientToolbar;
	@Inject private ScheduledExecutorService executor;
	@Inject private GearAdvisorConfig config;
	@Inject private ConfigManager configManager;
	@Inject private OverlayManager overlayManager;
	@Inject private BankOverlay overlay;
	@Inject private OkHttpClient okHttpClient;
	@Inject private Gson gson;

	/** Latest contents per watched container: {canonical ids, quantities}. */
	private final Map<Integer, int[][]> containers = new ConcurrentHashMap<>();
	/** Real levels in Skills.NAMES order, written on the client thread as StatChanged events arrive. */
	private final int[] levels = new int[Skills.NAMES.length];
	private volatile boolean levelsSeen;
	private volatile int accountVarbit = -1;
	private volatile Engine engine;
	/** GE prices for the dataset's tradeables and materials, read on the client thread; NONE until the first read. */
	private volatile Prices prices = Prices.NONE;
	private volatile long pricedAt;
	private volatile boolean snapshotQueued;
	/** Prayer unlocks (Combat.PIETY | RIGOUR | ...), read with the prices. */
	private volatile int unlocks;
	private volatile boolean unlocksRead;
	/** Finished quests, or quests this client can't check (so they never show as a hint); null until read. */
	private volatile Set<String> questsDone;
	private volatile Set<String> diariesDone;
	/** Live Wiki prices (the optional mode), laid over RuneLite's; null when off or not fetched yet. */
	private volatile Prices livePrices;
	private volatile long liveAt;
	private volatile boolean liveQueued;
	private volatile boolean panelOpen;
	/** Canonical item id → bank tab (1-9, 0 the main tab), from the last bank read. */
	private volatile Map<Integer, Integer> bankTabs = Collections.emptyMap();
	private volatile boolean monstersSent;
	/** Canonical ids, sorted, the bank should scroll to once it shows one of them; empty when none is wanted. */
	private volatile int[] scrollTo = new int[0];
	private LivePrices live;
	private ScheduledFuture<?> pending;
	private GearPanel panel;
	private NavigationButton nav;

	@Provides
	GearAdvisorConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GearAdvisorConfig.class);
	}

	@Override
	protected void startUp()
	{
		panel = new GearPanel(itemManager);
		panel.setListeners(this::keep, this::unkeep, this::setFocus, this::find, open ->
		{
			panelOpen = open;
			if (open)
			{
				schedule();   // live prices, if on, refresh only while you look
			}
		});
		nav = NavigationButton.builder().tooltip("Gear Advisor").icon(Icons.nav()).priority(7).panel(panel).build();
		clientToolbar.addNavigation(nav);
		live = new LivePrices(okHttpClient, gson);
		overlayManager.add(overlay);
		clientThread.invokeLater(() ->
		{
			readAll();   // switched on mid-session: no login events will come
			Widget bank = client.getWidget(InterfaceID.Bankmain.ITEMS);
			boolean open = bank != null && !bank.isHidden();
			SwingUtilities.invokeLater(() -> panel.setBankOpen(open));
		});
	}

	/**
	 * Client thread. Reads what the login events would have told us: levels, account type and the containers the client
	 * already holds (the bank only once it has been opened this session).
	 */
	private void readAll()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		for (Skill skill : Skill.values())
		{
			int i = Skills.index(skill.getName());
			if (i >= 0)
			{
				levels[i] = client.getRealSkillLevel(skill);
			}
		}
		levelsSeen = true;
		accountVarbit = client.getVarbitValue(VarbitID.IRONMAN);
		for (int id : WATCHED)
		{
			ItemContainer c = client.getItemContainer(id);
			if (c != null)
			{
				read(id, c);
			}
		}
		schedule();
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(nav);
		overlayManager.remove(overlay);
		synchronized (this)
		{
			if (pending != null)
			{
				pending.cancel(false);
			}
		}
		forgetAccount();
		engine = null;   // let the dataset be collected while the plugin is off
		prices = Prices.NONE;
		pricedAt = 0;
		livePrices = null;
		liveAt = 0;
		panel = null;
		monstersSent = false;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGIN_SCREEN)
		{
			forgetAccount();   // the next login may be another account
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		int id = e.getContainerId();
		if (!watched(id))
		{
			return;
		}
		read(id, e.getItemContainer());
		schedule();
	}

	/** Client thread: one container's real items, canonical (unnoted), without placeholders or bank fillers. */
	private void read(int id, ItemContainer container)
	{
		Item[] items = container.getItems();
		int[] ids = new int[items.length];
		int[] qty = new int[items.length];
		int n = 0;
		boolean bank = id == InventoryID.BANK;
		int[] tabEnds = bank ? tabEnds() : null;
		Map<Integer, Integer> tabs = bank ? new HashMap<>() : null;
		for (int i = 0; i < items.length; i++)
		{
			Item it = items[i];
			if (it.getId() < 0 || it.getQuantity() <= 0 || it.getId() == ItemID.BANK_FILLER)   // empty slots
			{
				continue;
			}
			if (itemManager.getItemComposition(it.getId()).getPlaceholderTemplateId() != -1)
			{
				continue;   // a bank placeholder: canonicalize would turn it into the real item you don't have
			}
			ids[n] = itemManager.canonicalize(it.getId());  // client thread: unnotes
			qty[n++] = it.getQuantity();
			if (bank)
			{
				tabs.putIfAbsent(ids[n - 1], tabOf(i, tabEnds));
			}
		}
		containers.put(id, new int[][]{Arrays.copyOf(ids, n), Arrays.copyOf(qty, n)});
		if (bank)
		{
			bankTabs = Collections.unmodifiableMap(tabs);
		}
	}

	/** Client thread. Where each bank tab's slots end: the bank lists tab 1's items first, then 2 … 9, then the rest. */
	private int[] tabEnds()
	{
		int[] ends = new int[TAB_VARBITS.length];
		int at = 0;
		for (int t = 0; t < TAB_VARBITS.length; t++)
		{
			at += client.getVarbitValue(TAB_VARBITS[t]);
			ends[t] = at;
		}
		return ends;
	}

	private static int tabOf(int slot, int[] ends)
	{
		for (int t = 0; t < ends.length; t++)
		{
			if (slot < ends[t])
			{
				return t + 1;
			}
		}
		return 0;
	}

	private static final int[] TAB_VARBITS = {VarbitID.BANK_TAB_1, VarbitID.BANK_TAB_2, VarbitID.BANK_TAB_3,
		VarbitID.BANK_TAB_4, VarbitID.BANK_TAB_5, VarbitID.BANK_TAB_6, VarbitID.BANK_TAB_7, VarbitID.BANK_TAB_8,
		VarbitID.BANK_TAB_9};

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded e)
	{
		if (e.getGroupId() == InterfaceID.BANKMAIN)
		{
			SwingUtilities.invokeLater(() -> panel.setBankOpen(true));
		}
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed e)
	{
		if (e.getGroupId() == InterfaceID.BANKMAIN)
		{
			SwingUtilities.invokeLater(() -> panel.setBankOpen(false));
		}
	}

	/** The bank redraws (opened, a tab picked, a search): scroll to the item asked for once it's on show. */
	@Subscribe
	public void onScriptPostFired(ScriptPostFired e)
	{
		if (e.getScriptId() == ScriptID.BANKMAIN_BUILD && scrollTo.length > 0)
		{
			scrollBank();
		}
	}

	/** Picks these items out in the bank and scrolls to the first one shown (now, or when the bank next shows it). */
	private void find(int[] ids)
	{
		overlay.setFind(ids);
		int[] want = ids.clone();
		Arrays.sort(want);
		scrollTo = want;
		clientThread.invokeLater(this::scrollBank);
	}

	/** On the client thread: the first wanted item visible in the bank's item container, scrolled to its middle. */
	private void scrollBank()
	{
		int[] want = scrollTo;
		Widget box = client.getWidget(InterfaceID.Bankmain.ITEMS);
		Widget[] kids = box == null || box.isHidden() ? null : box.getDynamicChildren();
		if (want.length == 0 || kids == null)
		{
			return;
		}
		for (Widget w : kids)
		{
			if (w == null || w.isHidden() || w.getItemId() <= 0
				|| Arrays.binarySearch(want, itemManager.canonicalize(w.getItemId())) < 0)
			{
				continue;
			}
			int max = Math.max(0, box.getScrollHeight() - box.getHeight());
			int y = Math.max(0, Math.min(max, w.getOriginalY() - (box.getHeight() - w.getHeight()) / 2));
			box.setScrollY(y);
			client.runScript(ScriptID.UPDATE_SCROLLBAR, InterfaceID.Bankmain.SCROLLBAR, InterfaceID.Bankmain.ITEMS, y);
			scrollTo = new int[0];
			return;
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		int i = Skills.index(e.getSkill().getName());
		if (i >= 0 && (levels[i] != e.getLevel() || !levelsSeen))
		{
			levels[i] = e.getLevel();
			levelsSeen = true;
			schedule();
		}
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		if (e.getVarbitId() == VarbitID.IRONMAN && e.getValue() != accountVarbit)
		{
			accountVarbit = e.getValue();
			schedule();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (GearAdvisorConfig.GROUP.equals(e.getGroup()))
		{
			schedule();
		}
	}

	private void forgetAccount()
	{
		containers.clear();
		Arrays.fill(levels, 0);
		levelsSeen = false;
		accountVarbit = -1;
		unlocks = 0;
		unlocksRead = false;   // prices aren't per account, but unlocks and quests are: read them again at the next login
		questsDone = null;
		diariesDone = null;
		bankTabs = Collections.emptyMap();
		overlay.setSell(new int[0]);
		overlay.setFind(new int[0]);
	}

	private synchronized void schedule()
	{
		if (pending != null)
		{
			pending.cancel(false);
		}
		pending = executor.schedule(this::analyse, DEBOUNCE_MS, TimeUnit.MILLISECONDS);
	}

	private void analyse()
	{
		try
		{
			if (containers.isEmpty())
			{
				return;
			}
			Engine en = engine;
			if (en == null)
			{
				long t0 = System.nanoTime();
				en = engine = new Engine(Dataset.loadBundled());
				log.debug("Gear Advisor dataset: {} items in {} ms", en.dataset().size(), (System.nanoTime() - t0) / 1_000_000);
			}
			int total = containers.values().stream().mapToInt(c -> c[0].length).sum();
			int[] ids = new int[total], qty = new int[total];
			int at = 0;
			for (int[][] c : containers.values())
			{
				System.arraycopy(c[0], 0, ids, at, c[0].length);
				System.arraycopy(c[1], 0, qty, at, c[1].length);
				at += c[0].length;
			}
			requestSnapshot(en);
			requestLivePrices(en);
			AccountType account = accountType();
			PlayerState player = levelsSeen ? new PlayerState(account, levels.clone(), unlocks, questsDone, diariesDone)
				: PlayerState.unknown(account);
			Set<String> keep = keepList();
			Limits limits = account.ironman() ? new Limits(0, config.maxHours()) : new Limits(config.budget(), 0);
			Prices live = config.precisePrices() ? livePrices : null;
			Focus focus = Focus.parse(config.focusView(), config.focusTarget(), config.focusMonster(),
				config.focusType(), config.focusTask(), config.focusWeapon(), config.focusSkill(), config.focusActivity());
			Analysis result = en.analyse(player, ids, qty, keep, prices.withLive(live), limits, focus);
			int[] sell = new int[result.redundant.size()];
			for (int i = 0; i < sell.length; i++)
			{
				sell[i] = result.redundant.get(i).item.id;
			}
			overlay.setSell(sell);
			String limitLabel = limits.budgetGp > 0 ? "Budget " + String.format("%,d", limits.budgetGp) + " gp"
				: limits.maxHours > 0 ? "Up to " + (int) limits.maxHours + " h each" : null;
			String priceLabel = live != null ? "live Wiki prices, " + Math.max(0, (System.currentTimeMillis() - liveAt)
				/ 60_000) + " min old" : config.precisePrices() ? "live prices load when the panel is open"
				: "RuneLite Wiki prices";
			boolean bankSeen = containers.containsKey(InventoryID.BANK) || !account.hasBank();
			Dataset ds = en.dataset();
			GearPanel p = panel;
			Map<Integer, Integer> tabs = bankTabs;
			if (p != null)
			{
				if (!monstersSent)
				{
					monstersSent = true;
					List<String> bosses = ds.monsterNames(true), others = ds.monsterNames(false);
					SwingUtilities.invokeLater(() -> p.setMonsters(bosses, others, ds.parts(), ds.taskNames()));
				}
				SwingUtilities.invokeLater(() -> p.show(result, bankSeen, ds.size(), ds.generated(), limitLabel, keep,
					priceLabel, tabs));
			}
		}
		catch (Exception ex)
		{
			log.warn("Gear Advisor analysis failed", ex);
		}
	}

	/**
	 * Reads GE prices and prayer unlocks on the client thread when they're missing or older than 15 minutes, then runs
	 * the analysis again. A few thousand map lookups: well under a millisecond of client-thread time.
	 */
	private void requestSnapshot(Engine en)
	{
		boolean stale = System.currentTimeMillis() - pricedAt > PRICES_MAX_AGE_MS;
		if ((!stale && unlocksRead) || snapshotQueued)
		{
			return;
		}
		snapshotQueued = true;
		clientThread.invokeLater(() ->
		{
			try
			{
				if (client.getGameState() != GameState.LOGGED_IN)
				{
					return;
				}
				int u = 0;
				u |= client.getVarbitValue(VarbitID.KR_KNIGHTWAVES_STATE) >= KNIGHT_WAVES_DONE ? Combat.PIETY : 0;
				u |= client.getVarbitValue(VarbitID.PRAYER_RIGOUR_UNLOCKED) > 0 ? Combat.RIGOUR : 0;
				u |= client.getVarbitValue(VarbitID.PRAYER_AUGURY_UNLOCKED) > 0 ? Combat.AUGURY : 0;
				u |= client.getVarbitValue(VarbitID.PRAYER_DEADEYE_UNLOCKED) > 0 ? Combat.DEADEYE : 0;
				u |= client.getVarbitValue(VarbitID.PRAYER_MYSTIC_VIGOUR_UNLOCKED) > 0 ? Combat.MYSTIC_VIGOUR : 0;
				unlocks = u;
				questsDone = readQuests(en);
				diariesDone = readDiaries();
				unlocksRead = true;
				if (System.currentTimeMillis() - pricedAt > PRICES_MAX_AGE_MS)
				{
					int[] ids = en.pricedIds();
					int[] gp = new int[ids.length];
					for (int i = 0; i < ids.length; i++)
					{
						gp[i] = (int) Math.min(itemManager.getItemPrice(ids[i]), Integer.MAX_VALUE);
					}
					prices = Prices.of(ids, gp, gp);   // one Wiki price per item: buy and sell alike until Phase 4
					pricedAt = System.currentTimeMillis();
				}
				schedule();
			}
			finally
			{
				snapshotQueued = false;
			}
		});
	}

	/**
	 * Client thread. The dataset's quests you've finished, plus the ones this client can't map to a quest (so they never
	 * show as an unfinished hint).
	 */
	private Set<String> readQuests(Engine en)
	{
		Map<String, Quest> byName = new HashMap<>();
		for (Quest q : Quest.values())
		{
			byName.put(q.getName(), q);
		}
		Set<String> done = new HashSet<>();
		for (String name : en.questNames())
		{
			Quest q = byName.get(name);
			if (q == null || q.getState(client) == QuestState.FINISHED)
			{
				done.add(name);
			}
		}
		return Collections.unmodifiableSet(done);
	}

	/** Each diary's easy, medium, hard and elite "done" varbits, named as the dataset's diary tags name them. */
	private static final Object[][] DIARIES = {
		{"Ardougne", VarbitID.ARDOUGNE_DIARY_EASY_COMPLETE, VarbitID.ARDOUGNE_DIARY_MEDIUM_COMPLETE,
			VarbitID.ARDOUGNE_DIARY_HARD_COMPLETE, VarbitID.ARDOUGNE_DIARY_ELITE_COMPLETE},
		{"Desert", VarbitID.DESERT_DIARY_EASY_COMPLETE, VarbitID.DESERT_DIARY_MEDIUM_COMPLETE,
			VarbitID.DESERT_DIARY_HARD_COMPLETE, VarbitID.DESERT_DIARY_ELITE_COMPLETE},
		{"Falador", VarbitID.FALADOR_DIARY_EASY_COMPLETE, VarbitID.FALADOR_DIARY_MEDIUM_COMPLETE,
			VarbitID.FALADOR_DIARY_HARD_COMPLETE, VarbitID.FALADOR_DIARY_ELITE_COMPLETE},
		{"Fremennik", VarbitID.FREMENNIK_DIARY_EASY_COMPLETE, VarbitID.FREMENNIK_DIARY_MEDIUM_COMPLETE,
			VarbitID.FREMENNIK_DIARY_HARD_COMPLETE, VarbitID.FREMENNIK_DIARY_ELITE_COMPLETE},
		{"Kandarin", VarbitID.KANDARIN_DIARY_EASY_COMPLETE, VarbitID.KANDARIN_DIARY_MEDIUM_COMPLETE,
			VarbitID.KANDARIN_DIARY_HARD_COMPLETE, VarbitID.KANDARIN_DIARY_ELITE_COMPLETE},
		{"Karamja", VarbitID.ATJUN_EASY_DONE, VarbitID.ATJUN_MED_DONE, VarbitID.ATJUN_HARD_DONE,
			VarbitID.KARAMJA_DIARY_ELITE_COMPLETE},
		{"Kourend & Kebos", VarbitID.KOUREND_DIARY_EASY_COMPLETE, VarbitID.KOUREND_DIARY_MEDIUM_COMPLETE,
			VarbitID.KOUREND_DIARY_HARD_COMPLETE, VarbitID.KOUREND_DIARY_ELITE_COMPLETE},
		{"Lumbridge & Draynor", VarbitID.LUMBRIDGE_DIARY_EASY_COMPLETE, VarbitID.LUMBRIDGE_DIARY_MEDIUM_COMPLETE,
			VarbitID.LUMBRIDGE_DIARY_HARD_COMPLETE, VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE},
		{"Morytania", VarbitID.MORYTANIA_DIARY_EASY_COMPLETE, VarbitID.MORYTANIA_DIARY_MEDIUM_COMPLETE,
			VarbitID.MORYTANIA_DIARY_HARD_COMPLETE, VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE},
		{"Varrock", VarbitID.VARROCK_DIARY_EASY_COMPLETE, VarbitID.VARROCK_DIARY_MEDIUM_COMPLETE,
			VarbitID.VARROCK_DIARY_HARD_COMPLETE, VarbitID.VARROCK_DIARY_ELITE_COMPLETE},
		{"Western Provinces", VarbitID.WESTERN_DIARY_EASY_COMPLETE, VarbitID.WESTERN_DIARY_MEDIUM_COMPLETE,
			VarbitID.WESTERN_DIARY_HARD_COMPLETE, VarbitID.WESTERN_DIARY_ELITE_COMPLETE},
		{"Wilderness", VarbitID.WILDERNESS_DIARY_EASY_COMPLETE, VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE,
			VarbitID.WILDERNESS_DIARY_HARD_COMPLETE, VarbitID.WILDERNESS_DIARY_ELITE_COMPLETE},
	};
	private static final String[] TIERS = {"Easy", "Medium", "Hard", "Elite"};

	/** Client thread. The diary tiers this account has done, as "Kourend & Kebos Elite". */
	private Set<String> readDiaries()
	{
		Set<String> done = new HashSet<>();
		for (Object[] d : DIARIES)
		{
			for (int t = 0; t < TIERS.length; t++)
			{
				if (client.getVarbitValue((Integer) d[t + 1]) > 0)
				{
					done.add(d[0] + " " + TIERS[t]);
				}
			}
		}
		return Collections.unmodifiableSet(done);
	}

	/** The live price mode: only when switched on, only while the panel is open, at most every 5 minutes. */
	private void requestLivePrices(Engine en)
	{
		if (!config.precisePrices() || !panelOpen || liveQueued
			|| System.currentTimeMillis() - liveAt < LIVE_PRICES_MAX_AGE_MS)
		{
			return;
		}
		liveQueued = true;
		live.fetch(en.pricedIds(), p ->
		{
			liveQueued = false;
			liveAt = System.currentTimeMillis();   // a failure also waits 5 minutes before trying again
			if (p != null)
			{
				livePrices = p;
				schedule();
			}
			else
			{
				log.debug("Gear Advisor: live prices unavailable; using RuneLite's");
			}
		});
	}

	/** Your keep-list from the settings: exact item names, in the order you added them. */
	private Set<String> keepList()
	{
		Set<String> out = new LinkedHashSet<>();
		for (String s : config.keep().split(","))
		{
			if (!s.trim().isEmpty())
			{
				out.add(s.trim());
			}
		}
		return Collections.unmodifiableSet(out);
	}

	/** The panel's filters: stored (hidden) so they survive a restart; the config change runs the analysis again. */
	private void setFocus(Focus f)
	{
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "focusView", f.view.name());
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "focusTarget", f.target.name());
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "focusMonster", f.monster == null ? "" : f.monster);
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "focusSkill", f.skill == null ? "" : f.skill);
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "focusActivity", f.activity == null ? "" : f.activity);
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "focusType", f.type == null ? "" : f.type);
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "focusTask", f.task);
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "focusWeapon", f.weapon.name());
	}

	private void keep(String name)
	{
		Set<String> k = new LinkedHashSet<>(keepList());
		k.add(name);
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "keep", String.join(", ", k));
	}

	private void unkeep(String name)
	{
		Set<String> k = new LinkedHashSet<>(keepList());
		k.remove(name);
		configManager.setConfiguration(GearAdvisorConfig.GROUP, "keep", String.join(", ", k));
	}

	private AccountType accountType()
	{
		GearAdvisorConfig.AccountMode mode = config.accountMode();
		if (mode == GearAdvisorConfig.AccountMode.AUTO)
		{
			return AccountType.fromVarbit(accountVarbit);
		}
		return AccountType.valueOf(mode.name());
	}

	private static boolean watched(int containerId)
	{
		for (int w : WATCHED)
		{
			if (w == containerId)
			{
				return true;
			}
		}
		return false;
	}
}
