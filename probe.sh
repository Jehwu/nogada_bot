#!/bin/bash
curl -s https://maven.terraformersmc.com/com/terraformersmc/modmenu/maven-metadata.xml | grep -oE '<version>2[2-9][^<]+' 
./gradlew compileClientJava 2>&1 | tail -3
CP=$(find ~/.gradle/caches .gradle -name '*.jar' | grep -iE 'minecraft|mojang|joml|brigadier|fastutil|datafixer|authlib' | tr '\n' ':')
J=$(find ~/.gradle/caches/fabric-loom/minecraftMaven -name '*.jar')
for j in $J; do unzip -l $j | grep -oE 'net/minecraft/[A-Za-z0-9/_]*(EnderMan|SwingAnimations?|SwingAnimationType|GuiPipelines?|Leashable|Warden|MaceItem|ShieldItem|EntityTypeTest|SoundEvents|DoorBlock|FenceGateBlock|InventoryScreen|HudStatus|BlockPos|MultifaceBlock)\.class'; done
m(){ # class method-regex
 echo "##### $1 :: $2"; javap -p -c -cp "$CP" "$1" 2>/dev/null | awk -v r="$2" '/^  [a-z].*\(.*\).*;$/{p=($0 ~ r)} p' | grep -vE 'LineNumber|^$' | grep -E '^  [a-z]|invoke|getfield|getstatic|putfield|ldc|if|goto|iconst|fconst|return' | sed 's/net\/minecraft\///g' | cut -c1-190; }
m net.minecraft.client.Minecraft ' (startAttack|continueAttack|handleKeybinds)[(]'
m net.minecraft.client.player.KeyboardInput ' (tick|calculateImpulse)[(]'
m net.minecraft.client.multiplayer.MultiPlayerGameMode ' (stopDestroyBlock|continueDestroyBlock|releaseUsingItem|attack|tick)[(]'
m net.minecraft.client.player.LocalPlayer ' (aiStep|canStartSprinting|shouldStopRunSprinting|shouldStopSwimSprinting|applyInput|modifyInput)[(]'
javap -cp "$CP" net.minecraft.world.item.component.SwingAnimation net.minecraft.world.entity.TypedInstance net.minecraft.core.TypedInstance net.minecraft.client.gui.GuiPipeline net.minecraft.client.gui.GuiPipelines net.minecraft.client.renderer.pipeline.RenderPipelines 2>&1 | grep -vE 'VULKAN' | cut -c1-200
javap -cp "$CP" -p net.minecraft.world.item.ItemStack | grep -iE 'swing|TypedInst|class'
javap -cp "$CP" net.minecraft.sounds.SoundEvents | grep -E 'NOTE_BLOCK_(PLING|BELL|BASS|CHIME)|EXPERIENCE_ORB|VILLAGER_NO|ITEM_BREAK'
javap -cp "$CP" net.minecraft.world.entity.player.Player | grep -iE 'swing|attack|class'
