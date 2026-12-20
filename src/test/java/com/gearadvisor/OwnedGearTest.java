package com.gearadvisor;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.OwnedGear;
import com.gearadvisor.data.Slot;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import org.junit.Test;

public class OwnedGearTest
{
	private static final String ITEM = "{\"id\":%d,\"name\":\"%s\",\"slot\":\"%s\",\"atk\":[0,0,0,0,0],"
		+ "\"def\":[0,0,0,0,0],\"str\":0,\"rstr\":0,\"mdmg\":0.0,\"prayer\":0,\"tradeable\":true,\"members\":true}";

	@Test
	public void groupsBySlotMergesDuplicatesAndIgnoresNonGear() throws IOException
	{
		Dataset ds = DatasetTest.parse("{\"version\":2,\"items\":["
			+ String.format(ITEM, 4151, "Abyssal whip", "weapon") + ","
			+ String.format(ITEM, 1333, "Rune scimitar", "weapon") + ","
			+ String.format(ITEM, 892, "Rune arrow", "ammo") + "]}");
		// whip in bank and worn, arrows in two stacks, a lobster (not gear), a zero-quantity entry
		int[] ids = {4151, 892, 379, 4151, 892, 1333, 1333};
		int[] qty = {1, 500, 20, 1, 250, 1, 0};
		Map<Slot, List<OwnedGear.Entry>> gear = OwnedGear.summarize(ds, ids, qty);

		List<OwnedGear.Entry> weapons = gear.get(Slot.WEAPON);
		assertEquals(2, weapons.size());
		assertEquals("Abyssal whip", weapons.get(0).item.name);   // sorted by name
		assertEquals(2, weapons.get(0).quantity);
		assertEquals(750, gear.get(Slot.AMMO).get(0).quantity);
		assertFalse(gear.containsKey(Slot.OTHER));
	}
}
