package com.gearadvisor;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Slot;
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
		Dataset ds = parse("{\"version\":1,\"generated\":\"2026-12-19\",\"future\":{\"x\":1},\"items\":["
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
		System.gc();
		long kib = (rt.totalMemory() - rt.freeMemory() - before) / 1024;
		System.out.println("Bundled dataset: " + ds.size() + " items, load " + ms + " ms, ~" + kib + " KiB retained");

		assertTrue("too few items: " + ds.size(), ds.size() > 3000);
		GearItem whip = ds.get(4151);
		assertNotNull(whip);
		assertEquals(Slot.WEAPON, whip.slot);
		assertEquals(82, whip.atk[GearItem.SLASH]);
		assertTrue(whip.tradeable);
		assertFalse(ds.get(7462).tradeable);   // Barrows gloves
		assertTrue("load took " + ms + " ms", ms < 1000);
	}
}
