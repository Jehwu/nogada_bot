package dev.nogadabot;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 실제 마크 월드를 길찾기용 비트 값으로 바꿔 줌 */
final class McGrid implements Grid {
	private static final int LOG = 1 << 20;
	private static final Map<BlockState, Integer> CACHE = new IdentityHashMap<>();

	private static final Set<String> HURTS = Set.of("fire", "soul_fire", "cactus", "magma_block", "campfire", "soul_campfire",
			"sweet_berry_bush", "wither_rose", "powder_snow", "cobweb", "pointed_dripstone", "sulfur_spike", "nether_portal",
			"end_portal", "end_gateway", "lava_cauldron", "tripwire", "sculk_sensor", "sculk_shrieker");
	private static final Set<String> NATURAL = Set.of("stone", "deepslate", "granite", "diorite", "andesite", "tuff", "calcite",
			"smooth_basalt", "dripstone_block", "dirt", "grass_block", "coarse_dirt", "podzol", "mycelium", "rooted_dirt", "mud",
			"clay", "gravel", "sand", "red_sand", "sandstone", "red_sandstone", "moss_block", "snow_block", "sulfur", "cinnabar",
			"raw_iron_block", "raw_copper_block", "netherrack", "blackstone", "basalt", "soul_sand", "soul_soil", "ancient_debris",
			"crimson_nylium", "warped_nylium");
	private static final String[] BUILT_WORDS = {"planks", "cobble", "brick", "glass", "wool", "concrete", "door", "fence", "stairs",
			"slab", "lantern", "chest", "barrel", "furnace", "smoker", "crafting_table", "rail", "_bed", "ladder", "sign",
			"polished", "chiseled", "cut_", "smooth_stone", "smooth_quartz", "stripped", "hopper", "piston", "redstone_wire",
			"repeater", "comparator", "observer", "dispenser", "dropper", "carpet", "banner", "bookshelf", "anvil", "beacon",
			"shulker_box", "farmland", "dirt_path", "scaffolding", "glazed", "_wood", "bars", "chain"};

	private final ClientLevel level;
	/** 농사할 때만 밭 위를 걸음 */
	boolean walkOnFarm;
	/** 팜을 지을 땐 지어 놓은 벽에도 발판을 붙일 수 있음 */
	boolean onWalls;
	/** 벌목할 땐 원목 위에 올라서지 않음 */
	boolean logsAreFloor = true;
	/** 봇이 굴을 막으려고 놓은 블록. 조약돌이라도 건축물로 안 치고 다시 캘 수 있음 */
	private static final Set<P> PLACED = new java.util.HashSet<>();
	private static ClientLevel placedIn;
	private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
	private LevelChunk lastChunk;
	private int lastX = Integer.MIN_VALUE;
	private int lastZ = Integer.MIN_VALUE;

	McGrid(ClientLevel level) {
		this.level = level;
		if (placedIn != level) {
			placedIn = level;
			PLACED.clear();
		}
	}

	void placed(P p) {
		PLACED.add(p);
	}

	/** 청크가 사라졌을 수 있으니 틱마다 한 번 비움 */
	void refresh() {
		lastChunk = null;
		lastX = Integer.MIN_VALUE;
	}

	static String name(BlockState s) {
		return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
	}

	private LevelChunk chunk(int cx, int cz) {
		if (cx != lastX || cz != lastZ) {
			lastX = cx;
			lastZ = cz;
			lastChunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) instanceof LevelChunk c ? c : null;
		}
		return lastChunk;
	}

	@Override
	public int at(int x, int y, int z) {
		if (y < level.getMinY()) return 0;
		if (y > level.getMaxY()) return OPEN;
		LevelChunk c = chunk(x >> 4, z >> 4);
		if (c == null) return UNLOADED;
		BlockState s = c.getBlockState(pos.set(x, y, z));
		Integer f = CACHE.get(s);
		if (f == null) {
			f = compute(s);
			CACHE.put(s, f);
		}
		if ((f & BUILT) != 0 && !PLACED.isEmpty() && PLACED.contains(new P(x, y, z))) return DIG | FLOOR | FULL;
		if (onWalls && (f & (BUILT | FULL | USE)) == (BUILT | FULL)) return f & ~BUILT;
		if ((f & FARM) != 0) return walkOnFarm ? f | FLOOR : f;
		return (f & LOG) != 0 && !logsAreFloor ? f & ~FLOOR : f;
	}

	BlockState state(P p) {
		return level.getBlockState(new BlockPos(p.x(), p.y(), p.z()));
	}

	private int compute(BlockState s) {
		if (s.isAir()) return OPEN | REPLACE;
		String n = name(s);
		if (s.getFluidState().is(FluidTags.LAVA)) return OPEN | LAVA | (s.canBeReplaced() ? REPLACE : 0);
		int f = s.getFluidState().is(FluidTags.WATER) ? WATER : 0;
		if (s.canBeReplaced()) f |= REPLACE;
		if (Placer.touchy(s)) f |= USE;
		if (HURTS.contains(n)) return f | HURT | (s.getCollisionShape(level, pos).isEmpty() ? OPEN : 0);
		for (String w : BUILT_WORDS) {
			if (n.contains(w)) {
				f |= BUILT;
				break;
			}
		}
		if (s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.FENCE_GATES)) return f | OPEN | DOOR;
		VoxelShape shape = s.getCollisionShape(level, pos);
		if (shape.isEmpty()) return f | OPEN;
		if (s.isCollisionShapeFullBlock(level, pos)) f |= FULL;
		double top = shape.max(Direction.Axis.Y);
		if (top <= 0.2) return f | OPEN;
		boolean wide = shape.min(Direction.Axis.X) <= 0.2 && shape.max(Direction.Axis.X) >= 0.8
				&& shape.min(Direction.Axis.Z) <= 0.2 && shape.max(Direction.Axis.Z) >= 0.8;
		// 나뭇잎 위는 안 다니고, 밭은 안 밟음
		if (wide && top <= 1.0 && !s.is(BlockTags.LEAVES) && !n.equals("farmland")) f |= FLOOR;
		if (wide && top <= 0.6) f |= LOW;
		if (n.equals("farmland")) f |= FARM;
		if (s.is(BlockTags.LOGS)) f |= LOG;
		if (s.getBlock() instanceof FallingBlock || n.startsWith("suspicious_")) f |= FALLS;
		if ((f & BUILT) == 0 && !n.startsWith("infested_") && !n.startsWith("suspicious_") && (NATURAL.contains(n) || n.endsWith("_ore"))) f |= DIG;
		return f;
	}
}
