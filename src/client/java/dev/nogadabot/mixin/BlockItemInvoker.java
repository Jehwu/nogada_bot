package dev.nogadabot.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;

@Mixin(BlockItem.class)
public interface BlockItemInvoker {
	/** 이렇게 놓으면 어떤 모양이 될지. 못 놓으면 null */
	@Invoker("getPlacementState")
	BlockState nogadabot$placementState(BlockPlaceContext context);
}
