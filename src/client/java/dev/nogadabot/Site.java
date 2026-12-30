package dev.nogadabot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** 어떤 팜을 어디에 지을지. 자리는 바라보는 땅에 테두리로 미리 보여 주고 우클릭으로 정함 */
public final class Site {
	private static final String FILE = "file:";
	/** 자리 정하는 중인 월드. 아니면 null */
	private static ClientLevel level;
	private static boolean held;
	private static int clock;
	private static String loadedKey;
	private static Plan loadedPlan;

	private Site() {}

	// ───────── 고르기 ─────────

	/** 고른 팜. 내장이면 이름, 도면이면 file:파일 이름. 없으면 null */
	public static String picked() {
		return Config.memo("plan");
	}

	public static void pick(String key) {
		if (key.equals(picked())) return;
		Config.setMemo("plan", key);
		Config.setMemo("site", null);
	}

	private static Plans builtin(String key) {
		for (Plans p : Plans.values()) if (p.name().equals(key)) return p;
		return null;
	}

	static ItemStack icon() {
		Plans p = builtin(picked());
		return Job.item(p == null ? "filled_map" : p.icon);
	}

	static String label(String key) {
		Plans p = builtin(key);
		return p != null ? p.label : key.substring(FILE.length()).replaceAll("\\.litematic$", "");
	}

	/** 돌리기 전 설계도. 못 읽으면 null */
	static Plan raw(String key) {
		if (key == null) return null;
		Plans p = builtin(key);
		if (p != null) return p.plan();
		if (key.equals(loadedKey)) return loadedPlan;
		if (!key.startsWith(FILE)) return null;
		loadedKey = key;
		loadedPlan = null;
		problem = null;
		for (Path dir : folders()) {
			Path f = dir.resolve(key.substring(FILE.length()));
			if (!Files.exists(f)) continue;
			try {
				loadedPlan = Litematic.read(f);
			} catch (IOException | RuntimeException e) {
				Bot.LOG.warn("도면을 못 읽음 {}", f, e);
				problem = e instanceof IOException && e.getMessage() != null && e.getMessage().endsWith("요") ? e.getMessage() : "도면 파일을 못 읽었어요";
			}
			return loadedPlan;
		}
		problem = "도면 파일이 없어졌어요";
		return null;
	}

	/** 도면을 못 읽은 이유 */
	static String problem;

	// ───────── 도면 파일 ─────────

	static Path folder() {
		Path p = FabricLoader.getInstance().getConfigDir().resolve("nogadabot-plans");
		try {
			Files.createDirectories(p);
		} catch (IOException e) {
			// 폴더를 못 만들면 파일이 없는 것으로 봄
		}
		return p;
	}

	/** 내 도면 폴더와, 라이트매티카를 쓰면 그 폴더 */
	private static List<Path> folders() {
		return List.of(folder(), FabricLoader.getInstance().getGameDir().resolve("schematics"));
	}

