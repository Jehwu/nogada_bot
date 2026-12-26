package dev.nogadabot;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class NogadaBot implements ClientModInitializer {
	static boolean openSettings;
	private static KeyMapping stopKey;

	@Override
	public void onInitializeClient() {
		Config.load();
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("nogadabot", "main"));
		stopKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nogadabot.stop", InputConstants.KEY_K, category));
		Commands.register();
		ClientTickEvents.START_CLIENT_TICK.register(NogadaBot::tick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("nogadabot", "status"), (graphics, delta) -> Hud.render(graphics));
	}

	private static void tick(Minecraft mc) {
		if (openSettings) {
			// 채팅창이 닫힌 다음 틱에 열어야 바로 안 닫힘
			openSettings = false;
			mc.gui.setScreen(new SettingsScreen(null));
		}
		while (stopKey.consumeClick()) Bot.INSTANCE.stop("단축키");
		Bot.INSTANCE.tick();
	}
}
