package com.gearadvisor.engine;

import com.gearadvisor.data.GearItem;

/** How to get rid of a redundant item, which depends on the account mode and whether the item trades. */
public enum Disposal
{
	SELL_GE("Sell on the Grand Exchange"),
	DISMANTLE_SELL("Dismantle it and sell the parts on the Grand Exchange"),
	DISMANTLE("Dismantle it to get the parts back"),
	ALCH_OR_SHOP("High alch it or sell it to a shop"),
	GIVE_TO_GROUP("Put it in group storage, alch it or sell it to a shop"),
	DROP_OR_STORE("Untradeable: drop it or store it in your POH");

	public final String label;

	Disposal(String label)
	{
		this.label = label;
	}

	static Disposal of(GearItem item, AccountType account)
	{
		if (!item.tradeable)
		{
			return !item.dismantles ? DROP_OR_STORE : account.ironman() ? DISMANTLE : DISMANTLE_SELL;
		}
		if (!account.ironman())
		{
			return SELL_GE;
		}
		return account.group() ? GIVE_TO_GROUP : ALCH_OR_SHOP;
	}
}
