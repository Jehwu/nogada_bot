package dev.nogadabot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.nogadabot.core.P;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** 설계도. 앞(+z, 남쪽)을 보고 서서 짓는다고 치고 만든 뒤, 놓을 때 돌림 */
final class Plan {
	/** order가 작은 것부터 지음 */
	record Cell(P at, BlockState want, int order) {}

	/** 놓을 때 방향이 맞아야 하는 속성 */
	private static final Set<String> FIXED = Set.of("facing", "axis", "half", "type", "face", "rotation", "orientation", "vertical_direction", "hanging");
	/** 놓은 다음 우클릭으로 맞추는 속성 */
	private static final Set<String> CLICKED = Set.of("open", "delay", "mode", "inverted");
	private static final String[] WOODS = {"_trapdoor", "_planks", "_bed", "_slab", "_fence", "_door"};

	final String name;
	final Map<P, Cell> cells = new LinkedHashMap<>();
	/** 비어 있어야 하는 칸 */
	final Set<P> clear = new HashSet<>();
	/** 다 짓고 나면 갇히는 칸. 문을 막을 때 여기 서 있으면 안 됨 */
	final Set<P> inside = new HashSet<>();
	/** 이 순서부터는 안쪽에 서지 않음 */
	int sealFrom = Integer.MAX_VALUE;
	/** 이 순서로 넘어가기 전에, 짓느라 놓은 발판을 먼저 치움 */
	final java.util.TreeSet<Integer> mops = new java.util.TreeSet<>();
	/** 없으면 비워 두고 끝내도 되는 재료 (심을 작물) */
	final Set<String> optional = new HashSet<>();
	/** 갇히기 쉬워서 들어가 서지 않는 칸 */
	final Set<P> noStand = new HashSet<>();
	/** 짓는 동안 떨어지지 않게 막아 두는 구멍. unplugAt 순서가 되면 뚫음 */
	final Set<P> plugs = new HashSet<>();
	int unplugAt = Integer.MAX_VALUE;
	/** 이 순서부터는 이 높이 위에 서지 않음 (지붕은 안에서 덮어야 안에 남음) */
	int roofFrom = Integer.MAX_VALUE;
	int roofY = Integer.MAX_VALUE;
	/** 물이나 용암이 지나갈 칸. 붓기 전에 여기 있는 발판은 치움 */
	final Set<P> wet = new HashSet<>();
	/** 다 지은 뒤에 알려 줄 말 */
	String note = "";
	/** 나가는 구멍. 다락문은 여기서 먼 것부터, 구멍 쪽에 서서 엶 */
	P exit;
	/** 나무 종류나 침대 색이 달라도 되는 설계 */
	boolean anyWood;
	/** 이 버전에 없는 블록 이름 */
	final Set<String> unknown = new HashSet<>();

	Plan(String name) {
		this.name = name;
	}

