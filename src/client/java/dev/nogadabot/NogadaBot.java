package dev.nogadabot;

import java.util.function.Supplier;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class NogadaBot implements ClientModInitializer {
	/** 채팅창이 닫힌 다음 틱에 열 화면 (바로 열면 같이 닫힘) */
	static Supplier<Screen> openNext;
	static KeyMapping menuKey;
	static KeyMapping stopKey;
	private static boolean inWorld;
	private static int joined;

	@Override
	public void onInitializeClient() {
		Config.load();
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("nogadabot", "main"));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nogadabot.open", InputConstants.KEY_SEMICOLON, category));
		stopKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nogadabot.halt", InputConstants.KEY_APOSTROPHE, category));
		Commands.register();
		UseBlockCallback.EVENT.register(Picker::use);
		UseBlockCallback.EVENT.register(Site::use);
		// 봇이 상자를 열어 둔 동안에도 정지 키나 ESC로 멈출 수 있게
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof AbstractContainerScreen<?>)) return;
			ScreenKeyboardEvents.allowKeyPress(screen).register((s, key) -> {
				// 내가 연 인벤을 ESC로 닫는 건 그냥 닫기만
				boolean esc = key.key() == InputConstants.KEY_ESCAPE && mc.player.containerMenu != mc.player.inventoryMenu;
				if (!Bot.INSTANCE.active() || !esc && !stopKey.matches(key)) return true;
				Bot.INSTANCE.stop("단축키");
				return false;
			});
		});
		ClientTickEvents.START_CLIENT_TICK.register(NogadaBot::tick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("nogadabot", "status"), Hud::render);
	}

	/** 같은 키를 쓰는 다른 기능 이름. 안 겹치면 null */
	static String clash(KeyMapping key) {
		if (key.isUnbound()) return null;
		for (KeyMapping k : Minecraft.getInstance().options.keyMappings) {
			if (k != key && k.same(key)) return Component.translatable(k.getName()).getString();
		}
		return null;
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
			Bot.INSTANCE.say("메뉴는 " + menuKey.getTranslatedKeyMessage().getString() + " 키, 정지는 " + stopKey.getTranslatedKeyMessage().getString() + " 키예요. 봇 설정에서 바꿀 수 있어요");
			for (KeyMapping k : new KeyMapping[] {menuKey, stopKey}) {
				String other = clash(k);
				if (other != null) Bot.INSTANCE.say(k.getTranslatedKeyMessage().getString() + " 키가 다른 기능과 겹쳐요: " + other);
			}
		}
		if (openNext != null) {
			mc.gui.setScreen(openNext.get());
			openNext = null;
		}
		// 상자를 지정하던 중이면 상자 화면으로 돌아감
		while (menuKey.consumeClick()) if (level != null) mc.gui.setScreen(Picker.active() ? new ChestScreen(null) : Site.active() ? new FarmScreen(null) : new MenuScreen());
		while (stopKey.consumeClick()) {
			Picker.stop();
			Site.stop();
			Bot.INSTANCE.stop("단축키");
		}
		Picker.tick();
		Site.far();
		Site.tick();
		Bot.INSTANCE.tick();
	}
}
