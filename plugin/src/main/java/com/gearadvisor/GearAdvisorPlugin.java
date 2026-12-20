package com.gearadvisor;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.OwnedGear;
import com.gearadvisor.ui.GearPanel;
import com.gearadvisor.ui.Icons;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Item;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gear Advisor: recognises the gear you own and (in later phases) tags its progression tier, suggests upgrades with
 * their full buy/sell chain, and flags items made redundant by better ones. It only reads game state: no clicking, no
 * automation. Work happens off the client thread, debounced, and only when your items change.
 */
@PluginDescriptor(
	name = "Gear Advisor",
	description = "Tags the gear you own by progression and suggests upgrades and sales",
	tags = {"gear", "bank", "upgrade", "progression", "bis"}
)
public class GearAdvisorPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(GearAdvisorPlugin.class);
	private static final long DEBOUNCE_MS = 600;
	private static final int[] WATCHED = {InventoryID.BANK, InventoryID.INV, InventoryID.WORN};

	@Inject private ItemManager itemManager;
	@Inject private ClientToolbar clientToolbar;
	@Inject private ScheduledExecutorService executor;

	/** Latest contents per watched container: {canonical ids, quantities}. */
	private final Map<Integer, int[][]> containers = new ConcurrentHashMap<>();
	private volatile Dataset dataset;
	private ScheduledFuture<?> pending;
	private GearPanel panel;
	private NavigationButton nav;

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
		containers.clear();
		dataset = null;   // let the dataset be collected while the plugin is off
		panel = null;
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
		containers.put(id, new int[][]{java.util.Arrays.copyOf(ids, n), java.util.Arrays.copyOf(qty, n)});
		schedule();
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
			Dataset ds = dataset;
			if (ds == null)
			{
				long t0 = System.nanoTime();
				ds = dataset = Dataset.loadBundled();
				log.debug("Gear Advisor dataset: {} items in {} ms", ds.size(), (System.nanoTime() - t0) / 1_000_000);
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
			var gear = OwnedGear.summarize(ds, ids, qty);
			boolean bankSeen = containers.containsKey(InventoryID.BANK);
			Dataset shown = ds;
			GearPanel p = panel;
			if (p != null)
			{
				SwingUtilities.invokeLater(() -> p.show(gear, bankSeen, shown.size(), shown.generated()));
			}
		}
		catch (Exception ex)
		{
			log.warn("Gear Advisor analysis failed", ex);
		}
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
