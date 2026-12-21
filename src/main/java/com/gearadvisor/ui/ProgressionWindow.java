package com.gearadvisor.ui;

import com.gearadvisor.engine.Progression;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.function.IntConsumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.util.LinkBrowser;

/**
 * A slot's whole progression in a window of its own, laid out as a path from the weakest step to the best in slot:
 * a rail down the left with a dot per step (grey: behind you, gold: where you are, green: ahead), the step's items
 * beside it. Clicking an item you own finds it in the bank; any other opens its Wiki page. One window, reused.
 */
final class ProgressionWindow extends JDialog
{
	private static final int W = 380, H = 600, TEXT_W = W - 120;
	private static final Color BEHIND = new Color(0x707070), HERE = new Color(0xffd23c), AHEAD = Look.GAIN;

	private final ItemManager items;
	private final IntConsumer find;
	private final JPanel content = Look.column(ColorScheme.DARK_GRAY_COLOR);
	private final JScrollPane scroll;

	ProgressionWindow(Window owner, ItemManager items, IntConsumer find)
	{
		super(owner, "Gear progression", ModalityType.MODELESS);
		this.items = items;
		this.find = find;
		content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		JPanel holder = new JPanel(new BorderLayout());
		holder.setBackground(ColorScheme.DARK_GRAY_COLOR);
		holder.add(content, BorderLayout.NORTH);
		scroll = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
			ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.getVerticalScrollBar().setUnitIncrement(16);
		scroll.setBorder(null);
		setContentPane(scroll);
		setSize(W, H);
		setDefaultCloseOperation(HIDE_ON_CLOSE);
	}

	/** Shows the tree, next to the client's sidebar the first time, and scrolls to where you are. */
	void show(Progression p)
	{
		setTitle(p.style + " · " + p.slot + " progression");
		content.removeAll();
		content.add(Look.bold(p.style + " · " + p.slot, Color.WHITE));
		content.add(Look.text(Look.escape(p.basis), W - 40, Look.MUTED, true));
		if (p.note != null)
		{
			content.add(Look.gap(4));
			content.add(Look.text(Look.escape(p.note), W - 40, Look.MAYBE, true));
		}
		content.add(Look.text("Click an item you own to find it in the bank; any other opens its Wiki page.", W - 40,
			Look.MUTED, true));
		content.add(Look.gap(8));
		if (p.earlier > 0)
		{
			content.add(Look.text("… " + p.earlier + (p.earlier == 1 ? " earlier step" : " earlier steps")
				+ " you're past", W - 40, BEHIND, true));
			content.add(Look.gap(4));
		}
		if (p.here < 0 && !p.steps.isEmpty())
		{
			content.add(Look.text("<b>You:</b> nothing from this path in the slot yet", W - 40, HERE, true));
			content.add(Look.gap(4));
		}
		JComponent hereRow = null;
		for (int i = 0; i < p.steps.size(); i++)
		{
			Color c = p.here < 0 ? AHEAD : i < p.here ? BEHIND : i == p.here ? HERE : AHEAD;
			JComponent row = step(p.steps.get(i), c, i == p.here, i == p.steps.size() - 1);
			content.add(row);
			if (i == p.here)
			{
				hereRow = row;
			}
		}
		if (p.steps.isEmpty())
		{
			content.add(Look.text("Nothing to show for this slot.", W - 40, Look.MUTED, true));
		}
		content.revalidate();
		content.repaint();
		if (!isVisible())
		{
			Window o = getOwner();
			if (o != null)
			{
				setLocation(Math.max(0, o.getX() + o.getWidth() - 260 - W), o.getY() + 60);
			}
			setVisible(true);
		}
		toFront();
		JComponent target = hereRow;
		SwingUtilities.invokeLater(() ->
		{
			if (target != null)
			{
				Rectangle r = SwingUtilities.convertRectangle(target.getParent(), target.getBounds(),
					(Component) scroll.getViewport().getView());
				r.y = Math.max(0, r.y - 60);
				r.height = scroll.getViewport().getHeight();
				((JComponent) scroll.getViewport().getView()).scrollRectToVisible(r);
			}
			else
			{
				scroll.getVerticalScrollBar().setValue(0);
			}
		});
	}

