package com.gearadvisor;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.events.GameTick;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Developer tool, never shipped: with -Dgearadvisor.snapshot=FILE, saves what Gear Advisor has read of the account
 * (bank, worn, inventory, levels, prayers, quests, diaries) to FILE once the bank has been opened, so the Wiki sweep
 * (WikiSweepTest) can run the engine on a real account. It reads the plugin's own fields; nothing else.
 */
@PluginDescriptor(name = "Gear Advisor bank snapshot (dev)", hidden = true)
public class BankSnapshotPlugin extends Plugin
{
	private static final Logger log = LoggerFactory.getLogger(BankSnapshotPlugin.class);
	static final String PROPERTY = "gearadvisor.snapshot";
	private static final int BANK = InventoryID.BANK;

	@Inject
	private PluginManager plugins;

	private int ticks;
	private String last;

	@Subscribe
	public void onGameTick(GameTick e)
	{
		String file = System.getProperty(PROPERTY);
		if (file == null || ++ticks % 10 != 0)
		{
			return;
		}
		try
		{
			GearAdvisorPlugin p = null;
			for (Plugin pl : plugins.getPlugins())
			{
				if (pl instanceof GearAdvisorPlugin)
				{
					p = (GearAdvisorPlugin) pl;
				}
			}
			if (p == null)
			{
				return;
			}
			@SuppressWarnings("unchecked")
			Map<Integer, int[][]> containers = (Map<Integer, int[][]>) get(p, "containers");
			Collection<?> quests = (Collection<?>) get(p, "questsDone");
			if (!containers.containsKey(BANK) || quests == null || !(boolean) get(p, "levelsSeen"))
			{
				return;
			}
			Method acct = GearAdvisorPlugin.class.getDeclaredMethod("accountType");
			acct.setAccessible(true);
			StringBuilder j = new StringBuilder("{\n\"account\": \"").append(acct.invoke(p)).append("\",\n");
			j.append("\"levels\": ").append(java.util.Arrays.toString((int[]) get(p, "levels"))).append(",\n");
			j.append("\"unlocks\": ").append(get(p, "unlocks")).append(",\n");
			j.append("\"quests\": ").append(strings(quests)).append(",\n");
			j.append("\"diaries\": ").append(strings((Collection<?>) get(p, "diariesDone"))).append(",\n");
			j.append("\"containers\": {");
			boolean first = true;
			for (Map.Entry<Integer, int[][]> c : containers.entrySet())
			{
				j.append(first ? "\n" : ",\n").append("  \"").append(c.getKey()).append("\": [");
				int[][] v = c.getValue();
				for (int i = 0; i < v[0].length; i++)
				{
					j.append(i == 0 ? "" : ",").append('[').append(v[0][i]).append(',').append(v[1][i]).append(']');
				}
				j.append(']');
				first = false;
			}
			j.append("\n}\n}\n");
			String json = j.toString();
			if (!json.equals(last))
			{
				Path out = Paths.get(file);
				Files.createDirectories(out.toAbsolutePath().getParent());
				Files.write(out, json.getBytes(StandardCharsets.UTF_8));
				last = json;
				log.info("Gear Advisor snapshot written ({} containers)", containers.size());
			}
		}
		catch (ReflectiveOperationException | IOException | RuntimeException ex)
		{
			log.warn("Gear Advisor snapshot failed", ex);
		}
	}

	private static Object get(Object o, String name) throws ReflectiveOperationException
	{
		Field f = GearAdvisorPlugin.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	private static String strings(Collection<?> c)
	{
		if (c == null)
		{
			return "null";
		}
		StringBuilder b = new StringBuilder("[");
		for (Object o : c)
		{
			b.append(b.length() > 1 ? "," : "").append('"').append(o.toString().replace("\"", "\\\"")).append('"');
		}
		return b.append(']').toString();
	}
}
