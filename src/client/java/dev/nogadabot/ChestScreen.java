package dev.nogadabot;

import dev.nogadabot.core.P;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** 상자 화면: 종류를 누르고 나서 상자를 우클릭하면 그 종류 상자가 됨 */
public class ChestScreen extends Screen {
	private static final int W = 260;
	private static final int H = 142;
	private static final int DARK = 0xFF404040;

	private final Screen parent;
	private final String dimension = Bot.INSTANCE.dimension();
	/** 화면을 열 때 바라보던, 아직 지정 안 한 상자 */
	private P looking;
	private int left;
	private int top;

	ChestScreen(Screen parent) {
		super(Component.literal("상자"));
		this.parent = parent;
		Minecraft mc = Minecraft.getInstance();
		Shelves.clean(mc.level, dimension);
		if (mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) {
			P at = new P(h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ());
			if (Commands.storage(at) && Shelves.known(mc.level, dimension, at) == null) looking = at;
		}
	}

	private int cellX(int i) {
		return left + 11 + i % 3 * 80;
	}

	private int cellY(int i) {
		return top + 20 + i / 3 * 22;
	}

	private void button(String text, String tip, int x, int y, int w, boolean active, Runnable action) {
		Button b = Button.builder(Component.literal(text), p -> action.run()).pos(x, y).size(w, 20).build();
		if (tip != null) b.setTooltip(Tooltip.create(Component.literal(tip)));
		b.active = active;
		addRenderableWidget(b);
	}

	@Override
	protected void init() {
		Picker.stop();
		left = (width - W) / 2;
		top = Math.max(0, (height - H) / 2);
		for (Shelf s : Shelf.values()) {
			button(s.label, "누르고 나서 " + s.label + " 상자로 쓸 상자들을 우클릭하세요. (" + s.examples + ")", cellX(s.ordinal()), cellY(s.ordinal()), 78, true, () -> {
				minecraft.gui.setScreen(null);
				Picker.start(s);
			});
		}
		boolean any = !Shelves.chests(dimension).isEmpty();
		button("상자에 넣기", any ? "캔 것들을 지금 종류에 맞는 상자에 넣어요. 도구와 음식은 그대로 둬요." : "먼저 위에서 상자를 지정해 주세요.", left + 11, top + 92, 118, any, () -> {
			minecraft.gui.setScreen(null);
			Commands.store();
		});
		button("상자 정리", looking != null ? "지금 바라보는 상자 하나만 순서대로 정리해요." : any ? "지정한 상자들을 종류대로 옮겨 담고 순서대로 맞춰요." : "먼저 위에서 상자를 지정해 주세요.",
				left + 131, top + 92, 118, any || looking != null, () -> {
					minecraft.gui.setScreen(null);
					Commands.sort(looking);
				});
		button(parent == null ? "닫기" : "뒤로", null, left + 81, top + 114, 98, true, this::onClose);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (NogadaBot.menuKey.matches(e)) {
			minecraft.gui.setScreen(null);
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		MenuScreen.panel(g, left, top, W, H);
		super.extractRenderState(g);
		g.text(font, "어떤 상자를 지정할까요?", left + 11, top + 7, DARK, false);
		for (Shelf s : Shelf.values()) {
			ItemStack icon = Job.item(s.icon);
			int n = Shelves.count(dimension, s);
			g.item(icon, cellX(s.ordinal()) + 2, cellY(s.ordinal()) + 2);
			if (n > 0) g.itemDecorations(font, icon, cellX(s.ordinal()) + 2, cellY(s.ordinal()) + 2, "" + n);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}
}
