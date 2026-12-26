package dev.nogadabot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** 화면 구석 상태 표시. 바닐라 점수판 배경과 경험치 바 그림을 그대로 씀 */
final class Hud {
	private static final Identifier BAR_BACK = Identifier.withDefaultNamespace("hud/experience_bar_background");
	private static final Identifier BAR_FILL = Identifier.withDefaultNamespace("hud/experience_bar_progress");
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int YELLOW = 0xFFFFFF55;
	private static final int RED = 0xFFFF5555;

	private Hud() {}

	static void render(GuiGraphicsExtractor g) {
		Bot bot = Bot.INSTANCE;
		Task task = bot.task();
		if (!Config.hud || task == null) return;
		Font font = Minecraft.getInstance().font;
		ItemStack icon = task.icon();
		String title = task.title();
		String status = bot.status();
		boolean counted = task.total() > 0;
		String count = task.done() + "/" + task.total();
		int left = icon.isEmpty() ? 0 : 20;
		int w = Math.max(100, Math.max(font.width(title) + (counted ? font.width(count) + 12 : 0) + left, font.width(status)) + 8);
		int h = counted ? 38 : 28;
		int x = Config.hudRight ? g.guiWidth() - w - 2 : 2;
		int y = 2;

		// 바닐라 점수판과 같은 반투명 검정
		g.fill(x, y, x + w, y + h, 0x4C000000);
		if (!icon.isEmpty()) g.item(icon, x + 3, y + 2);
		g.text(font, title, x + 4 + left, y + 6, WHITE, true);
		if (counted) {
			g.text(font, count, x + w - 4 - font.width(count), y + 6, YELLOW, true);
			int bw = w - 8;
			g.blitSprite(GuiPipeline.TEXTURED, BAR_BACK, x + 4, y + 20, bw, 5);
			int fill = (int) (bw * Math.min(1.0, task.done() / (double) task.total()));
			if (fill > 0) {
				g.enableScissor(x + 4, y + 20, x + 4 + fill, y + 25);
				g.blitSprite(GuiPipeline.TEXTURED, BAR_FILL, x + 4, y + 20, bw, 5);
				g.disableScissor();
			}
		}
		g.text(font, status, x + 4, y + h - 10, bot.inDanger() ? RED : GRAY, true);
	}
}
