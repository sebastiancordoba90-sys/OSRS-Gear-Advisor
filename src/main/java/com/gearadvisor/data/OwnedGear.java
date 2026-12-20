package com.gearadvisor.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Turns the item ids you own (bank, inventory, worn) into your equippable gear, grouped by slot. Pure: no game access. */
public final class OwnedGear
{
	public static final class Entry
	{
		public final GearItem item;
		public final long quantity;

		Entry(GearItem item, long quantity)
		{
			this.item = item;
			this.quantity = quantity;
		}
	}

	private OwnedGear()
	{
	}

	/**
	 * @param ids already canonical item ids (unnoted, no placeholders); the same id may appear more than once
	 * @param qty quantities, parallel to ids
	 */
	public static Map<Slot, List<Entry>> summarize(Dataset ds, int[] ids, int[] qty)
	{
		Map<Integer, Long> total = new HashMap<>();
		for (int i = 0; i < ids.length; i++)
		{
			if (qty[i] > 0 && ds.get(ids[i]) != null)
			{
				total.merge(ids[i], (long) qty[i], Long::sum);
			}
		}
		Map<Slot, List<Entry>> bySlot = new EnumMap<>(Slot.class);
		total.forEach((id, q) ->
		{
			GearItem item = ds.get(id);
			bySlot.computeIfAbsent(item.slot, s -> new ArrayList<>()).add(new Entry(item, q));
		});
		bySlot.values().forEach(l -> l.sort(Comparator.comparing(e -> e.item.name)));
		return bySlot;
	}
}
