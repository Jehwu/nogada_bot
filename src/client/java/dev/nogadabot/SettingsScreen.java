package dev.nogadabot;

import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** 바닐라 설정 화면을 그대로 써서 만든 설정 */
public class SettingsScreen extends OptionsSubScreen {
	public SettingsScreen(Screen parent) {
		super(parent, Minecraft.getInstance().options, Component.translatable("nogadabot.config.title"));
	}

	private static OptionInstance<Boolean> toggle(String key, boolean now, Consumer<Boolean> set) {
		String name = "nogadabot.config." + key;
		return OptionInstance.createBoolean(name, OptionInstance.cachedConstantTooltip(Component.translatable(name + ".tip")), now, set::accept);
	}

	@Override
	protected void addOptions() {
		list.addHeader(Component.translatable("nogadabot.config.survival"));
		list.addSmall(
				toggle("fight", Config.fight, v -> Config.fight = v),
				toggle("creeper", Config.creeper, v -> Config.creeper = v),
				toggle("shield", Config.shield, v -> Config.shield = v),
				toggle("enderman", Config.enderman, v -> Config.enderman = v),
				toggle("flee", Config.flee, v -> Config.flee = v),
				toggle("eat", Config.eat, v -> Config.eat = v),
				toggle("totem", Config.totem, v -> Config.totem = v),
				toggle("armor", Config.armor, v -> Config.armor = v),
				toggle("seal", Config.seal, v -> Config.seal = v),
				toggle("fleeHome", Config.fleeHome, v -> Config.fleeHome = v),
				toggle("logout", Config.logout, v -> Config.logout = v));
		list.addHeader(Component.translatable("nogadabot.config.work"));
		list.addSmall(
				toggle("findOre", Config.findOre, v -> Config.findOre = v),
				toggle("otherOres", Config.otherOres, v -> Config.otherOres = v),
				toggle("deposit", Config.deposit, v -> Config.deposit = v),
				toggle("restock", Config.restock, v -> Config.restock = v),
				toggle("storeAfter", Config.storeAfter, v -> Config.storeAfter = v),
				toggle("torch", Config.torch, v -> Config.torch = v),
				toggle("dropJunk", Config.dropJunk, v -> Config.dropJunk = v),
				toggle("reuseMine", Config.reuseMine, v -> Config.reuseMine = v),
				toggle("homeAfter", Config.homeAfter, v -> Config.homeAfter = v),
				toggle("toolSwap", Config.toolSwap, v -> Config.toolSwap = v),
				toggle("moveStops", Config.moveStops, v -> Config.moveStops = v));
		list.addHeader(Component.translatable("nogadabot.config.display"));
		list.addSmall(
				toggle("hud", Config.hud, v -> Config.hud = v),
				toggle("hudRight", Config.hudRight, v -> Config.hudRight = v),
				toggle("sound", Config.sound, v -> Config.sound = v));
	}

	@Override
	public void removed() {
		super.removed();
		Config.save();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
