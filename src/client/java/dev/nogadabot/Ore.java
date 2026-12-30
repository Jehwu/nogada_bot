package dev.nogadabot;

import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** 캘 수 있는 광물과 파고 내려갈 높이 */
enum Ore {
	DIAMOND("다이아", "diamond", "diamond_ore", -58),
	IRON("철", "raw_iron", "iron_ore", 16),
	GOLD("금", "raw_gold", "gold_ore", -16),
	COAL("석탄", "coal", "coal_ore", 45),
	COPPER("구리", "raw_copper", "copper_ore", 48),
	REDSTONE("레드스톤", "redstone", "redstone_ore", -58),
	LAPIS("청금석", "lapis_lazuli", "lapis_ore", 0),
	EMERALD("에메랄드", "emerald", "emerald_ore", 100),
	DEBRIS("고대잔해", "ancient_debris", "ancient_debris", 15),
	QUARTZ("석영", "quartz", "nether_quartz_ore", 40),
	STONE("조약돌", "cobblestone", "", 30);

	final String label;
	final String drop;
	final int level;
	private final Set<String> blocks;

	Ore(String label, String drop, String block, int level) {
		this.label = label;
		this.drop = drop;
		this.level = level;
		// 조약돌은 따로 찾지 않고 굴을 파면서 나오는 대로 모음
		this.blocks = block.isEmpty() ? Set.of() : Set.of(block, "deepslate_" + block);
	}

	private Block normal;
	private Block deep;

	/** 청크를 훑을 때 아주 많이 불리므로 블록을 바로 비교 */
	boolean is(BlockState s) {
		if (normal == null) {
			for (String b : blocks) {
				// 없는 이름을 물어보면 공기를 돌려주므로 먼저 확인
				if (!BuiltInRegistries.BLOCK.containsKey(Identifier.withDefaultNamespace(b))) continue;
				Block block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(b));
				if (b.startsWith("deepslate_")) deep = block;
				else normal = block;
			}
		}
		return normal != null && s.getBlock() == normal || deep != null && s.getBlock() == deep;
	}

	boolean nether() {
		return this == DEBRIS || this == QUARTZ;
	}

	/** 섬세한 손길로 캔 광석 블록도 같이 셈 */
	boolean is(ItemStack s) {
		String id = Inv.id(s);
		return id.equals(drop) || blocks.contains(id);
	}

	BlockState sample() {
		if (this == STONE) return net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
		String id = blocks.stream().filter(b -> !b.startsWith("deepslate_")).findFirst().orElseThrow();
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id)).defaultBlockState();
	}

	ItemStack icon() {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(drop)));
	}
}
