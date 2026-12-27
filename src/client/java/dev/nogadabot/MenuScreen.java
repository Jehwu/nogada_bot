package dev.nogadabot;

import java.util.ArrayList;
import java.util.List;

import dev.nogadabot.core.P;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** 봇 메뉴. 바닐라 상자 화면처럼 칸을 눌러서 고름 */
public class MenuScreen extends Screen {
	private static final Identifier SELECTION = Identifier.withDefaultNamespace("hud/hotbar_selection");
	private static final int W = 220;
	private static final int H = 232;
	private static final int DARK = 0xFF404040;

	/** 마지막에 고른 것을 기억 */
	private static Job picked = new Job(Job.Kind.MINE, Ore.DIAMOND, 64);

	private final List<Job> choices = new ArrayList<>();
	/** 메뉴를 열 때 바라보던 블록 */
	private P looking;
	private boolean lookingChest;
	private int left;
	private int top;

	public MenuScreen() {
		super(Component.literal("노가다 봇"));
		for (Ore o : Ore.values()) choices.add(new Job(Job.Kind.MINE, o, 0));
		for (Job.Kind k : Job.Kind.values()) if (k != Job.Kind.MINE) choices.add(new Job(k, null, 0));
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null && mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) {
			looking = new P(h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ());
			lookingChest = ChestRun.isStorage(McGrid.name(mc.level.getBlockState(h.getBlockPos())));
		}
	}

	// ───────── 버튼 ─────────

	private void button(String text, String tip, int x, int y, int w, boolean active, Runnable action) {
		Button b = Button.builder(Component.literal(text), p -> action.run()).pos(left + x, top + y).size(w, 20).build();
		if (tip != null) b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(tip)));
		b.active = active;
		addRenderableWidget(b);
	}

	@Override
	protected void init() {
		left = (width - W) / 2;
		top = Math.max(0, (height - H) / 2);
		Bot bot = Bot.INSTANCE;

		if (picked.kind() == Job.Kind.DIG) {
			button("모서리 1", corner(1), 11, 58, 62, looking != null, () -> setCorner(1));
			button("모서리 2", corner(2), 75, 58, 62, looking != null, () -> setCorner(2));
		} else if (picked.counted()) {
			button("-16", null, 11, 58, 28, true, () -> count(-16));
			button("-1", null, 40, 58, 22, true, () -> count(-1));
			button("+1", null, 112, 58, 22, true, () -> count(1));
			button("+16", null, 135, 58, 28, true, () -> count(16));
			button("끝없이", "멈출 때까지 계속 해요.", 165, 58, 44, true, () -> pick(picked.withCount(picked.count() == 0 ? 64 : 0)));
		}
		button("시작", bot.active() ? "지금 하는 작업을 멈추고 이걸 시작해요." : null, 11, 82, 98, true, () -> {
			onClose();
			Jobs.start(picked);
		});
		button("예약에 추가", "지금 작업이 끝나면 차례대로 해요.", 111, 82, 98, Jobs.queue().size() < Jobs.MAX_QUEUE, () -> {
			Jobs.add(picked);
			rebuildWidgets();
		});
		button("▶", "예약한 것부터 시작", 182, 115, 27, !bot.active() && !Jobs.queue().isEmpty(), () -> {
			onClose();
			Jobs.next();
		});

		Config.Place home = Config.place("home");
		button("집 지정", (home == null ? "" : "지금 집: " + home.pos() + ". ") + "서 있는 곳을 집으로 정해요. 끝나거나 위험할 때 돌아와요.", 11, 138, 65, true, () -> {
			Commands.setHome();
			rebuildWidgets();
		});
		button("집으로", home == null ? "먼저 집을 지정해 주세요." : "집으로 걸어가요.", 78, 138, 64, home != null, () -> {
			onClose();
			Commands.goHome();
		});
		button("좌표로", "X, Z를 적으면 거기로 걸어가요.", 144, 138, 65, true, () -> minecraft.gui.setScreen(new GoScreen(this)));
		boolean known = looking != null && lookingChest && isKnownChest();
		int n = Config.chests().size();
		button(known ? "상자 빼기" : "상자 지정", lookingChest ? "바라보는 상자: " + looking + ". 여러 개 지정하면 종류별로 나눠 담아요."
				: "상자나 통을 바라보고 메뉴를 열어 주세요.", 11, 160, 65, lookingChest, () -> {
					Commands.toggleChest(looking);
					rebuildWidgets();
				});
		button("상자 " + n + "개", "지정한 상자 목록이에요. 상자마다 넣을 종류를 정할 수 있어요.", 78, 160, 64, n > 0, () -> minecraft.gui.setScreen(new ChestScreen(this)));
		Config.Place death = Config.place("death");
		button("죽은 곳으로", death == null ? "봇이 하다가 죽은 곳을 기억해 둬요." : "죽은 곳: " + death.pos() + ". 물건은 5분이면 사라져요.", 144, 160, 65, death != null, () -> {
			onClose();
			Commands.goDeath();
		});
		Job last = Jobs.last();
		button("이어서", last == null ? "멈춘 작업이 있으면 남은 만큼 이어서 해요." : last.text() + " 이어서 하기", 11, 182, 65, !bot.active() && last != null, () -> {
			onClose();
			Jobs.resume();
		});
		button("정지", null, 78, 182, 64, bot.active(), () -> {
			onClose();
			bot.stop("메뉴");
		});
		button("상자에 넣기", n == 0 ? "먼저 상자를 지정해 주세요." : "캔 것들을 지금 상자에 넣어요. 도구와 음식은 그대로 둬요.", 11, 204, 98, n > 0, () -> {
			onClose();
			Commands.store();
		});
		boolean single = lookingChest && !known;
		button("상자 정리", single ? "바라보는 상자 하나만 종류별로 정리해요." : n == 0 ? "정리할 상자를 바라보고 메뉴를 열거나, 상자를 먼저 지정해 주세요."
				: "지정한 상자들을 종류별로 나눠 담고 순서대로 맞춰요.", 111, 204, 98, single || n > 0, () -> {
					onClose();
					Commands.sort(looking);
				});
		button("설정", null, 144, 182, 65, true, () -> minecraft.gui.setScreen(new SettingsScreen(this)));
	}

	private boolean isKnownChest() {
		return Shelves.known(minecraft.level, Bot.INSTANCE.dimension(), looking) != null;
	}

	private String corner(int i) {
		P c = DigTask.corner(i);
		return (c == null ? "아직 안 정함" : "지금: " + c) + (looking == null ? ". 블록을 바라보고 메뉴를 열어 주세요" : ". 누르면 바라보는 블록 (" + looking + ")");
	}

	private void setCorner(int i) {
		Config.setPlace("dig" + i, Bot.INSTANCE.dimension(), looking);
		rebuildWidgets();
	}

	private void pick(Job j) {
		picked = j;
		rebuildWidgets();
	}

	private void count(int d) {
		int now = picked.count();
		int next = now == 1 && d == 16 ? 16 : now + d;
		pick(picked.withCount(Math.max(1, Math.min(9999, next))));
	}

	// ───────── 칸 ─────────

	private int slotX(int i) {
		return left + 11 + (i < Ore.values().length ? i : i - Ore.values().length) * 18;
	}

	private int slotY(int i) {
		return top + (i < Ore.values().length ? 18 : 36);
	}

	private static boolean over(double mx, double my, int x, int y) {
		return mx >= x && mx < x + 18 && my >= y && my < y + 18;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (!e.isLeftMouse()) return super.mouseClicked(e, doubleClick);
		for (int i = 0; i < choices.size(); i++) {
			if (over(e.x(), e.y(), slotX(i), slotY(i))) {
				Job c = choices.get(i);
				pick(new Job(c.kind(), c.ore(), picked.count()));
				click();
				return true;
			}
		}
		for (int i = 0; i < Jobs.queue().size(); i++) {
			if (over(e.x(), e.y(), left + 11 + i * 18, top + 116)) {
				Jobs.remove(i);
				click();
				rebuildWidgets();
				return true;
			}
		}
		return super.mouseClicked(e, doubleClick);
	}

	private void click() {
		net.minecraft.client.gui.components.AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
	}

	@Override
	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		if (picked.counted() && y >= top + 58 && y < top + 78) {
			count(dy > 0 ? 1 : -1);
			return true;
		}
		return super.mouseScrolled(x, y, dx, dy);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (NogadaBot.menuKey.matches(e)) {
			onClose();
			return true;
		}
		return super.keyPressed(e);
	}

	// ───────── 그리기 ─────────

	/** 바닐라 상자 화면과 같은 회색 판 */
	static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x + 2, y, x + w - 3, y + 1, 0xFF000000);
		g.fill(x + 3, y + h - 1, x + w - 2, y + h, 0xFF000000);
		g.fill(x, y + 2, x + 1, y + h - 3, 0xFF000000);
		g.fill(x + w - 1, y + 3, x + w, y + h - 2, 0xFF000000);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFC6C6C6);
		g.fill(x + 1, y + 1, x + w - 3, y + 3, 0xFFFFFFFF);
		g.fill(x + 1, y + 1, x + 3, y + h - 3, 0xFFFFFFFF);
		g.fill(x + 3, y + h - 3, x + w - 1, y + h - 1, 0xFF555555);
		g.fill(x + w - 3, y + 3, x + w - 1, y + h - 1, 0xFF555555);
	}

	private static void slot(GuiGraphicsExtractor g, int x, int y) {
		g.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
		g.fill(x, y, x + 17, y + 1, 0xFF373737);
		g.fill(x, y, x + 1, y + 17, 0xFF373737);
		g.fill(x + 1, y + 17, x + 18, y + 18, 0xFFFFFFFF);
		g.fill(x + 17, y + 1, x + 18, y + 18, 0xFFFFFFFF);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		panel(g, left, top, W, H);
		super.extractRenderState(g);
		int mx = g.mouseX();
		int my = g.mouseY();
		Bot bot = Bot.INSTANCE;
		g.text(font, "노가다 봇 - " + picked.text(), left + 11, top + 6, DARK, false);
		String now = bot.active() ? "일하는 중" : "쉬는 중";
		g.text(font, now, left + W - 11 - font.width(now), top + 6, DARK, false);

		List<Component> tip = null;
		for (int i = 0; i < choices.size(); i++) {
			Job c = choices.get(i);
			int x = slotX(i);
			int y = slotY(i);
			slot(g, x, y);
			g.item(c.icon(), x + 1, y + 1);
			if (over(mx, my, x, y)) {
				g.fill(x + 1, y + 1, x + 17, y + 17, 0x80FFFFFF);
				tip = List.of(Component.literal(c.label()), Component.literal(help(c)).withStyle(ChatFormatting.GRAY));
			}
		}
		for (int i = 0; i < choices.size(); i++) {
			Job c = choices.get(i);
			if (c.kind() == picked.kind() && c.ore() == picked.ore()) {
				g.blitSprite(GuiPipeline.TEXTURED, SELECTION, slotX(i) - 3, slotY(i) - 3, 24, 23);
			}
		}

		if (picked.kind() == Job.Kind.DIG) {
			String size = DigTask.size();
			g.text(font, size == null ? "크기 미정" : size, left + 144, top + 64, DARK, false);
		} else if (picked.counted()) {
			String n = picked.count() == 0 ? "∞" : "" + picked.count();
			g.centeredText(font, n, left + 87, top + 64, 0xFFFFFFFF);
		}

		List<Job> queue = Jobs.queue();
		g.text(font, "예약" + (queue.isEmpty() ? "" : " (누르면 빠져요)"), left + 11, top + 106, DARK, false);
		for (int i = 0; i < Jobs.MAX_QUEUE; i++) {
			int x = left + 11 + i * 18;
			int y = top + 116;
			slot(g, x, y);
			if (i >= queue.size()) continue;
			Job j = queue.get(i);
			ItemStack icon = j.icon();
			g.item(icon, x + 1, y + 1);
			g.itemDecorations(font, icon, x + 1, y + 1, j.count() == 0 ? "" : "" + j.count());
			if (over(mx, my, x, y)) {
				g.fill(x + 1, y + 1, x + 17, y + 17, 0x80FFFFFF);
				tip = List.of(Component.literal(j.text()));
			}
		}
		if (tip != null) g.setComponentTooltipForNextFrame(font, tip, mx, my);
	}

	private static String help(Job c) {
		if (c.kind() != Job.Kind.MINE) return c.kind().help;
		return c.ore().nether() ? "네더에서만 돼요." : "오버월드에서 캐요.";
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