	/** One step: its dot on the rail, its label, its items. */
	private JComponent step(Progression.Step s, Color c, boolean here, boolean last)
	{
		JPanel row = new JPanel(new BorderLayout(6, 0));
		row.setOpaque(false);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.add(new Rail(c, here, last), BorderLayout.WEST);
		JPanel body = Look.column(null);
		body.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
		body.add(Look.text("<b>" + Look.escape(s.label) + "</b>" + (here ? " · <font color='" + Look.hex(HERE)
			+ "'>you are here</font>" : ""), TEXT_W + 40, c == BEHIND ? BEHIND : Color.WHITE, true));
		body.add(Look.gap(3));
		for (Progression.Node n : s.nodes)
		{
			body.add(node(n));
			body.add(Look.gap(3));
		}
		if (s.more > 0)
		{
			body.add(Look.text("+ " + s.more + " more like these", TEXT_W, Look.MUTED, true));
		}
		row.add(body, BorderLayout.CENTER);
		return Look.fit(row);
	}

	private JComponent node(Progression.Node n)
	{
		JPanel card = Look.card(n.worn ? HERE : n.owned ? Look.OK : n.needs != null ? Look.NO : null);
		card.add(Look.icon(items, n.item.id), BorderLayout.WEST);
		StringBuilder t = new StringBuilder("<b>").append(Look.escape(n.item.name)).append("</b>");
		if (n.worn)
		{
			t.append(" <font color='").append(Look.hex(HERE)).append("'>✓ using</font>");
		}
		else if (n.owned)
		{
			t.append(" <font color='").append(Look.hex(Look.OK)).append("'>✓ owned</font>");
		}
		t.append("<br>");
		if (!Double.isNaN(n.gain) && !n.worn && Math.abs(n.gain) >= 0.0005)
		{
			t.append("<font color='").append(Look.hex(n.gain > 0 ? Look.GAIN : Look.NO)).append("'>")
				.append(String.format("%+.1f%% DPS", n.gain * 100)).append("</font> · ");
		}
		t.append(Look.escape(n.owned ? (n.worn ? "In your setup" : "You have it") : n.cost));
		if (n.needs != null)
		{
			t.append("<br><font color='").append(Look.hex(Look.NO)).append("'>Needs ").append(Look.escape(n.needs))
				.append("</font>");
		}
		card.add(Look.text(t.toString(), TEXT_W, Look.TEXT, true), BorderLayout.CENTER);
		card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		card.setToolTipText(n.owned ? "Find it in your bank" : "Open its Wiki page");
		card.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (n.owned)
				{
					find.accept(n.item.id);
				}
				else
				{
					LinkBrowser.browse("https://oldschool.runescape.wiki/w/"
						+ URLEncoder.encode(n.item.page().replace(' ', '_'), StandardCharsets.UTF_8));
				}
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				card.setBackground(Look.CARD_HOVER);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				card.setBackground(Look.CARD);
			}
		});
		return Look.fit(card);
	}

	/** The path's rail beside a step: a line down to the next step and this step's dot. */
	private static final class Rail extends JComponent
	{
		private final Color color;
		private final boolean here, last;

		Rail(Color color, boolean here, boolean last)
		{
			this.color = color;
			this.here = here;
			this.last = last;
			setPreferredSize(new Dimension(18, 10));
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			int x = 9, dot = here ? 12 : 9;
			if (!last)
			{
				g2.setColor(BEHIND);
				g2.setStroke(new BasicStroke(2));
				g2.drawLine(x, 8, x, getHeight());
			}
			g2.setColor(color);
			g2.fillOval(x - dot / 2, 7 - dot / 2 + 1, dot, dot);
			if (here)
			{
				g2.setColor(Color.WHITE);
				g2.setStroke(new BasicStroke(1.5f));
				g2.drawOval(x - dot / 2, 7 - dot / 2 + 1, dot, dot);
			}
			g2.dispose();
		}
	}
}
