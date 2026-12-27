package dev.nogadabot;

import java.util.List;

import dev.nogadabot.core.P;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** 상자 지정: 종류를 고른 뒤 상자를 우클릭하면 그 종류 상자가 됨. 다시 우클릭하면 빠짐 */
final class Picker {
	private static Shelf shelf;
	private static ClientLevel level;
	/** 우클릭을 꾹 누르고 있어도 한 번만 */
	private static boolean held;
	private static int clock;

	private Picker() {}

	static boolean active() {
		return shelf != null;
	}

	static void start(Shelf s) {
		Bot b = Bot.INSTANCE;
		if (b.active()) b.stop("상자 지정");
		shelf = s;
		level = b.level();
		held = false;
	}

	static void stop() {
		shelf = null;
		level = null;
	}

	static void tick() {
		if (!active()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.level != level) {
			stop();
			return;
		}
		if (!mc.options.keyUse.isDown()) held = false;
		// 지정한 상자 위에 초록 반짝이
		if (++clock % 8 != 0) return;
		String dim = Bot.INSTANCE.dimension();
		for (P c : Shelves.chests(dim)) {
			if (!Shelves.pins(dim, c).contains(shelf)) continue;
			for (int i = 0; i < 3; i++) {
				level.addParticle(ParticleTypes.HAPPY_VILLAGER, c.x() + level.getRandom().nextDouble(), c.y() + 1.05, c.z() + level.getRandom().nextDouble(), 0, 0, 0);
			}
		}
	}

	static InteractionResult use(Player player, Level world, InteractionHand hand, BlockHitResult hit) {
		Minecraft mc = Minecraft.getInstance();
		if (!active() || world != level || player != mc.player) return InteractionResult.PASS;
		P at = new P(hit.getBlockPos().getX(), hit.getBlockPos().getY(), hit.getBlockPos().getZ());
		if (!Commands.storage(at)) return InteractionResult.PASS;
		if (!held && hand == InteractionHand.MAIN_HAND) {
			held = true;
			boolean added = Shelves.toggle(level, Bot.INSTANCE.dimension(), at, shelf);
			mc.getSoundManager().play(SimpleSoundInstance.forUI(added ? SoundEvents.NOTE_BLOCK_BELL : SoundEvents.NOTE_BLOCK_BASS, 1.0F, 0.8F));
		}
		// 상자가 안 열리게. 서버로도 안 보냄
		return InteractionResult.FAIL;
	}

	/** 지금 보고 있는 상자가 무슨 상자인지 */
	private static String looking() {
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.hitResult instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK) return null;
		P at = new P(h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ());
		if (!Commands.storage(at)) return null;
		String dim = Bot.INSTANCE.dimension();
		P known = Shelves.known(level, dim, at);
		if (known == null) return "이 상자: 아직 지정 안 함";
		return "이 상자: " + String.join(", ", Shelves.pins(dim, known).stream().map(s -> s.label).toList());
	}

	static void render(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (!active() || mc.level != level || mc.gui.screen() != null) return;
		Font font = mc.font;
		String look = looking();
		List<String> lines = List.of(shelf.label + " 상자 지정 (" + Shelves.count(Bot.INSTANCE.dimension(), shelf) + "개)",
				look != null ? look : "상자를 우클릭하세요. 다시 누르면 빠져요", "다 했으면 " + NogadaBot.menuKey.getTranslatedKeyMessage().getString() + " 키");
		int w = 24;
		for (String s : lines) w = Math.max(w, font.width(s) + 12);
		w = Math.max(w, font.width(lines.get(0)) + 52);
		int x = (g.guiWidth() - w) / 2;
		g.fill(x, 4, x + w, 46, 0x80000000);
		int tw = font.width(lines.get(0)) + 20;
		int tx = (g.guiWidth() - tw) / 2;
		g.item(Job.item(shelf.icon), tx, 6);
		g.text(font, lines.get(0), tx + 20, 10, 0xFFFFFF55, true);
		g.centeredText(font, lines.get(1), g.guiWidth() / 2, 24, 0xFFFFFFFF);
		g.centeredText(font, lines.get(2), g.guiWidth() / 2, 35, 0xFFAAAAAA);
	}
}
