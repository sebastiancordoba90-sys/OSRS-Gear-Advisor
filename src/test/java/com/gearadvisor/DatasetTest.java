package com.gearadvisor;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Ladder;
import com.gearadvisor.data.Monster;
import com.gearadvisor.data.Skills;
import com.gearadvisor.data.Source;
import com.gearadvisor.data.Slot;
import com.gearadvisor.engine.Engine;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class DatasetTest
{
	static Dataset parse(String json) throws IOException
	{
		return Dataset.read(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
	}

	@Test
	public void readsTheContractFields() throws IOException
	{
		Dataset ds = parse("{\"version\":5,\"generated\":\"2026-12-19\",\"future\":{\"x\":1},\"items\":["
			+ "{\"id\":4151,\"name\":\"Abyssal whip\",\"page\":\"Abyssal whip\",\"slot\":\"weapon\",\"atk\":[0,82,0,0,0],"
			+ "\"def\":[0,0,0,0,0],\"str\":82,\"rstr\":0,\"mdmg\":0.0,\"prayer\":0,\"speed\":4,\"range\":1,"
			+ "\"style\":\"Whip\",\"tradeable\":true,\"members\":true,\"buyLimit\":70,\"newField\":[1,2]},"
			+ "{\"id\":11978,\"name\":\"Amulet of glory(6)\",\"page\":\"Amulet of glory\",\"slot\":\"neck\","
			+ "\"atk\":[10,10,10,10,10],\"def\":[3,3,3,3,3],\"str\":6,\"rstr\":0,\"mdmg\":0.0,\"prayer\":3,"
			+ "\"tradeable\":true,\"members\":true}]}");
		assertEquals(2, ds.size());
		assertEquals("2026-12-19", ds.generated());
		GearItem whip = ds.get(4151);
		assertEquals(Slot.WEAPON, whip.slot);
		assertEquals(82, whip.atk[GearItem.SLASH]);
		assertEquals(4, whip.speed);
		assertEquals("Abyssal whip", whip.page());
		assertEquals("Amulet of glory", ds.get(11978).page());
		assertNull(ds.get(1));
	}

	@Test
	public void readsRequirementsSourcesTagsAndLadders() throws IOException
	{
		Dataset ds = parse("{\"version\":5,\"items\":["
			+ "{\"id\":4151,\"name\":\"Abyssal whip\",\"slot\":\"weapon\",\"atk\":[0,82,0,0,0],\"def\":[0,0,0,0,0],"
			+ "\"str\":82,\"rstr\":0,\"mdmg\":0.0,\"prayer\":0,\"tradeable\":true,\"members\":true,"
			+ "\"req\":{\"Attack\":70,\"Sorcery\":50},\"quests\":[\"Ghosts Ahoy\"],\"tags\":[\"special\"],"
			+ "\"src\":[{\"t\":\"shop\",\"from\":\"Shop A\",\"gp\":120000,\"cur\":\"Coins\"},"
			+ "{\"t\":\"make\",\"mats\":[{\"n\":\"Whip part\",\"q\":2}],\"skills\":{\"Crafting\":80}},"
			+ "{\"t\":\"drop\",\"from\":\"Abyssal demon\",\"p\":0.001953125,\"lvl\":124},"
			+ "{\"t\":\"raffle\",\"from\":\"Somewhere\"}]}],"
			+ "\"ladders\":[{\"key\":\"melee/weapon\",\"pages\":[\"Rune scimitar\",\"Abyssal whip\"],\"tier\":[\"early\",null]}]}");
		GearItem whip = ds.get(4151);
		assertEquals(70, whip.requiredLevel(Skills.index("Attack")));
		assertEquals(0, whip.requiredLevel(Skills.index("Defence")));
		assertEquals(1, whip.reqSkills.length);             // an unknown skill is skipped
		assertEquals("Ghosts Ahoy", whip.quests[0]);
		assertTrue(whip.hasTag("special"));
		assertEquals(3, whip.sources.length);               // an unknown source type is skipped
		assertEquals(Source.Type.SHOP, whip.sources[0].type);
		assertEquals(120000, whip.sources[0].price);
		assertEquals("Whip part", whip.sources[1].materials[0]);
		assertEquals(2, whip.sources[1].quantities[0]);
		assertEquals(80, whip.sources[1].levels[0]);
		assertEquals(1f / 512, whip.sources[2].chance, 1e-9);
		Ladder melee = ds.ladder("melee/weapon");
		assertEquals(1, melee.indexOf("Abyssal whip"));
		assertEquals("early", melee.tier(0));
		assertNull(melee.tier(1));
	}

	@Test
	public void readsMonsterFocusStylesAndTheDismantleFlag() throws IOException
	{
		Dataset ds = parse("{\"version\":5,\"items\":["
			+ "{\"id\":24271,\"name\":\"Neitiznot faceguard\",\"slot\":\"head\",\"atk\":[0,0,0,0,0],"
			+ "\"def\":[0,0,0,0,0],\"str\":6,\"rstr\":0,\"mdmg\":0.0,\"prayer\":3,\"tradeable\":false,"
			+ "\"members\":true,\"dis\":true}],\"monsters\":["
			+ "{\"name\":\"Zulrah\",\"cb\":725,\"hp\":500,\"lvl\":[300,300],\"def\":[0,0,0,0,0,0,0],"
			+ "\"focus\":[\"Bossing\",\"Future\"],\"styles\":[\"ranged\",\"magic\"]},"
			+ "{\"name\":\"Hill Giant\",\"cb\":28,\"hp\":35,\"lvl\":[26,1],\"def\":[0,0,0,0,0,0,0],"
			+ "\"ref\":true,\"focus\":[\"General\"]},"
			+ "{\"name\":\"Cow\",\"cb\":2,\"hp\":8,\"lvl\":[1,1],\"def\":[0,0,0,0,0,0,0]}]}");
		assertTrue(ds.get(24271).dismantles);
		Monster z = ds.monster("Zulrah");
		assertEquals(Monster.BOSSING, z.focus);   // an unknown focus is ignored
		assertTrue(z.boss());
		assertFalse(z.hitBy(Monster.HIT_MELEE));
		assertTrue(z.hitBy(Monster.HIT_RANGED));
		Monster giant = ds.monster("Hill Giant");
		assertFalse(giant.boss());
		assertTrue(giant.hitBy(Monster.HIT_MELEE));
		assertEquals(2, ds.focusMonsters().size());   // the cow stands for no content
		assertEquals(1, ds.referenceMonsters().size());
	}

	@Test(expected = IOException.class)
	public void refusesAnotherVersion() throws IOException
	{
		parse("{\"version\":99,\"items\":[]}");
	}

	/** The real bundled dataset: present, sane, and quick to load (the footprint budget in docs/PLAN.md). */
	@Test
	public void bundledDatasetLoadsFastAndSmall() throws IOException
	{
		Dataset.loadBundled();   // warm up class loading so the timing measures the read itself
		Runtime rt = Runtime.getRuntime();
		System.gc();
		long before = rt.totalMemory() - rt.freeMemory();
		long t0 = System.nanoTime();
		Dataset ds = Dataset.loadBundled();
		long ms = (System.nanoTime() - t0) / 1_000_000;
		Engine engine = new Engine(ds);   // what the plugin holds: the dataset plus the engine indexes
		long engineMs = (System.nanoTime() - t0) / 1_000_000 - ms;
		System.gc();
		long kib = (rt.totalMemory() - rt.freeMemory() - before) / 1024;
		System.out.println("Bundled dataset: " + engine.dataset().size() + " items, load " + ms + " ms + engine "
			+ engineMs + " ms, ~" + kib + " KiB retained");

		assertTrue("too few items: " + ds.size(), ds.size() > 3000);
		GearItem whip = ds.get(4151);
		assertNotNull(whip);
		assertEquals(Slot.WEAPON, whip.slot);
		assertEquals(82, whip.atk[GearItem.SLASH]);
		assertTrue(whip.tradeable);
		assertFalse(ds.get(7462).tradeable);   // Barrows gloves
		assertEquals(70, whip.requiredLevel(Skills.index("Attack")));
		assertTrue(whip.sources.length > 0);
		Ladder melee = ds.ladder("melee/weapon");
		assertNotNull(melee);
		assertTrue(melee.indexOf("Abyssal whip") > melee.indexOf("Rune scimitar"));
		assertNotNull(ds.ladder("skill:Mining/pickaxe"));
		assertTrue("load took " + ms + " ms", ms < 1000);
		assertTrue("dataset and engine heap " + kib + " KiB is over the 8 MB budget", kib < 8 * 1024);
	}
}
