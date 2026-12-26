package dev.nogadabot;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 좌표를 적어서 걸어가기 */
public class GoScreen extends Screen {
	private static final int W = 176;
	private static final int H = 84;
	private static final int DARK = 0xFF404040;

	private final Screen parent;
	private EditBox x;
	private EditBox z;
	private Button go;
	private int left;
	private int top;

	GoScreen(Screen parent) {
		super(Component.literal("좌표로 가기"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = (height - H) / 2;
		x = box("X", 20, x == null ? "" : x.getValue());
		z = box("Z", 104, z == null ? "" : z.getValue());
		go = addRenderableWidget(Button.builder(Component.literal("가기"), b -> start()).pos(left + 11, top + 53).size(76, 20).build());
		addRenderableWidget(Button.builder(Component.literal("취소"), b -> onClose()).pos(left + 89, top + 53).size(76, 20).build());
		check();
		setInitialFocus(x);
	}

	private EditBox box(String name, int at, String value) {
		EditBox b = new EditBox(font, left + at, top + 24, 60, 18, Component.literal(name));
		b.setMaxLength(9);
		b.setValue(value);
		b.setResponder(s -> check());
		return addRenderableWidget(b);
	}

	private static Integer number(EditBox b) {
		try {
			int n = Integer.parseInt(b.getValue().trim());
			return Math.abs(n) > 29999000 ? null : n;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private void check() {
		if (go != null && x != null && z != null) go.active = number(x) != null && number(z) != null;
	}

	private void start() {
		Integer a = number(x);
		Integer b = number(z);
		if (a == null || b == null) return;
		minecraft.gui.setScreen(null);
		Commands.go(a, b);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		MenuScreen.panel(g, left, top, W, H);
		super.extractRenderState(g);
		g.text(font, "좌표로 가기", left + 11, top + 8, DARK, false);
		g.text(font, "X", left + 11, top + 29, DARK, false);
		g.text(font, "Z", left + 95, top + 29, DARK, false);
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
