package dev.nogadabot;

import java.nio.file.Path;

import dev.nogadabot.core.P;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

/** .litematic 도면 파일 읽기 */
final class Litematic {
	static final int MAX_BLOCKS = 40000;

	private Litematic() {}

	/** 못 읽으면 이유가 담긴 예외 */
	static Plan read(Path file) throws java.io.IOException {
		String name = file.getFileName().toString().replaceAll("\\.litematic$", "");
		Plan plan = new Plan(name);
		CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.create(512L << 20));
		CompoundTag regions = root.getCompoundOrEmpty("Regions");
		if (regions.keySet().isEmpty()) throw new java.io.IOException("도면 파일이 아니에요");
		for (String r : regions.keySet()) region(plan, regions.getCompoundOrEmpty(r));
		if (plan.cells.isEmpty()) throw new java.io.IOException("블록이 하나도 없어요");
		return plan;
	}

	private static int[] xyz(CompoundTag t) {
		return new int[] {t.getIntOr("x", 0), t.getIntOr("y", 0), t.getIntOr("z", 0)};
	}

	private static void region(Plan plan, CompoundTag r) throws java.io.IOException {
		int[] at = xyz(r.getCompoundOrEmpty("Position"));
		int[] size = xyz(r.getCompoundOrEmpty("Size"));
		int[] from = new int[3];
		int[] n = new int[3];
		for (int i = 0; i < 3; i++) {
			n[i] = Math.abs(size[i]);
			from[i] = size[i] < 0 ? at[i] + size[i] + 1 : at[i];
		}
		ListTag names = r.getListOrEmpty("BlockStatePalette");
		BlockState[] palette = new BlockState[names.size()];
		for (int i = 0; i < palette.length; i++) {
			CompoundTag t = names.getCompoundOrEmpty(i);
			String id = t.getStringOr("Name", "minecraft:air");
			Identifier key = Identifier.tryParse(id);
			if (key == null || !BuiltInRegistries.BLOCK.containsKey(key)) {
				plan.unknown.add(id);
				palette[i] = null;
			} else {
				palette[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, t);
			}
		}
		long[] data = r.getLongArray("BlockStates").orElse(new long[0]);
		int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(0, palette.length - 1)));
		long volume = (long) n[0] * n[1] * n[2];
		if (volume > 20_000_000L || (volume * bits + 63) / 64 > data.length) throw new java.io.IOException("도면 파일이 깨졌거나 너무 커요");
		long mask = (1L << bits) - 1;
		long i = 0;
		for (int y = 0; y < n[1]; y++) {
			for (int z = 0; z < n[2]; z++) {
				for (int x = 0; x < n[0]; x++, i++) {
					long bit = i * bits;
					int word = (int) (bit >> 6);
					int shift = (int) (bit & 63);
					long v = data[word] >>> shift;
					if (shift + bits > 64) v |= data[word + 1] << 64 - shift;
					int id = (int) (v & mask);
					BlockState s = id < palette.length ? palette[id] : null;
					if (s == null || s.isAir()) continue;
					P p = new P(from[0] + x, from[1] + y, from[2] + z);
					plan.cells.put(p, new Plan.Cell(p, s, order(p.y(), s)));
					if (plan.cells.size() > MAX_BLOCKS) throw new java.io.IOException("너무 커요 (블록 " + MAX_BLOCKS + "개까지)");
				}
			}
		}
	}

	/** 한 층에서 단단한 블록, 붙는 것, 물, 작물 순서 */
	private static int order(int y, BlockState s) {
		int k = Plan.fluid(s) ? 30 : s.getBlock() instanceof net.minecraft.world.level.block.VegetationBlock || McGrid.name(s).equals("sugar_cane") || McGrid.name(s).startsWith("bamboo") ? 40
				: !s.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO).isEmpty() ? 0 : 20;
		return y * 50 + k;
	}
}
