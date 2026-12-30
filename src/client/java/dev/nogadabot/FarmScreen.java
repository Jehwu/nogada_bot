package dev.nogadabot;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.nogadabot.core.P;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** 팜 고르기: 내장 팜이나 도면 파일을 고르고, 재료를 보고, 자리를 정함 */
public class FarmScreen extends Screen {
	private static final int W = 260;
	private static final int H = 212;
	private static final int DARK = 0xFF404040;
	private static final int ROWS = 3;
	private static final int ICONS = 13;

	private final Screen parent;
	private final List<String> all = new ArrayList<>();
	private int page;
	private int left;
	private int top;
	private Plan plan;
	private Map<String, Integer> needs = Map.of();

	FarmScreen(Screen parent) {
		super(Component.literal("팜 짓기"));
		this.parent = parent;
		list();
	}

	private void list() {
		all.clear();
		for (Plans p : Plans.values()) all.add(p.name());
		all.addAll(Site.files());
	}

	private Button button(String text, String tip, int x, int y, int w, boolean active, Runnable action) {
		Button b = Button.builder(Component.literal(text), p -> action.run()).pos(left + x, top + y).size(w, 20).build();
		if (tip != null) b.setTooltip(Tooltip.create(Component.literal(tip)));
		b.active = active;
		return addRenderableWidget(b);
	}

	@Override
	protected void init() {
		Picker.stop();
		Site.stop();
		left = (width - W) / 2;
		top = Math.max(0, (height - H) / 2);
		String now = Site.picked();
		plan = Site.raw(now);
		needs = plan == null ? Map.of() : plan.materials();
		int per = ROWS * 2;
		int pages = (all.size() + per - 1) / per;
		page = Math.clamp(page, 0, pages - 1);
		for (int i = page * per; i < Math.min(all.size(), (page + 1) * per); i++) {
			String key = all.get(i);
			int at = i - page * per;
			String name = Site.label(key);
			String cut = font.plainSubstrByWidth(name, 106);
			String help = i < Plans.values().length ? Plans.values()[i].help : "도면 파일: " + name;
			button((key.equals(now) ? "▶ " : "") + cut, help, 11 + at % 2 * 120, 20 + at / 2 * 22, 118, true, () -> {
				Site.pick(key);
				rebuildWidgets();
			});
		}
		if (pages > 1) {
			button("<", null, 201, 1, 20, page > 0, () -> turn(-1));
			button(">", null, 229, 1, 20, page < pages - 1, () -> turn(1));
		}
		P at = Site.where();
		button(at == null ? "자리 정하기" : "자리 다시 정하기", (at == null ? "" : "지금 자리: " + at + ". ") + "지을 땅을 바라보면 크기가 테두리로 보여요. 우클릭으로 정해요.", 11, 162, 118, plan != null, () -> {
			minecraft.gui.setScreen(null);
			Site.start();
		});
		button("시작", at == null ? "자리를 먼저 정해 주세요." : "재료를 구해서 짓기 시작해요. 상자를 지정해 두면 거기서 먼저 꺼내요.", 131, 162, 118, plan != null && at != null, () -> {
			minecraft.gui.setScreen(null);
			Jobs.start(new Job(Job.Kind.BUILD, null, 0));
		});
		button("도면 폴더", "여기에 .litematic 파일을 넣으면 목록에 나와요. 이 화면에 파일을 끌어다 놓아도 돼요.", 11, 184, 118, true, () -> openFolder());
		button(parent == null ? "닫기" : "뒤로", null, 131, 184, 118, true, this::onClose);
	}

	private static void openFolder() {
		String opener = switch (net.minecraft.util.Util.getPlatform()) {
			case WINDOWS -> "explorer";
			case OSX -> "open";
			default -> "xdg-open";
		};
		try {
			new ProcessBuilder(opener, Site.folder().toAbsolutePath().toString()).start();
		} catch (java.io.IOException e) {
			Bot.INSTANCE.say("도면 폴더: " + Site.folder().toAbsolutePath());
		}
	}

	private void turn(int d) {
		page += d;
		rebuildWidgets();
	}

	@Override
	public void onFilesDrop(List<Path> files) {
		String added = Site.add(files);
		list();
		if (added != null) {
			Site.pick(added);
			page = all.indexOf(added) / (ROWS * 2);
		}
		rebuildWidgets();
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
		g.text(font, "어떤 팜을 지을까요?", left + 11, top + 7, DARK, false);
		if (plan == null) {
			String why = Site.picked() == null ? "위에서 팜을 골라 주세요" : Site.problem == null ? "" : Site.problem;
			g.text(font, why, left + 11, top + 92, DARK, false);
			return;
		}
		P[] b = plan.bounds();
		String size = "크기 " + (b[1].x() - b[0].x() + 1) + "x" + (b[1].z() - b[0].z() + 1) + ", 높이 " + (b[1].y() - b[0].y() + 1) + " · 블록 " + plan.cells.size() + "개";
		g.text(font, size, left + 11, top + 90, DARK, false);
		int i = 0;
		Component tip = null;
		for (var e : needs.entrySet()) {
			if (i >= ICONS * 3) break;
			int x = left + 11 + i % ICONS * 18;
			int y = top + 102 + i / ICONS * 18;
			i++;
			List<String> o = Recipes.options(e.getKey());
			ItemStack icon = o.isEmpty() ? ItemStack.EMPTY : Job.item(o.get(0));
			g.item(icon, x + 1, y + 1);
			g.itemDecorations(font, icon, x + 1, y + 1, e.getValue() > 999 ? e.getValue() / 1000 + "k" : "" + e.getValue());
			if (g.mouseX() >= x && g.mouseX() < x + 18 && g.mouseY() >= y && g.mouseY() < y + 18) {
				int have = Bot.INSTANCE.inv.count(s -> Recipes.is(s, e.getKey()));
				tip = Component.literal(Recipes.label(e.getKey()) + " " + e.getValue() + "개 (인벤에 " + have + "개)");
			}
		}
		if (!plan.unknown.isEmpty()) g.text(font, "이 버전에 없는 블록 " + plan.unknown.size() + "종류는 비워 둬요", left + 11, top + 151, 0xFFAA0000, false);
		if (tip != null) g.setComponentTooltipForNextFrame(font, List.of(tip), g.mouseX(), g.mouseY());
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