	static List<String> files() {
		List<String> out = new ArrayList<>();
		for (Path dir : folders()) {
			if (!Files.isDirectory(dir)) continue;
			try (Stream<Path> s = Files.list(dir)) {
				s.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".litematic")).sorted().map(n -> FILE + n).filter(n -> !out.contains(n)).forEach(out::add);
			} catch (IOException e) {
				// 못 읽는 폴더는 건너뜀
			}
		}
		return out;
	}

	/** 화면에 끌어다 놓은 도면을 폴더로 복사. 복사한 첫 파일 */
	static String add(List<Path> dropped) {
		String first = null;
		for (Path f : dropped) {
			String name = f.getFileName().toString();
			if (!name.endsWith(".litematic")) continue;
			try {
				Files.copy(f, folder().resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				if (first == null) first = FILE + name;
				loadedKey = null;
			} catch (IOException e) {
				Bot.LOG.warn("도면 복사 실패", e);
			}
		}
		return first;
	}

	// ───────── 자리 ─────────

	private record Spot(String dimension, P at, Rotation turn) {}

	private static Spot spot() {
		String v = Config.memo("site");
		if (v == null) return null;
		try {
			String[] s = v.split(";");
			return new Spot(s[0], new P(Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3])), Rotation.valueOf(s[4]));
		} catch (RuntimeException e) {
			return null;
		}
	}

	static P where() {
		Spot s = spot();
		return s == null ? null : s.at();
	}

	static boolean here() {
		Spot s = spot();
		return s != null && s.dimension().equals(Bot.INSTANCE.dimension());
	}

	/** 자리에 맞게 돌린 설계도. 자리가 없으면 null */
	static Plan plan() {
		Plan p = raw(picked());
		Spot s = spot();
		return p == null || s == null ? null : p.at(s.at(), s.turn());
	}

	public static void set(P at, Rotation turn) {
		Config.setMemo("site", Bot.INSTANCE.dimension() + ";" + at.x() + ";" + at.y() + ";" + at.z() + ";" + turn);
	}

	static boolean active() {
		return level != null;
	}

	public static void start() {
		Bot b = Bot.INSTANCE;
		if (b.active()) b.stop("자리 정하기");
		Picker.stop();
		level = b.level();
		held = true;
		shownBox = null;
	}

	static void stop() {
		level = null;
	}

	private static Rotation facing(Player p) {
		return switch (p.getDirection()) {
			case WEST -> Rotation.CLOCKWISE_90;
			case NORTH -> Rotation.CLOCKWISE_180;
			case EAST -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
	}

	/** 바라보는 땅 위. 없으면 null */
	private static P target() {
		Minecraft mc = Minecraft.getInstance();
		HitResult hit = mc.player.pick(24, 1, false);
		if (!(hit instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK) return null;
		BlockPos at = h.getBlockPos();
		if (!level.getBlockState(at).canBeReplaced()) at = at.above();
		return new P(at.getX(), at.getY(), at.getZ());
	}

	private static AABB shownBox;
	private static AABB shownFront;
	private static P shownAt;
	private static Rotation shownTurn;

	static void tick() {
		if (!active()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.level != level || mc.player == null) {
			stop();
			return;
		}
		if (!mc.options.keyUse.isDown()) held = false;
		P at = target();
		Plan raw = raw(picked());
		if (raw == null) {
			stop();
			return;
		}
		if (at == null) {
			shownBox = null;
			shownAt = null;
			return;
		}
		Rotation turn = facing(mc.player);
		if (!at.equals(shownAt) || turn != shownTurn || shownBox == null) {
			P[] b = raw.bounds();
			Plan tiny = new Plan("");
			tiny.clear.add(b[0]);
			tiny.clear.add(b[1]);
			P[] r = tiny.at(at, turn).bounds();
			shownAt = at;
			shownTurn = turn;
			shownBox = new AABB(r[0].x(), r[0].y(), r[0].z(), r[1].x() + 1, r[1].y() + 1, r[1].z() + 1);
			shownFront = new AABB(at.x(), at.y(), at.z(), at.x() + 1, at.y() + 1, at.z() + 1);
		}
		clock++;
		draw(shownBox, 0xFF55FF55, 0x2055FF55);
		draw(shownFront, 0xFFFFFF55, 0x60FFFF55);
	}

	private static boolean noGizmos;

	private static void draw(AABB box, int line, int fill) {
		if (!noGizmos) {
			try {
				Gizmos.cuboid(box, GizmoStyle.strokeAndFill(line, 3, fill)).setAlwaysOnTop();
				return;
			} catch (RuntimeException e) {
				Bot.LOG.warn("테두리를 못 그려서 반짝이로 대신함", e);
				noGizmos = true;
			}
		}
		if (clock % 5 != 0) return;
		var dust = new DustParticleOptions(line & 0xFFFFFF, 1);
		double[][] c = {{box.minX, box.maxX}, {box.minY, box.maxY}, {box.minZ, box.maxZ}};
		for (int axis = 0; axis < 3; axis++) {
			for (int i = 0; i < 4; i++) {
				for (double t = c[axis][0]; t <= c[axis][1]; t += 1) {
					double[] p = new double[3];
					p[axis] = t;
					p[(axis + 1) % 3] = c[(axis + 1) % 3][i & 1];
					p[(axis + 2) % 3] = c[(axis + 2) % 3][i >> 1];
					level.addParticle(dust, p[0], p[1], p[2], 0, 0, 0);
				}
			}
		}
	}

	static InteractionResult use(Player player, Level world, InteractionHand hand, BlockHitResult hit) {
		Minecraft mc = Minecraft.getInstance();
		if (!active() || world != level || player != mc.player) return InteractionResult.PASS;
		if (!held && hand == InteractionHand.MAIN_HAND) {
			held = true;
			confirm();
		}
		return InteractionResult.FAIL;
	}

	/** 멀리 있는 땅은 블록 우클릭이 안 잡히므로 틱마다 따로 봄 */
	static void far() {
		if (!active() || held || !Minecraft.getInstance().options.keyUse.isDown() || Minecraft.getInstance().gui.screen() != null) return;
		held = true;
		confirm();
	}

	private static void confirm() {
		Minecraft mc = Minecraft.getInstance();
		P at = target();
		Plan raw = raw(picked());
		if (at == null || raw == null) return;
		Rotation turn = facing(mc.player);
		Plan p = raw.at(at, turn);
		int built = built(p);
		boolean ok = built == 0;
		mc.getSoundManager().play(SimpleSoundInstance.forUI(ok ? SoundEvents.NOTE_BLOCK_BELL : SoundEvents.NOTE_BLOCK_BASS, 1.0F, 0.8F));
		if (!ok) {
			Bot.INSTANCE.say("거기엔 이미 지어진 게 " + built + "칸 있어요. 다른 자리를 골라 주세요");
			return;
		}
		set(at, turn);
		stop();
		NogadaBot.openNext = () -> new FarmScreen(null);
	}

	/** 설계 칸 중에 사람이 지은 걸로 보이는 블록이 있는 칸 수 */
	static int built(Plan p) {
		McGrid g = new McGrid(Bot.INSTANCE.level());
		int n = 0;
		for (Plan.Cell c : p.cells.values()) {
			BlockState s = g.state(c.at());
			if ((g.at(c.at()) & Grid.BUILT) != 0 && !p.placed(s, c.want())) n++;
		}
		for (P c : p.clear) if ((g.at(c) & Grid.BUILT) != 0) n++;
		return n;
	}

	static void render(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (!active() || mc.level != level || mc.gui.screen() != null) return;
		var font = mc.font;
		String a = label(picked()) + " 자리 정하기";
		String b = shownAt == null ? "땅을 바라보세요" : "우클릭하면 여기로 정해요. 노란 칸이 앞쪽이고, 몸을 돌리면 방향이 바뀌어요";
		String c = "그만두려면 " + NogadaBot.menuKey.getTranslatedKeyMessage().getString() + " 키";
		int w = Math.max(font.width(a) + 32, Math.max(font.width(b), font.width(c)) + 12);
		int x = (g.guiWidth() - w) / 2;
		g.fill(x, 4, x + w, 46, 0x80000000);
		int tx = (g.guiWidth() - font.width(a) - 20) / 2;
		g.item(icon(), tx, 6);
		g.text(font, a, tx + 20, 10, 0xFFFFFF55, true);
		g.centeredText(font, b, g.guiWidth() / 2, 24, 0xFFFFFFFF);
		g.centeredText(font, c, g.guiWidth() / 2, 35, 0xFFAAAAAA);
	}
}