	static BlockState state(String s) {
		try {
			return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, "minecraft:" + s, false).blockState();
		} catch (CommandSyntaxException e) {
			throw new IllegalArgumentException(s, e);
		}
	}

	void set(int x, int y, int z, String block, int order) {
		P p = new P(x, y, z);
		cells.put(p, new Cell(p, state(block), order));
		clear.remove(p);
	}

	void fill(int x1, int y1, int z1, int x2, int y2, int z2, String block, int order) {
		for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) set(x, y, z, block, order);
	}

	void air(int x1, int y1, int z1, int x2, int y2, int z2) {
		for (int y = y1; y <= y2; y++) {
			for (int z = z1; z <= z2; z++) {
				for (int x = x1; x <= x2; x++) {
					P p = new P(x, y, z);
					cells.remove(p);
					clear.add(p);
				}
			}
		}
	}

	void noStand(int x1, int y1, int z1, int x2, int y2, int z2) {
		for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) noStand.add(new P(x, y, z));
	}

	void wet(int x1, int y1, int z1, int x2, int y2, int z2) {
		for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) wet.add(new P(x, y, z));
	}

	private Collection<P> all() {
		List<P> out = new ArrayList<>(cells.keySet());
		out.addAll(clear);
		return out;
	}

	/** {최소, 최대} */
	P[] bounds() {
		int[] a = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
		int[] b = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		for (P p : all()) {
			int[] c = {p.x(), p.y(), p.z()};
			for (int i = 0; i < 3; i++) {
				a[i] = Math.min(a[i], c[i]);
				b[i] = Math.max(b[i], c[i]);
			}
		}
		return new P[] {new P(a[0], a[1], a[2]), new P(b[0], b[1], b[2])};
	}

	/** 앞면 가운데 맨 아래가 origin에 오게 돌려서 놓음 */
	Plan at(P origin, Rotation turn) {
		P[] b = bounds();
		int cx = Math.floorDiv(b[0].x() + b[1].x(), 2);
		Plan out = new Plan(name);
		out.sealFrom = sealFrom;
		out.anyWood = anyWood;
		out.unknown.addAll(unknown);
		out.mops.addAll(mops);
		out.optional.addAll(optional);
		out.note = note;
		out.roofFrom = roofFrom;
		if (roofY != Integer.MAX_VALUE) out.roofY = origin.y() + roofY - b[0].y();
		out.unplugAt = unplugAt;
		for (P p : plugs) out.plugs.add(turn(p, cx, b[0], origin, turn));
		if (exit != null) out.exit = turn(exit, cx, b[0], origin, turn);
		for (Cell c : cells.values()) {
			P p = turn(c.at(), cx, b[0], origin, turn);
			out.cells.put(p, new Cell(p, c.want().rotate(turn), c.order()));
		}
		for (P p : clear) out.clear.add(turn(p, cx, b[0], origin, turn));
		for (P p : inside) out.inside.add(turn(p, cx, b[0], origin, turn));
		for (P p : wet) out.wet.add(turn(p, cx, b[0], origin, turn));
		for (P p : noStand) out.noStand.add(turn(p, cx, b[0], origin, turn));
		return out;
	}

	private static P turn(P p, int cx, P min, P origin, Rotation turn) {
		int x = p.x() - cx;
		int z = p.z() - min.z();
		int[] r = switch (turn) {
			case NONE -> new int[] {x, z};
			case CLOCKWISE_90 -> new int[] {-z, x};
			case CLOCKWISE_180 -> new int[] {-x, -z};
			case COUNTERCLOCKWISE_90 -> new int[] {z, -x};
		};
		return new P(origin.x() + r[0], origin.y() + p.y() - min.y(), origin.z() + r[1]);
	}

	// ───────── 맞는지 보기 ─────────

	/** 같은 종류로 쳐도 되는지 */
	boolean sameBlock(Block have, Block want) {
		if (have == want) return true;
		String h = BuiltInRegistries.BLOCK.getKey(have).getPath();
		String w = BuiltInRegistries.BLOCK.getKey(want).getPath();
		if (w.equals("bamboo") && h.equals("bamboo_sapling") || w.equals("dirt") && h.equals("grass_block")) return true;
		if (!anyWood) return false;
		for (String s : WOODS) if (w.endsWith(s) && h.endsWith(s)) return wooden(h) && wooden(w) || s.equals("_bed");
		return false;
	}

	private static boolean wooden(String n) {
		for (String s : new String[] {"oak", "spruce", "birch", "jungle", "acacia", "mangrove", "cherry", "bamboo", "crimson", "warped", "poplar"}) if (n.contains(s)) return true;
		return false;
	}

	/** 놓은 직후에 맞아야 하는 것까지 맞는지 */
	boolean placed(BlockState have, BlockState want) {
		return have != null && sameBlock(have.getBlock(), want.getBlock()) && agrees(have, want, FIXED);
	}

	/** 우클릭으로 맞추는 것까지 다 맞는지 */
	boolean done(BlockState have, BlockState want) {
		if (fluid(want)) return have.getFluidState().isSource() && have.getFluidState().is(want.getFluidState().getType());
		return placed(have, want) && agrees(have, want, CLICKED);
	}

	/** 놓긴 했는데 우클릭으로 맞춰야 하는 게 남았는지 (다락문 열기 등) */
	boolean needsClick(BlockState have, BlockState want) {
		return !fluid(want) && placed(have, want) && !agrees(have, want, CLICKED);
	}

	private static boolean agrees(BlockState have, BlockState want, Set<String> names) {
		for (Property<?> p : want.getProperties()) {
			if (!names.contains(p.getName()) || !have.hasProperty(p)) continue;
			// 문은 드나들면서 여닫으니 안 따짐
			if (p.getName().equals("open") && (want.getBlock() instanceof net.minecraft.world.level.block.DoorBlock || want.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock)) continue;
			// 상자가 옆 상자랑 붙는 모양은 저절로 정해짐
			if (p.getName().equals("type") && !BuiltInRegistries.BLOCK.getKey(want.getBlock()).getPath().endsWith("_slab")) continue;
			if (!have.getValue(p).equals(want.getValue(p))) return false;
		}
		return true;
	}

	static boolean fluid(BlockState s) {
		return s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
	}

	/** 직접 놓지 않아도 다른 걸 놓으면 같이 생기는 칸 (침대 머리, 문 위쪽, 피스톤 머리) */
	static boolean partner(BlockState s) {
		String n = McGrid.name(s);
		if (n.equals("piston_head") || n.equals("moving_piston")) return true;
		for (Property<?> p : s.getProperties()) {
			String v = s.getValue(p).toString().toLowerCase(java.util.Locale.ROOT);
			if (p.getName().equals("part") && v.equals("head")) return true;
			if (p.getName().equals("half") && v.equals("upper")) return true;
		}
		return false;
	}

	/** 이 칸에 드는 재료 이름. 필요 없으면 null */
	String item(BlockState want) {
		if (want.isAir() || partner(want)) return null;
		if (fluid(want)) {
			if (!want.getFluidState().isSource()) return null;
			return want.getFluidState().is(net.minecraft.tags.FluidTags.WATER) ? "water_bucket" : "lava_bucket";
		}
		String id = BuiltInRegistries.ITEM.getKey(want.getBlock().asItem()).getPath();
		if (id.equals("air")) return null;
		if (anyWood && id.endsWith("_trapdoor")) return "#wooden_trapdoors";
		if (anyWood && id.endsWith("_bed")) return "#beds";
		return id;
	}

	/** 한 칸에 드는 개수 */
	static int amount(BlockState want) {
		for (Property<?> p : want.getProperties()) {
			if (p.getName().equals("type") && want.getValue(p).toString().equalsIgnoreCase("double")) return 2;
		}
		return 1;
	}

	/** 전체 재료 */
	Map<String, Integer> materials() {
		Map<String, Integer> out = new LinkedHashMap<>();
		for (Cell c : cells.values()) {
			String i = item(c.want());
			if (i != null) out.merge(i, amount(c.want()), Integer::sum);
		}
		return out;
	}
}
