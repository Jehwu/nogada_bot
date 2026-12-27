package dev.nogadabot.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.Heightmap;

/** 리소스팩을 켜고 화면을 찍음 */
public class PackTest implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	private static void log(String s) {
		System.out.println("[PACKTEST] " + s);
	}

	private void cmd(String c) {
		world.getServer().runCommand(c);
	}

	private void shot(String name) {
		context.waitTicks(4);
		context.takeScreenshot(name);
		log("찍음 " + name);
	}

	private void screen(String name, Supplier<Screen> s) {
		context.setScreen(s);
		shot(name);
		context.setScreen(() -> null);
	}

	/** 바이옴을 찾아서 그 위로 감 */
	private boolean biome(String name) {
		BlockPos p = world.getServer().computeOnServer(s -> {
			var level = s.overworld();
			var key = ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(name));
			var r = level.findClosestBiome3d(b -> b.is(key), new BlockPos(0, 90, 0), 6400, 32, 64);
			return r == null ? null : r.getFirst();
		});
		log(name + " " + p);
		if (p == null) return false;
		cmd("tp @a " + p.getX() + " 200 " + p.getZ());
		context.waitTicks(60);
		world.getClientLevel().waitForChunksRender();
		int y = world.getServer().computeOnServer(s -> s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()));
		cmd("tp @a " + (p.getX() + .5) + " " + y + " " + (p.getZ() + .5));
		context.waitTicks(20);
		return true;
	}

	private void look(int yaw, int pitch) {
		cmd("execute as @a at @s run tp @s ~ ~ ~ " + yaw + " " + pitch);
		context.waitTicks(5);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(10);
			mc.options.enableVsync().set(false);
			try {
				Path dir = mc.getResourcePackDirectory();
				Files.createDirectories(dir);
				Files.copy(Path.of(System.getenv("PACK_ZIP")), dir.resolve("wild.zip"));
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
			var repo = mc.getResourcePackRepository();
			repo.reload();
			log("팩 목록 " + repo.getAvailableIds());
			for (var p : repo.getAvailablePacks()) if (p.getId().contains("wild")) log("호환 " + p.getCompatibility());
			var ids = new ArrayList<>(repo.getSelectedIds());
			ids.add("file/wild.zip");
			repo.setSelected(ids);
		});
		var done = context.computeOnClient(mc -> mc.reloadResourcePacks());
		context.waitFor(mc -> done.isDone(), 2400);
		context.waitTicks(60);
		log("켜진 팩 " + context.computeOnClient(mc -> new ArrayList<>(mc.getResourcePackRepository().getSelectedIds())));
		shot("title");

		world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
			c.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			c.setSeed("wild");
		}).create();
		try {
			context.waitTicks(100);
			for (String r : new String[] {"advance_time false", "advance_weather false", "spawn_mobs false"}) cmd("gamerule " + r);
			String[] w = {"wooden", "stone", "copper", "iron", "golden", "diamond", "netherite"};

			context.runOnClient(mc -> mc.gui.hud.toggle());
			for (String b : System.getenv().getOrDefault("PACK_BIOMES", "flower_forest,cherry_grove,forest,river,plains").split(",")) {
				cmd("time set 23400");
				if (!biome(b)) continue;
				look(-90, -6);
				shot(b + "_sunrise");
				cmd("time set 3000");
				look(-40, 6);
				shot(b + "_day");
				look(140, 10);
				shot(b + "_day2");
			}
			cmd("time set 12700");
			look(90, -8);
			shot("sunset");
			cmd("time set 18000");
			look(-90, -60);
			shot("moon");
			cmd("time set 1500");
			look(-60, 4);
			context.runOnClient(mc -> mc.gui.hud.toggle());

			cmd("gamemode survival @a");
			cmd("effect give @a resistance 1000 5 true");
			cmd("give @a cooked_beef 12");
			for (int i = 0; i < 7; i++) cmd("item replace entity @a hotbar." + i + " with " + w[i] + "_sword");
			cmd("item replace entity @a hotbar.7 with bow");
			cmd("item replace entity @a hotbar.8 with mace");
			cmd("item replace entity @a weapon.offhand with shield");
			for (String[] a : new String[][] {{"head", "iron_helmet"}, {"chest", "diamond_chestplate"}}) cmd("item replace entity @a armor." + a[0] + " with " + a[1]);
			cmd("xp add @a 230 points");
			cmd("damage @a 5 out_of_world");
			context.waitTicks(20);
			for (int i : new int[] {3, 4, 5, 6, 8}) {
				int slot = i;
				context.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(slot));
				context.waitTicks(12);
				shot("hand_" + i);
			}
			context.runOnClient(mc -> {
				mc.player.getInventory().setSelectedSlot(6);
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			});
			context.waitTicks(12);
			shot("third");
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

			String[] t = {"pickaxe", "axe", "shovel", "hoe", "spear"};
			int n = 0;
			for (String a : t) for (String b : new String[] {"copper", "iron", "golden", "diamond", "netherite"}) cmd("item replace entity @a inventory." + n++ + " with " + b + "_" + a);
			context.waitTicks(10);
			screen("inventory", () -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
			screen("pause", () -> new net.minecraft.client.gui.screens.PauseScreen(true));
			screen("options", () -> new net.minecraft.client.gui.screens.options.VideoSettingsScreen(null, net.minecraft.client.Minecraft.getInstance(), net.minecraft.client.Minecraft.getInstance().options));
			for (String b : new String[] {"chest", "crafting_table", "furnace"}) {
				cmd("execute as @a at @s run tp @s ~ ~ ~ 0 0");
				cmd("execute as @a at @s run fill ~-1 ~ ~1 ~1 ~2 ~2 air");
				cmd("execute as @a at @s run setblock ~ ~1 ~2 " + b);
				if (b.equals("chest")) for (int i = 0; i < 9; i++) cmd("execute as @a at @s run item replace block ~ ~1 ~2 container." + i * 2 + " with " + (i < 7 ? w[i] + "_axe" : "diamond " + i * 5));
				if (b.equals("furnace")) {
					cmd("execute as @a at @s run item replace block ~ ~1 ~2 container.0 with raw_iron 20");
					cmd("execute as @a at @s run item replace block ~ ~1 ~2 container.1 with coal 20");
					context.waitTicks(120);
				}
				context.waitTicks(10);
				context.getInput().pressKey(o -> o.keyUse);
				context.waitTicks(12);
				shot("open_" + b);
				context.setScreen(() -> null);
				context.waitTicks(5);
			}
		} finally {
			world.close();
		}
	}
}
