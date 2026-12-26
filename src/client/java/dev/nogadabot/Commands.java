package dev.nogadabot;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.nogadabot.core.P;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** /bot 명령어. 내 클라이언트에서만 처리되고 서버로는 안 감 */
final class Commands {
	private static final int DEFAULT_COUNT = 64;

	private Commands() {}

	static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
			LiteralArgumentBuilder<FabricClientCommandSource> mine = ClientCommands.literal("mine");
			for (Ore ore : Ore.values()) {
				mine.then(ClientCommands.literal(ore.label)
						.executes(c -> mine(ore, DEFAULT_COUNT))
						.then(ClientCommands.argument("개수", IntegerArgumentType.integer(1, 9999))
								.executes(c -> mine(ore, IntegerArgumentType.getInteger(c, "개수")))));
			}
			dispatcher.register(ClientCommands.literal("bot")
					.executes(c -> help())
					.then(mine)
					.then(ClientCommands.literal("wood")
							.executes(c -> wood(DEFAULT_COUNT))
							.then(ClientCommands.argument("개수", IntegerArgumentType.integer(1, 9999))
									.executes(c -> wood(IntegerArgumentType.getInteger(c, "개수")))))
					.then(ClientCommands.literal("home")
							.executes(c -> setHome())
							.then(ClientCommands.literal("go").executes(c -> goHome())))
					.then(ClientCommands.literal("chest").executes(c -> setChest()))
					.then(ClientCommands.literal("stop").executes(c -> stop()))
					.then(ClientCommands.literal("config").executes(c -> {
						NogadaBot.openSettings = true;
						return 1;
					})));
		});
	}

	private static int help() {
		Bot b = Bot.INSTANCE;
		b.say("/bot mine <광물> [개수] : 채굴 (다이아, 철, 금, 석탄, 구리, 레드스톤, 청금석, 에메랄드, 고대잔해, 석영)");
		b.say("/bot wood [개수] : 벌목");
		b.say("/bot home : 지금 자리를 집으로 지정 · /bot home go : 집으로 가기");
		b.say("/bot chest : 바라보는 상자를 보관 상자로 지정");
		b.say("/bot stop : 정지 · /bot config : 설정");
		return 1;
	}

	private static boolean survivalMode() {
		var p = Minecraft.getInstance().player;
		if (p.isSpectator() || p.getAbilities().flying || p.isPassenger()) {
			Bot.INSTANCE.say("땅에 서 있을 때만 시작할 수 있어요");
			return false;
		}
		return true;
	}

	/** 나뭇잎이나 울타리 위에서는 길을 못 찾음 */
	private static boolean onGround(Bot b) {
		P p = b.here();
		if (b.grid.stand(p.x(), p.y(), p.z())) return true;
		b.say("평평한 땅에 내려와서 다시 써 주세요");
		return false;
	}

	private static int mine(Ore ore, int count) {
		Bot b = Bot.INSTANCE;
		if (!survivalMode()) return 0;
		if (b.level().dimension() != (ore.nether() ? Level.NETHER : Level.OVERWORLD)) {
			b.say(ore.label + "은 " + (ore.nether() ? "네더" : "오버월드") + "에서만 캘 수 있어요");
			return 0;
		}
		b.prepare();
		if (b.inv.toolFor(ore.sample()) < 0) {
			b.say(ore.label + " 캘 수 있는 곡괭이가 없어요");
			return 0;
		}
		if (!onGround(b)) return 0;
		b.start(new MineTask(b, ore, count));
		b.say(ore.label + " " + count + "개 채굴을 시작할게요" + (ore == Ore.EMERALD ? ". 에메랄드는 산에서만 나와요" : ""));
		return 1;
	}

	private static int wood(int count) {
		Bot b = Bot.INSTANCE;
		if (!survivalMode()) return 0;
		b.prepare();
		if (!onGround(b)) return 0;
		b.start(new WoodTask(b, count));
		b.say("원목 " + count + "개 벌목을 시작할게요");
		return 1;
	}

	private static int setHome() {
		Bot b = Bot.INSTANCE;
		if (!b.active()) b.prepare();
		P p = b.here();
		Config.setPlace("home", b.dimension(), p);
		b.say("집을 지정했어요 (" + p + ")");
		return 1;
	}

	private static int goHome() {
		Bot b = Bot.INSTANCE;
		if (!survivalMode()) return 0;
		Config.Place home = Config.place("home");
		if (home == null) {
			b.say("집이 없어요. 집에서 /bot home 을 먼저 써 주세요");
			return 0;
		}
		if (!home.dimension().equals(b.dimension())) {
			b.say("집이 다른 차원에 있어요");
			return 0;
		}
		b.prepare();
		if (!onGround(b)) return 0;
		b.start(new GoTask(b, home.pos(), null));
		b.say("집으로 갈게요");
		return 1;
	}

	private static int setChest() {
		Bot b = Bot.INSTANCE;
		HitResult hit = Minecraft.getInstance().hitResult;
		if (hit instanceof BlockHitResult h && hit.getType() == HitResult.Type.BLOCK) {
			P p = new P(h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ());
			if (ChestRun.isStorage(McGrid.name(b.level().getBlockState(h.getBlockPos())))) {
				Config.setPlace("chest", b.dimension(), p);
				b.say("보관 상자를 지정했어요 (" + p + ")");
				return 1;
			}
		}
		b.say("상자나 통을 바라보고 써 주세요");
		return 0;
	}

	private static int stop() {
		Bot b = Bot.INSTANCE;
		if (b.active()) b.stop("명령어");
		else b.say("지금 하는 작업이 없어요");
		return 1;
	}
}
