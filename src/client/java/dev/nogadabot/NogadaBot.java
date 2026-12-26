package dev.nogadabot;

import java.util.function.Supplier;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;

public final class NogadaBot implements ClientModInitializer {
	/** 채팅창이 닫힌 다음 틱에 열 화면 (바로 열면 같이 닫힘) */
	static Supplier<Screen> openNext;
	static KeyMapping menuKey;
	private static KeyMapping stopKey;
	private static boolean inWorld;
	private static int joined;

	@Override
	public void onInitializeClient() {
		Config.load();
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("nogadabot", "main"));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nogadabot.menu", InputConstants.KEY_B, category));
		stopKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nogadabot.stop", InputConstants.KEY_K, category));
		Commands.register();
		ClientTickEvents.START_CLIENT_TICK.register(NogadaBot::tick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("nogadabot", "status"), Hud::render);
	}

	private static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (inWorld != (level != null)) {
			inWorld = level != null;
			Jobs.reload();
			joined = 0;
		}
		if (inWorld && !Config.greeted && ++joined == 100) {
			Config.greeted = true;
			Config.save();
			Bot.INSTANCE.say(menuKey.getTranslatedKeyMessage().getString() + " 키를 누르면 봇 메뉴가 열려요. 멈출 땐 " + stopKey.getTranslatedKeyMessage().getString() + " 키");
		}
		if (openNext != null) {
			mc.gui.setScreen(openNext.get());
			openNext = null;
		}
		while (menuKey.consumeClick()) if (level != null) mc.gui.setScreen(new MenuScreen());
		while (stopKey.consumeClick()) Bot.INSTANCE.stop("단축키");
		Bot.INSTANCE.tick();
	}
}
