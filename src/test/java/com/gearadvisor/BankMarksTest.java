package com.gearadvisor;

import com.gearadvisor.data.Dataset;
import com.gearadvisor.data.GearItem;
import com.gearadvisor.engine.AccountType;
import com.gearadvisor.engine.Analysis;
import com.gearadvisor.engine.Engine;
import com.gearadvisor.engine.PlayerState;
import com.gearadvisor.ui.BankMarks;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** What the bank overlay would draw for a small bank. */
public class BankMarksTest
{
	@Test
	public void tiersAndSaleMarksFollowTheAnalysis() throws IOException
	{
		Dataset ds = Dataset.loadBundled();
		Engine en = new Engine(ds);
		int whip = id(ds, "Abyssal whip"), scim = id(ds, "Rune scimitar");
		int[] lv = new int[24];
		Arrays.fill(lv, 75);
		Analysis a = en.analyse(new PlayerState(AccountType.MAIN, lv), new int[]{whip, scim}, new int[]{1, 1},
			Collections.emptySet());
		BankMarks m = BankMarks.of(a);
		assertEquals(2, m.size());
		assertTrue("the scimitar is beaten by the whip", m.sell(scim));
		assertFalse(m.sell(whip));
		char whipTier = m.letter(whip);
		assertTrue("whip tier letter: " + whipTier, "EMLX".indexOf(whipTier) >= 0);
		assertEquals("not owned: no mark", 0, m.letter(4587));
		assertFalse(BankMarks.NONE.sell(whip));
	}

	private static int id(Dataset ds, String name)
	{
		for (int i = 0; i < ds.size(); i++)
		{
			GearItem g = ds.at(i);
			if (g.name.equals(name) && g.page().equals(name))
			{
				return g.id;
			}
		}
		throw new AssertionError(name);
	}
}
