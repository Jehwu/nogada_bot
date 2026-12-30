package dev.nogadabot;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.nogadabot.core.P;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** /bot 명령어. 내 클라이언트에서만 처리되고 서버로는 안 감 */
final class Commands {
	private static final int DEFAULT_COUNT = 64;

	private Commands() {}

	private static LiteralArgumentBuilder<FabricClientCommandSource> job(String name, Job.Kind kind, Ore ore) {
		return ClientCommands.literal(name)
				.executes(c -> start(kind, ore, DEFAULT_COUNT))
				.then(ClientCommands.argument("개수", IntegerArgumentType.integer(0, 9999))
						.executes(c -> start(kind, ore, IntegerArgumentType.getInteger(c, "개수"))));
	}

	private static int start(Job.Kind kind, Ore ore, int count) {
		return Jobs.start(new Job(kind, ore, count)) ? 1 : 0;
	}

	static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
			LiteralArgumentBuilder<FabricClientCommandSource> mine = ClientCommands.literal("mine");
			for (Ore ore : Ore.values()) mine.then(job(ore.label, Job.Kind.MINE, ore));
			LiteralArgumentBuilder<FabricClientCommandSource> chest = ClientCommands.literal("chest").executes(c -> openChests());
			for (Shelf shelf : Shelf.values()) {
				chest.then(ClientCommands.literal(shelf.label).executes(c -> {
					Picker.start(shelf);
					return 1;
				}));
			}
			dispatcher.register(ClientCommands.literal("bot")
					.executes(c -> openMenu())
					.then(mine)
					.then(job("wood", Job.Kind.WOOD, null))
					.then(job("sand", Job.Kind.SAND, null))
					.then(job("gravel", Job.Kind.GRAVEL, null))
					.then(job("dirt", Job.Kind.DIRT, null))
					.then(job("farm", Job.Kind.FARM, null))
					.then(job("fish", Job.Kind.FISH, null))
					.then(job("hunt", Job.Kind.HUNT, null))
					.then(ClientCommands.literal("smelt").executes(c -> start(Job.Kind.SMELT, null, 0)))
					.then(ClientCommands.literal("trade").executes(c -> start(Job.Kind.TRADE, null, 0))
							.then(ClientCommands.literal("pick").executes(c -> {
								NogadaBot.openNext = () -> new EnchantScreen(null);
								return 1;
							})))
					.then(ClientCommands.literal("build").executes(c -> start(Job.Kind.BUILD, null, 0))
							.then(ClientCommands.literal("pick").executes(c -> {
								NogadaBot.openNext = () -> new FarmScreen(null);
								return 1;
							})))
					.then(ClientCommands.literal("dig").executes(c -> start(Job.Kind.DIG, null, 0))
							.then(ClientCommands.literal("1").executes(c -> corner(1)))
							.then(ClientCommands.literal("2").executes(c -> corner(2))))
					.then(ClientCommands.literal("home")
							.executes(c -> setHome())
							.then(ClientCommands.literal("go").executes(c -> goHome())))
					.then(chest)
					.then(ClientCommands.literal("store").executes(c -> store()))
					.then(ClientCommands.literal("sort").executes(c -> sort(lookingAt())))
					.then(ClientCommands.literal("goto").then(ClientCommands.argument("x", IntegerArgumentType.integer())
							.then(ClientCommands.argument("z", IntegerArgumentType.integer())
									.executes(c -> go(IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"))))))
					.then(ClientCommands.literal("death").executes(c -> goDeath()))
					.then(ClientCommands.literal("resume").executes(c -> Jobs.resume() ? 1 : 0))
					.then(ClientCommands.literal("stop").executes(c -> stop()))
					.then(ClientCommands.literal("menu").executes(c -> openMenu()))
					.then(ClientCommands.literal("help").executes(c -> help()))
					.then(ClientCommands.literal("config").executes(c -> {
						NogadaBot.openNext = () -> new SettingsScreen(null);
						return 1;
					})));
		});
	}

	private static int openMenu() {
		NogadaBot.openNext = MenuScreen::new;
		return 1;
	}

	private static int help() {
		Bot b = Bot.INSTANCE;
		b.say("/bot : 메뉴 열기 (단축키 " + NogadaBot.menuKey.getTranslatedKeyMessage().getString() + ")");
		b.say("/bot mine <광물> [개수] · /bot wood · sand · gravel · dirt · farm · fish · hunt [개수] (0이면 끝없이)");
		b.say("/bot dig 1, /bot dig 2 : 바라보는 블록을 모서리로 · /bot dig : 구역 파기");
		b.say("/bot smelt : 갖고 있는 원석과 날고기 굽기");
		b.say("/bot trade : 주민작 · /bot trade pick : 뽑을 인챈트 고르기");
		b.say("/bot build : 팜 짓기 · /bot build pick : 팜과 자리 고르기");
		b.say("/bot home : 여기를 집으로 · /bot home go : 집으로 가기 · /bot goto <x> <z> : 좌표로 가기");
		b.say("/bot chest : 상자 지정하기 · /bot store : 핫바 빼고 인벤 전부 상자에 넣기 · /bot sort : 상자 정리");
		b.say("/bot resume : 이어서 하기 · /bot death : 죽은 곳으로 · /bot stop : 정지 · /bot config : 설정");
		return 1;
	}

	static int setHome() {
		Bot b = Bot.INSTANCE;
		if (!b.active()) b.prepare();
		P p = b.here();
		Config.setPlace("home", b.dimension(), p);
		b.say("집을 지정했어요 (" + p + ")");
		return 1;
	}

	private static int travel(String place, String none, java.util.function.Function<P, Task> task, String say) {
		Bot b = Bot.INSTANCE;
		Config.Place at = Config.place(place);
		if (at == null) {
			b.say(none);
			return 0;
		}
		if (!at.dimension().equals(b.dimension())) {
			b.say("다른 차원에 있어요 (" + at.pos() + ")");
			return 0;
		}
		if (!(place.equals("home") ? Jobs.canTravel() : Jobs.onGround())) return 0;
		b.prepare();
		b.start(task.apply(at.pos()), null);
		b.say(say);
		return 1;
	}

	static int goHome() {
		Bot b = Bot.INSTANCE;
		return travel("home", "집이 없어요. 집에서 /bot home 을 먼저 써 주세요", p -> new GoTask(b, p, null), "집으로 갈게요");
	}

	static int goDeath() {
		Bot b = Bot.INSTANCE;
		return travel("death", "기억해 둔 죽은 곳이 없어요", p -> new DeathTask(b, p), "죽은 곳으로 갈게요");
	}

	/** x, z만 정해서 걸어가기 */
	static int go(int x, int z) {
		Bot b = Bot.INSTANCE;
		if (!Jobs.canTravel()) return 0;
		b.prepare();
		b.start(new GoTask(b, new P(x, b.here().y(), z), true), null);
		b.say(x + ", " + z + " 로 갈게요");
		return 1;
	}

	static int store() {
		Bot b = Bot.INSTANCE;
		if (Config.chests().stream().noneMatch(c -> c.dimension().equals(b.dimension()))) {
			b.say("보관 상자가 없어요. /bot chest 로 먼저 지정해 주세요");
			return 0;
		}
		if (!Jobs.onGround()) return 0;
		b.prepare();
		b.start(new StoreTask(b, false), null);
		b.say("상자에 넣으러 갈게요");
		return 1;
	}

	/** 지정한 상자들을 정리. 지정 안 한 상자를 바라보고 있으면 그 상자만 */
	static int sort(P looking) {
		Bot b = Bot.INSTANCE;
		java.util.List<P> chests = Shelves.chests(b.dimension());
		if (looking != null && storage(looking) && Shelves.known(b.level(), b.dimension(), looking) == null) chests = java.util.List.of(looking);
		if (chests.isEmpty()) {
			b.say("정리할 상자를 바라보고 쓰거나, 상자를 먼저 지정해 주세요");
			return 0;
		}
		if (!Jobs.onGround()) return 0;
		b.prepare();
		int need = chests.size() > 1 ? 3 : 1;
		if (b.inv.freeSlots() < need) {
			b.say("물건을 옮기려면 인벤에 빈칸이 " + need + "칸 있어야 해요");
			return 0;
		}
		b.start(new SortTask(b, chests), null);
		b.say(chests.size() == 1 ? "상자를 정리할게요 (" + chests.get(0) + ")" : "상자 " + chests.size() + "개를 정리할게요");
		return 1;
	}

	static boolean storage(P p) {
		return ChestRun.isStorage(McGrid.name(Bot.INSTANCE.level().getBlockState(new net.minecraft.core.BlockPos(p.x(), p.y(), p.z()))));
	}

	private static P lookingAt() {
		HitResult hit = Minecraft.getInstance().hitResult;
		if (!(hit instanceof BlockHitResult h) || hit.getType() != HitResult.Type.BLOCK) return null;
		return new P(h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ());
	}

	private static int corner(int i) {
		Bot b = Bot.INSTANCE;
		P p = lookingAt();
		if (p == null) {
			b.say("블록을 바라보고 써 주세요");
			return 0;
		}
		Config.setPlace("dig" + i, b.dimension(), p);
		b.say("모서리 " + i + " 지정 (" + p + ")" + (DigTask.size() == null ? "" : ", 크기 " + DigTask.size()));
		return 1;
	}

	private static int openChests() {
		NogadaBot.openNext = () -> new ChestScreen(null);
		return 1;
	}

	private static int stop() {
		Bot b = Bot.INSTANCE;
		if (b.active()) b.stop("명령어");
		else b.say("지금 하는 작업이 없어요");
		return 1;
	}
}
