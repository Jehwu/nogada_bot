package dev.nogadabot.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.projectile.FishingHook;

@Mixin(FishingHook.class)
public interface FishingHookAccessor {
	/** 물고기가 물어서 찌가 내려갔는지 (서버가 알려주는 값) */
	@Accessor("biting")
	boolean nogadabot$isBiting();
}
