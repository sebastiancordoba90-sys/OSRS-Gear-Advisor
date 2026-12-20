package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.Source;
import com.gearadvisor.engine.Upgrade.Kind;
import com.gearadvisor.engine.Upgrade.Step;
import java.util.ArrayList;
import java.util.List;

/**
 * What getting rid of an item brings in, the way a player would do it:
 * <ul>
 * <li>Mains sell anything tradeable on the GE (after tax). An untradeable item that can be dismantled (a faceguard, an
 * ornament kit, a godsword) is dismantled and its tradeable parts sold. Other untradeables are alched.</li>
 * <li>Ironmen dismantle what can be (the parts come back), else alch.</li>
 * </ul>
 */
final class Worth
{
	private Worth()
	{
	}

	static Step of(GearItem r, long quantity, Prices prices, boolean iron)
	{
		int qty = (int) Math.min(Math.max(quantity, 1), Integer.MAX_VALUE);
		String name = times(qty, r.name);
		if (!iron && r.tradeable)
		{
			int sell = prices.sell(r.id);
			if (sell > 0)
			{
				long net = sell - Prices.tax(sell);
				return new Step(Kind.SELL, name + " (GE, after tax" + (prices.slowToSell(r.id, qty) ? ", slow to sell" : "")
					+ ")", net * qty, 0, r.id);
			}
			return new Step(Kind.SELL, name + " (GE; no price yet)", 0, 0, r.id);
		}
		Source recipe = r.dismantles ? recipe(r) : null;
		if (recipe != null)
		{
			List<String> parts = new ArrayList<>();
			long gp = 0;
			for (int i = 0; i < recipe.materials.length; i++)
			{
				parts.add(recipe.materials[i]);
				int each = !iron && recipe.materialIds[i] > 0 ? prices.sell(recipe.materialIds[i]) : 0;
				if (each > 0)
				{
					gp += (long) (each - Prices.tax(each)) * recipe.quantities[i];
				}
			}
			String into = String.join(" + ", parts);
			if (iron)
			{
				return new Step(Kind.DISMANTLE, name + " (back into " + into + ")", 0, 0, r.id);
			}
			if (gp > 0)
			{
				return new Step(Kind.DISMANTLE, name + " and sell the " + into + " (GE, after tax)", gp * qty, 0, r.id);
			}
		}
		if (r.alch > 0)
		{
			return new Step(Kind.ALCH, name, (long) r.alch * qty, 0, r.id);
		}
		return new Step(Kind.DROP, name + (r.tradeable ? "" : " (untradeable: drop or store)"), 0, 0, r.id);
	}

	/** The recipe a Dismantle option reverses: the item's first one. */
	private static Source recipe(GearItem g)
	{
		for (Source s : g.sources)
		{
			if (s.type == Source.Type.MAKE && s.materials.length > 0)
			{
				return s;
			}
		}
		return null;
	}

	static String times(int qty, String name)
	{
		return qty > 1 ? qty + " × " + name : name;
	}
}
