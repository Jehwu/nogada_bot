package dev.nogadabot.test;

import java.util.ArrayList;
import java.util.List;

import dev.nogadabot.Bot;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;

/** 실제 게임 안에서 봇을 돌려 보고 결과를 로그로 남김 */
public class BotTest implements FabricClientGameTest {
	private final List<String> results = new ArrayList<>();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		String only = System.getenv().getOrDefault("BOT_TEST", "flat,natural");
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(7);
			mc.options.framerateLimit().set(260);
			mc.options.enableVsync().set(false);
		});
		if (only.contains("flat")) flat();
		if (only.contains("feat")) features();
		if (only.contains("extra")) more();
		if (only.contains("flow")) flow();
		if (only.contains("gather")) gather();
		if (only.contains("trip")) trip();
		if (only.contains("night")) night();
		if (only.contains("boss")) boss();
		if (only.contains("sort")) sort();
		if (only.contains("keys")) keys();
		if (only.contains("mineral")) minerals();
		if (only.contains("emerald")) emerald();
		if (only.contains("plug")) plug();
		if (only.contains("screen")) screens();
		if (only.contains("leafy")) leafy();
		if (only.contains("trade")) trade();
		if (only.contains("store")) store();
		if (only.contains("ride")) ride();
		if (only.contains("gallop")) rideWild();
		if (only.contains("build")) build();
		if (only.contains("travel")) travel();
		if (only.contains("woods")) woods();
		if (only.contains("modmenu")) modMenu();
		if (only.contains("golem")) golems();
		if (only.contains("cane")) cane();
		if (only.contains("tower")) tower();
		if (only.contains("golfarm")) ironFarm();
		if (only.contains("litem")) litematic();
		if (only.contains("scratch")) scratch();
		if (only.contains("farmmenu")) farmMenu();
		if (only.contains("perf")) perf();
		if (only.contains("iron")) iron();
		if (only.contains("nether")) nether();
		if (only.contains("deep")) deep();
		if (only.contains("ore")) ores();
		if (only.contains("natural")) natural();
		log("===== 결과 =====");
		results.forEach(BotTest::log);
		if (results.stream().anyMatch(r -> r.startsWith("실패"))) throw new AssertionError(String.join("\n", results));
	}

	private static void log(String s) {
		System.out.println("[BOTTEST] " + s);
	}

	private void check(String name, boolean ok, String detail) {
		String r = (ok ? "통과 " : "실패 ") + name + " : " + detail;
		results.add(r);
		log(r);
	}

	private void server(String command) {
		world.getServer().runCommand(command);
	}

	private void at(String command) {
		server("execute as @a at @s run " + command);
	}

	private void say(String command) {
		context.runOnClient(mc -> mc.player.connection.sendCommand(command));
		context.waitTicks(2);
	}

	private String state() {
		return context.computeOnClient(mc -> {
			if (mc.player == null) return "나감 " + (mc.gui.screen() == null ? "" : mc.gui.screen().getClass().getSimpleName());
			var p = mc.player;
			Bot b = Bot.INSTANCE;
			return "(%.1f %.1f %.1f) 피 %.0f 배고픔 %d %s | %s".formatted(p.getX(), p.getY(), p.getZ(), p.getHealth(), p.getFoodData().getFoodLevel(),
					b.active() ? b.task().title() + " " + b.task().done() + "/" + b.task().total() : "정지", b.status());
		});
	}

	/** 봇이 멈출 때까지 기다림. 걸린 틱을 돌려줌 */
	private static volatile long beat;
	private static Thread watcher;

	/** 게임이 멈추면 어디서 멈췄는지 남김 */
	private void watch() {
		beat = System.currentTimeMillis();
		if (watcher != null) return;
		watcher = new Thread(() -> {
			for (int n = 0; n < 4; ) {
				try {
					Thread.sleep(5000);
				} catch (InterruptedException e) {
					return;
				}
				if (System.currentTimeMillis() - beat < 40000) continue;
				n++;
				Thread.getAllStackTraces().forEach((t, st) -> {
					if (!t.getName().equals("Render thread") && !t.getName().equals("Server thread")) return;
					StringBuilder b = new StringBuilder("멈춤 " + t.getName());
					for (int i = 0; i < Math.min(18, st.length); i++) b.append(" < ").append(st[i].getClassName().replaceAll(".*\\.", "")).append('.').append(st[i].getMethodName()).append(':').append(st[i].getLineNumber());
					System.out.println("[BOTTEST] " + b);
				});
			}
		});
		watcher.setDaemon(true);
		watcher.start();
	}

	private int run(int limit, int logEvery) {
		String last = "";
		int t = 0;
		watch();
		for (; t < limit; t += 5) {
			beat = System.currentTimeMillis();
			context.waitTicks(5);
			String s = state();
			String key = s.substring(s.indexOf('|') + 1);
			key = key.replaceAll("\\d+칸|Y -?\\d+", "");
			if (!key.equals(last) || t % logEvery == 0) {
				log(t + " " + s);
				last = key;
			}
			if (!context.computeOnClient(mc -> Bot.INSTANCE.active())) break;
		}
		return t;
	}

	private int count(String suffix) {
		return context.computeOnClient(mc -> {
			int n = 0;
			for (int i = 0; i < 36; i++) {
				var s = mc.player.getInventory().getItem(i);
				if (!s.isEmpty() && s.getItem().toString().endsWith(suffix)) n += s.getCount();
			}
			return n;
		});
	}

	private float health() {
		return context.computeOnClient(mc -> mc.player == null ? -1 : mc.player.getHealth());
	}

	private void kit() {
		server("clear @a");
		for (String i : new String[] {"diamond_pickaxe", "diamond_pickaxe", "iron_axe", "diamond_sword", "cooked_beef 32", "cobblestone 32"}) server("give @a " + i);
		server("item replace entity @a weapon.offhand with shield");
		server("effect give @a instant_health 1 5");
		server("effect give @a saturation 1 10");
		context.waitTicks(10);
	}

	private void flat() {
		world = context.worldBuilder().adjustSettings(c -> {
			c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
			c.setDifficulty(net.minecraft.world.Difficulty.NORMAL);
		}).create();
		try {
			context.waitTicks(100);
			server("tick rate " + System.getenv().getOrDefault("BOT_TPS", "60"));
			server("time set day");
			kit();

			say("bot config");
			context.waitTicks(10);
			context.takeScreenshot("settings");
			pressAt(b -> b.getMessage().getString().startsWith("자세한"), 0);
			context.takeScreenshot("settings_detail");
			int toggles = context.computeOnClient(mc -> {
				List<net.minecraft.client.gui.components.AbstractWidget> found = new ArrayList<>();
				find(mc.gui.screen(), b -> true, found);
				return found.size();
			});
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			check("자세한 설정", toggles >= 17 && context.computeOnClient(mc -> mc.gui.screen() instanceof dev.nogadabot.SettingsScreen), "버튼 " + toggles + "개, 닫으면 처음 설정으로");
			context.setScreen(() -> null);
			context.waitTicks(100);
			menu();

			server("give @a iron_helmet");
			server("give @a iron_chestplate");

			// 나무 3그루와, 원목으로 지은 집
			server("tp @a 0.5 -60 0.5 0 0");
			context.waitTicks(5);
			// 잎이 땅 가까이까지 내려온 낮은 참나무
			server("fill 4 -59 4 8 -58 8 oak_leaves[persistent=false,distance=2]");
			server("fill 6 -60 6 6 -57 6 oak_log");
			server("place feature minecraft:oak -7 -60 9");
			server("place feature minecraft:birch 2 -60 14");
			server("place feature minecraft:birch 9 -60 16");
			server("fill -4 -60 -8 0 -57 -4 oak_log hollow");
			server("setblock -2 -58 -4 oak_planks");
			context.waitTicks(10);
			say("bot wood 12");
			context.waitTicks(60);
			context.takeScreenshot("wood");
			int t = run(3000, 200);
			boolean worn = context.computeOnClient(mc -> !mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()
					&& !mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty());
			check("갑옷 입기", worn, "투구와 흉갑 " + worn);
			boolean house = world.getServer().computeOnServer(s -> {
				var l = s.overworld();
				int n = 0;
				for (int x = -4; x <= 0; x++) for (int z = -8; z <= -4; z++) for (int y = -60; y <= -57; y++)
					if (l.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).is(net.minecraft.world.level.block.Blocks.OAK_LOG)) n++;
				log("집에 남은 원목 " + n);
				return n == 5 * 5 * 4 - 3 * 3 * 2 - 1;
			});
			check("벌목", count("_log") >= 12 && house, "원목 " + count("_log") + "개, 집 원목 그대로=" + house + ", " + t + "틱");

			fight("거미", "spider", 1, 9, 900);
			fight("크리퍼", "creeper", 1, 9, 1200);
			fight("좀비 4마리", "zombie", 4, 8, 1500);
			fight("엔더맨", "enderman", 1, 6, 900);
			server("fill 40 -60 56 40 -56 56 stone");
			fight("못 닿는 스켈레톤", "skeleton", 1, 14, 900);
			server("fill 40 -60 56 40 -56 56 air");
			noShield = true;
			server("fill 36 -60 64 38 -57 64 stone");
			fight("스켈레톤 (방패 없음)", "skeleton", 1, 11, 1200);
			fight("크리퍼 (방패 없음)", "creeper", 1, 9, 1200);
			noShield = false;
			seal();
			controls();
			lastResort();
		} finally {
			context.runOnClient(mc -> Bot.INSTANCE.stop("테스트 끝"));
			context.waitTicks(2);
			try {
				world.close();
			} catch (Throwable e) {
				log("월드 닫기 " + e);
			}
		}
	}

	/** 메뉴를 키로 열고 마우스로 눌러 보기 */
	private void menu() {
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_SEMICOLON);
		context.waitTicks(5);
		boolean open = context.computeOnClient(mc -> mc.gui.screen() instanceof dev.nogadabot.MenuScreen);
		context.takeScreenshot("menu");
		int[] size = context.computeOnClient(mc -> new int[] {mc.gui.screen().width, mc.gui.screen().height, mc.getWindow().getWidth()});
		double scale = size[2] / (double) size[0];
		int left = (size[0] - 220) / 2;
		int top = Math.max(0, (size[1] - 220) / 2) + 10;
		// 철 칸을 고르고, +16, 예약에 추가, 원목도 추가
		clickAt(left + 11 + 18 + 9, top + 27, scale);
		clickAt(left + 149, top + 68, scale);
		clickAt(left + 160, top + 92, scale);
		clickAt(left + 11 + 9, top + 45, scale);
		clickAt(left + 160, top + 92, scale);
		context.waitTicks(3);
		context.getInput().setCursorPos((left + 11 + 18 + 9) * scale, (top + 27) * scale);
		context.waitTicks(3);
		context.takeScreenshot("menu_queue");
		String queue = context.computeOnClient(mc -> dev.nogadabot.Jobs.queue().stream().map(dev.nogadabot.Job::text).toList().toString());
		// 예약 빼기
		clickAt(left + 11 + 9, top + 125, scale);
		clickAt(left + 11 + 9, top + 125, scale);
		int after = context.computeOnClient(mc -> dev.nogadabot.Jobs.queue().size());
		// 개수 칸에 직접 적기: 글자는 안 들어가고, 비우면 시작 버튼이 꺼짐
		clickAt(left + 87, top + 68, scale);
		for (int i = 0; i < 4; i++) context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE);
		context.waitTicks(2);
		boolean off = !startActive();
		context.getInput().typeChars("3a00");
		context.waitTicks(3);
		context.takeScreenshot("menu_typed");
		boolean on = startActive();
		clickAt(left + 160, top + 92, scale);
		String typed = context.computeOnClient(mc -> dev.nogadabot.Jobs.queue().stream().map(dev.nogadabot.Job::text).toList().toString());
		clickAt(left + 11 + 9, top + 125, scale);
		clickAt(left + 187, top + 68, scale);
		context.takeScreenshot("menu_endless");
		clickAt(left + 160, top + 92, scale);
		String endless = context.computeOnClient(mc -> dev.nogadabot.Jobs.queue().stream().map(dev.nogadabot.Job::text).toList().toString());
		clickAt(left + 11 + 9, top + 125, scale);
		check("개수 직접 입력", off && on && typed.equals("[벌목 300개]") && endless.equals("[벌목 끝없이]"), "비우면 꺼짐=" + off + ", " + typed + " " + endless);
		clickAt(left + 176, top + 148, scale);
		context.getInput().typeChars("120");
		context.waitTicks(3);
		context.takeScreenshot("goto");
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_SEMICOLON);
		context.waitTicks(3);
		boolean closed = context.computeOnClient(mc -> mc.gui.screen() == null);
		check("메뉴", open && closed && queue.equals("[철 80개, 벌목 80개]") && after == 0, "열림=" + open + ", 예약 " + queue + ", 뺀 뒤 " + after + "개, 닫힘=" + closed);
	}

	private boolean startActive() {
		return context.computeOnClient(mc -> {
			List<net.minecraft.client.gui.components.AbstractWidget> found = new ArrayList<>();
			find(mc.gui.screen(), b -> b.getMessage().getString().equals("시작"), found);
			return found.get(0).active;
		});
	}

	private void clickAt(double x, double y, double scale) {
		context.getInput().setCursorPos(x * scale, y * scale);
		context.waitTicks(1);
		context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private boolean noShield;

	/** 직접 움직이면 멈추는지, 정지 키가 되는지, 토템을 드는지 */
	private void controls() {
		server("kill @e[type=!player]");
		kit();
		server("tp @a 40.5 -60 40.5 0 0");
		context.waitTicks(5);
		say("bot home");
		server("tp @a 40.5 -60 70.5 180 0");
		context.waitTicks(60);
		say("bot home go");
		context.waitTicks(20);
		boolean ran = context.computeOnClient(mc -> Bot.INSTANCE.active());
		context.getInput().holdKeyFor(o -> o.keyLeft, 2);
		context.waitTicks(2);
		check("직접 움직이면 정지", ran && !context.computeOnClient(mc -> Bot.INSTANCE.active()), state());
		say("bot home go");
		context.waitTicks(10);
		ran = context.computeOnClient(mc -> Bot.INSTANCE.active());
		context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_APOSTROPHE);
		context.waitTicks(2);
		check("정지 키", ran && !context.computeOnClient(mc -> Bot.INSTANCE.active()), state());

		server("give @a totem_of_undying");
		server("damage @p 11");
		context.waitTicks(3);
		say("bot home go");
		context.waitTicks(15);
		String off = context.computeOnClient(mc -> mc.player.getOffhandItem().getItem().toString());
		check("토템", off.contains("totem"), "왼손 " + off + ", " + state());
		context.runOnClient(mc -> Bot.INSTANCE.stop("다음 테스트"));
	}

	private void lastResort() {
		kit();
		server("tp @a 40.5 -60 70.5 180 0");
		context.waitTicks(60);
		server("summon zombie 40.5 -60 65.5");
		server("damage @p 17");
		context.waitTicks(2);
		say("bot home go");
		for (int i = 0; i < 40 && context.computeOnClient(mc -> mc.level != null); i++) context.waitTick();
		check("최후의 수단", context.computeOnClient(mc -> mc.level == null), "서버에서 나감");
	}

	/** 굴 안에서 피가 적을 때 막고 회복하는지 */
	private void seal() {
		server("kill @e[type=!player]");
		kit();
		server("fill 60 -60 0 70 -54 30 stone");
		server("fill 65 -60 0 65 -59 25 air");
		server("tp @a 65.5 -60 24.5 180 0");
		context.waitTicks(10);
		say("bot home");
		server("tp @a 65.5 -60 2.5 0 0");
		context.waitTicks(80);
		server("damage @p 13");
		context.waitTicks(3);
		say("bot home go");
		server("summon zombie 65.5 -60 14.5 {PersistenceRequired:1b,Tags:[\"z\"]}");
		boolean closed = false;
		int t = 0;
		for (; t < 1500; t += 5) {
			context.waitTicks(5);
			String s = state();
			if (t % 40 == 0) log("굴 " + t + " " + s);
			if (s.contains("막힌 굴") && !closed) {
				closed = true;
				context.takeScreenshot("sealed");
			}
			if (!context.computeOnClient(mc -> Bot.INSTANCE.active())) break;
		}
		check("굴 막고 회복", closed && health() >= 14, "막음=" + closed + ", " + t + "틱, " + state());
		context.runOnClient(mc -> Bot.INSTANCE.stop("다음 테스트"));
	}

	private void open() {
		world = context.worldBuilder().adjustSettings(c -> {
			c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
			c.setDifficulty(net.minecraft.world.Difficulty.NORMAL);
		}).create();
		context.waitTicks(100);
		server("tick rate " + (LAG > 0 ? 20 : 60));
		server("time set day");
		lag();
	}

	private static final int LAG = Integer.parseInt(System.getenv().getOrDefault("BOT_LAG", "0"));

	/** 인터넷 서버처럼 오가는 패킷을 양쪽 다 늦춤 */
	private void lag() {
		if (LAG <= 0) return;
		context.runOnClient(mc -> {
			try {
				var connection = mc.player.connection.getConnection();
				var field = net.minecraft.network.Connection.class.getDeclaredField("channel");
				field.setAccessible(true);
				var pipe = ((io.netty.channel.Channel) field.get(connection)).pipeline();
				pipe.addBefore("packet_handler", "nogadabot_lag", new io.netty.channel.ChannelDuplexHandler() {
					@Override
					public void channelRead(io.netty.channel.ChannelHandlerContext c, Object msg) {
						c.executor().schedule(() -> c.fireChannelRead(msg), LAG, java.util.concurrent.TimeUnit.MILLISECONDS);
					}

					@Override
					public void write(io.netty.channel.ChannelHandlerContext c, Object msg, io.netty.channel.ChannelPromise promise) {
						c.executor().schedule(() -> c.writeAndFlush(msg, promise), LAG, java.util.concurrent.TimeUnit.MILLISECONDS);
					}
				});
				log("지연 " + LAG + "ms " + pipe.names());
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
		});
	}

	private void close() {
		context.runOnClient(mc -> Bot.INSTANCE.stop("테스트 끝"));
		context.waitTicks(2);
		world.close();
	}

	private String stones(boolean onServer) {
		java.util.function.Function<net.minecraft.world.level.Level, String> f = l -> {
			StringBuilder b = new StringBuilder();
			for (int x = 48; x <= 51; x++) for (int y = -60; y <= -57; y++) for (int z = 9; z <= 11; z++) {
				if (!l.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).isAir()) b.append("(").append(x).append(" ").append(y).append(" ").append(z).append(")");
			}
			return b.toString();
		};
		return onServer ? world.getServer().computeOnServer(s -> f.apply(s.overworld())) : context.computeOnClient(mc -> f.apply(mc.level));
	}

	private int blocks(int x1, int y1, int z1, int x2, int y2, int z2, String id) {
		return world.getServer().computeOnServer(s -> {
			int n = 0;
			for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) {
				var b = s.overworld().getBlockState(new net.minecraft.core.BlockPos(x, y, z)).getBlock();
				if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath().equals(id)) n++;
			}
			return n;
		});
	}

	/** 농사, 낚시, 구역 파기 */
	private void features() {
		open();
		try {
			kit();
			server("fill 10 -61 10 18 -61 18 farmland[moisture=7]");
			server("setblock 14 -61 14 water");
			server("fill 10 -60 10 18 -60 18 wheat[age=7]");
			server("setblock 14 -60 14 air");
			server("fill 10 -60 10 12 -60 12 carrots[age=7]");
			server("fill 17 -60 17 18 -60 18 wheat[age=2]");
			server("tp @a 8.5 -60 14.5 270 0");
			context.waitTicks(10);
			say("bot farm 30");
			context.waitTicks(60);
			context.takeScreenshot("farm");
			int t = run(4000, 400);
			int crops = blocks(10, -60, 10, 18, -60, 18, "wheat") + blocks(10, -60, 10, 18, -60, 18, "carrots");
			int farmland = blocks(10, -61, 10, 18, -61, 18, "farmland");
			check("농사", count(":wheat") >= 15 && crops >= 76 && farmland >= 79, "밀 " + count(":wheat") + ", 당근 " + count(":carrot") + ", 밭에 있는 작물 " + crops + "/80, 밭 " + farmland + "/80, " + t + "틱, " + state());

			kit();
			server("fill 28 -64 8 40 -61 20 water");
			server("give @a fishing_rod[enchantments={lure:3}]");
			server("tp @a 26.5 -60 14.5 270 35");
			context.waitTicks(20);
			say("bot fish 3");
			context.waitTicks(80);
			context.takeScreenshot("fish");
			t = run(5000, 400);
			int fish = context.computeOnClient(mc -> {
				int n = 0;
				for (int i = 0; i < 36; i++) if (!mc.player.getInventory().getItem(i).isEmpty()) n++;
				return n;
			});
			check("낚시", t < 5000, t + "틱, 찬 칸 " + fish + ", " + state());

			kit();
			server("fill 48 -60 8 62 -56 22 stone");
			server("fill 48 -55 8 62 -55 22 grass_block");
			server("setblock 57 -58 14 lava");
			server("give @a iron_shovel");
			server("tp @a 50.5 -54 10.5 270 40");
			context.waitTicks(10);
			say("bot home");
			context.runOnClient(mc -> {
				dev.nogadabot.Config.setPlace("dig1", "minecraft:overworld", new dev.nogadabot.core.P(52, -60, 12));
				dev.nogadabot.Config.setPlace("dig2", "minecraft:overworld", new dev.nogadabot.core.P(56, -55, 16));
			});
			say("bot dig");
			context.waitTicks(400);
			context.takeScreenshot("dig");
			t = run(6000, 400);
			int left = blocks(52, -60, 12, 56, -55, 16, "stone") + blocks(52, -60, 12, 56, -55, 16, "grass_block");
			boolean home = context.computeOnClient(mc -> mc.player.getY() > -55);
			check("구역 파기 (구덩이)", left <= 8 && home, "안에 남은 블록 " + left + " (계단 6, 용암 옆 1), 위로 나옴=" + home + ", " + t + "틱, " + state());
			server("tp @a 45.5 -60 10.5 270 0");
			context.waitTicks(10);
			context.runOnClient(mc -> {
				dev.nogadabot.Config.setPlace("home", "minecraft:the_end", new dev.nogadabot.core.P(0, 0, 0));
				dev.nogadabot.Config.setPlace("dig1", "minecraft:overworld", new dev.nogadabot.core.P(48, -60, 9));
				dev.nogadabot.Config.setPlace("dig2", "minecraft:overworld", new dev.nogadabot.core.P(51, -57, 11));
			});
			say("bot dig");
			t = run(4000, 400);
			log("남은 돌 서버 " + stones(true) + " 클라 " + stones(false));
			context.waitTicks(40);
			log("2초 뒤 서버 " + stones(true) + " 클라 " + stones(false));
			left = blocks(48, -60, 9, 51, -57, 11, "stone");
			check("구역 파기 (옆에서)", left <= 4, "안에 남은 블록 " + left + " (계단 4), " + t + "틱, " + state());
			context.takeScreenshot("dig_done");
		} finally {
			close();
		}
	}

	/** 사냥, 굽기, 사탕수수와 호박 */
	private void more() {
		open();
		try {
			kit();
			server("fill 10 -61 10 16 -61 10 sand");
			server("fill 10 -61 11 16 -61 11 water");
			for (int y = -60; y <= -58; y++) server("fill 10 " + y + " 10 16 " + y + " 10 sugar_cane");
			server("setblock 12 -61 15 farmland[moisture=7]");
			server("setblock 13 -60 15 pumpkin");
			server("setblock 12 -60 15 attached_pumpkin_stem[facing=east]");
			server("setblock 16 -60 15 pumpkin");
			server("tp @a 13.5 -60 7.5 0 0");
			context.waitTicks(10);
			say("bot farm 8");
			int t = run(2500, 400);
			int cane = blocks(10, -60, 10, 16, -60, 10, "sugar_cane");
			check("사탕수수와 호박", count("sugar_cane") >= 12 && cane == 7 && count(":pumpkin") == 1 && blocks(16, -60, 15, 16, -60, 15, "pumpkin") == 1,
					"사탕수수 " + count("sugar_cane") + ", 남은 밑동 " + cane + "/7, 호박 " + count(":pumpkin") + ", " + t + "틱, " + state());

			kit();
			server("give @a raw_iron 24");
			server("give @a beef 6");
			server("give @a coal 10");
			for (int i = 0; i < 3; i++) server("setblock " + (30 + i * 2) + " -60 12 furnace");
			server("setblock 36 -60 12 smoker");
			server("tp @a 32.5 -60 9.5 0 0");
			context.waitTicks(10);
			say("bot smelt");
			context.waitTicks(100);
			context.takeScreenshot("smelt");
			t = run(5000, 400);
			check("굽기", count("iron_ingot") == 24 && count("cooked_beef") == 38, "철괴 " + count("iron_ingot") + "/24, 구운 고기 " + count("cooked_beef") + "/38, 남은 석탄 " + count(":coal") + ", " + t + "틱, " + state());

			kit();
			server("time set midnight");
			context.getInput().resizeWindow(160, 120);
			// 타워처럼: 눈높이에 한 칸 틈이 있는 벽 뒤 1x1 칸에 좀비
			server("fill 49 -60 28 51 -56 30 stone");
			server("fill 50 -59 29 50 -57 29 air");
			server("setblock 50 -59 28 air");
			server("tp @a 50.5 -60 26.9 0 0");
			context.waitTicks(10);
			say("bot hunt 4");
			for (int i = 0; i < 4; i++) server("summon zombie 50.5 -59 29.5 {PersistenceRequired:1b}");
			context.waitTicks(30);
			context.takeScreenshot("hunt");
			t = run(2500, 200);
			boolean hunted = !context.computeOnClient(mc -> Bot.INSTANCE.active());
			check("사냥", hunted && health() > 0, t + "틱, " + state());

			// 옆에 있는 소는 휩쓸기로도 안 맞아야 함
			kit();
			server("kill @e[type=!player]");
			server("tp @a 70.5 -60 40.5 0 0");
			context.waitTicks(10);
			say("bot hunt 1");
			server("summon cow 71.7 -60 42.6 {NoAI:1b}");
			server("summon zombie 70.5 -60 42.8 {NoAI:1b,PersistenceRequired:1b}");
			t = run(400, 200);
			float cow = context.computeOnClient(mc -> {
				for (var e : mc.level.entitiesForRendering()) if (e.getType().toString().contains("cow")) return ((net.minecraft.world.entity.LivingEntity) e).getHealth();
				return -1f;
			});
			check("옆에 있는 소 안 때리기", cow == 10 && !context.computeOnClient(mc -> Bot.INSTANCE.active()), "소 체력 " + cow + ", " + t + "틱, " + state());
		} finally {
			close();
		}
	}

	/** 예약 이어달리기, 멈췄다 이어서, 죽은 곳에서 물건 줍기 */
	private void flow() {
		open();
		try {
			kit();
			server("fill 10 -61 10 14 -61 14 farmland[moisture=7]");
			server("fill 10 -60 10 14 -60 14 wheat[age=7]");
			for (int i = 0; i < 4; i++) server("place feature minecraft:birch " + (22 + i * 6) + " -60 12");
			server("tp @a 12.5 -60 7.5 0 0");
			context.waitTicks(10);
			say("bot home");
			context.runOnClient(mc -> {
				dev.nogadabot.Jobs.add(new dev.nogadabot.Job(dev.nogadabot.Job.Kind.FARM, null, 10));
				dev.nogadabot.Jobs.add(new dev.nogadabot.Job(dev.nogadabot.Job.Kind.WOOD, null, 8));
				dev.nogadabot.Jobs.next();
			});
			int t = run(5000, 400);
			boolean home = context.computeOnClient(mc -> mc.player.position().distanceTo(new net.minecraft.world.phys.Vec3(12.5, -60, 7.5)) < 4);
			check("예약", count(":wheat") >= 8 && count("_log") >= 8 && home, "밀 " + count(":wheat") + ", 원목 " + count("_log") + ", 집에 옴=" + home + ", " + t + "틱");

			kit();
			server("fill 10 -60 10 14 -60 14 wheat[age=7]");
			context.waitTicks(5);
			say("bot farm 20");
			context.waitTicks(120);
			int before = context.computeOnClient(mc -> Bot.INSTANCE.active() ? Bot.INSTANCE.task().done() : -1);
			say("bot stop");
			String last = context.computeOnClient(mc -> dev.nogadabot.Jobs.last() == null ? "없음" : dev.nogadabot.Jobs.last().text());
			context.waitTicks(20);
			say("bot resume");
			t = run(3000, 400);
			check("이어서 하기", before > 0 && last.equals("농사 " + (20 - before) + "개") && context.computeOnClient(mc -> dev.nogadabot.Jobs.last() == null),
					before + "개에서 멈춤, 기억한 일: " + last + ", " + t + "틱");

			kit();
			server("tp @a 40.5 -60 40.5 0 0");
			server("spawnpoint @a 12 -60 4");
			context.waitTicks(10);
			say("bot wood 50");
			context.waitTicks(20);
			server("kill @a");
			context.waitTicks(20);
			context.runOnClient(mc -> mc.player.respawn());
			context.waitTicks(40);
			context.setScreen(() -> null);
			context.waitTicks(5);
			int empty = count("diamond_sword");
			say("bot death");
			t = run(3000, 200);
			check("죽은 곳에서 줍기", empty == 0 && count("diamond_sword") == 1 && count("diamond_pickaxe") == 2, "검 " + count("diamond_sword") + ", 곡괭이 " + count("diamond_pickaxe") + ", 고기 " + count("cooked_beef") + ", " + t + "틱, " + state());
		} finally {
			close();
		}
	}

	/** 모래와 흙 모으기, 끝나면 상자에 넣기, 상자 여러 개, 문 열고 지나가기 */
	private void gather() {
		open();
		try {
			kit();
			server("give @a diamond_shovel");
			server("fill 10 -63 10 24 -61 24 sand");
			server("fill 18 -60 18 20 -60 20 oak_planks");
			server("tp @a 12.5 -60 7.5 0 0");
			context.waitTicks(10);
			say("bot home");
			int t0 = blocks(10, -63, 10, 24, -61, 24, "sand");
			say("bot sand 100");
			context.waitTicks(150);
			context.takeScreenshot("sand");
			int t = run(5000, 400);
			int near = 0;
			for (int y = -63; y <= -61; y++) near += blocks(16, y, 16, 22, y, 22, "sand");
			check("모래", count(":sand") >= 100 && near == 147, "모래 " + count(":sand") + ", 건물 둘레 " + near + "/147, 전체 " + t0 + " 중 " + blocks(10, -63, 10, 24, -61, 24, "sand") + " 남음, " + t + "틱, " + state());

			// 상자 두 개, 첫 번째는 꽉 참
			kit();
			server("setblock 40 -60 40 chest");
			server("setblock 44 -60 40 chest");
			for (int i = 0; i < 27; i++) server("item replace block 40 -60 40 container." + i + " with paper 64");
			context.runOnClient(mc -> {
				dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(40, -60, 40));
				dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(44, -60, 40));
				dev.nogadabot.Config.storeAfter = true;
			});
			server("tp @a 42.5 -60 44.5 0 0");
			context.waitTicks(10);
			say("bot dirt 20");
			t = run(4000, 400);
			boolean home = context.computeOnClient(mc -> mc.player.position().distanceTo(new net.minecraft.world.phys.Vec3(12.5, -60, 7.5)) < 4);
			check("흙 캐고 상자에 넣고 집으로", count(":dirt") <= 32 && home, "남은 흙 " + count(":dirt") + ", 조약돌 " + count("cobblestone") + ", 집에 옴=" + home + ", " + t + "틱, " + state());
			context.runOnClient(mc -> {
				dev.nogadabot.Config.storeAfter = false;
			});

			// 문 두 개 있는 집을 지나서만 갈 수 있음
			server("fill 60 -61 60 66 -57 66 stone_bricks hollow");
			server("setblock 63 -60 60 oak_door[half=lower,facing=south]");
			server("setblock 63 -59 60 oak_door[half=upper,facing=south]");
			server("tp @a 63.5 -60 63.5 0 0");
			context.waitTicks(10);
			say("bot goto 63 50");
			t = run(1500, 200);
			int z = context.computeOnClient(mc -> mc.player.blockPosition().getZ());
			check("문 열고 나가기", z < 54, t + "틱, " + state());
		} finally {
			close();
		}
	}

	/** 자연 월드에서 먼 좌표까지 갔다가 집으로 */
	private void trip() {
		world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
			c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
			c.setDifficulty(net.minecraft.world.Difficulty.NORMAL);
			c.setSeed(System.getenv().getOrDefault("BOT_SEED", "nogada"));
		}).create();
		try {
			context.waitTicks(100);
			server("tick rate 40");
			server("time set day");
			server("execute as @a at @s positioned over motion_blocking_no_leaves run tp @s ~ ~ ~");
			context.waitTicks(20);
			kit();
			say("bot home");
			var from = context.computeOnClient(mc -> mc.player.blockPosition());
			int x = from.getX() + 300;
			int z = from.getZ() - 200;
			log("시작 " + state());
			say("bot goto " + x + " " + z);
			int t = run(8000, 400);
			int off = context.computeOnClient(mc -> Math.abs(mc.player.blockPosition().getX() - x) + Math.abs(mc.player.blockPosition().getZ() - z));
			check("먼 좌표로", off < 6, off + "칸 차이, " + t + "틱, " + state());
			context.takeScreenshot("trip");
			say("bot home go");
			t = run(8000, 400);
			int back = context.computeOnClient(mc -> mc.player.blockPosition().distManhattan(from));
			check("먼 데서 집으로", back < 6, back + "칸 차이, " + t + "틱, " + state());
		} finally {
			close();
		}
	}

	private void wild() {
		world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
			c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
			c.setDifficulty(net.minecraft.world.Difficulty.NORMAL);
			c.setSeed(System.getenv().getOrDefault("BOT_SEED", "nogada"));
		}).create();
		context.waitTicks(100);
		server("tick rate 40");
		server("time set day");
		server("execute as @a at @s positioned over motion_blocking_no_leaves run tp @s ~ ~ ~");
		context.waitTicks(20);
		kit();
		say("bot home");
	}

	/** 밤에 바깥에서 일하면서 살아남는지 */
	private void night() {
		wild();
		try {
			server("time set 13500");
			server("give @a diamond_shovel");
			say("bot wood 60");
			int t = run(9000, 200);
			check("밤에 벌목", health() > 0 && count("_log") >= 60, "원목 " + count("_log") + ", " + t + "틱, " + state());
			context.takeScreenshot("night");
			server("time set 13500");
			say("bot dirt 60");
			t = run(5000, 200);
			check("밤에 흙", health() > 0 && count(":dirt") >= 60, "흙 " + count(":dirt") + ", " + t + "틱, " + state());
			log("먹은 고기 " + (32 - count("cooked_beef")));
		} finally {
			close();
		}
	}

	/** 센 몬스터와 특이한 몬스터들. 봇이 서버를 나가는 것도 살아남은 것으로 침 */
	private void boss() {
		for (String m : new String[] {"witch", "blaze", "pillager", "vindicator", "ravager", "phantom", "slime", "drowned", "warden"}) {
			open();
			try {
				server("kill @e[type=!player]");
				server("time set midnight");
				kit();
				for (String a : new String[] {"head iron_helmet", "chest iron_chestplate", "legs iron_leggings", "feet iron_boots"}) server("item replace entity @a armor." + a.replace(" ", " with "));
				server("tp @a 40.5 -60 40.5 0 0");
				context.waitTicks(10);
				say("bot home");
				server("tp @a 40.5 -60 90.5 180 0");
				context.waitTicks(5);
				say("bot home go");
				for (int i = 0; i < (m.equals("blaze") ? 2 : 1); i++) at("summon " + m + " ~" + (i * 3) + " ~1 ~-12 {PersistenceRequired:1b}");
				float min = 20;
				int t = 0;
				boolean out = false;
				boolean dead = false;
				for (; t < 1200 && !out && !dead; t += 10) {
					context.waitTicks(10);
					float hp = context.computeOnClient(mc -> mc.level == null || mc.player == null ? -1f : mc.player.getHealth());
					out = hp < 0;
					dead = hp == 0;
					if (!out) min = Math.min(min, hp);
					if (t % 100 == 0) log(t + " " + state());
					if (!out && !context.computeOnClient(mc -> Bot.INSTANCE.active())) break;
				}
				check("센 몬스터 " + m, !dead, (out ? "서버에서 나감, " : "") + "가장 적었던 피 " + min + ", " + t + "틱, " + state());
			} finally {
				try {
					close();
				} catch (Throwable e) {
					log("월드 닫기 " + e);
				}
			}
		}
	}

	/** 굴에서 작은 구멍 너머로 공격하는 몬스터: 못 닿으면 구멍을 막고 지나감 */
	private void plug() {
		for (String m : new String[] {"witch", "skeleton"}) {
			open();
			try {
				kit();
				server("time set midnight");
				server("fill 60 -60 0 76 -54 30 stone");
				server("fill 65 -60 0 65 -59 25 air");
				server("fill 69 -60 10 73 -58 14 air");
				server("fill 66 -59 12 68 -59 12 air");
				server("tp @a 65.5 -60 24.5 180 0");
				context.waitTicks(10);
				say("bot home");
				server("tp @a 65.5 -60 10.5 0 0");
				context.waitTicks(5);
				server("summon " + m + " 70.5 -60 12.5 {PersistenceRequired:1b}");
				context.waitTicks(10);
				server("tp @a 65.5 -60 12.5 270 0");
				context.runOnClient(mc -> {
					dev.nogadabot.Config.setPlace("dig1", "minecraft:overworld", new dev.nogadabot.core.P(61, -60, 10));
					dev.nogadabot.Config.setPlace("dig2", "minecraft:overworld", new dev.nogadabot.core.P(64, -59, 14));
				});
				context.waitTicks(20);
				say("bot dig");
				int t = run(2500, 40);
				int hole = blocks(66, -59, 12, 68, -59, 12, "cobblestone");
				check("구멍 막기 " + m, health() > 0 && !context.computeOnClient(mc -> Bot.INSTANCE.active()), "막은 돌 " + hole + ", " + t + "틱, " + state());
			} finally {
				close();
			}
		}
	}

	/** 채팅창이나 인벤을 열어 둔 채로도 계속 일하는지 */
	private void screens() {
		open();
		try {
			kit();
			server("setblock 14 -60 7 chest");
			context.runOnClient(mc -> {
				dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(14, -60, 7));
				dev.nogadabot.Config.storeAfter = true;
			});
			server("tp @a 12.5 -60 7.5 0 0");
			context.waitTicks(10);
			say("bot home");
			for (int i = 0; i < 2; i++) {
				boolean chat = i == 0;
				kit();
				// 핫바가 차 있어야 캔 흙이 인벤으로 감
				for (int k = 0; k < 3; k++) server("give @a stone_hoe");
				context.waitTicks(5);
				say("bot dirt 12");
				context.setScreen(() -> chat ? new net.minecraft.client.gui.screens.ChatScreen("", false)
						: new net.minecraft.client.gui.screens.inventory.InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
				int t = run(2500, 200);
				int stored = world.getServer().computeOnServer(s -> {
					int n = 0;
					if (s.overworld().getBlockEntity(new net.minecraft.core.BlockPos(14, -60, 7)) instanceof net.minecraft.world.Container c) {
						for (int k = 0; k < c.getContainerSize(); k++) if (c.getItem(k).getItem().toString().endsWith(":dirt")) n += c.getItem(k).getCount();
					}
					return n;
				});
				check(chat ? "채팅창 켠 채로" : "인벤 켠 채로", stored >= 12 * (i + 1), "상자에 흙 " + stored + ", " + t + "틱, " + state());
			}
		} finally {
			context.runOnClient(mc -> dev.nogadabot.Config.storeAfter = false);
			close();
		}
	}

	/** Mod Menu의 설정 버튼이 설정 화면을 여는지 */
	private void modMenu() {
		boolean loaded = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("modmenu");
		String shown = context.computeOnClient(mc -> {
			for (var e : net.fabricmc.loader.api.FabricLoader.getInstance().getEntrypointContainers("modmenu", Object.class)) {
				if (!e.getProvider().getMetadata().getId().equals("nogadabot")) continue;
				try {
					Object factory = e.getEntrypoint().getClass().getMethod("getModConfigScreenFactory").invoke(e.getEntrypoint());
					var create = Class.forName("com.terraformersmc.modmenu.api.ConfigScreenFactory").getMethods()[0];
					Object screen = create.invoke(factory, mc.gui.screen());
					mc.gui.setScreen((net.minecraft.client.gui.screens.Screen) screen);
					return screen.getClass().getSimpleName();
				} catch (ReflectiveOperationException x) {
					return x.toString();
				}
			}
			return "없음";
		});
		context.waitTicks(5);
		context.takeScreenshot("modmenu_settings");
		check("Mod Menu 설정 버튼", loaded && shown.equals("SettingsScreen"), "Mod Menu 켜짐=" + loaded + ", 화면 " + shown);
		context.setScreen(() -> null);
	}

	private void fillChest(int x, int y, int z, String... items) {
		for (int i = 0; i < items.length; i++) if (!items[i].isEmpty()) server("item replace block " + x + " " + y + " " + z + " container." + i + " with " + items[i]);
	}

	/** 상자 안을 줄마다 한 줄로 */
	private List<String> look(int x, int y, int z) {
		return world.getServer().computeOnServer(s -> {
			List<String> out = new ArrayList<>();
			var l = s.overworld();
			var at = new net.minecraft.core.BlockPos(x, y, z);
			var state = l.getBlockState(at);
			net.minecraft.world.Container c = state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock b
					? net.minecraft.world.level.block.ChestBlock.getContainer(b, state, l, at, true) : (net.minecraft.world.Container) l.getBlockEntity(at);
			for (int i = 0; i < c.getContainerSize(); i++) {
				var it = c.getItem(i);
				out.add(it.isEmpty() ? "" : it.getItem().toString().replace("minecraft:", "") + " " + it.getCount());
			}
			return out;
		});
	}

	private static void rows(String title, List<String> items) {
		log(title);
		for (int r = 0; r < items.size(); r += 9) if (items.subList(r, r + 9).stream().anyMatch(i -> !i.isEmpty())) log("  | " + String.join(" | ", items.subList(r, r + 9)));
	}

	private static java.util.Map<String, Integer> total(List<String> items) {
		var out = new java.util.TreeMap<String, Integer>();
		for (String i : items) if (!i.isEmpty()) out.merge(i.split(" ")[0], Integer.parseInt(i.split(" ")[1]), Integer::sum);
		return out;
	}

	private List<String> mine() {
		return world.getServer().computeOnServer(s -> {
			List<String> out = new ArrayList<>();
			var inv = s.getPlayerList().getPlayers().get(0).getInventory();
			for (int i = 0; i < 36; i++) out.add(inv.getItem(i).isEmpty() ? "" : inv.getItem(i).getItem().toString().replace("minecraft:", "") + " " + inv.getItem(i).getCount());
			return out;
		});
	}

	/** 상자 정리 */
	private void sort() {
		open();
		try {
			kit();
			// 상자 하나 (지정 안 하고 바라보기만)
			server("setblock 10 -60 10 chest[facing=north]");
			fillChest(10, -60, 10, "oak_fence 10", "", "stone_sword", "oak_log 40", "bread 12", "diamond 5", "oak_planks 64", "", "oak_trapdoor 3",
					"iron_pickaxe[damage=30]", "cobblestone 20", "birch_planks 12", "oak_log 30", "bone 7", "wooden_pickaxe", "raw_iron 33", "oak_planks 20", "string 3",
					"", "diamond_pickaxe", "iron_helmet", "cobblestone 50", "stripped_oak_log 9", "birch_log 5", "glass 16", "name_tag 1", "wheat_seeds 40");
			var before = total(look(10, -60, 10));
			var mineBefore = total(mine());
			server("tp @a 10.5 -60 8.5 0 25");
			context.waitTicks(20);
			say("bot sort");
			context.waitTicks(80);
			context.takeScreenshot("sorting");
			int t = run(2000, 200);
			var now = look(10, -60, 10);
			rows("상자 하나", now);
			String seen = now.stream().filter(i -> !i.isEmpty()).map(i -> i.split(" ")[0]).toList().toString();
			boolean order = seen.startsWith("[diamond_pickaxe, iron_pickaxe, wooden_pickaxe, stone_sword, iron_helmet, diamond, raw_iron, oak_log, oak_log, stripped_oak_log, birch_log, oak_planks, oak_planks, birch_planks, oak_fence, oak_trapdoor, cobblestone, cobblestone");
			check("상자 하나 정리", order && total(now).equals(before) && total(mine()).equals(mineBefore), t + "틱, " + state());

			// 상자 세 개 (하나는 큰 상자), 종류별로 나누기
			server("setblock 20 -60 10 chest[facing=north,type=left]");
			server("setblock 21 -60 10 chest[facing=north,type=right]");
			server("setblock 24 -60 10 chest[facing=north]");
			server("setblock 27 -59 10 barrel");
			fillChest(20, -60, 10, "oak_log 64", "iron_ingot 20", "cobblestone 64", "iron_axe", "bread 3", "oak_stairs 7", "gunpowder 4", "cobblestone 64", "dirt 30");
			fillChest(24, -60, 10, "cobblestone 10", "coal 64", "coal 12", "diamond_sword", "oak_log 13", "white_wool 30", "oak_door 2", "carrot 40", "iron_ingot 5");
			fillChest(27, -59, 10, "iron_pickaxe", "spruce_log 64", "bone 9", "andesite 33", "redstone 44", "bricks 21", "bow", "rotten_flesh 40", "paper 12");
			int[][] at = {{20, -60, 10}, {24, -60, 10}, {27, -59, 10}};
			for (int[] c : at) context.runOnClient(mc -> dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(c[0], c[1], c[2])));
			server("tp @a 23.5 -60 7.5 180 0");
			sortAll("상자 세 개", at, true);

			// 흙을 캐면 돌·흙 상자로 가는지
			context.runOnClient(mc -> dev.nogadabot.Config.storeAfter = true);
			int stone = -1;
			for (int i = 0; i < at.length; i++) if (total(look(at[i][0], at[i][1], at[i][2])).containsKey("cobblestone")) stone = i;
			int had = total(look(at[stone][0], at[stone][1], at[stone][2])).getOrDefault("dirt", 0);
			say("bot dirt 10");
			t = run(3000, 400);
			int dirt = total(look(at[stone][0], at[stone][1], at[stone][2])).getOrDefault("dirt", 0);
			check("캔 흙이 맞는 상자로", dirt >= had + 10, "돌·흙 상자 " + (stone + 1) + ", 흙 " + had + " -> " + dirt + ", " + t + "틱, " + state());
			context.runOnClient(mc -> dev.nogadabot.Config.storeAfter = false);

			// 화면에서 '나무'를 누르고 통을 우클릭, '도구'와 '갑옷'은 가운데 상자를 우클릭
			choose("나무", "27.5 -60 7.5 0 3");
			context.takeScreenshot("picking");
			boolean opened = context.computeOnClient(mc -> mc.gui.screen() != null);
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_SEMICOLON);
			context.waitTicks(3);
			choose("도구", "24.5 -60 7.5 0 25");
			choose("갑옷", "24.5 -60 7.5 0 25");
			// 큰 상자를 몹 재료로 눌렀다가 다시 눌러서 빼기
			choose("몹 재료", "21.5 -60 7.5 0 25");
			context.getInput().pressKey(o -> o.keyUse);
			context.waitTicks(3);
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_SEMICOLON);
			context.waitTicks(3);
			context.takeScreenshot("chests");
			choose("나머지", "21.5 -60 7.5 0 25");
			context.setScreen(() -> null);
			server("tp @a 23.5 -60 7.5 0 0");
			kit();
			sortAll("나무는 통에, 도구는 가운데", at, true);
			var middle = total(look(24, -60, 10));
			check("우클릭으로 지정", !opened && middle.keySet().equals(java.util.Set.of("iron_pickaxe", "iron_axe", "diamond_sword", "bow")), "상자 안 열림=" + !opened + ", 도구 상자 " + middle);
			var barrel = total(look(27, -59, 10));
			check("직접 정한 상자", barrel.containsKey("oak_log") && barrel.containsKey("spruce_log") && barrel.containsKey("oak_door"), barrel.toString());

			// 정리하다가 좀비한테 맞아도, 중간에 멈춰도 물건이 안 없어지는지
			var all = new ArrayList<String>();
			for (int k = 0; k < 2; k++) {
				server("item replace block 20 -60 10 container.40 with spruce_log 50");
				server("item replace block 20 -60 10 container.41 with diamond_sword");
				server("item replace block 24 -60 10 container.20 with birch_log 50");
				server("item replace block 24 -60 10 container.21 with rotten_flesh 20");
				server("item replace block 27 -59 10 container.24 with cobblestone 31");
				server("item replace block 27 -59 10 container.25 with diamond 9");
				all.clear();
				for (int[] c : at) all.addAll(look(c[0], c[1], c[2]));
				all.addAll(mine());
				say("bot sort");
				for (int i = 0; i < 600 && !context.computeOnClient(mc -> Bot.INSTANCE.status().startsWith("종류별")); i++) context.waitTick();
				context.waitTicks(14);
				if (k == 0) {
					server("time set midnight");
					server("summon zombie 23.5 -60 5.5");
				} else {
					// 상자가 열린 채로 정지 키
					for (int i = 0; i < 100 && context.computeOnClient(mc -> mc.gui.screen() == null); i++) context.waitTick();
					context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_APOSTROPHE);
					context.waitTicks(3);
					check("상자 열린 채로 정지 키", context.computeOnClient(mc -> !Bot.INSTANCE.active() && mc.gui.screen() == null), state());
				}
				t = run(4000, 200);
				var end = new ArrayList<String>();
				for (int[] c : at) end.addAll(look(c[0], c[1], c[2]));
				end.addAll(mine());
				var was = total(all);
				var is = total(end);
				// 먹은 고기와 주운 좀비 고기는 빼고
				for (var m : List.of(was, is)) {
					m.remove("cooked_beef");
					m.remove("rotten_flesh");
				}
				check(k == 0 ? "정리 중에 좀비" : "정리 중에 정지", was.equals(is), t + "틱, " + state());
				if (!was.equals(is)) log(was + " / " + is);
			}
			server("time set day");
			server("kill @e[type=!player]");
			kit();

			// 나머지 상자가 없으면 갈 데 없는 물건은 그대로
			context.runOnClient(mc -> dev.nogadabot.Config.chests().forEach(c -> dev.nogadabot.Config.removeChest(c.dimension(), c.pos())));
			server("setblock 34 -60 10 chest[facing=north]");
			server("setblock 36 -60 10 chest[facing=north]");
			fillChest(34, -60, 10, "diamond 3", "cobblestone 5", "oak_log 2");
			fillChest(36, -60, 10, "oak_log 10", "bone 2", "coal 7");
			choose("나무", "34.5 -60 7.5 0 25");
			choose("광물", "36.5 -60 7.5 0 25");
			context.setScreen(() -> null);
			say("bot sort");
			t = run(2000, 200);
			var a = total(look(34, -60, 10)).toString();
			var b = total(look(36, -60, 10)).toString();
			check("나머지 상자 없이", a.equals("{cobblestone=5, oak_log=12}") && b.equals("{bone=2, coal=7, diamond=3}"), a + " " + b + ", " + t + "틱");
			context.runOnClient(mc -> dev.nogadabot.Config.chests().forEach(c -> dev.nogadabot.Config.removeChest(c.dimension(), c.pos())));

			// 꽉 찬 상자 두 개
			context.runOnClient(mc -> dev.nogadabot.Config.chests().forEach(c -> dev.nogadabot.Config.removeChest(c.dimension(), c.pos())));
			server("setblock 40 -60 10 chest[facing=north]");
			server("setblock 42 -60 10 chest[facing=north]");
			String[] kinds = {"oak_log 64", "cobblestone 64", "iron_ingot 64", "bone 64", "bread 64", "white_wool 64"};
			for (int i = 0; i < 27; i++) {
				server("item replace block 40 -60 10 container." + i + " with " + kinds[i % 6]);
				server("item replace block 42 -60 10 container." + i + " with " + kinds[(i * 5 + 1) % 6]);
			}
			int[][] two = {{40, -60, 10}, {42, -60, 10}};
			for (int[] c : two) context.runOnClient(mc -> dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(c[0], c[1], c[2])));
			server("tp @a 41.5 -60 7.5 0 0");
			sortAll("꽉 찬 상자 두 개", two, false);
		} finally {
			context.runOnClient(mc -> dev.nogadabot.Config.storeAfter = false);
			close();
		}
	}

	/** 정리하고, 물건이 그대로 있는지와 종류가 안 섞였는지 확인 */
	private void sortAll(String name, int[][] at, boolean apart) {
		var before = new ArrayList<String>();
		for (int[] c : at) before.addAll(look(c[0], c[1], c[2]));
		var mineBefore = total(mine());
		context.waitTicks(5);
		say("bot sort");
		int t = run(6000, 200);
		var after = new ArrayList<String>();
		int split = 0;
		var where = new java.util.HashMap<String, Integer>();
		for (int i = 0; i < at.length; i++) {
			var in = look(at[i][0], at[i][1], at[i][2]);
			rows(name + " " + (i + 1), in);
			after.addAll(in);
			for (String item : total(in).keySet()) if (where.put(item, i) != null) split++;
		}
		boolean same = total(before).equals(total(after)) && total(mine()).equals(mineBefore);
		check(name, same && (!apart || split == 0), "물건 그대로=" + same + ", 두 상자에 나뉜 물건 " + split + ", " + t + "틱, " + state());
		if (!same) log(total(before) + " / " + total(after) + " / " + mineBefore + " / " + total(mine()));
	}

	/** 화면에서 그 글자의 버튼을 마우스로 누름 */
	private void press(String text) {
		pressAt(b -> b.getMessage().getString().equals(text), 0);
	}

	/** 메뉴 → 상자 → 종류를 누르고, 그 자리로 가서 우클릭 */
	private void choose(String shelf, String at) {
		if (context.computeOnClient(mc -> mc.gui.screen() == null)) {
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_SEMICOLON);
			context.waitTicks(3);
		}
		if (context.computeOnClient(mc -> mc.gui.screen() instanceof dev.nogadabot.MenuScreen)) press("상자");
		press(shelf);
		server("tp @a " + at);
		context.waitTicks(8);
		context.getInput().pressKey(o -> o.keyUse);
		context.waitTicks(4);
	}

	private void pressAt(java.util.function.Predicate<net.minecraft.client.gui.components.AbstractWidget> which, int n) {
		double[] at = context.computeOnClient(mc -> {
			List<net.minecraft.client.gui.components.AbstractWidget> found = new ArrayList<>();
			find(mc.gui.screen(), which, found);
			var w = found.get(n);
			double scale = mc.getWindow().getWidth() / (double) mc.gui.screen().width;
			return new double[] {w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0, scale};
		});
		clickAt(at[0], at[1], at[2]);
		context.waitTicks(2);
	}

	private static void find(net.minecraft.client.gui.components.events.ContainerEventHandler c, java.util.function.Predicate<net.minecraft.client.gui.components.AbstractWidget> which,
			List<net.minecraft.client.gui.components.AbstractWidget> out) {
		for (var x : c.children()) {
			if (x instanceof net.minecraft.client.gui.components.AbstractWidget w && which.test(w)) out.add(w);
			if (x instanceof net.minecraft.client.gui.components.events.ContainerEventHandler h) find(h, which, out);
		}
	}

	/** 잎이 땅까지 덮은 나무와 잎으로 막힌 길 */
	private void leafy() {
		open();
		try {
			kit();
			server("tp @a 0.5 -60 0.5 0 0");
			// 잎으로 꽉 막힌 돌담 통로 너머에 잎에 파묻힌 나무
			server("fill -3 -60 3 3 -58 5 bricks");
			server("fill -20 -60 -3 -3 -58 3 bricks hollow");
			server("fill -3 -60 -3 3 -58 -3 bricks");
			server("fill 3 -60 -3 3 -58 3 bricks");
			server("fill -3 -60 -3 -3 -58 3 bricks");
			server("fill 0 -60 3 0 -59 5 air");
			server("fill 0 -60 5 0 -59 8 oak_leaves[persistent=false,distance=2]");
			server("fill -3 -60 8 3 -56 14 oak_leaves[persistent=false,distance=2]");
			server("fill 0 -60 11 0 -55 11 oak_log");
			// 사람이 놓은 잎 울타리는 그대로
			server("fill 6 -60 6 12 -59 6 oak_leaves[persistent=true]");
			context.waitTicks(10);
			context.takeScreenshot("leafy");
			say("bot wood 6");
			int t = run(3000, 200);
			int hedge = world.getServer().computeOnServer(s -> {
				int n = 0;
				for (int x = 6; x <= 12; x++) for (int y = -60; y <= -59; y++) if (!s.overworld().getBlockState(new net.minecraft.core.BlockPos(x, y, 6)).isAir()) n++;
				return n;
			});
			context.takeScreenshot("leafy_done");
			check("잎에 파묻힌 나무", count("_log") >= 6 && hedge == 14, "원목 " + count("_log") + "개, 사람이 놓은 잎 " + hedge + "/14, " + t + "틱, " + state());
		} finally {
			world.close();
		}
	}

	/** 주민작: 진짜 주민한테서 원하는 인챈트가 나올 때까지 */
	private void trade() {
		open();
		try {
			kit();
			server("give @a lectern");
			// 1칸에 가둔 주민, 그 앞에 독서대. 옆에는 다른 사서
			server("fill -1 -60 3 1 -59 5 glass");
			server("fill 0 -60 4 0 -59 4 air");
			server("setblock 0 -60 3 lectern[facing=north]");
			server("setblock 0 -59 3 air");
			server("fill 0 -58 3 0 -58 4 glass");
			server("summon villager 0.5 -60 4.5 {Tags:[\"a\"]}");
			server("tp @a 0.5 -60 1.5 0 30");
			context.waitTicks(40);
			context.runOnClient(mc -> {
				dev.nogadabot.Config.wishes = "";
				dev.nogadabot.Config.wishPrice = 64;
			});
			say("bot trade");
			context.waitTicks(5);
			context.takeScreenshot("enchants_empty");
			check("인챈트를 안 고르면 고르는 화면", context.computeOnClient(mc -> !Bot.INSTANCE.active() && mc.gui.screen() instanceof dev.nogadabot.EnchantScreen), state());
			pressAt(b -> b instanceof net.minecraft.client.gui.components.Button, 0);
			pressAt(b -> b instanceof net.minecraft.client.gui.components.Button, 1);
			context.takeScreenshot("enchants");
			check("눌러서 고르기", context.computeOnClient(mc -> dev.nogadabot.Config.wishes.equals("mending=1,efficiency=5")), context.computeOnClient(mc -> dev.nogadabot.Config.wishes));
			context.runOnClient(mc -> dev.nogadabot.Config.wishes = "mending=1,efficiency=1,unbreaking=1,fortune=1,sharpness=1,protection=1");
			context.setScreen(() -> null);
			context.runOnClient(mc -> mc.gui.setScreen(new dev.nogadabot.MenuScreen()));
			context.waitTicks(5);
			double scale = context.computeOnClient(mc -> mc.getWindow().getWidth() / (double) mc.gui.screen().width);
			int[] c = context.computeOnClient(mc -> new int[] {(mc.gui.screen().width - 220) / 2 + 11 + 9 * 18 + 9, Math.max(0, (mc.gui.screen().height - 220) / 2) + 10 + 36 + 9});
			clickAt(c[0], c[1], scale);
			context.waitTicks(5);
			context.takeScreenshot("trade_menu");
			context.setScreen(() -> null);

			say("bot trade");
			context.waitTicks(60);
			context.takeScreenshot("trading");
			int t = run(12000, 400);
			String offers = world.getServer().computeOnServer(s -> {
				for (var e : s.overworld().getAllEntities()) {
					if (e instanceof net.minecraft.world.entity.npc.villager.Villager v) return v.getOffers().stream().map(o -> o.getResult().toString() + " " + o.getResult().getComponents().get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS)).toList().toString();
				}
				return "없음";
			});
			boolean ok = java.util.stream.Stream.of("mending", "efficiency", "unbreaking", "fortune", "sharpness", "protection").anyMatch(offers::contains);
			check("주민작", ok, t + "틱, " + offers + " " + state());

			// 이미 거래한 사서는 독서대를 안 부수고 멈춤
			server("kill @e[type=villager]");
			server("setblock 0 -60 3 lectern[facing=north]");
			server("summon villager 0.5 -60 4.5 {VillagerData:{profession:\"minecraft:librarian\",level:1,type:\"minecraft:plains\"},Xp:5}");
			context.waitTicks(40);
			context.runOnClient(mc -> dev.nogadabot.Config.wishes = "lure=3");
			say("bot trade");
			t = run(400, 100);
			String block = world.getServer().computeOnServer(s -> s.overworld().getBlockState(new net.minecraft.core.BlockPos(0, -60, 3)).toString());
			check("거래한 사서는 그대로", t < 395 && block.contains("lectern"), t + "틱, " + block);

			// 독서대 없이
			server("setblock 0 -60 3 air");
			context.waitTicks(10);
			say("bot trade");
			check("독서대 없으면 안내", context.computeOnClient(mc -> !Bot.INSTANCE.active()), state());
		} finally {
			world.close();
		}
	}

	/** 숲마다 벌목하고 바닥이나 나뭇잎 위에 원목을 얼마나 흘리는지 */
	private void woods() {
		wild();
		try {
			server("gamerule spawn_mobs false");
			server("tick rate " + (LAG > 0 ? 20 : 40));
			lag();
			context.runOnClient(mc -> dev.nogadabot.Config.homeAfter = false);
			for (String biome : new String[] {"forest", "dark_forest", "taiga"}) {
				var at = world.getServer().computeOnServer(s -> {
					var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, net.minecraft.resources.Identifier.withDefaultNamespace(biome));
					var r = s.overworld().findClosestBiome3d(b -> b.is(key), new net.minecraft.core.BlockPos(0, 90, 0), 6400, 32, 64);
					return r == null ? null : r.getFirst();
				});
				if (at == null) {
					log(biome + " 없음");
					continue;
				}
				server("effect give @a resistance 40 4 true");
				server("tp @a " + at.getX() + " 200 " + at.getZ());
				context.waitTicks(200);
				server("execute as @a at @s positioned over motion_blocking_no_leaves run tp @s ~ ~ ~");
				context.waitTicks(30);
				kit();
				say("bot wood 48");
				int t = run(9000, 600);
				int left = world.getServer().computeOnServer(s -> {
					int n = 0;
					for (var e : s.overworld().getAllEntities()) {
						if (e instanceof net.minecraft.world.entity.item.ItemEntity i && i.getItem().getItem().toString().endsWith("_log")) {
							n += i.getItem().getCount();
							log("  흘림 " + i.getItem().getCount() + "개 " + i.blockPosition().toShortString() + " 아래 " + s.overworld().getBlockState(i.blockPosition().below()).getBlock());
						}
					}
					return n;
				});
				// 밑동이 없어서 떠 있는 원목
				int floating = world.getServer().computeOnServer(s -> {
					var l = s.overworld();
					var me = s.getPlayerList().getPlayers().get(0).blockPosition();
					var seen = new java.util.HashSet<net.minecraft.core.BlockPos>();
					int n = 0;
					for (var b : net.minecraft.core.BlockPos.betweenClosed(me.offset(-40, -20, -40), me.offset(40, 35, 40))) {
						if (seen.contains(b) || !l.getBlockState(b).is(net.minecraft.tags.BlockTags.LOGS)) continue;
						var q = new java.util.ArrayDeque<net.minecraft.core.BlockPos>();
						var c = new ArrayList<net.minecraft.core.BlockPos>();
						q.add(b.immutable());
						seen.add(b.immutable());
						boolean ground = false;
						while (!q.isEmpty()) {
							var a = q.poll();
							c.add(a);
							ground |= l.getBlockState(a.below()).is(net.minecraft.tags.BlockTags.DIRT) || l.getBlockState(a.below()).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || l.getBlockState(a.below()).is(net.minecraft.world.level.block.Blocks.PODZOL);
							for (var d : net.minecraft.core.BlockPos.betweenClosed(a.offset(-1, -1, -1), a.offset(1, 1, 1)))
								if (!seen.contains(d) && l.getBlockState(d).is(net.minecraft.tags.BlockTags.LOGS)) {
									seen.add(d.immutable());
									q.add(d.immutable());
								}
						}
						if (!ground) {
							n += c.size();
							log("  떠 있음 " + c.size() + "개 " + c.get(0).toShortString() + " 땅에서 " + (c.get(0).getY() - l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, c.get(0).getX(), c.get(0).getZ())));
						}
					}
					return n;
				});
				check("숲 " + biome, count("_log") >= 48 && left <= 3 && floating <= 6, "주운 원목 " + count("_log") + "개, 흘린 원목 " + left + "개, 떠 있는 원목 " + floating + "개, " + t + "틱, " + state());
				context.takeScreenshot("woods_" + biome);
				server("kill @e[type=item]");
			}
		} finally {
			close();
		}
	}

	private void go(String name, int x, int z, int limit) {
		log("── " + name);
		context.waitTicks(20);
		say("bot goto " + x + " " + z);
		int t = run(limit, 100);
		double d = context.computeOnClient(mc -> Math.hypot(mc.player.getX() - x - .5, mc.player.getZ() - z - .5));
		check(name, d < 4 && health() > 0, "남은 거리 " + (int) d + ", 놓은 조약돌 " + (64 - count("cobblestone")) + ", " + t + "틱, " + state());
		context.takeScreenshot("build_" + name.replace(' ', '_'));
		server("kill @e[type=item]");
		server("clear @a cobblestone");
		server("give @a cobblestone 64");
		server("effect give @a instant_health 1 5");
	}

	/** 걸어서는 못 가는 곳: 다리, 쌓고 올라가기, 물가 */
	private void build() {
		open();
		try {
			kit();
			server("give @a cobblestone 32");
			// 높은 땅 사이 협곡
			server("fill -3 -60 -3 3 -51 3 stone");
			server("fill -3 -60 10 3 -51 16 stone");
			server("tp @a 0.5 -50 0.5 0 0");
			go("협곡 건너기", 0, 13, 1500);
			// 용암 협곡
			server("fill -3 -60 4 3 -52 9 lava");
			go("용암 건너기", 0, 0, 1500);
			server("fill -3 -60 -3 3 -51 16 air");
			// 깊은 구덩이
			server("fill 30 -60 30 40 -53 40 stone");
			server("fill 35 -60 35 35 -53 35 air");
			server("tp @a 35.5 -60 35.5 0 0");
			go("구덩이에서 나오기", 35, 50, 1500);
			// 둑이 높은 물
			server("fill 50 -60 50 62 -54 62 stone");
			server("fill 52 -60 52 60 -57 60 water");
			server("fill 52 -56 52 60 -54 60 air");
			server("tp @a 56.5 -57 56.5 0 0");
			go("높은 둑", 56, 70, 2000);
			// 절벽 내려오기: 집이 바로 아래
			server("fill 70 -60 70 80 -48 80 stone");
			server("tp @a 75.5 -60 66.5 0 0");
			context.waitTicks(20);
			say("bot home");
			server("tp @a 75.5 -47 75.5 0 0");
			context.waitTicks(20);
			say("bot home go");
			int down = run(2000, 100);
			check("절벽 내려오기", context.computeOnClient(mc -> mc.player.getY() < -59 && mc.player.getHealth() > 14), down + "틱, 놓은 조약돌 " + (64 - count("cobblestone")) + ", " + state());
			context.takeScreenshot("build_down");
			// 블록이 없으면 이유를 말함
			server("clear @a cobblestone");
			server("tp @a 35.5 -60 35.5 0 0");
			context.waitTicks(20);
			say("bot goto 35 50");
			int t = run(400, 100);
			check("블록이 없으면 멈춤", !context.computeOnClient(mc -> Bot.INSTANCE.active()), t + "틱");
		} finally {
			world.close();
		}
	}

	/** 자연 지형에서 여기저기로 가 보기 */
	private void travel() {
		wild();
		try {
			server("gamerule spawn_mobs false");
			server("give @a cobblestone 32");
			// 동굴 속에서 땅 위로
			int made = 0;
			for (int i = 0; i < 40 && made < 8; i++) {
				int cx = (i * 97) % 400 - 200;
				int cz = (i * 61) % 400 - 200;
				server("effect give @a resistance 60 4 true");
				server("tp @a " + cx + " 200 " + cz);
				context.waitTicks(60);
				int[] f = world.getServer().computeOnServer(s -> {
					var l = s.overworld();
					for (int y = -20 + (cx & 31); y < 45; y++) {
						for (int dx = 0; dx < 12; dx++) for (int dz = 0; dz < 12; dz++) {
							var b = new net.minecraft.core.BlockPos(cx + dx, y, cz + dz);
							if (l.getBlockState(b).isAir() && l.getBlockState(b.above()).isAir() && l.getBlockState(b.below()).isCollisionShapeFullBlock(l, b.below()) && !l.canSeeSky(b)) return new int[] {b.getX(), b.getY(), b.getZ()};
						}
					}
					return null;
				});
				if (f == null) continue;
				made++;
				if (made != Integer.parseInt(System.getenv().getOrDefault("BOT_CAVE", "" + made))) continue;
				int top = world.getServer().computeOnServer(s -> s.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, f[0] + 40, f[2]));
				server("tp @a " + (f[0] + 40.5) + " " + top + " " + (f[2] + 0.5));
				context.waitTicks(20);
				say("bot home");
				server("tp @a " + (f[0] + 0.5) + " " + f[1] + " " + (f[2] + 0.5));
				context.waitTicks(30);
				say("bot home go");
				int t = run(9000, 400);
				boolean ok = context.computeOnClient(mc -> mc.player.getHealth() > 0 && Math.abs(mc.player.getY() - top) < 4 && Math.abs(mc.player.getX() - f[0] - 40.5) < 4);
				check("동굴 " + made + " (y " + f[1] + " → " + top + ")", ok, "놓은 조약돌 " + (64 - count("cobblestone")) + ", " + t + "틱, " + state());
				context.takeScreenshot("cave_" + made);
				server("clear @a cobblestone");
				server("give @a cobblestone 64");
				server("effect give @a instant_health 1 5");
				server("effect give @a saturation 1 10");
			}
			// 험한 산
			for (String biome : new String[] {"windswept_hills"}) {
				var at = world.getServer().computeOnServer(s -> {
					var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, net.minecraft.resources.Identifier.withDefaultNamespace(biome));
					var r = s.overworld().findClosestBiome3d(b -> b.is(key), new net.minecraft.core.BlockPos(0, 90, 0), 6400, 32, 64);
					return r == null ? null : r.getFirst();
				});
				if (at == null) continue;
				server("effect give @a resistance 60 4 true");
				server("tp @a " + at.getX() + " 250 " + at.getZ());
				context.waitTicks(200);
				server("execute as @a at @s positioned over motion_blocking_no_leaves run tp @s ~ ~ ~");
				context.waitTicks(30);
				go("산 " + biome, at.getX() + 90, at.getZ() + 60, 4000);
			}
		} finally {
			close();
		}
	}

	/** 핫바 빼고 인벤을 전부 상자에 넣는지. 꽉 찬 상자와 반쯤 찬 묶음도 */
	private void store() {
		open();
		try {
			kit();
			server("clear @a");
			String[] bar = {"diamond_pickaxe", "cooked_beef 20", "torch 40", "dirt 30", "diamond 3"};
			for (int i = 0; i < bar.length; i++) server("item replace entity @a hotbar." + i + " with " + bar[i]);
			String[] bag = {"diamond 5", "iron_sword", "bread 12", "torch 64", "totem_of_undying", "cobblestone 64", "dirt 64", "iron_helmet", "oak_log 50", "golden_apple 2", "arrow 33", "white_wool 7",
					"diamond_pickaxe", "cooked_beef 64", "stick 9", "paper 40"};
			for (int i = 0; i < bag.length; i++) server("item replace entity @a inventory." + i + " with " + bag[i]);
			server("setblock 40 -60 40 chest");
			server("setblock 44 -60 40 chest");
			// 첫 상자는 종이 묶음에 24장 자리만 남음
			for (int i = 0; i < 27; i++) server("item replace block 40 -60 40 container." + i + " with " + (i == 0 ? "paper 40" : "stone 64"));
			context.runOnClient(mc -> {
				dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(40, -60, 40));
				dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(44, -60, 40));
			});
			server("tp @a 42.5 -60 44.5 0 0");
			context.waitTicks(20);
			say("bot store");
			int t = run(2000, 100);
			String left = context.computeOnClient(mc -> {
				var b = new StringBuilder();
				for (int i = 9; i < 36; i++) if (!mc.player.getInventory().getItem(i).isEmpty()) b.append(mc.player.getInventory().getItem(i)).append(' ');
				return b.toString();
			});
			String kept = context.computeOnClient(mc -> {
				var b = new StringBuilder();
				for (int i = 0; i < 9; i++) if (!mc.player.getInventory().getItem(i).isEmpty()) b.append(mc.player.getInventory().getItem(i)).append(' ');
				return b.toString();
			});
			check("인벤 전부 넣기", left.isEmpty() && kept.split("minecraft:").length == bar.length + 1, "인벤 남은 것 [" + left + "], 핫바 [" + kept + "], " + t + "틱, " + state());
		} finally {
			world.close();
		}
	}

	private String horse() {
		return world.getServer().computeOnServer(s -> {
			for (var e : s.overworld().getAllEntities()) if (e instanceof net.minecraft.world.entity.LivingEntity l && l.entityTags().contains("mine")) return "말 피 " + l.getHealth() + "/" + l.getMaxHealth();
			return "말 없음";
		});
	}

	private void mount(double x, double y, double z) {
		server("kill @e[tag=mine]");
		server("tp @a " + x + " " + y + " " + z + " 0 0");
		context.waitTicks(10);
		server("summon horse " + x + " " + y + " " + z + " {Tags:[\"mine\"],Tame:1b,equipment:{saddle:{id:\"minecraft:saddle\",count:1}},attributes:[{id:\"minecraft:movement_speed\",base:0.28},{id:\"minecraft:jump_strength\",base:0.7}]}");
		context.waitTicks(5);
		server("execute as @a run ride @s mount @e[tag=mine,limit=1]");
		context.waitTicks(20);
	}

	private void ride(String name, int x, int z, int limit, boolean arrive) {
		log("── " + name + " " + horse());
		say("bot goto " + x + " " + z);
		// 말이 다칠 때마다 어디서 왜 다쳤는지
		int t = 0;
		float[] was = {999};
		while (t < limit && context.computeOnClient(mc -> Bot.INSTANCE.active())) {
			context.waitTicks(3);
			t += 3;
			String hurt = world.getServer().computeOnServer(s -> {
				for (var e : s.overworld().getAllEntities()) if (e instanceof net.minecraft.world.entity.LivingEntity l && l.entityTags().contains("mine")) {
					float h = l.getHealth();
					String r = h < was[0] && was[0] < 900 ? "말 다침 " + was[0] + "→" + h + " " + (l.getLastDamageSource() == null ? "?" : l.getLastDamageSource().getMsgId()) + " " + l.position() : null;
					was[0] = h;
					return r;
				}
				return null;
			});
			if (hurt != null) log(hurt + " | " + state());
			if (t % 60 == 0) log(t + " " + state());
		}
		double d = context.computeOnClient(mc -> Math.hypot(mc.player.getX() - x - .5, mc.player.getZ() - z - .5));
		boolean on = context.computeOnClient(mc -> mc.player.isPassenger());
		String h = horse();
		check(name, on && health() >= 18 && (!arrive || d < 6), "남은 거리 " + (int) d + ", 타고 있음=" + on + ", " + h + ", " + t + "틱, " + state());
		context.takeScreenshot("ride_" + name.replace(' ', '_'));
	}

	/** 말 타고 이동 */
	private void ride() {
		open();
		try {
			kit();
			mount(0.5, -60, 0.5);
			ride("말 평지", 0, 70, 800, true);
			// 계단 언덕, 용암, 낭떠러지, 낮은 천장
			for (int i = 0; i < 8; i++) server("fill -12 -60 " + (80 + i * 2) + " 12 " + (-60 + i) + " " + (96 + 30) + " stone");
			server("fill -3 -53 98 12 -53 101 lava");
			server("fill -12 -60 112 6 -53 118 air");
			ride("말 언덕 용암 절벽", 0, 124, 1500, true);
			server("fill -20 -60 140 20 -57 141 stone");
			server("fill -15 -60 140 -14 -59 141 air");
			server("fill 14 -60 140 15 -58 141 air");
			mount(0.5, -60, 132.5);
			ride("말 낮은 문은 피하기", 0, 160, 1200, true);
			// 얕은 물과 깊은 강
			server("fill -20 -61 170 20 -61 175 water");
			ride("말 얕은 물", 0, 185, 800, true);
			server("fill -20 -63 195 20 -61 203 water");
						log("뜨는지 " + context.computeOnClient(mc -> net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(mc.player.getVehicle().getType()).is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, net.minecraft.resources.Identifier.withDefaultNamespace("can_float_while_ridden")))));
			ride("말 깊은 강", 0, 215, 1200, true);
			server("fill -40 -60 220 40 -59 230 stone");
			ride("말 두 칸 점프", 0, 227, 1200, true);
			check("벽 위에 올라감", context.computeOnClient(mc -> mc.player.getY() > -58), state());
			// 몬스터
			server("time set 18000");
			server("difficulty normal");
			for (int i = 0; i < 4; i++) server("summon zombie " + (i * 3 - 4) + " -60 240 {PersistenceRequired:1b}");
			server("summon skeleton 0 -60 246 {PersistenceRequired:1b}");
			server("summon creeper 4 -60 250 {PersistenceRequired:1b}");
			ride("말 몬스터 사이로", 0, 290, 1500, true);
			server("kill @e[type=!player,tag=!mine]");
			server("time set day");
			// 다른 작업은 타고 있으면 안 됨
			say("bot wood 5");
			check("말 타고 벌목은 안 됨", !context.computeOnClient(mc -> Bot.INSTANCE.active()), state());
		} finally {
			world.close();
		}
	}

	/** 자연 지형에서 말 타기 */
	private void rideWild() {
		wild();
		try {
			lag();
			int[] at = context.computeOnClient(mc -> new int[] {mc.player.blockPosition().getX(), mc.player.blockPosition().getY(), mc.player.blockPosition().getZ()});
			// 말이 벽에 끼어서 태어나지 않게
			at("fill ~-1 ~ ~-1 ~1 ~3 ~1 air");
			mount(at[0] + .5, at[1], at[2] + .5);
			for (int[] a : new int[][] {{160, 40}, {60, 220}, {-140, 160}, {-200, -80}, {20, -220}, {0, 0}}) {
				if (!context.computeOnClient(mc -> mc.player.isPassenger())) {
					int[] n = context.computeOnClient(mc -> new int[] {mc.player.blockPosition().getX(), mc.player.blockPosition().getY(), mc.player.blockPosition().getZ()});
					mount(n[0] + .5, n[1], n[2] + .5);
				}
				ride("말 좌표 " + a[0] + " " + a[1], a[0], a[1], 4000, true);
			}
		} finally {
			close();
		}
	}

	/** 단축키가 바닐라와 안 겹치는지, 설정에서 바꿀 수 있는지 */
	private void keys() {
		open();
		try {
			String vanilla = context.computeOnClient(mc -> {
				StringBuilder b = new StringBuilder();
				for (var k : mc.options.keyMappings) b.append(k.getName()).append('=').append(k.getTranslatedKeyMessage().getString()).append(' ');
				return b.toString();
			});
			log("키 목록 " + vanilla);
			long clash = context.computeOnClient(mc -> {
				var mine = java.util.Arrays.stream(mc.options.keyMappings).filter(k -> k.getName().contains("nogadabot")).toList();
				return java.util.Arrays.stream(mc.options.keyMappings).filter(k -> !mine.contains(k) && mine.stream().anyMatch(m -> m.same(k))).count();
			});
			say("bot config");
			context.waitTicks(10);
			context.takeScreenshot("keys");
			pressAt(b -> b.getMessage().getString().startsWith("봇 메뉴") || b.getMessage().getString().startsWith("Bot"), 0);
			context.takeScreenshot("keys_waiting");
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_E);
			context.waitTicks(3);
			context.takeScreenshot("keys_clash");
			pressAt(b -> b.getMessage().getString().startsWith("봇 메뉴"), 0);
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F9);
			context.waitTicks(3);
			context.setScreen(() -> null);
			context.waitTicks(3);
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F9);
			context.waitTicks(5);
			boolean open = context.computeOnClient(mc -> mc.gui.screen() instanceof dev.nogadabot.MenuScreen);
			context.setScreen(() -> null);
			check("단축키 바꾸기", clash == 0 && open, "처음 키가 바닐라와 겹침 " + clash + "개, F9로 바꿔서 열림=" + open);
			context.runOnClient(mc -> {
				for (var k : mc.options.keyMappings) if (k.getName().contains("nogadabot")) k.setKey(k.getDefaultKey());
				net.minecraft.client.KeyMapping.resetMapping();
			});
		} finally {
			close();
		}
	}

	/** 다이아, 철 말고 다른 광물들 */
	private void minerals() {
		wild();
		try {
			String[][] all = {{"석탄", ":coal", "12"}, {"구리", "raw_copper", "12"}, {"청금석", "lapis_lazuli", "12"}, {"금", "raw_gold", "8"}, {"레드스톤", ":redstone", "16"}};
			for (String[] o : all) {
				kit();
				say("bot mine " + o[0] + " " + o[2]);
				int t = run(9000, 1000);
				check(o[0], health() > 0 && count(o[1]) >= Integer.parseInt(o[2]), count(o[1]) + "개, " + t + "틱, " + state());
			}
		} finally {
			close();
		}
	}

	private void emerald() {
		wild();
		try {
			say("bot mine 에메랄드 5");
			int t = run(12000, 400);
			check("에메랄드", health() > 0 && count("emerald") >= 5, count("emerald") + "개, " + t + "틱, " + state());
		} finally {
			close();
		}
	}

	/** 철 캐면서 다른 광물도 캐고 돌은 버리기 */
	private void site(String plan, int x, int y, int z) {
		context.runOnClient(mc -> {
			dev.nogadabot.Site.pick(plan);
			dev.nogadabot.Site.set(new dev.nogadabot.core.P(x, y, z), net.minecraft.world.level.block.Rotation.NONE);
		});
	}

	/** 이 순서 앞까지는 다 지은 상태로 만듦 (뒷부분만 빨리 시험) */
	private void already(int order) {
		List<Object[]> put = context.computeOnClient(mc -> {
			try {
				var m = dev.nogadabot.Site.class.getDeclaredMethod("plan");
				m.setAccessible(true);
				Object plan = m.invoke(null);
				var f = plan.getClass().getDeclaredField("cells");
				f.setAccessible(true);
				List<Object[]> out = new ArrayList<>();
				for (Object c : ((java.util.Map<?, ?>) f.get(plan)).values()) {
					Object[] v = new Object[3];
					String[] names = {"at", "want", "order"};
					for (int i = 0; i < 3; i++) {
						var g = c.getClass().getDeclaredMethod(names[i]);
						g.setAccessible(true);
						v[i] = g.invoke(c);
					}
					if ((int) v[2] < order) out.add(v);
				}
				out.sort((a, b) -> (int) a[2] - (int) b[2]);
				return out;
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException(e);
			}
		});
		world.getServer().runOnServer(s -> {
			for (Object[] v : put) {
				var p = (dev.nogadabot.core.P) v[0];
				var st = (net.minecraft.world.level.block.state.BlockState) v[1];
				for (var pr : st.getProperties()) if (pr.getName().equals("open")) st = st.cycle(pr);
				s.overworld().setBlock(new net.minecraft.core.BlockPos(p.x(), p.y(), p.z()), st, 3);
			}
		});
		context.waitTicks(20);
	}

	/** 상자를 놓고 채워서 지정 */
	private void stock(int x, int y, int z, String... items) {
		server("setblock " + x + " " + y + " " + z + " chest");
		int slot = 0;
		for (String i : items) {
			String[] p = i.split(" ");
			int n = Integer.parseInt(p[1]);
			int max = p.length > 2 ? Integer.parseInt(p[2]) : 64;
			for (; n > 0; n -= max) server("item replace block " + x + " " + y + " " + z + " container." + slot++ + " with " + p[0] + " " + Math.min(max, n));
		}
		context.runOnClient(mc -> dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(x, y, z)));
	}

	private int inChest(int x, int y, int z, String item) {
		return world.getServer().computeOnServer(s -> {
			if (!(s.overworld().getBlockEntity(new net.minecraft.core.BlockPos(x, y, z)) instanceof net.minecraft.world.Container c)) return -1;
			int n = 0;
			for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).getItem().toString().endsWith(item)) n += c.getItem(i).getCount();
			return n;
		});
	}

	private int built(int x1, int y1, int z1, int x2, int y2, int z2, String name) {
		return world.getServer().computeOnServer(s -> {
			int n = 0;
			for (var p : net.minecraft.core.BlockPos.betweenClosed(x1, y1, z1, x2, y2, z2)) if (s.overworld().getBlockState(p).toString().contains(name)) n++;
			return n;
		});
	}

	private void picture(String name, double x, double y, double z, float yaw, float pitch) {
		server("gamemode spectator @a");
		server("tp @a " + x + " " + y + " " + z + " " + yaw + " " + pitch);
		context.waitTicks(30);
		context.takeScreenshot(name);
	}

	/** 완성품을 다 갖고 사탕수수 팜 짓기, 그다음 정말 모이는지 */
	/** 작은 집을 .litematic 파일로 만들어 놓고 그대로 짓는지 */
	private void litematic() {
		open();
		try {
			server("tick rate 60");
			kit();
			server("tp @a 0.5 -60 2.5 0 0");
			stock(-4, -60, 2, "oak_log 24", "cobblestone 90", "glass 8", "coal 4", "white_wool 6", "cobblestone_stairs 14");
			String[][] rows = {
					{"SSSSS", "SSSSS", "SSSSS", "SSSSS", "SSSSS"},
					{"PPdPP", "Pb.cP", "PB..P", "P...P", "PPPPP"},
					{"PPDPP", "Pt..P", "G...G", "P...P", "PPGPP"},
					{"PPPPP", "P...P", "P...P", "P...P", "PPPPP"},
					{"nnnnn", "ppppp", "ppppp", "ppppp", "sssss"}};
			java.util.Map<Character, String> key = new java.util.LinkedHashMap<>();
			key.put('.', "air");
			key.put('S', "cobblestone");
			key.put('P', "oak_planks");
			key.put('G', "glass");
			key.put('d', "oak_door[facing=south,half=lower,hinge=left]");
			key.put('D', "oak_door[facing=south,half=upper,hinge=left]");
			key.put('b', "white_bed[facing=south,part=foot]");
			key.put('B', "white_bed[facing=south,part=head]");
			key.put('c', "crafting_table");
			key.put('t', "wall_torch[facing=east]");
			key.put('n', "cobblestone_stairs[facing=south,half=bottom]");
			key.put('s', "cobblestone_stairs[facing=north,half=bottom]");
			key.put('p', "oak_slab[type=bottom]");
			var palette = new net.minecraft.nbt.ListTag();
			List<Character> ids = new ArrayList<>(key.keySet());
			for (String v : key.values()) {
				var t = new net.minecraft.nbt.CompoundTag();
				t.putString("Name", "minecraft:" + v.replaceAll("\\[.*", ""));
				if (v.contains("[")) {
					var props = new net.minecraft.nbt.CompoundTag();
					for (String kv : v.replaceAll(".*\\[|\\]", "").split(",")) props.putString(kv.split("=")[0], kv.split("=")[1]);
					t.put("Properties", props);
				}
				palette.add(t);
			}
			int bits = 32 - Integer.numberOfLeadingZeros(ids.size() - 1);
			long[] data = new long[(125 * bits + 63) / 64];
			for (int i = 0; i < 125; i++) {
				long v = ids.indexOf(rows[i / 25][i / 5 % 5].charAt(i % 5));
				int bit = i * bits;
				data[bit >> 6] |= v << (bit & 63);
				if ((bit & 63) + bits > 64) data[(bit >> 6) + 1] |= v >>> 64 - (bit & 63);
			}
			var region = new net.minecraft.nbt.CompoundTag();
			region.put("BlockStatePalette", palette);
			region.putLongArray("BlockStates", data);
			for (String n : new String[] {"Position", "Size"}) {
				var t = new net.minecraft.nbt.CompoundTag();
				for (String a : new String[] {"x", "y", "z"}) t.putInt(a, n.equals("Size") ? 5 : 0);
				region.put(n, t);
			}
			var regions = new net.minecraft.nbt.CompoundTag();
			regions.put("house", region);
			var root = new net.minecraft.nbt.CompoundTag();
			root.put("Regions", regions);
			var dir = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("nogadabot-plans");
			try {
				java.nio.file.Files.createDirectories(dir);
				net.minecraft.nbt.NbtIo.writeCompressed(root, dir.resolve("작은 집.litematic"));
			} catch (java.io.IOException e) {
				throw new RuntimeException(e);
			}
			site("file:작은 집.litematic", 0, -60, 6);
			context.waitTicks(20);
			say("bot build");
			int t = run(12000, 200);
			String got = "판자 " + built(-6, -60, 4, 6, -55, 14, "oak_planks") + "/44, 문 " + built(-6, -60, 4, 6, -55, 14, "oak_door") + "/2, 침대 " + built(-6, -60, 4, 6, -55, 14, "white_bed") + "/2, 유리 "
					+ built(-6, -60, 4, 6, -55, 14, "minecraft:glass") + "/3, 계단 " + built(-6, -60, 4, 6, -55, 14, "cobblestone_stairs") + "/10, 반블록 " + built(-6, -60, 4, 6, -55, 14, "oak_slab") + "/15, 횃불 " + built(-6, -60, 4, 6, -55, 14, "wall_torch") + "/1, " + t + "틱, " + state();
			picture("house", -5, -56, 1, -40, 25);
			check("도면 파일로 짓기", built(-6, -60, 4, 6, -55, 14, "oak_door") == 2 && built(-6, -60, 4, 6, -55, 14, "cobblestone_stairs") == 10 && built(-6, -60, 4, 6, -55, 14, "oak_slab") == 15, got);
		} finally {
			close();
		}
	}

	private static final boolean BAMBOO = "bamboo".equals(System.getenv("BOT_SEED"));

	private void cane() {
		open();
		try {
			server("tick rate 60");
			kit();
			server("tp @a 0.5 -60 2.5 0 0");
			server("fill -1 -61 -3 0 -61 -2 water");
			stock(-4, -60, 2, "piston 10", "redstone 80", "iron_ingot 25", "oak_log 12", "observer 1", "quartz 1", "dirt 16", (BAMBOO ? "bamboo" : "sugar_cane") + " 16", "cobblestone 250");
			site(BAMBOO ? "BAMBOO" : "CANE", 0, -60, 6);
			context.waitTicks(20);
			if (LAG > 0) context.runOnClient(mc -> {
				// 혼자 하는 월드는 핑을 안 재므로 직접 넣음 (1초에 60틱으로 도는 만큼 세 배)
				try {
					var info = mc.player.connection.getPlayerInfo(mc.player.getUUID());
					var latency = info.getClass().getDeclaredField("latency");
					latency.setAccessible(true);
					latency.setInt(info, LAG * 6);
				} catch (ReflectiveOperationException e) {
					throw new RuntimeException(e);
				}
			});
			log("핑 " + context.computeOnClient(mc -> mc.player.connection.getPlayerInfo(mc.player.getUUID()).getLatency()));
			say("bot build");
			int t = run(12000, 200);
			check((BAMBOO ? "대나무" : "사탕수수") + " 팜 짓기", built(-3, -60, 6, 3, -56, 15, "piston}") == 16 && built(-3, -60, 6, 3, -56, 15, BAMBOO ? "bamboo" : "sugar_cane") == 16, "피스톤 " + built(-3, -60, 6, 3, -56, 15, "piston}") + ", 관측기 " + built(-3, -60, 6, 3, -56, 15, "observer")
					+ ", 사탕수수 " + built(-3, -60, 6, 3, -56, 15, BAMBOO ? "bamboo" : "sugar_cane") + ", 물 " + built(-3, -60, 6, 3, -56, 15, "minecraft:water") + ", " + t + "틱, " + state());
			picture("cane", -6, -52, 2, -40, 35);
			server("gamerule random_tick_speed 300");
			server("gamerule randomTickSpeed 300");
			context.waitTicks(3000);
			int got = inChest(0, -60, 6, BAMBOO ? "bamboo" : "sugar_cane");
			check("사탕수수가 상자에 모임", got > 10, "상자에 " + got + "개");
			picture("cane_after", 6, -54, 2, 40, 30);
		} finally {
			close();
		}
	}

	/** 철팜을 짓고 주민과 좀비를 넣어서 철이 정말 모이는지 */
	private void ironFarm() {
		open();
		try {
			server("tick rate 60");
			kit();
			server("tp @a 0.5 -60 2.5 0 0");
			server("fill -1 -61 -3 0 -61 -2 water");
			stock(-4, -60, 2, "cobblestone 500", "glass 31", "coal 8", "oak_log 20", "iron_ingot 30", "red_bed 3 1", "lava_bucket 1 1");
			site("IRON", 0, -60, 6);
			context.waitTicks(20);
			String half = System.getenv().getOrDefault("BOT_SEED", "");
			if (half.startsWith("from")) already(Integer.parseInt(half.substring(4)));
			context.getInput().resizeWindow(160, 120);
			say("bot build");
			int t = run(16000, 400);
			context.getInput().resizeWindow(854, 480);
			check("철팜 짓기", built(-2, -60, 6, 2, -46, 17, "minecraft:glass") == 31 && built(-2, -60, 6, 2, -46, 17, "minecraft:lava") > 0, "유리 " + built(-2, -60, 6, 2, -46, 17, "minecraft:glass") + ", 침대 " + built(-2, -60, 6, 2, -46, 17, "red_bed") + ", 용암 "
					+ built(-2, -60, 6, 2, -46, 17, "minecraft:lava") + ", 물 " + built(-2, -60, 6, 2, -46, 17, "minecraft:water") + ", 사다리 " + built(-2, -60, 6, 2, -46, 17, "ladder") + ", " + t + "틱, " + state());
			picture("iron", -9, -48, -1, -35, 25);
			picture("iron_back", 10, -47, 18, 130, 25);
			for (int i = 0; i < 3; i++) server("summon villager " + (-.5 + i) + " -53 13.5");
			server("summon zombie 0.5 -53 10.5 {PersistenceRequired:1b}");
			server("fill 2 -53 13 2 -52 13 cobblestone");
			server("fill 1 -53 10 2 -52 10 cobblestone");
			server("tp @a 0.5 -60 -14 0 0");
			context.runOnClient(mc -> mc.options.renderDistance().set(3));
			context.getInput().resizeWindow(160, 120);
			server("tick rate 200");
			long begin = world.getServer().computeOnServer(s -> s.overworld().getGameTime());
			long now = 0;
			long shown = 0;
			while (now < 22000) {
				context.waitTicks(20);
				now = world.getServer().computeOnServer(s -> s.overworld().getGameTime()) - begin;
				server("time set " + (now + 12600) % 24000);
				if (now - shown >= 4000) {
					shown = now;
					log(now + "틱 (시각 " + (now + 12600) % 24000 + "): 철 " + inChest(-1, -60, 6, "iron_ingot") + ", " + world.getServer().computeOnServer(s -> {
						int g = 0;
						int v = 0;
						int z = 0;
						StringBuilder where = new StringBuilder();
						for (var e : s.overworld().getAllEntities()) {
							String n = e.getType().toString();
							if (n.contains("iron_golem")) {
								g++;
								where.append(" (%.1f %.1f %.1f 피 %.0f)".formatted(e.getX(), e.getY(), e.getZ(), ((net.minecraft.world.entity.LivingEntity) e).getHealth()));
							}
							else if (e instanceof net.minecraft.world.entity.npc.villager.Villager) v++;
							else if (n.contains("zombie")) z++;
						}
						return "골렘 " + g + where + ", 주민 " + v + ", 좀비 " + z;
					}));
				}
			}
			int iron = inChest(-1, -60, 6, "iron_ingot");
			check("철이 모임", iron > 0, iron + "개 / " + now + "틱");
		} finally {
			close();
		}
	}

	/** 돌이랑 나무만 상자에 있을 때 몹타워 짓기, 그다음 몬스터가 떨어지는지 */
	private void tower() {
		open();
		try {
			server("tick rate 60");
			kit();
			server("tp @a 0.5 -60 2.5 0 0");
			server("fill -8 -61 -3 -7 -61 -2 water");
			stock(-4, -60, 2, "cobblestone 1500");
			stock(-6, -60, 2, "oak_log 40", "birch_log 30", "iron_ingot 40", "cooked_beef 32");
			site("TOWER", 0, -60, 6);
			context.waitTicks(20);
			String half = System.getenv().getOrDefault("BOT_SEED", "");
			if (half.startsWith("from")) {
				already(Integer.parseInt(half.substring(4)));
				server("tp @a 3.5 -33 26.5 180 0");
				server("tp @a 6.5 -34 20.5 180 0");
				context.waitTicks(40);
			}
			context.getInput().resizeWindow(160, 120);
			say("bot build");
			int t = run(36000, 400);
			context.getInput().resizeWindow(854, 480);
			String detail = "다락문 " + built(-10, -60, 6, 10, -30, 26, "trapdoor") + " (열림 " + built(-10, -60, 6, 10, -30, 26, "open=true") + "), 반블록 " + built(-10, -60, 6, 10, -30, 26, "cobblestone_slab") + ", " + t + "틱, " + state();
			check("몹타워 짓기", !context.computeOnClient(mc -> Bot.INSTANCE.active()) && built(-10, -60, 6, 10, -30, 26, "open=true") == 64, detail);
			picture("tower", -22, -38, -4, -40, 10);
			picture("tower_front", 0.5, -58, 8, 0, 10);
			picture("tower_inside", -6, -33, 9, -45, 20);
			server("gamemode survival @a");
			server("gamerule spawn_mobs true");
			server("difficulty hard");
			server("time set noon");
			server("effect give @a resistance infinite 5");
			server("tp @a 0.5 -59 12.5 0 5");
			for (int i = 0; i < 6; i++) {
				for (int k = 0; k < 12; k++) {
					context.waitTicks(100);
					server("kill @e[type=slime]");
				}
				log("떨어진 몬스터: " + world.getServer().computeOnServer(s -> {
					int low = 0;
					int room = 0;
					for (var e : s.overworld().getAllEntities()) if (e instanceof net.minecraft.world.entity.monster.Enemy && Math.abs(e.getX() - .5) < 11 && e.getZ() > 5 && e.getZ() < 27) {
						if (e.getY() < -54) low++;
						else if (e.getY() > -40) room++;
					}
					return low + "마리 바닥, " + room + "마리 방";
				}) + ", 뼈 " + inChest(-1, -59, 14, "bone") + "/" + inChest(0, -59, 14, "bone") + ", " + state());
			}
			context.takeScreenshot("tower_mobs");
			int fell = world.getServer().computeOnServer(s -> {
				int low = 0;
				for (var e : s.overworld().getAllEntities()) if (e instanceof net.minecraft.world.entity.monster.Enemy && Math.abs(e.getX() - .5) < 3 && e.getZ() > 13 && e.getZ() < 18 && e.getY() < -54) low++;
				return low;
			});
			check("몬스터가 떨어짐", fell > 0, fell + "마리");
		} finally {
			close();
		}
	}

	/** 도구랑 석영만 갖고 자연 지형에서 처음부터 */
	private void scratch() {
		wild();
		try {
			server("give @a quartz 2");
			server("give @a iron_shovel");
			context.waitTicks(10);
			int[] at = context.computeOnClient(mc -> new int[] {mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ()});
			site("CANE", at[0], at[1], at[2] + 4);
			context.runOnClient(mc -> dev.nogadabot.Config.torch = false);
			context.getInput().resizeWindow(160, 120);
			say("bot build");
			int t = run(60000, 400);
			context.getInput().resizeWindow(854, 480);
			check("맨손에서 사탕수수 팜", built(at[0] - 3, at[1], at[2] + 4, at[0] + 3, at[1] + 4, at[2] + 13, "piston}") == 16, "피스톤 " + built(at[0] - 3, at[1], at[2] + 4, at[0] + 3, at[1] + 4, at[2] + 13, "piston}") + ", 사탕수수 "
					+ built(at[0] - 3, at[1], at[2] + 4, at[0] + 3, at[1] + 4, at[2] + 13, "sugar_cane") + ", " + t + "틱, " + state());
			picture("scratch", at[0] - 6, at[1] + 8, at[2], -40, 35);
		} finally {
			context.runOnClient(mc -> dev.nogadabot.Config.torch = true);
			close();
		}
	}

	private void farmMenu() {
		open();
		try {
			kit();
			server("tp @a 0.5 -60 0.5 0 25");
			say("bot build pick");
			context.waitTicks(5);
			context.takeScreenshot("farm_empty");
			context.runOnClient(mc -> dev.nogadabot.Site.pick("TOWER"));
			say("bot build pick");
			context.waitTicks(5);
			context.takeScreenshot("farm_tower");
			context.setScreen(() -> null);
			context.runOnClient(mc -> {
				dev.nogadabot.Site.pick("CANE");
				dev.nogadabot.Site.start();
			});
			context.waitTicks(20);
			context.takeScreenshot("farm_site");
			context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(10);
			context.takeScreenshot("farm_picked");
			check("자리 정하기", context.computeOnClient(mc -> mc.gui.screen() instanceof dev.nogadabot.FarmScreen), state());
			context.setScreen(() -> null);
			context.runOnClient(mc -> mc.gui.setScreen(new dev.nogadabot.MenuScreen()));
			context.waitTicks(5);
			context.takeScreenshot("farm_menu");
		} finally {
			close();
		}
	}

	/** 어떤 구조가 골렘을 뽑는지 */
	private void golems() {
		String kind = System.getenv().getOrDefault("BOT_SEED", "zombie");
		world = context.worldBuilder().adjustSettings(c -> {
			c.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			c.setDifficulty(net.minecraft.world.Difficulty.NORMAL);
		}).create();
		try {
			context.waitTicks(60);
			server("tp @a 6 -60 -6");
			boolean zombie = kind.startsWith("zombie");
			int n = zombie ? 3 : Integer.parseInt(kind.replaceAll("\\D", ""));
			if (zombie) {
				server("fill -1 -61 -1 3 -57 7 cobblestone");
				if (kind.equals("zombie")) {
					server("fill 1 -60 0 1 -59 0 air");
					server("setblock 1 -59 1 air");
					server("fill 0 -59 2 2 -59 3 air");
				} else {
					server("fill 1 -59 0 1 -58 0 air");
					server("setblock 1 -58 1 air");
					server("fill 0 -58 2 2 -58 3 air");
				}
				server("fill 0 -60 4 2 -58 6 air");
			} else {
				server("fill -1 -61 -1 " + n + " -57 5 cobblestone");
				server("fill 0 -60 0 " + (n - 1) + " -58 4 air");
			}
			int bz = zombie ? 5 : 3;
			for (int i = 0; i < n; i++) {
				server("setblock " + i + " -60 " + bz + " red_bed[part=foot,facing=south]");
				server("setblock " + i + " -60 " + (bz + 1) + " red_bed[part=head,facing=south]");
				server("summon villager " + (i + .5) + " -60 " + (bz - .5));
			}
			if (zombie) server("summon zombie 1.5 " + (kind.equals("zombie") ? -60 : -59) + " 0.5 {PersistenceRequired:1b}");
			context.runOnClient(mc -> mc.options.renderDistance().set(3));
			context.getInput().resizeWindow(160, 120);
			server("tick rate 200");
			long begin = world.getServer().computeOnServer(s -> s.overworld().getGameTime());
			int[] got = {0};
			boolean day0 = true;
			long now = 0;
			long shown = 0;
			for (int i = 0; i < 40000 && now < 40000; i++) {
				context.waitTicks(20);
				long[] r = world.getServer().computeOnServer(s -> {
					var l = s.overworld();
					List<net.minecraft.world.entity.Entity> old = new ArrayList<>();
					for (var e : l.getAllEntities()) if (e.getType().toString().contains("iron_golem") && e.tickCount > 60) old.add(e);
					old.forEach(net.minecraft.world.entity.Entity::discard);
					int asleep = 0;
					for (var e : l.getAllEntities()) if (e instanceof net.minecraft.world.entity.npc.villager.Villager v && v.isSleeping()) asleep++;
					return new long[] {l.getGameTime(), old.size(), asleep};
				});
				now = r[0] - begin;
				got[0] += (int) r[1];
				// 게임 시간으로 밤낮을 직접 맞춤
				long t = (now + 12600) % 24000;
				server("time set " + t);
				boolean day = t < 12500 || t > 23500;
				if (kind.equals("zombieblock") && day != day0) {
					day0 = day;
					server("setblock 1 -58 1 " + (day ? "air" : "cobblestone"));
				}
				if (now - shown >= 6000) {
					shown = now;
					log(world.getServer().computeOnServer(sv -> {
						StringBuilder b = new StringBuilder("낮시간 " + sv.overworld().getOverworldClockTime());
						for (var e : sv.overworld().getAllEntities()) if (e instanceof net.minecraft.world.entity.npc.villager.Villager v) {
							b.append(" | ").append("%.1f %.1f %.1f ".formatted(v.getX(), v.getY(), v.getZ())).append(v.getBrain().getActiveNonCoreActivity().map(Object::toString).orElse("-"))
									.append(v.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME).isPresent() ? " 침대" : "");
						}
						return b.toString();
					}));
					log(kind + " " + now + "틱 (시각 " + t + "): 골렘 " + got[0] + ", 자는 주민 " + r[2]);
				}
			}
			check("골렘 " + kind, got[0] > 0, got[0] + "마리 / " + now + "틱 = 시간당 철 " + (got[0] * 4L * 72000 / Math.max(1, now)));
		} finally {
			close();
		}
	}

	/** 봇이 틱마다 얼마나 오래 걸리는지, 어디서 걸리는지 */
	private void perf() {
		var event = net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK;
		var before = net.minecraft.resources.Identifier.fromNamespaceAndPath("bottest", "before");
		var after = net.minecraft.resources.Identifier.fromNamespaceAndPath("bottest", "after");
		event.addPhaseOrdering(before, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		event.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, after);
		long[] start = {0};
		List<Double> times = java.util.Collections.synchronizedList(new ArrayList<>());
		java.util.Map<String, Integer> hot = new java.util.concurrent.ConcurrentHashMap<>();
		event.register(before, mc -> start[0] = System.nanoTime());
		event.register(after, mc -> times.add((System.nanoTime() - start[0]) / 1e6));
		Thread render = context.computeOnClient(mc -> Thread.currentThread());
		Thread sampler = new Thread(() -> {
			while (true) {
				try {
					Thread.sleep(2);
				} catch (InterruptedException e) {
					return;
				}
				String deep = null;
				String top = null;
				for (StackTraceElement e : render.getStackTrace()) {
					if (!e.getClassName().startsWith("dev.nogadabot.") || e.getClassName().contains(".test.")) continue;
					String n = e.getClassName().substring(14) + "." + e.getMethodName() + ":" + e.getLineNumber();
					if (deep == null) deep = n;
					if (!n.startsWith("Bot.") && !n.startsWith("NogadaBot.")) top = n;
				}
				if (deep != null) hot.merge(top + " > " + deep, 1, Integer::sum);
			}
		});
		sampler.setDaemon(true);
		context.runOnClient(mc -> mc.options.renderDistance().set(12));
		wild();
		sampler.start();
		try {
			server("effect give @a resistance infinite 4");
			server("effect give @a saturation infinite 1");
			context.waitTicks(400);
			context.getInput().resizeWindow(160, 120);
			for (String ore : new String[] {"석탄", "구리", "철", "다이아"}) {
				kit();
				say("bot mine " + ore + " 200");
				times.clear();
				hot.clear();
				context.waitTicks(2400);
				List<Double> t = new ArrayList<>(times);
				t.sort(null);
				double sum = 0;
				for (double d : t) sum += d;
				int n = t.size();
				log("성능 %s: 평균 %.2fms, 95%% %.1f, 99%% %.1f, 최대 %.1f, 10ms 넘음 %d, 25ms 넘음 %d / %d틱 | %s".formatted(ore, sum / n, t.get(n * 95 / 100), t.get(n * 99 / 100), t.get(n - 1),
						t.stream().filter(d -> d > 10).count(), t.stream().filter(d -> d > 25).count(), n, state()));
				hot.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(14).forEach(e -> log("  " + e.getValue() + " " + e.getKey()));
				context.runOnClient(mc -> Bot.INSTANCE.stop("다음"));
				context.waitTicks(5);
				server("execute as @a at @s positioned over motion_blocking_no_leaves run tp @s ~ ~ ~");
				context.waitTicks(40);
			}
		} finally {
			sampler.interrupt();
			close();
		}
	}

	private void iron() {
		wild();
		try {
			context.runOnClient(mc -> {
				dev.nogadabot.Config.otherOres = true;
				dev.nogadabot.Config.dropJunk = true;
			});
			for (int i = 0; i < 20; i++) at("item replace entity @s container." + (12 + i) + " with minecraft:paper 1");
			context.waitTicks(5);
			say("bot mine 철 30");
			context.waitTicks(300);
			context.takeScreenshot("iron");
			int t = run(16000, 400);
			check("철", health() > 0 && count("raw_iron") >= 30, "철 " + count("raw_iron") + ", 석탄 " + count(":coal") + ", 구리 " + count("raw_copper") + ", 조약돌 " + count("cobblestone") + ", 종이 " + count("paper") + ", " + t + "틱, " + state());
		} finally {
			context.runOnClient(mc -> {
				dev.nogadabot.Config.otherOres = false;
				dev.nogadabot.Config.dropJunk = false;
			});
			close();
		}
	}

	/** 네더에서 고대잔해 */
	private void nether() {
		world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
			c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
			c.setDifficulty(net.minecraft.world.Difficulty.NORMAL);
			c.setSeed(System.getenv().getOrDefault("BOT_SEED", "nogada"));
		}).create();
		try {
			context.waitTicks(100);
			server("tick rate 60");
			server("effect give @a resistance 30 4");
			server("effect give @a fire_resistance 30");
			server("execute in minecraft:the_nether run tp @a 8.5 60 8.5");
			context.waitTicks(100);
			server("execute in minecraft:the_nether run fill 5 58 5 12 63 12 netherrack hollow");
			server("execute in minecraft:the_nether run fill 6 59 6 11 62 11 air");
			server("execute in minecraft:the_nether run tp @a 8.5 59 8.5");
			context.waitTicks(100);
			kit();
			server("give @a golden_helmet");
			server("give @a iron_chestplate");
			server("give @a iron_leggings");
			server("give @a cobblestone 64");
			say("bot home");
			say("bot mine 고대잔해 3");
			context.waitTicks(200);
			context.takeScreenshot("nether");
			context.getInput().resizeWindow(160, 120);
			int t = run(14000, 200);
			check("네더 고대잔해", health() > 0 && count("ancient_debris") >= 3, "잔해 " + count("ancient_debris") + ", " + t + "틱, " + state());
			say("bot mine 석영 20");
			t = run(6000, 400);
			check("석영", health() > 0 && count(":quartz") >= 20, "석영 " + count(":quartz") + ", " + t + "틱, " + state());
		} finally {
			close();
		}
	}

	/** 광물 찾아가기, 횃불, 상자에서 곡괭이 챙기기, 전에 판 굴 다시 쓰기, 예약 */
	private void deep() {
		open();
		try {
			server("tp @a 32 -30 32");
			for (int y = -60; y <= -32; y += 7) server("fill 2 " + y + " 2 62 " + Math.min(-32, y + 6) + " 62 stone");
			for (int[] o : new int[][] {{20, -57, 30}, {40, -55, 45}, {12, -50, 12}, {50, -58, 20}}) {
				server("fill " + o[0] + " " + o[1] + " " + o[2] + " " + (o[0] + 1) + " " + (o[1] + 1) + " " + (o[2]) + " deepslate_diamond_ore");
			}
			server("fill 38 -52 40 43 -52 50 lava");
			kit();
			server("clear @a diamond_pickaxe");
			server("give @a iron_pickaxe[damage=170]");
			server("give @a torch 32");
			server("setblock 30 -31 34 chest");
			server("item replace block 30 -31 34 container.3 with diamond_pickaxe");
			server("item replace block 30 -31 34 container.4 with bread 40");
			server("tp @a 32.5 -31 32.5 180 0");
			context.waitTicks(20);
			context.runOnClient(mc -> {
				dev.nogadabot.Config.addChest("minecraft:overworld", new dev.nogadabot.core.P(30, -31, 34));
			});
			say("bot home");
			say("bot mine 다이아 8");
			context.waitTicks(200);
			context.takeScreenshot("deep");
			int t = run(12000, 400);
			int torches = blocks(2, -60, 2, 62, -31, 62, "torch");
			check("광물 찾아가기", count(":diamond") >= 8, "다이아 " + count(":diamond") + ", 횃불 " + torches + "개, 다이아 곡괭이 " + count("diamond_pickaxe") + ", 빵 " + count(":bread") + ", " + t + "틱, " + state());
			check("횃불", torches >= 2, torches + "개 놓음");
			check("상자에서 곡괭이 챙기기", count("diamond_pickaxe") >= 1, "다이아 곡괭이 " + count("diamond_pickaxe"));
			context.waitTicks(200);
			say("bot mine 다이아 4");
			t = run(8000, 400);
			check("전에 판 굴 다시 쓰기", count(":diamond") >= 12, "다이아 " + count(":diamond") + ", " + t + "틱, " + state());
		} finally {
			close();
		}
	}

	/** 광물을 촘촘히 박은 돌덩이에서, 굴에 드러난 광물을 빠뜨리지 않는지 */
	private void ores() {
		dev.nogadabot.Config.findOre = false;
		world = context.worldBuilder().adjustSettings(c -> c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create();
		try {
			context.waitTicks(100);
			server("tick rate 60");
			server("tp @a 32 -38 32 270 0");
			for (int y = -60; y <= -40; y += 7) server("fill 2 " + y + " 2 62 " + (y + 6) + " 62 deepslate");
			for (int x = 4; x <= 60; x += 6) {
				for (int z = 4; z <= 60; z += 6) {
					// 2x2x1 광맥, 높이는 조금씩 다르게
					int y = -59 + (x + z) / 6 % 4;
					server("fill " + x + " " + y + " " + z + " " + (x + 1) + " " + y + " " + (z + 1) + " deepslate_diamond_ore");
				}
			}
			server("setblock 40 -57 30 lava");
			kit();
			server("tp @a 5.5 -39 32.5 270 0");
			context.waitTicks(20);
			say("bot mine 다이아 30");
			context.getInput().resizeWindow(160, 120);
			int t = run(12000, 400);
			int[] left = world.getServer().computeOnServer(s -> {
				var l = s.overworld();
				int exposed = 0;
				int all = 0;
				for (int x = 2; x <= 62; x++) for (int z = 2; z <= 62; z++) for (int y = -60; y <= -40; y++) {
					var p = new net.minecraft.core.BlockPos(x, y, z);
					if (!l.getBlockState(p).is(net.minecraft.world.level.block.Blocks.DEEPSLATE_DIAMOND_ORE)) continue;
					all++;
					for (var d : net.minecraft.core.Direction.values()) if (l.getBlockState(p.relative(d)).isAir()) {
						exposed++;
						log("드러났는데 남음 " + p);
						break;
					}
				}
				return new int[] {exposed, all};
			});
			check("드러난 광물 다 캐기", count(":diamond") >= 30, "다이아 " + count(":diamond") + ", 드러났는데 남은 것 " + left[0] + ", 안 드러난 것 " + (left[1] - left[0]) + ", " + t + "틱, " + state());
		} finally {
			context.runOnClient(mc -> Bot.INSTANCE.stop("테스트 끝"));
			context.waitTicks(2);
			world.close();
		}
	}

	private void fight(String name, String mob, int n, int dist, int limit) {
		server("kill @e[type=!player]");
		server("time set midnight");
		kit();
		if (noShield) server("item replace entity @a weapon.offhand with air");
		server("tp @a 40.5 -60 40.5 0 0");
		server("spawnpoint @a 40 -60 40");
		context.waitTicks(10);
		// 봇이 켜져 있어야 생존이 돌아가므로 먼 집으로 걷게 함
		say("bot home");
		server("tp @a 40.5 -60 70.5 180 0");
		context.waitTicks(5);
		say("bot home go");
		for (int i = 0; i < n; i++) at("summon " + mob + " ~" + (i * 2 - n + 1) + (name.startsWith("못") ? " ~5 ~-" : " ~ ~-") + dist + " {PersistenceRequired:1b}");
		context.waitTicks(30);
		context.takeScreenshot("fight_" + mob + n);
		int t = run(limit, 100);
		int left = world.getServer().computeOnServer(s -> {
			int k = 0;
			for (var e : s.overworld().getAllEntities()) if (e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive()) k++;
			return k;
		});
		float hp = health();
		check(name, hp > 0, "남은 피 " + hp + ", 남은 몬스터 " + left + ", " + t + "틱, " + state());
		context.runOnClient(mc -> Bot.INSTANCE.stop("다음 테스트"));
		if (hp <= 0) {
			context.runOnClient(mc -> mc.player.respawn());
			context.waitTicks(20);
			context.setScreen(() -> null);
		}
	}

	private void natural() {
		dev.nogadabot.Config.findOre = true;
		int goal = Integer.parseInt(System.getenv().getOrDefault("BOT_GOAL", "12"));
		world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
			c.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL);
			c.setDifficulty(net.minecraft.world.Difficulty.NORMAL);
			c.setSeed(System.getenv().getOrDefault("BOT_SEED", "nogada"));
		}).create();
		try {
			context.waitTicks(100);
			server("tick rate " + System.getenv().getOrDefault("BOT_TPS", "60"));
			server("time set day");
			server("execute as @a at @s positioned over motion_blocking_no_leaves run tp @s ~ ~ ~");
			context.waitTicks(20);
			kit();
			context.takeScreenshot("natural");
			log("시작 " + state());
			say("bot home");
			say("bot wood 8");
			int t = run(5000, 200);
			check("자연 벌목", count("_log") >= 8, "원목 " + count("_log") + "개, " + t + "틱, " + state());
			context.takeScreenshot("natural_wood");

			// 상자: 바로 앞에 놓고 지정
			kit();
			at("fill ~1 ~ ~ ~2 ~1 ~ air");
			at("setblock ~2 ~ ~ chest");
			context.waitTicks(5);
			var chest = context.computeOnClient(mc -> mc.player.blockPosition().east(2));
			context.getInput().lookAt(chest);
			context.waitTicks(3);
			say("bot chest");
			say("bot home");
			// 인벤을 거의 채워서 상자에 넣고 돌아오는 것까지 확인
			for (int i = 0; i < 20; i++) at("item replace entity @s container." + (12 + i) + " with minecraft:paper 1");
			context.waitTicks(5);
			say("bot mine 다이아 " + goal);
			context.waitTicks(100);
			context.takeScreenshot("mine_stairs");
			int total = 0;
			// 화면을 작게 해서 빨리 돌림
			context.getInput().resizeWindow(160, 120);
			for (int i = 0; i < 6 && context.computeOnClient(mc -> Bot.INSTANCE.active()); i++) {
				total += run(4000, 200);
				context.getInput().resizeWindow(854, 480);
				context.waitTicks(3);
				context.takeScreenshot("mine_" + i);
				context.getInput().resizeWindow(160, 120);
			}
			int done = count(":diamond");
			int chestItems = world.getServer().computeOnServer(s -> {
				var be = s.overworld().getBlockEntity(chest);
				int k = 0;
				if (be instanceof net.minecraft.world.Container c) for (int i = 0; i < c.getContainerSize(); i++) k += c.getItem(i).getCount();
				return k;
			});
			done += world.getServer().computeOnServer(s -> {
				int k = 0;
				if (s.overworld().getBlockEntity(chest) instanceof net.minecraft.world.Container c)
					for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).getItem().toString().endsWith(":diamond")) k += c.getItem(i).getCount();
				return k;
			});
			check("자연 채굴", health() > 0 && done >= goal, "다이아 " + done + "개, 상자에 " + chestItems + "개, " + total + "틱, " + state());
		} finally {
			context.runOnClient(mc -> Bot.INSTANCE.stop("테스트 끝"));
			context.waitTicks(2);
			try {
				world.close();
			} catch (Throwable e) {
				log("월드 닫기 " + e);
			}
		}
	}
}
