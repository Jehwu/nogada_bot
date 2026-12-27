package dev.nogadabot;

import java.util.List;
import java.util.Map;

import dev.nogadabot.core.P;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 지정한 상자 목록. 상자마다 넣을 종류를 정함 */
public class ChestScreen extends Screen {
	private static final int W = 220;
	private static final int DARK = 0xFF404040;

	private final Screen parent;
	private List<Config.Place> chests = List.of();
	private int left;
	private int top;

	ChestScreen(Screen parent) {
		super(Component.literal("보관 상자"));
		this.parent = parent;
	}

	private int h() {
		return 22 + chests.size() * 22 + 28;
	}

	@Override
	protected void init() {
		chests = Config.chests();
		left = (width - W) / 2;
		top = Math.max(0, (height - h()) / 2);
		for (int i = 0; i < chests.size(); i++) {
			Config.Place c = chests.get(i);
			Shelf pin = Shelves.pin(c.dimension(), c.pos());
			Map<Shelf, List<P>> homes = Shelves.homes(c.dimension());
			String now = Shelves.label(homes, c.pos());
			Button kind = Button.builder(Component.literal(pin == null ? "자동" : pin.label), b -> {
				// 자동 → 도구 → … → 나머지 → 자동
				Shelves.setPin(c.dimension(), c.pos(), pin == null ? Shelf.values()[0] : pin.ordinal() + 1 < Shelf.values().length ? Shelf.values()[pin.ordinal() + 1] : null);
				rebuildWidgets();
			}).pos(left + 107, top + 20 + i * 22).size(68, 20).build();
			kind.setTooltip(Tooltip.create(Component.literal(pin != null ? "이 상자에는 " + pin.label + "부터 넣어요. 눌러서 바꿔요."
					: now.isEmpty() ? "상자 정리를 하면 알아서 종류를 나눠요. 눌러서 직접 정할 수도 있어요." : "지금 맡은 종류: " + now + ". 눌러서 직접 정해요.")));
			kind.active = Config.byShelf;
			addRenderableWidget(kind);
			addRenderableWidget(Button.builder(Component.literal("빼기"), b -> {
				Shelves.setPin(c.dimension(), c.pos(), null);
				Config.toggleChest(c.dimension(), c.pos());
				if (Config.chests().isEmpty()) onClose();
				else rebuildWidgets();
			}).pos(left + 177, top + 20 + i * 22).size(32, 20).build());
		}
		addRenderableWidget(Button.builder(Component.literal("완료"), b -> onClose()).pos(left + 61, top + h() - 27).size(98, 20).build());
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		MenuScreen.panel(g, left, top, W, h());
		super.extractRenderState(g);
		g.text(font, "보관 상자", left + 11, top + 7, DARK, false);
		for (int i = 0; i < chests.size(); i++) {
			g.text(font, (i + 1) + ". " + chests.get(i).pos(), left + 11, top + 26 + i * 22, DARK, false);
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
