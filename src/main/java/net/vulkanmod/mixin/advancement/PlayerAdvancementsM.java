package net.vulkanmod.mixin.advancement;

import com.mojang.datafixers.DataFixer;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

@Mixin(PlayerAdvancements.class)
public class PlayerAdvancementsM {
    @Shadow @Final private Set<Advancement> rootsToUpdate;

    @Unique private ServerAdvancementManager vulkanmod$advancementManager;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vulkanmod$captureAdvancementManager(DataFixer dataFixer, PlayerList playerList,
                                                     ServerAdvancementManager advancementManager, Path playerSavePath,
                                                     ServerPlayer player, CallbackInfo ci) {
        this.vulkanmod$advancementManager = advancementManager;
    }

    @Inject(method = "reload", at = @At("HEAD"))
    private void vulkanmod$captureReloadedAdvancementManager(ServerAdvancementManager advancementManager, CallbackInfo ci) {
        this.vulkanmod$advancementManager = advancementManager;
    }

    @Inject(method = "flushDirty", at = @At("HEAD"))
    private void vulkanmod$evaluateRootsBeforeSync(ServerPlayer player, CallbackInfo ci) {
        if (this.vulkanmod$advancementManager == null) {
            return;
        }

        for (Advancement advancement : this.vulkanmod$advancementManager.getAllAdvancements()) {
            if (advancement.getParent() == null) {
                this.rootsToUpdate.add(advancement);
            }
        }
    }

    @ModifyArg(
            method = "flushDirty",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundUpdateAdvancementsPacket;<init>(ZLjava/util/Collection;Ljava/util/Set;Ljava/util/Map;)V"
            ),
            index = 1
    )
    private Collection<Advancement> vulkanmod$includeDisplayAdvancements(Collection<Advancement> added) {
        if (this.vulkanmod$advancementManager == null) {
            return added;
        }

        Set<Advancement> augmented = new LinkedHashSet<>(added);

        for (Advancement advancement : this.vulkanmod$advancementManager.getAllAdvancements()) {
            DisplayInfo display = advancement.getDisplay();
            if (display != null && !display.isHidden()) {
                this.vulkanmod$addWithParents(augmented, advancement);
            }
        }

        return augmented;
    }

    @Unique
    private void vulkanmod$addWithParents(Set<Advancement> advancements, Advancement advancement) {
        Advancement parent = advancement.getParent();
        if (parent != null) {
            this.vulkanmod$addWithParents(advancements, parent);
        }

        advancements.add(advancement);
    }
}
