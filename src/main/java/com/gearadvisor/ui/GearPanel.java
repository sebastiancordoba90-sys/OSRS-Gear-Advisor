package com.gearadvisor.ui;

import com.gearadvisor.data.GearItem;
import com.gearadvisor.data.OwnedGear;
import com.gearadvisor.data.Slot;
import java.awt.Font;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

/** The side panel. For now it lists the gear you own by slot; tiers, upgrades and sales come in later phases. */
public final class GearPanel extends PluginPanel
{
	private final JLabel status = new JLabel("Open your bank to scan your gear.");
	private final JPanel list = new JPanel();

	public GearPanel()
	{
		setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
		status.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
		list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
		list.setBackground(ColorScheme.DARK_GRAY_COLOR);
		add(status);
		add(list);
	}

	/** Call on the Swing thread. */
	public void show(Map<Slot, List<OwnedGear.Entry>> gear, boolean bankSeen, int datasetSize, String generated)
	{
		int count = gear.values().stream().mapToInt(List::size).sum();
		status.setText("<html>" + count + " gear items found" + (bankSeen ? "" : " (open your bank to include it)")
			+ "<br><font color='#9a9a9a'>Wiki data " + generated + " · " + datasetSize + " items known</font></html>");
		list.removeAll();
		gear.forEach((slot, entries) ->
		{
			JLabel header = new JLabel(slot.label() + " (" + entries.size() + ")");
			header.setFont(header.getFont().deriveFont(Font.BOLD));
			header.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0));
			list.add(header);
			for (OwnedGear.Entry e : entries)
			{
				JLabel row = new JLabel(e.item.name + (e.quantity > 1 ? "  ×" + e.quantity : ""));
				row.setToolTipText(tooltip(e.item));
				list.add(row);
			}
		});
		list.revalidate();
		list.repaint();
	}

	private static String tooltip(GearItem i)
	{
		return "<html>Attack " + join(i.atk) + "<br>Defence " + join(i.def) + "<br>Str " + i.str + " · Ranged str "
			+ i.rstr + " · Magic dmg " + i.mdmg + "% · Prayer " + i.prayer
			+ (i.tradeable ? "<br>Tradeable" : "<br>Untradeable") + "</html>";
	}

	private static String join(short[] v)
	{
		return v[0] + " / " + v[1] + " / " + v[2] + " / " + v[3] + " / " + v[4];
	}
}
