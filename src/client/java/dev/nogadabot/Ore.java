package dev.nogadabot;

import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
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
	EMERALD("에메랄드", "emerald", "emerald_ore", 100);

	final String label;
	final String drop;
	final int level;
	private final Set<String> blocks;

	Ore(String label, String drop, String block, int level) {
		this.label = label;
		this.drop = drop;
		this.level = level;
		this.blocks = Set.of(block, "deepslate_" + block);
	}

	boolean is(BlockState s) {
		return blocks.contains(McGrid.name(s));
	}

	/** 섬세한 손길로 캔 광석 블록도 같이 셈 */
	boolean is(ItemStack s) {
		String id = Inv.id(s);
		return id.equals(drop) || blocks.contains(id);
	}

	BlockState sample() {
		String id = blocks.stream().filter(b -> !b.startsWith("deepslate_")).findFirst().orElseThrow();
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id)).defaultBlockState();
	}

	ItemStack icon() {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(drop)));
	}
}
