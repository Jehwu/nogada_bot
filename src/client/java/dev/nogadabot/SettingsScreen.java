package dev.nogadabot;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.input.KeyEvent;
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

	/** 지금 새 키를 누르기를 기다리는 단축키 */
	private KeyMapping changing;
	private final Map<KeyMapping, Button> keys = new LinkedHashMap<>();

	private Button key(KeyMapping k) {
		Button b = Button.builder(Component.empty(), p -> {
			changing = changing == k ? null : k;
			refreshKeys();
		}).size(150, 20).build();
		keys.put(k, b);
		return b;
	}

	private void refreshKeys() {
		keys.forEach((k, b) -> {
			String clash = NogadaBot.clash(k);
			Component now = k.getTranslatedKeyMessage();
			if (k == changing) now = Component.literal("> ").append(now.copy().withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE)).append(" <").withStyle(ChatFormatting.YELLOW);
			else if (clash != null) now = now.copy().withStyle(ChatFormatting.RED);
			b.setMessage(Component.translatable(k.getName()).append(": ").append(now));
			b.setTooltip(Tooltip.create(Component.literal(clash != null ? "다른 기능과 겹쳐요: " + clash
					: k == changing ? "쓸 키를 누르세요. ESC를 누르면 키를 없애요." : "눌러서 키를 바꿔요.")));
		});
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (changing == null) return super.keyPressed(e);
		changing.setKey(e.key() == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(e));
		KeyMapping.resetMapping();
		options.save();
		changing = null;
		refreshKeys();
		return true;
	}

	@Override
	protected void addOptions() {
		keys.clear();
		list.addHeader(Component.translatable("nogadabot.config.keys"));
		list.addSmall(key(NogadaBot.menuKey), key(NogadaBot.stopKey));
		refreshKeys();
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
				toggle("byShelf", Config.byShelf, v -> Config.byShelf = v),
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
