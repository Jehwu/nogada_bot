package dev.nogadabot.mixin;

import dev.nogadabot.DigDelay;
import dev.nogadabot.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;

@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin implements DigDelay {
	@Shadow
	private int destroyDelay;

	@Override
	public int nogadabot$digDelay() {
		return destroyDelay;
	}

	@Inject(method = "stopDestroyBlock", at = @At("HEAD"), cancellable = true)
	private void nogadabot$keepMining(CallbackInfo ci) {
		if (Hooks.keepMining) ci.cancel();
	}

	@Inject(method = "releaseUsingItem", at = @At("HEAD"), cancellable = true)
	private void nogadabot$keepUsing(Player player, CallbackInfo ci) {
		if (Hooks.keepUsing) ci.cancel();
	}
}
