package com.gearadvisor;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.Skills;
import com.gearadvisor.engine.AccountType;
import com.gearadvisor.engine.Analysis;
import com.gearadvisor.engine.Engine;
import com.gearadvisor.engine.PlayerState;
import com.gearadvisor.ui.GearPanel;
import com.gearadvisor.ui.Icons;
import com.google.inject.Provides;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gear Advisor: tags the gear you own by progression tier and flags items made redundant by better ones you own (later
 * phases add upgrade paths with their buy/sell chain). It only reads game state: no clicking, no automation. Work
 * happens off the client thread, debounced, and only when your items, levels or settings change.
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

	@Inject private ItemManager itemManager;
	@Inject private ClientToolbar clientToolbar;
	@Inject private ScheduledExecutorService executor;
	@Inject private GearAdvisorConfig config;

	/** Latest contents per watched container: {canonical ids, quantities}. */
	private final Map<Integer, int[][]> containers = new ConcurrentHashMap<>();
	/** Real levels in Skills.NAMES order, written on the client thread as StatChanged events arrive. */
	private final int[] levels = new int[Skills.NAMES.length];
	private volatile boolean levelsSeen;
	private volatile int accountVarbit = -1;
	private volatile Engine engine;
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
		panel = new GearPanel();
		nav = NavigationButton.builder().tooltip("Gear Advisor").icon(Icons.nav()).priority(7).panel(panel).build();
		clientToolbar.addNavigation(nav);
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(nav);
		synchronized (this)
		{
			if (pending != null)
			{
				pending.cancel(false);
			}
		}
		forgetAccount();
		engine = null;   // let the dataset be collected while the plugin is off
		panel = null;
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
		Item[] items = e.getItemContainer().getItems();
		int[] ids = new int[items.length];
		int[] qty = new int[items.length];
		int n = 0;
		for (Item it : items)
		{
			if (it.getId() < 0 || it.getQuantity() <= 0)   // empty slots and bank placeholders
			{
				continue;
			}
			ids[n] = itemManager.canonicalize(it.getId());  // client thread: unnotes and resolves placeholders
			qty[n++] = it.getQuantity();
		}
		containers.put(id, new int[][]{Arrays.copyOf(ids, n), Arrays.copyOf(qty, n)});
		schedule();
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
			AccountType account = accountType();
			PlayerState player = levelsSeen ? new PlayerState(account, levels.clone()) : PlayerState.unknown(account);
			Analysis result = en.analyse(player, ids, qty, Collections.emptySet());
			boolean bankSeen = containers.containsKey(InventoryID.BANK) || !account.hasBank();
			Dataset ds = en.dataset();
			GearPanel p = panel;
			if (p != null)
			{
				SwingUtilities.invokeLater(() -> p.show(result, bankSeen, ds.size(), ds.generated()));
			}
		}
		catch (Exception ex)
		{
			log.warn("Gear Advisor analysis failed", ex);
		}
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
