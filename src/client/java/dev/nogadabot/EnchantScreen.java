package dev.nogadabot;

import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.enchantment.Enchantment;

/** 주민작으로 뽑을 인챈트 고르기. 눌러서 고르고, 우클릭으로 레벨을 낮춤 */
public class EnchantScreen extends Screen {
	private static final int CELL = 100;
	private static final int ROW = 16;
	private static final int ROWS = 10;
	private static final int H = 236;
	private static final int DARK = 0xFF404040;

	private final Screen parent;
	private final List<Holder<Enchantment>> all = Wishes.all();
	private int page;
	private int columns;
	private int w;
	private int left;
	private int top;

	EnchantScreen(Screen parent) {
		super(Component.literal("인챈트 고르기"));
		this.parent = parent;
	}

	private Button button(Component text, String tip, int x, int y, int width, int height, boolean active, Runnable action) {
		Button b = Button.builder(text, p -> action.run()).pos(x, y).size(width, height).build();
		if (tip != null) b.setTooltip(Tooltip.create(Component.literal(tip)));
		b.active = active;
		return addRenderableWidget(b);
	}

	private int first() {
		return page * columns * ROWS;
	}

	private int cellX(int i) {
		return left + 11 + i % columns * CELL;
	}

	private int cellY(int i) {
		return top + 20 + i / columns * ROW;
	}

	@Override
	protected void init() {
		Picker.stop();
		columns = Math.max(1, Math.min(4, (width - 22) / CELL));
		w = columns * CELL + 22;
		left = (width - w) / 2;
		top = Math.max(0, (height - H) / 2);
		int per = columns * ROWS;
		int pages = Math.max(1, (all.size() + per - 1) / per);
		page = Math.min(page, pages - 1);

		Map<String, Integer> now = Wishes.picked();
		for (int i = 0; i < per && first() + i < all.size(); i++) {
			Holder<Enchantment> h = all.get(first() + i);
			String id = Wishes.id(h);
			int max = h.value().getMaxLevel();
			Integer min = now.get(id);
			Component text = min == null ? Component.literal(Enchantment.getFullname(h, max).getString()) : Component.literal("✔ " + Wishes.name(h, min)).withStyle(ChatFormatting.GREEN);
			button(text, max > 1 ? "우클릭하면 더 낮은 레벨도 받아요." : null, cellX(i), cellY(i), CELL - 2, ROW, true, () -> {
				Wishes.set(id, min == null ? max : 0);
				rebuildWidgets();
			});
		}

		int y = top + 20 + ROWS * ROW + 6;
		EditBox price = new EditBox(font, left + 63, y + 1, 30, 16, Component.literal("최대 가격"));
		price.setMaxLength(2);
		price.setValue("" + Config.wishPrice);
		price.setResponder(s -> {
			String digits = s.replaceAll("[^0-9]", "");
			if (!digits.equals(s)) {
				price.setValue(digits);
				return;
			}
			int n = digits.isEmpty() ? 0 : Integer.parseInt(digits);
			Config.wishPrice = n <= 0 ? Wishes.MAX_PRICE : Math.min(Wishes.MAX_PRICE, n);
			Config.save();
		});
		price.setTooltip(Tooltip.create(Component.literal("책 값이 에메랄드 이만큼보다 비싸면 넘어가요.")));
		addRenderableWidget(price);
		if (pages > 1) button(Component.literal((page + 1) + "/" + pages + " ▶"), null, left + w - 61, y - 1, 50, 18, true, () -> {
			page = (page + 1) % pages;
			rebuildWidgets();
		});

		int half = (w - 24) / 3;
		boolean any = !now.isEmpty();
		button(Component.literal("시작"), "주민과 독서대가 둘 다 손에 닿는 곳에 서서 시작하세요.", left + 11, top + H - 28, half, 20, any, () -> {
			minecraft.gui.setScreen(null);
			Jobs.start(new Job(Job.Kind.TRADE, null, 0));
		});
		button(Component.literal("모두 빼기"), null, left + 12 + half, top + H - 28, half, 20, any, () -> {
			Config.wishes = "";
			Config.save();
			rebuildWidgets();
		});
		button(Component.literal(parent == null ? "닫기" : "뒤로"), null, left + 13 + half * 2, top + H - 28, half, 20, true, this::onClose);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (!e.isLeftMouse()) {
			for (int i = 0; i < columns * ROWS && first() + i < all.size(); i++) {
				if (e.x() < cellX(i) || e.x() >= cellX(i) + CELL - 2 || e.y() < cellY(i) || e.y() >= cellY(i) + ROW) continue;
				Holder<Enchantment> h = all.get(first() + i);
				int max = h.value().getMaxLevel();
				int min = Wishes.picked().getOrDefault(Wishes.id(h), max);
				Wishes.set(Wishes.id(h), min > 1 ? min - 1 : max);
				net.minecraft.client.gui.components.AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
				rebuildWidgets();
				return true;
			}
		}
		return super.mouseClicked(e, doubleClick);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (NogadaBot.menuKey.matches(e) && !(getFocused() instanceof EditBox)) {
			minecraft.gui.setScreen(null);
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		MenuScreen.panel(g, left, top, w, H);
		super.extractRenderState(g);
		g.text(font, "뽑고 싶은 인챈트 (여러 개 고르면 하나만 나와도 멈춰요)", left + 11, top + 7, DARK, false);
		int y = top + 20 + ROWS * ROW + 6;
		g.text(font, "최대 가격", left + 11, y + 5, DARK, false);
		int n = Wishes.average();
		if (n > 0) g.text(font, "보통 " + n + "번쯤 바꾸면 나와요", left + 101, y + 5, DARK, false);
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
